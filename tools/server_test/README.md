# Test on a real Bedrock server

`selftest.js` runs inside Mojang's Bedrock Dedicated Server with the real scripts: every job, items counted before and
after, 20 Bubies at once, and the world closed and opened again. It is never part of the add-on.

    python3 tools/server_test/run.py <folder of the server>

It bundles the tests into a copy of the behavior pack, makes a world of its own and starts the server twice.

Without a player near, nothing moves in the outermost chunks of a ticking area, so the scenes keep one chunk more loaded
on each side. `again.sh` repeats the whole thing, for what only fails now and then.
