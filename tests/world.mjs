// A tiny block world for tests: layers of text, one character per block.
//   '#' solid   '.' air   '~' water   'L' lava   'D' door   'F' fence   'M' magma
import { C } from "../packs/Bubie_BP/scripts/blocks.js";

const MAP = { "#": C.SOLID, ".": C.PASS, "~": C.WATER, L: C.DANGER, D: C.DOOR, F: C.TALL, M: C.HOT, " ": C.PASS };

/**
 * layers[0] is y = 0. Each layer is an array of rows (z), each row a string (x). Outside the map is solid below
 * y = 0 and air above, so a floor is implied when `floor` is true.
 */
export function world(layers, { floor = true } = {}) {
    const cls = (x, y, z) => {
        if (y < 0) return floor ? C.SOLID : C.PASS;
        const layer = layers[y];
        if (!layer) return C.PASS;
        const row = layer[z];
        if (row === undefined || x < 0 || x >= row.length) return C.BLOCKED;
        return MAP[row[x]] ?? C.SOLID;
    };
    return cls;
}

export const P = (x, y, z) => ({ x, y, z });
