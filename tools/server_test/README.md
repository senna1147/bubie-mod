# Test on a real Bedrock server

`selftest.js` runs inside Mojang's Bedrock Dedicated Server with the real scripts: every job, items counted before and
after, 20 Bubies at once, and the world closed and opened again. It is never part of the add-on.

    python3 tools/server_test/run.py <folder of the server>

It bundles the tests into a copy of the behavior pack, makes a world of its own and starts the server twice.

Without a player near, nothing moves in the outermost chunks of a ticking area, so the scenes keep one chunk more loaded
on each side. `again.sh` repeats the whole thing, for what only fails now and then.

## Results

1.1.7 on Bedrock Dedicated Server 1.26.71.1 (2026-12-25), three servers side by side: 40 of 40 checks on each. All jobs,
every item accounted for, 20 Bubies at 50 ms a tick (what the game aims for), 20 of 20 back after a restart.
There is no player in it: menus, HUD, cameras and touch have to be tried on a device.
