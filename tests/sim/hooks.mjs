const MAP = { "@minecraft/server": "./server.mjs", "@minecraft/server-ui": "./server-ui.mjs" };
export async function resolve(specifier, context, next) {
    if (MAP[specifier]) return { url: new URL(MAP[specifier], import.meta.url).href, shortCircuit: true };
    return next(specifier, context);
}
