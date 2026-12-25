// node --import ./tests/sim/register.mjs ...: the scripts' imports of the game's modules resolve to the simulator.
import { register } from "node:module";
register("./hooks.mjs", import.meta.url);
