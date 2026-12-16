package com.bubie.client;

import com.bubie.Bubie;
import com.bubie.entity.Face;
import com.bubie.entity.Look;
import com.bubie.entity.Outfit;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.logging.LogUtils;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.ResourceLocation;
import org.slf4j.Logger;

import java.io.InputStream;
import java.util.HashMap;
import java.util.Map;

/**
 * Builds a Bubie's textures from its look, the way the site's renderer does: the body texture is painted in the
 * default ramps (ivory casing, black hoodie, amber light) and every ramp key is swapped for the chosen palette;
 * the face is put together from the site's eye and mouth pieces (textures/face_parts, 96×96 each) on a 3× texture,
 * so the 10×5 screen of the model holds the site's 30×15 screen pixel for pixel.
 */
public final class LookTextures {
    private static final Logger LOG = LogUtils.getLogger();
    private static final ResourceLocation BASE = Bubie.id("textures/entity/bubie.png");
    /** Ramp keys of the base texture (manifest.ts RAMP_KEYS) and the two-tone limbs. */
    private static final int[] SHELL_KEYS = {0xFFF9EE, 0xF3E7D5, 0xDDCBB2, 0xBFA586};
    private static final int[] LIMB_KEYS = {0xF7EEE1, 0xE2D2BC};
    private static final int[] CLOTH_KEYS = {0x4C4547, 0x38333A, 0x29252B, 0x736B6C, 0x1B181E};
    private static final int[] GLOW_KEYS = {0xFFE6B0, 0xF4BF69, 0xC98F3A};

    /** Face texture: 3 texels per model pixel; the screen starts at model pixel (9, 9) of the head front. */
    public static final int FACE_SCALE = 3, FACE_SIZE = 64 * FACE_SCALE, SCREEN_X = 9 * FACE_SCALE, SCREEN_Y = 9 * FACE_SCALE;
    public static final int SCREEN_W = 10 * FACE_SCALE, SCREEN_H = 5 * FACE_SCALE;
    /** Where that screen sits on the site's 96×96 piece canvas. */
    private static final int SITE_X = 33, SITE_Y = 41;

    private static final Map<String, ResourceLocation> CACHE = new HashMap<>();
    private static final Map<String, NativeImage> SOURCES = new HashMap<>();

    private LookTextures() {
    }

    /** The eyes and mouth shown for an expression; IDLE is the owner's choice. */
    public static String[] faceParts(Look look, Face face, boolean blink) {
        String eyes = Look.EYES.get(look.eyes()), mouth = Look.MOUTHS.get(look.mouth());
        return switch (face) {
            case IDLE -> new String[]{blink ? "closed" : eyes, mouth};
            case HAPPY -> new String[]{"happy", "smile"};
            case WORK -> new String[]{"angry", "neutral"};
            case ERROR -> new String[]{"404", "wavy"};
            case SLEEP -> new String[]{"closed", "dot"};
            case HURT -> new String[]{"xx", "open"};
            case MUSIC -> new String[]{"happy", "smile"}; // the mouth is an equalizer: see music()
            case LOST -> new String[]{"question", "none"};
            case ADORE -> new String[]{"heart", "cat"};
            case WORRIED -> new String[]{"uhoh", "wavy"};
            case ALERT -> new String[]{"wide", "open"};
            case COZY -> new String[]{"happy", "cat"};
        };
    }

