// Draws what the camera would see in the rehearsal: preview.mjs <server log> <bedrock-samples> <out folder> [height]
// A plain ray caster over the dumped blocks, with the game's textures and boxes for the Bubies. For framing only.
import fs from "node:fs";
import zlib from "node:zlib";
import path from "node:path";

const [log, samples, out, H0 = "480"] = process.argv.slice(2);
const H = Number(H0), WD = Math.round(H * 19.5 / 9), CROP = Math.round(H * 9 / 16);
const FOV = 60;
const lines = [];
for (let l of fs.readFileSync(log, "utf8").split("\n")) {
    const i = l.indexOf("[TR] ");
    if (i < 0) continue;
    l = l.slice(i + 5).trimEnd();
    if (l[0] === "+") lines[lines.length - 1] = lines[lines.length - 1].replace(/\\$/, "") + l.slice(1);
    else lines.push(l);
}
const X = 72, Z0 = -72, Z1 = 56, Y0 = -12, Y1 = 44, NX = 2 * X + 1, NZ = Z1 - Z0 + 1, NY = Y1 - Y0 + 1;
const names = lines.find((l) => l.startsWith("N ")).slice(2).split(" "), ids = new Map(names.map((n, i) => [n, i]));
const vox = new Uint16Array(NX * NY * NZ);
for (const l of lines) {
    const m = /^B (-?\d+) (.*)$/.exec(l);
    if (!m) continue;
    let o = (Number(m[1]) - Y0) * NX * NZ;
    for (const r of m[2].split(" ")) { const [k, n] = r.split("x").map(Number); vox.fill(k, o, o + n); o += n; }
}
const cell = (x, y, z) => (x < -X || x > X || z < Z0 || z > Z1 || y < Y0 || y > Y1 ? -1 : (y - Y0) * NX * NZ + (z - Z0) * NX + x + X);

