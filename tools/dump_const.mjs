// Prints the lists the text files are built from (job, status, colour names...), straight from the scripts.
import * as c from "../packs/Bubie_BP/scripts/const.js";
import { DEFAULTS } from "../packs/Bubie_BP/scripts/config.js";
import { ADVANCEMENTS } from "../packs/Bubie_BP/scripts/journal.js";
console.log(JSON.stringify({
    jobs: c.JOB_KEYS, modes: c.MODE_KEYS, status: c.STATUS_KEYS, problems: c.STATUS_KEYS.filter((_, i) => c.STATUS_PROBLEM[i]),
    eyes: c.EYES, mouths: c.MOUTHS, shells: c.SHELLS, cloths: c.CLOTHS, glows: c.GLOWS, outfits: c.OUTFITS,
    firmware: c.PERSONALITIES.map((p) => p.id), chips: c.CHIPS, config: Object.keys(DEFAULTS), advancements: ADVANCEMENTS,
    glyphs: Object.keys(c.GLYPH), glyphPage: c.GLYPH.bolt.charCodeAt(0) >> 8,
}));
