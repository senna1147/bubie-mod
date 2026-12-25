#!/bin/sh
# Type-checks the scripts against Mojang's own typings: the versions the manifest asks for (strict mode), and the
# newest stable ones, to see that nothing the scripts use has been taken away since.
#   tools/check_api.sh            the manifest's versions (what `npm run check` does)
#   tools/check_api.sh latest     also the newest stable versions, installed into a scratch folder
set -e
cd "$(dirname "$0")/.."
echo "manifest versions: $(node -e "const m=require('./packs/Bubie_BP/manifest.json');console.log(m.dependencies.filter(d=>d.module_name).map(d=>d.module_name+'@'+d.version).join(' '))")"
echo "typings installed: $(node -e "console.log(['@minecraft/server','@minecraft/server-ui'].map(n=>n+'@'+require('./node_modules/'+n+'/package.json').version).join(' '))")"
npx tsc -p tsconfig.json
echo "ok: scripts type-check against the manifest's API versions"
if [ "$1" = "latest" ]; then
    dir="${TMPDIR:-/tmp}/bubie-api-latest"
    mkdir -p "$dir" && cd "$dir"
    [ -f package.json ] || npm init -y >/dev/null
    npm install --no-audit --no-fund --silent @minecraft/server@latest @minecraft/server-ui@latest typescript >/dev/null
    cd - >/dev/null
    cat > "$dir/tsconfig.json" <<JSON
{ "extends": "$(pwd)/tsconfig.json", "compilerOptions": { "paths": { "@minecraft/*": ["$dir/node_modules/@minecraft/*"] } },
  "include": ["$(pwd)/packs/Bubie_BP/scripts/**/*.js", "$(pwd)/tools/globals.d.ts"] }
JSON
    npx tsc -p "$dir/tsconfig.json"
    echo "ok: and against the newest stable versions ($(node -e "console.log(require('$dir/node_modules/@minecraft/server/package.json').version)"))"
fi
