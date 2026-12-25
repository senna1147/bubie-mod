# Test on a real Bedrock server

`selftest.js` runs inside Mojang's Bedrock Dedicated Server with the real scripts: every job, items counted before and
after, 20 Bubies at once, and the world closed and opened again. It is never part of the add-on.

    python3 tools/server_test/run.py <folder of the server>

It bundles the tests into a copy of the behavior pack, makes a world of its own and starts the server twice.

Not run yet. Done on 1.26.71.1 so far (2026-12-25), with a small probe instead: the entity, Station and block files load
without errors; pushes move a Bubie and it steps up a block; it survives 1000 damage; its name, look and cargo are there
after a restart.