// ---- textures
function png(buf) {
    let p = 8, w = 0, h = 0, ct = 0, bd = 8, pal = null, trns = null; const d = [];
    while (p < buf.length) {
        const n = buf.readUInt32BE(p), t = buf.toString("latin1", p + 4, p + 8), c = buf.subarray(p + 8, p + 8 + n);
        if (t === "IHDR") w = c.readUInt32BE(0), h = c.readUInt32BE(4), bd = c[8], ct = c[9];
        else if (t === "PLTE") pal = c; else if (t === "tRNS") trns = c; else if (t === "IDAT") d.push(c);
        p += 12 + n;
    }
    const raw = zlib.inflateSync(Buffer.concat(d)), ch = { 0: 1, 2: 3, 3: 1, 4: 2, 6: 4 }[ct], bpp = Math.max(1, (ch * bd) >> 3), st = Math.ceil(w * ch * bd / 8);
    const px = Buffer.alloc(w * h * 4); let prev = Buffer.alloc(st), q = 0;
    for (let y = 0; y < h; y++) {
        const f = raw[q++], row = Buffer.from(raw.subarray(q, q + st)); q += st;
        for (let i = 0; i < st; i++) {
            const a = i >= bpp ? row[i - bpp] : 0, b = prev[i], c = i >= bpp ? prev[i - bpp] : 0;
            let v = 0;
            if (f === 1) v = a; else if (f === 2) v = b; else if (f === 3) v = (a + b) >> 1;
            else if (f === 4) { const e = a + b - c, A = Math.abs(e - a), B = Math.abs(e - b), C = Math.abs(e - c); v = A <= B && A <= C ? a : B <= C ? b : c; }
            row[i] = row[i] + v;
        }
        prev = row;
        for (let x = 0; x < w; x++) {
            const o = (y * w + x) * 4; let r, g, b, a = 255;
            const s = (k) => (bd === 8 ? row[x * ch + k] : bd === 16 ? row[(x * ch + k) * 2] : ((row[(x * bd) >> 3] >> (8 - bd - ((x * bd) & 7))) & ((1 << bd) - 1)));
            if (ct === 3) { const k = s(0); r = pal[k * 3], g = pal[k * 3 + 1], b = pal[k * 3 + 2], a = trns && k < trns.length ? trns[k] : 255; }
            else if (ct === 0 || ct === 4) { r = g = b = bd < 8 ? s(0) * 255 / ((1 << bd) - 1) : s(0); if (ct === 4) a = s(1); }
            else { r = s(0), g = s(1), b = s(2); if (ct === 6) a = s(3); }
            px[o] = r, px[o + 1] = g, px[o + 2] = b, px[o + 3] = a;
        }
    }
    return { w, h, px };
}
function tga(b) {
    const w = b.readUInt16LE(12), h = b.readUInt16LE(14), n = b[16] >> 3, flip = !(b[17] & 32), px = Buffer.alloc(w * h * 4); let p = 18 + b[0], i = 0;
    const put = (q) => { const y = Math.floor(i / w), o = ((flip ? h - 1 - y : y) * w + (i % w)) * 4; px[o] = b[q + 2], px[o + 1] = b[q + 1], px[o + 2] = b[q], px[o + 3] = n === 4 ? b[q + 3] : 255; i++; };
    if (b[2] === 2) while (i < w * h) put(p), p += n;
    else while (i < w * h) { const c = b[p++]; if (c & 128) { for (let k = 0; k <= (c & 127); k++) put(p); p += n; } else for (let k = 0; k <= c; k++) put(p), p += n; }
    return { w, h, px };
}
const json = (f) => JSON.parse(fs.readFileSync(path.join(samples, "resource_pack", f), "utf8").replace(/^\s*\/\/.*$/gm, ""));
const blocks = json("blocks.json"), terrain = json("textures/terrain_texture.json").texture_data, cache = new Map();
function load(name) {
    if (cache.has(name)) return cache.get(name);
    let t = terrain[name]?.textures, r = null;
    if (Array.isArray(t)) t = t[0];
    if (t && typeof t === "object") t = t.path;
    for (const e of [".png", ".tga"]) {
        const f = t && path.join(samples, "resource_pack", t + e);
        if (f && fs.existsSync(f)) { try { r = e === ".png" ? png(fs.readFileSync(f)) : tga(fs.readFileSync(f)); } catch { r = null; } break; }
    }
    cache.set(name, r);
    return r;
}
const missing = new Set();
const kinds = names.map((n) => {
    if (n === "air" || n === "structure_void") return null;
    let t = (blocks[n] ?? blocks[{ grass_block: "grass" }[n]])?.textures ?? n;
    if (typeof t === "string") t = { up: t, down: t, side: t };
    const side = t.side ?? t.north ?? t.south ?? t.up, tex = [load(t.up ?? side), load(side), load(t.down ?? side)];
    if (!tex[1]) missing.add(n);
    const shape = /(short_grass|tall_grass|fern|poppy|dandelion|cornflower|daisy|wheat|carrots|sapling|tulip|bluet|allium|lily|bush|flower|sugar_cane)/.test(n) && !/bush_block/.test(n) ? "cross" : /fence/.test(n) ? "post" : /lantern/.test(n) ? "small" : /stairs|slab/.test(n) ? "half" : /door/.test(n) ? "door" : "cube";
    const tint = /(leaves|short_grass|tall_grass|fern)/.test(n) ? [0.42, 0.68, 0.28] : n === "water" ? [0.3, 0.5, 0.95] : null;
    return { n, tex, shape, tint, grass: n === "grass_block", glow: /lantern|glowstone|campfire/.test(n), liquid: n === "water" };
});
if (missing.size) console.log("no texture:", [...missing].join(" "));
const flat = { wheat: "wheat", carrots: "carrots" };
void flat;