    public static ResourceLocation body(Look look) {
        String key = "body_" + look.shell() + "_" + look.cloth() + "_" + look.outfit();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage base = source(BASE);
            if (base == null) return BASE;
            NativeImage img = new NativeImage(base.getWidth(), base.getHeight(), true);
            img.copyFrom(base);
            int[] shell = Look.SHELLS.get(look.shell()).ramp();
            int[] cloth = Look.CLOTHS.get(look.cloth()).ramp();
            Map<Integer, Integer> swap = new HashMap<>();
            for (int i = 0; i < SHELL_KEYS.length; i++) swap.put(SHELL_KEYS[i], shell[i]);
            swap.put(LIMB_KEYS[0], shell[1]);
            swap.put(LIMB_KEYS[1], shell[2]);
            for (int i = 0; i < CLOTH_KEYS.length; i++) swap.put(CLOTH_KEYS[i], cloth[i]);
            for (int y = 0; y < img.getHeight(); y++) {
                for (int x = 0; x < img.getWidth(); x++) {
                    int abgr = img.getPixelRGBA(x, y);
                    if ((abgr >>> 24) == 0) continue;
                    Integer to = swap.get(rgb(abgr));
                    if (to != null) img.setPixelRGBA(x, y, abgr(to, abgr >>> 24));
                }
            }
            Outfit outfit = look.outfitType();
            if (outfit != Outfit.NONE) over(img, source(outfit.bodyTexture()));
            return register(k, img);
        });
    }

    /** Alpha-composites an outfit overlay over the body: transparent overlay pixels keep the Bubie's skin. */
    private static void over(NativeImage dst, NativeImage src) {
        if (src == null) return;
        for (int y = 0; y < Math.min(dst.getHeight(), src.getHeight()); y++) {
            for (int x = 0; x < Math.min(dst.getWidth(), src.getWidth()); x++) {
                int over = src.getPixelRGBA(x, y);
                int sa = over >>> 24;
                if (sa == 0) continue;
                int under = dst.getPixelRGBA(x, y);
                int da = under >>> 24;
                if (sa == 255 || da == 0) {
                    dst.setPixelRGBA(x, y, over);
                    continue;
                }
                int outA = sa + da * (255 - sa) / 255;
                int sr = rgb(over), ur = rgb(under);
                int r = ((sr >> 16 & 0xFF) * sa + (ur >> 16 & 0xFF) * da * (255 - sa) / 255) / outA;
                int g = ((sr >> 8 & 0xFF) * sa + (ur >> 8 & 0xFF) * da * (255 - sa) / 255) / outA;
                int b = ((sr & 0xFF) * sa + (ur & 0xFF) * da * (255 - sa) / 255) / outA;
                dst.setPixelRGBA(x, y, abgr(r << 16 | g << 8 | b, outA));
            }
        }
    }

    public static ResourceLocation face(Look look, Face face, boolean blink) {
        return face(look, face, blink, 0, 0);
    }

    /**
     * Builds the face texture with optional eye-gaze offset (gazeX in -2..2, gazeY in -1..1).
     * Shifting the eyes by 1-2 screen texels (and the mouth gently by half horizontally) makes the CRT screen track
     * nearby players and targets without ever clipping the bezel.
     */
    public static ResourceLocation face(Look look, Face face, boolean blink, int gazeX, int gazeY) {
        String[] parts = faceParts(look, face, blink);
        boolean canTrack = !blink && (face == Face.IDLE || face == Face.WORK);
        int gx = canTrack ? Math.max(-2, Math.min(2, gazeX)) : 0;
        int gy = canTrack ? Math.max(-1, Math.min(1, gazeY)) : 0;
        String key = "face_" + parts[0] + "_" + parts[1] + "_" + look.glow()
                + (gx == 0 && gy == 0 ? "" : "_g" + gx + "_" + gy);
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true); // all transparent black: adds nothing
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            stamp(img, Bubie.id("textures/face_parts/eyes_" + parts[0] + ".png"), glow, gx, gy);
            stamp(img, Bubie.id("textures/face_parts/mouth_" + parts[1] + ".png"), glow, gx / 2, gy > 0 ? 1 : 0);
            return register(k, img);
        });
    }

    /** Seamless 48-frame CRT screensaver: a tiny glowing pixel icon bouncing off all four walls with phosphor trails. */
    public static final int SCREENSAVER_FRAMES = 48;

    public static ResourceLocation screensaver(Look look, int frame) {
        int f = Math.floorMod(frame, SCREENSAVER_FRAMES);
        String key = "saver_" + f + "_" + look.glow();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true);
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            // subtle CRT scanlines so the screen looks alive in sleep mode
            int scan = dim(glow[2], 0.22F);
            for (int y = SCREEN_Y + 1; y < SCREEN_Y + SCREEN_H; y += 3) {
                fill(img, SCREEN_X, y, SCREEN_X + SCREEN_W - 1, y, scan);
            }
            // phosphor afterglow trails from the two previous positions
            drawSaverIcon(img, saverX(f - 2), saverY(f - 2), dim(glow[2], 0.30F), dim(glow[2], 0.18F));
            drawSaverIcon(img, saverX(f - 1), saverY(f - 1), dim(glow[1], 0.55F), dim(glow[2], 0.35F));
            // bright bouncing mini-monitor icon (4x4 with two tiny "eyes" inside)
            int x = saverX(f), y = saverY(f);
            drawSaverIcon(img, x, y, glow[0], glow[1]);
            return register(k, img);
        });
    }

    private static int saverX(int frame) {
        return SCREEN_X + 1 + triangle(Math.floorMod(frame, SCREENSAVER_FRAMES), 24);
    }

    private static int saverY(int frame) {
        return SCREEN_Y + 1 + triangle(Math.floorMod(frame + 3, 16), 8);
    }

    private static int triangle(int t, int peak) {
        return t <= peak ? t : 2 * peak - t;
    }

    private static void drawSaverIcon(NativeImage img, int x, int y, int bright, int mid) {
        // 4x4 tiny CRT silhouette
        fill(img, x, y, x + 3, y + 3, mid);
        img.setPixelRGBA(x + 1, y + 1, abgr(bright, 255));
        img.setPixelRGBA(x + 2, y + 1, abgr(bright, 255));
        img.setPixelRGBA(x, y, abgr(bright, 255));
        img.setPixelRGBA(x + 3, y, abgr(bright, 255));
    }

    /** Short CRT static/tear flash when taking damage (4 frames). */
    public static final int GLITCH_FRAMES = 4;

    public static ResourceLocation glitch(Look look, int frame) {
        int f = Math.floorMod(frame, GLITCH_FRAMES);
        String key = "glitch_" + f + "_" + look.glow();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true);
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            int shift = (f % 2 == 0) ? 2 : -2;
            stamp(img, Bubie.id("textures/face_parts/eyes_xx.png"), glow, shift, 0);
            stamp(img, Bubie.id("textures/face_parts/mouth_open.png"), glow, -shift / 2, 0);
            // horizontal interference bars + bright static speckles
            int barY = SCREEN_Y + ((f * 4 + 2) % SCREEN_H);
            fill(img, SCREEN_X, barY, SCREEN_X + SCREEN_W - 1, barY, 0xFFFFFF);
            int dimBarY = SCREEN_Y + ((f * 5 + 9) % SCREEN_H);
            fill(img, SCREEN_X, dimBarY, SCREEN_X + SCREEN_W - 1, dimBarY, dim(glow[0], 0.55F));
            int seed = 0x51F3 * (f + 1);
            for (int i = 0; i < 18; i++) {
                seed = seed * 1103515245 + 12345;
                int sx = SCREEN_X + Math.floorMod(seed >>> 16, SCREEN_W);
                seed = seed * 1103515245 + 12345;
                int sy = SCREEN_Y + Math.floorMod(seed >>> 16, SCREEN_H);
                img.setPixelRGBA(sx, sy, abgr((i % 3 == 0) ? 0xFFFFFF : glow[0], 255));
            }
            return register(k, img);
        });
    }

    /** Frames of an old TV powering on (0..6) or off (6..0): a dot, a line, a band of picture, scanlines. */
    public static final int CRT_FRAMES = 7;

    public static ResourceLocation crt(Look look, int frame) {
        int f = Math.max(0, Math.min(CRT_FRAMES - 1, frame));
        String[] parts = faceParts(look, Face.IDLE, false);
        String key = "crt_" + f + "_" + parts[0] + "_" + parts[1] + "_" + look.glow();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true);
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            int white = 0xFFFFFF, cx = SCREEN_X + SCREEN_W / 2, cy = SCREEN_Y + SCREEN_H / 2;
            switch (f) {
                case 0 -> fill(img, cx - 1, cy, cx + 1, cy, white); // a dot
                case 1 -> fill(img, cx - 7, cy, cx + 6, cy, white); // a short line
                case 2 -> fill(img, SCREEN_X, cy, SCREEN_X + SCREEN_W - 1, cy, white); // the whole width
                case 3 -> {
                    fill(img, SCREEN_X, cy - 1, SCREEN_X + SCREEN_W - 1, cy + 1, glow[0]);
                    fill(img, SCREEN_X, cy, SCREEN_X + SCREEN_W - 1, cy, white);
                }
                case 4 -> { // a band of picture opening up, bright edges
                    stamp(img, Bubie.id("textures/face_parts/eyes_" + parts[0] + ".png"), glow);
                    stamp(img, Bubie.id("textures/face_parts/mouth_" + parts[1] + ".png"), glow);
                    int half = 4;
                    for (int y = SCREEN_Y; y < SCREEN_Y + SCREEN_H; y++) {
                        if (Math.abs(y - cy) > half) fill(img, SCREEN_X, y, SCREEN_X + SCREEN_W - 1, y, 0x000000);
                    }
                    fill(img, SCREEN_X, cy - half, SCREEN_X + SCREEN_W - 1, cy - half, white);
                    fill(img, SCREEN_X, cy + half, SCREEN_X + SCREEN_W - 1, cy + half, white);
                }
                case 5 -> { // a flash: the whole screen lit, the face brightest
                    fill(img, SCREEN_X, SCREEN_Y, SCREEN_X + SCREEN_W - 1, SCREEN_Y + SCREEN_H - 1, dim(glow[1], 0.45F));
                    stamp(img, Bubie.id("textures/face_parts/eyes_" + parts[0] + ".png"), new int[]{white, white, white});
                    stamp(img, Bubie.id("textures/face_parts/mouth_" + parts[1] + ".png"), new int[]{white, white, white});
                }
                default -> { // the picture, with faint scanlines still settling
                    for (int y = SCREEN_Y; y < SCREEN_Y + SCREEN_H; y += 2) {
                        fill(img, SCREEN_X, y, SCREEN_X + SCREEN_W - 1, y, dim(glow[2], 0.35F));
                    }
                    stamp(img, Bubie.id("textures/face_parts/eyes_" + parts[0] + ".png"), glow);
                    stamp(img, Bubie.id("textures/face_parts/mouth_" + parts[1] + ".png"), glow);
                }
            }
            return register(k, img);
        });
    }

    /** Fills x0..x1, y0..y1 (inclusive); black is "no light" on the additive screen layer. */
    private static void fill(NativeImage img, int x0, int y0, int x1, int y1, int rgb) {
        for (int y = y0; y <= y1; y++) {
            for (int x = x0; x <= x1; x++) img.setPixelRGBA(x, y, rgb == 0 ? 0 : abgr(rgb, 255));
        }
    }

    private static int dim(int rgb, float k) {
        return (int) ((rgb >> 16 & 0xFF) * k) << 16 | (int) ((rgb >> 8 & 0xFF) * k) << 8 | (int) ((rgb & 0xFF) * k);
    }

    /** Equalizer frames: bar heights (0-4) of the 9 bars, on the 4 free rows under the eyes. */
    public static final int MUSIC_FRAMES = 8;
    private static final int[][] EQ = {
            {2, 3, 4, 2, 1, 3, 4, 2, 1}, {3, 4, 2, 1, 2, 4, 3, 1, 2}, {4, 2, 1, 3, 4, 2, 1, 3, 3},
            {2, 1, 3, 4, 3, 1, 2, 4, 2}, {1, 3, 4, 2, 2, 3, 4, 2, 1}, {3, 4, 2, 1, 4, 2, 1, 3, 4},
            {4, 2, 1, 3, 3, 4, 2, 1, 3}, {2, 3, 4, 4, 1, 2, 3, 4, 2}};

    /** Happy eyes over a dancing equalizer, in the Bubie's light colour. */
    public static ResourceLocation music(Look look, int frame) {
        int f = Math.floorMod(frame, MUSIC_FRAMES);
        String key = "music_" + f + "_" + look.glow();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true);
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            stamp(img, Bubie.id("textures/face_parts/eyes_happy.png"), glow);
            for (int bar = 0; bar < EQ[f].length; bar++) {
                int x = SCREEN_X + 7 + bar * 2;
                for (int h = 0; h < EQ[f][bar]; h++) {
                    int y = SCREEN_Y + 13 - h;
                    img.setPixelRGBA(x, y, abgr(h == EQ[f][bar] - 1 ? glow[0] : glow[1], 255));
                }
            }
            return register(k, img);
        });
    }

    /**
     * Retro CRT charging screen: a glowing battery icon in the center of the 30x15 screen with 5 bars filled
     * proportionally to {@code percent} (0..100) and the next bar pulsing gently while charging.
     */
    public static ResourceLocation charging(Look look, int percent, int blinkPhase) {
        int filled = Math.max(0, Math.min(5, (percent + 10) / 20));
        boolean pulse = (blinkPhase & 1) == 0;
        String key = "charge_" + filled + "_" + (pulse ? 1 : 0) + "_" + look.glow();
        return CACHE.computeIfAbsent(key, k -> {
            NativeImage img = new NativeImage(FACE_SIZE, FACE_SIZE, true);
            int[] glow = Look.GLOWS.get(look.glow()).ramp();
            int bx = SCREEN_X + 6, by = SCREEN_Y + 3; // 18x9 battery body + 2x5 terminal nub on the right
            int bw = 18, bh = 9;
            // outer battery frame
            fill(img, bx, by, bx + bw - 1, by, glow[1]);
            fill(img, bx, by + bh - 1, bx + bw - 1, by + bh - 1, glow[1]);
            fill(img, bx, by, bx, by + bh - 1, glow[1]);
            fill(img, bx + bw - 1, by, bx + bw - 1, by + bh - 1, glow[1]);
            // battery terminal nub
            fill(img, bx + bw, by + 2, bx + bw + 1, by + bh - 3, glow[1]);
            // 5 energy bars inside (1px inner margin + 5*2px bars + 4*1px gaps = 16px interior)
            for (int i = 0; i < 5; i++) {
                int sx = bx + 2 + i * 3;
                if (i < filled) {
                    fill(img, sx, by + 2, sx + 1, by + bh - 3, glow[0]);
                } else if (i == filled && pulse) {
                    fill(img, sx, by + 2, sx + 1, by + bh - 3, dim(glow[0], 0.55F));
                }
            }
            return register(k, img);
        });
    }

    private static void stamp(NativeImage img, ResourceLocation part, int[] glow) {
        stamp(img, part, glow, 0, 0);
    }

    private static void stamp(NativeImage img, ResourceLocation part, int[] glow, int dx, int dy) {
        NativeImage src = source(part);
        if (src == null) return;
        for (int y = 0; y < SCREEN_H; y++) {
            int ty = y + dy;
            if (ty < 0 || ty >= SCREEN_H) continue;
            for (int x = 0; x < SCREEN_W; x++) {
                int tx = x + dx;
                if (tx < 0 || tx >= SCREEN_W) continue;
                int abgr = src.getPixelRGBA(SITE_X + x, SITE_Y + y);
                if ((abgr >>> 24) == 0) continue;
                int c = rgb(abgr);
                int to = c == GLOW_KEYS[0] ? glow[0] : c == GLOW_KEYS[2] ? glow[2] : glow[1];
                img.setPixelRGBA(SCREEN_X + tx, SCREEN_Y + ty, abgr(to, 255));
            }
        }
    }

    private static NativeImage source(ResourceLocation id) {
        return SOURCES.computeIfAbsent(id.toString(), k -> {
            try (InputStream in = Minecraft.getInstance().getResourceManager().open(id)) {
                return NativeImage.read(in);
            } catch (Exception e) {
                LOG.warn("Bubie: could not read {}", id, e);
                return null;
            }
        });
    }

    private static ResourceLocation register(String key, NativeImage img) {
        ResourceLocation id = Bubie.id("look/" + key);
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(img));
        return id;
    }

    /** NativeImage pixels are 0xAABBGGRR. */
    private static int rgb(int abgr) {
        return (abgr & 0xFF) << 16 | (abgr >> 8 & 0xFF) << 8 | (abgr >> 16 & 0xFF);
    }

    private static int abgr(int rgb, int alpha) {
        return alpha << 24 | (rgb & 0xFF) << 16 | (rgb >> 8 & 0xFF) << 8 | (rgb >> 16 & 0xFF);
    }

    /** After a resource reload (F3+T) the textures are rebuilt from the new files. */
    public static void clear() {
        CACHE.clear();
        SOURCES.values().forEach(img -> {
            if (img != null) img.close();
        });
        SOURCES.clear();
    }
}
