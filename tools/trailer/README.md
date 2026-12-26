# The Bedrock trailer

Filmed on a real phone, played by a director inside the game. None of this is part of the add-on.

1. `python3 tools/trailer/make_world.py` makes `dist/Bubie-Trailer.mcworld`: open it on the phone. The first time it builds
   its set (some seconds), then shows a START button.
2. `record.sh` (Linux) or `record.bat` (Windows) records the screen over the cable, without sound.
3. `python3 tools/trailer/edit.py bubie-trailer.mp4 out.mp4` finds the shots by the magenta screens between them, cuts them to
   9:16 on the beat, adds captions, the Bubie's own sounds and music made from scratch. `--music file` uses another track.

`set.js` is the set, `director.js` the shots and cameras. To change a shot, `rehearse.sh <server> 1234567` plays it all on a
Bedrock server and `preview.mjs` draws what the camera sees; `try_world.sh` plays the finished world with a simulated player;
`fake.py` makes a stand-in recording for trying `edit.py`.