const sample = (t, u, v, tint, o) => {
    if (!t) return (o[0] = 160, o[1] = 120, o[2] = 160, 255);
    const S = t.w, i = ((Math.min(S - 1, Math.max(0, Math.floor(v * S)))) * t.w + Math.min(S - 1, Math.max(0, Math.floor(u * S)))) * 4;
    o[0] = t.px[i], o[1] = t.px[i + 1], o[2] = t.px[i + 2];
    if (tint) o[0] *= tint[0] * 1.25, o[1] *= tint[1] * 1.25, o[2] *= tint[2] * 1.25;
    return t.px[i + 3];
};
const sub = { small: [0.31, 0, 0.31, 0.69, 0.55, 0.69], post: [0.37, 0, 0.37, 0.63, 1, 0.63], half: [0, 0, 0, 1, 0.6, 1], door: [0, 0, 0.8, 1, 1, 1] };
const SH = [1, 0.8, 0.6, 0.62]; // up, north/south, east/west, down
const box = (o, d, b, res) => {
    let t0 = 0, t1 = 1e9, ax = -1;
    for (let i = 0; i < 3; i++) {
        const inv = 1 / d[i]; let a = (b[i] - o[i]) * inv, c = (b[i + 3] - o[i]) * inv;
        if (a > c) [a, c] = [c, a];
        if (a > t0) t0 = a, ax = i;
        if (c < t1) t1 = c;
        if (t0 > t1) return false;
    }
    if (ax < 0) return false;
    res.t = t0, res.ax = ax;
    return true;
};
const SHELL = [[243, 231, 213], [160, 210, 235], [150, 220, 170], [245, 170, 190], [200, 170, 235], [235, 235, 240], [90, 90, 100], [240, 190, 110]];
function render(f) {
    const img = Buffer.alloc(WD * H * 3), C = f.c, L = f.l;
    let fx = L[0] - C[0], fy = L[1] - C[1], fz = L[2] - C[2]; const fl = Math.hypot(fx, fy, fz); fx /= fl, fy /= fl, fz /= fl;
    const rl = Math.hypot(fz, fx), rx = -fz / rl, rz = fx / rl, ux = -rz * fy, uy = rz * fx - rx * fz, uz = rx * fy;
    const k = Math.tan(FOV * Math.PI / 360), hit = { t: 0, ax: 0 }, c = [0, 0, 0], acc = [0, 0, 0];
    const parts = [];
    for (const b of f.b) {
        const yaw = b[3] * Math.PI / 180, cs = Math.cos(yaw), sn = Math.sin(yaw);
        const col = SHELL[b[4] % 8];
        for (const [q, kc] of [[[-6, 8, -4, 6, 16, 4], col], [[-3, 3, -2, 3, 8, 2], [56, 51, 58]], [[-5, 3, -1, -3, 8, 1], col], [[3, 3, -1, 5, 8, 1], col], [[-2.5, 0, -1, 2.5, 3, 1], col], ...(b[5] ? [[[-5, 16, -4, 5, 20, 4], [[0, 0, 0], [200, 40, 40], [40, 150, 60], [240, 240, 240], [90, 60, 170], [200, 200, 220], [60, 50, 50]][b[5]]]] : [])]) parts.push({ p: b, cs, sn, q: q.map((v) => v / 16), kc, head: q[1] === 8 && q[0] === -6, r2: 1.2 });
    }
    for (const z of f.z ?? []) parts.push({ p: z, cs: 1, sn: 0, q: [-0.3, 0, -0.3, 0.3, 1.9, 0.3], kc: [70, 130, 70], r2: 4 });
    const lo = [0, 0, 0], ld = [0, 0, 0];
    for (let j = 0; j < H; j++) for (let i = (WD - CROP) >> 1; i < (WD + CROP) >> 1; i++) {
        const a = ((i + 0.5) / WD * 2 - 1) * k * WD / H, b = (1 - (j + 0.5) / H * 2) * k;
        let dx = fx + rx * a + ux * b, dy = fy + uy * b, dz = fz + rz * a + uz * b; const n = Math.hypot(dx, dy, dz); dx /= n, dy /= n, dz /= n;
        // Bubies first: how far the nearest is
        let near = 1e9, nc = null, ns = 1;
        for (const q of parts) {
            const ox = C[0] - q.p[0], oy = C[1] - q.p[1], oz = C[2] - q.p[2];
            const mid = -(ox * dx + (oy - 0.5) * dy + oz * dz), m2 = (ox + dx * mid) ** 2 + (oy - 0.5 + dy * mid) ** 2 + (oz + dz * mid) ** 2;
            if (m2 > q.r2) continue;
            // yaw 0 looks south (+z); the model's front is -z
            lo[0] = -(ox * q.cs + oz * q.sn), lo[1] = oy, lo[2] = -(-ox * q.sn + oz * q.cs);
            ld[0] = -(dx * q.cs + dz * q.sn) || 1e-9, ld[1] = dy || 1e-9, ld[2] = -(-dx * q.sn + dz * q.cs) || 1e-9;
            if (box(lo, ld, q.q, hit) && hit.t < near) {
                near = hit.t, nc = q.kc, ns = [0.7, 1, 0.85][hit.ax];
                if (q.head && hit.ax === 2 && ld[2] > 0) {
                    const u = (lo[0] + ld[0] * near) * 16, v = (lo[1] + ld[1] * near) * 16;
                    if (Math.abs(u) < 5 && v > 10 && v < 15) nc = Math.abs(Math.abs(u) - 2.2) < 0.8 && Math.abs(v - 13) < 0.9 || Math.abs(u) < 1.2 && Math.abs(v - 11.3) < 0.35 ? [255, 214, 130] : [42, 38, 41];
                }
            }
        }
        acc[0] = acc[1] = acc[2] = 0; let left = 1, done = false;
        let x = Math.floor(C[0]), y = Math.floor(C[1]), z = Math.floor(C[2]); const sx = Math.sign(dx) || 1, sy = Math.sign(dy) || 1, sz = Math.sign(dz) || 1;
        let tx = ((sx > 0 ? x + 1 : x) - C[0]) / dx, ty = ((sy > 0 ? y + 1 : y) - C[1]) / dy, tz = ((sz > 0 ? z + 1 : z) - C[2]) / dz, t = 0, ax = 1;
        for (let s = 0; s < 260 && t < near; s++) {
            const o = cell(x, y, z), kd = o >= 0 ? kinds[vox[o]] : null;
            if (o < 0 && (y < Y0 || t > 110)) break;
            if (kd) {
                const ex = C[0] + dx * t - x, ey = C[1] + dy * t - y, ez = C[2] + dz * t - z; let al = 0, sh = 1, at = t;
                if (kd.shape === "cross") {
                    let bt = 1e9;
                    for (const g of [-1, 1]) {
                        const den = dx + g * dz, w = g < 0 ? 0 : 1, q = (w - (ex + g * ez)) / den;
                        if (!(q >= 0) || q >= bt) continue;
                        const u = ex + dx * q, v = ey + dy * q;
                        if (u < 0 || u > 1 || v < 0 || v > 1) continue;
                        const keep = [...c], r = sample(kd.tex[1], u, 1 - v, kd.tint, c);
                        if (r > 100) al = 255, bt = q, at = t + q; else c[0] = keep[0], c[1] = keep[1], c[2] = keep[2];
                    }
                } else {
                    let h = true, u, v, w = ax, qx = ex, qy = ey, qz = ez;
                    if (kd.shape !== "cube") {
                        lo[0] = C[0] - x, lo[1] = C[1] - y, lo[2] = C[2] - z, ld[0] = dx, ld[1] = dy, ld[2] = dz;
                        h = box(lo, ld, sub[kd.shape], hit);
                        if (h) at = hit.t, w = hit.ax, qx = lo[0] + dx * at, qy = lo[1] + dy * at, qz = lo[2] + dz * at;
                    }
                    if (h) {
                        if (w === 1) u = qx, v = qz; else if (w === 0) u = qz, v = 1 - qy; else u = qx, v = 1 - qy;
                        const top = w === 1 && dy < 0;
                        al = sample(kd.tex[w === 1 ? (dy < 0 ? 0 : 2) : 1], u, v, kd.grass ? (top ? [0.45, 0.72, 0.3] : null) : kd.tint, c);
                        if (kd.grass && !top && w !== 1) al = 255, v < 0.2 && (c[0] = 105, c[1] = 160, c[2] = 70);
                        sh = w === 1 ? (dy < 0 ? 1 : 0.62) : w === 2 ? 0.8 : 0.66;
                        if (kd.liquid) al = 170;
                    }
                }
                if (al > 40 && at < near) {
                    if (kd.glow) sh = 1.25;
                    const w = (al > 200 ? 1 : al / 255) * left, fog = Math.min(1, Math.max(0, (at - 55) / 60));
                    acc[0] += w * (c[0] * sh * (1 - fog) + 175 * fog), acc[1] += w * (c[1] * sh * (1 - fog) + 200 * fog), acc[2] += w * (c[2] * sh * (1 - fog) + 235 * fog);
                    left -= w;
                    if (left < 0.05) { done = true; break; }
                }
            }
            if (tx < ty && tx < tz) t = tx, tx += sx / dx, x += sx, ax = 0;
            else if (ty < tz) t = ty, ty += sy / dy, y += sy, ax = 1;
            else t = tz, tz += sz / dz, z += sz, ax = 2;
        }
        if (!done) {
            const g = Math.max(0, dy), sky = nc ? [nc[0] * ns, nc[1] * ns, nc[2] * ns] : [185 - 70 * g, 208 - 40 * g, 240];
            for (let q = 0; q < 3; q++) acc[q] += left * sky[q];
        }
        const o = (j * WD + i) * 3; img[o] = Math.min(255, acc[0]), img[o + 1] = Math.min(255, acc[1]), img[o + 2] = Math.min(255, acc[2]);
    }
    return img;
}
function save(file, w, h, rgb) {
    const raw = Buffer.alloc((w * 3 + 1) * h);
    for (let y = 0; y < h; y++) rgb.copy(raw, y * (w * 3 + 1) + 1, y * w * 3, (y + 1) * w * 3);
    const T = Array.from({ length: 256 }, (_, n) => { for (let k = 0; k < 8; k++) n = n & 1 ? 0xedb88320 ^ (n >>> 1) : n >>> 1; return n >>> 0; });
    const crc = (b) => { let c = ~0; for (const v of b) c = T[(c ^ v) & 255] ^ (c >>> 8); return ~c >>> 0; };
    const chunk = (t, d) => { const b = Buffer.concat([Buffer.from(t), d]), r = Buffer.alloc(b.length + 8); r.writeUInt32BE(d.length), b.copy(r, 4), r.writeUInt32BE(crc(b), b.length + 4); return r; };
    const ih = Buffer.alloc(13); ih.writeUInt32BE(w), ih.writeUInt32BE(h, 4), ih[8] = 8, ih[9] = 2;
    fs.writeFileSync(file, Buffer.concat([Buffer.from([137, 80, 78, 71, 13, 10, 26, 10]), chunk("IHDR", ih), chunk("IDAT", zlib.deflateSync(raw)), chunk("IEND", Buffer.alloc(0))]));
}
fs.mkdirSync(out, { recursive: true });
const shots = new Map();
for (const l of lines) {
    let m = /^F (\w+) (\d+) (.*)$/.exec(l);
    if (m) { if (!shots.has(m[1])) shots.set(m[1], { frames: [], changes: [] }); shots.get(m[1]).frames.push({ t: Number(m[2]), ...JSON.parse(m[3]) }); continue; }
    m = /^C (\w+) (\d+) (.*)$/.exec(l);
    if (m) shots.get(m[1])?.changes.push([Number(m[2]), m[3].split(" ").filter(Boolean).map((s) => s.split(","))]);
}
// four moments of each shot side by side, the middle of the screen only (what the vertical cut keeps)
for (const [name, s] of shots) {
    const N = 4, sheet = Buffer.alloc(CROP * N * H * 3), was = new Map();
    let ci = 0;
    for (let k = 0; k < N; k++) {
        const f = s.frames[Math.round((s.frames.length - 1) * k / (N - 1))];
        for (; ci < s.changes.length && s.changes[ci][0] <= f.t; ci++) for (const [x, y, z, id] of s.changes[ci][1]) {
            const o = cell(Number(x), Number(y), Number(z));
            if (!was.has(o)) was.set(o, vox[o]);
            if (!ids.has(id)) { ids.set(id, kinds.length); kinds.push({ n: id, tex: [null, null, null], shape: "cube" }); }
            vox[o] = ids.get(id);
        }
        const img = render(f), x0 = (WD - CROP) >> 1;
        for (let y = 0; y < H; y++) img.copy(sheet, (y * CROP * N + k * CROP) * 3, (y * WD + x0) * 3, (y * WD + x0 + CROP) * 3);
    }
    for (const [o, v] of was) vox[o] = v;
    save(path.join(out, name + ".png"), CROP * N, H, sheet);
}
fs.writeFileSync(path.join(out, "index.html"), `<body style="margin:0;background:#222;color:#fff;font:14px sans-serif">` + [...shots.keys()].map((n) => `<div>${n}<br><img src="${n}.png"></div>`).join(""));
console.log("shots:", [...shots.keys()].join(" "));
