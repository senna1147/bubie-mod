# Bubie for Minecraft Bedrock

The Bedrock Edition version of [Bubie](https://github.com/senna1147/bubie-mod) (Java mod 3.1.0): a little CRT robot
that follows you, stays, or works: Lumberjack, Digger, Quarry, Farmer, Miner, Collector, Courier, Guard, Rancher
and Dummy. It is an add-on (a behavior pack and a resource pack) written against the stable Script API.

| | |
|---|---|
| Minecraft | Bedrock 1.21.130 or newer (phone, tablet, console, Windows) |
| Script API | `@minecraft/server` 2.4.0 and `@minecraft/server-ui` 2.0.0, both stable |
| Experiments | none: no experimental toggles, no beta APIs |
| Languages | English, Português (BR/PT), Español (ES/MX) |

The scripts ask for script API versions that are a year old on purpose. Every newer game still offers them, so the
add-on also loads on a device that has not updated for months. `tools/check_api.sh latest` confirms the scripts also
type-check against the newest stable API.

## Install

Open `Bubie-Bedrock.mcaddon` with Minecraft. Then, in the world's settings, turn on **Bubie** under both
Behavior Packs and Resource Packs. Nothing else needs to be switched on.

## Playing on Bedrock

Everything is done with taps (or the use button of a controller or mouse). Nothing needs a keyboard.

| You want to | Do this |
|---|---|
| Switch a Bubie on | Tap the ground with the Bubie item |
| Open its menu | Tap the Bubie, or the **Open Bubie** button that shows when it is in front of you |
| Move items | **Items** tab: tap an item, then tap where it goes. Tap the picked item again for half, then one |
| Give it a chip, a drive, a music disc, redstone | Tap it with the item |
| Pet it | Tap it with a feather, or sneak + tap > **Pet** |
| Get a wave | Crouch twice quickly next to it |
| Mark a chest / a Station / the two corners of an area | Tap them with the Clipboard, then tap the Bubie |
| Mark, move or size an area | **Area** tab > **Adjust in the world**: the area from above, with buttons for each change. **Save** keeps it, the X changes nothing |
| Change how it looks | **Status** tab > **Edit my Bubie**. Worn at once; **Save** keeps it, the X brings the old look back |
| See through its eyes | Sneak + tap (or tap its big face in the menu) > **Bubie Cam**. Walk, look around or jump to come back |
| Use menus without the drawings (they broke, or you prefer it) | `/bubie:menu`, or sneak + tap > **Simple menu**. A screen that fails to draw has the button at its end |
| Pack it up into its item | Sneak + tap > **Pack up** |
| Open a Station's storage | Tap the Station (on a touch screen the tap opens its menu: **Items**) |
| Open a Station's menu (fuel, who lives there) | Sneak + tap the Station |
| Take a Station away | Hit it with a pickaxe (not on a touch screen), or **Pick up the Station** in its menu |
| Track the Bubies of a Station from afar | Tap the Station with the Wireless Station, then tap any block with it (or use it in the air) |
| World settings (operators) | `/bubie:config`, or sneak + tap > World settings |
| Journal (the Java advancements) | `/bubie:journal`, or sneak + tap > Bubie journal |

Up to three of your Bubies nearby (two on a touch screen, where the third would lie under the stick) have a card at the top left (face, name, what it is doing, battery): the one you look
at and the ones in trouble come first. Sneak + tap > **My Bubies on screen** turns the cards off.

## What is different from the Java mod

Bedrock add-ons cannot do everything a Java mod can. These are the adaptations:

| Java | Bedrock |
|---|---|
| One screen with tabs, slots and a 3D view | The game's own forms: short lists of big buttons |
| Slots for tool, chips, drive, disc and fuel | The same slots, drawn: a script cannot open a chest screen, so items move by tapping instead of dragging |
| Solid-State Drive: 36 slots | 36 slots. A Bubie placed before 1.1 may stay at 26 until it is packed up and placed again |
| A drive taken out carries the cargo with it | Drives only change how much it carries. Packing a Bubie up hands its cargo and tool to you |
| The lid of its chest moves when it uses it | Only the sound: a script cannot open a chest |
| At 0 health it drops as an item | It switches off where it stands, safe from everything, cargo inside. Tap it to switch it back on |
| Falls out of the world: lost | It comes back to its owner (or onto its Station) |
| Shift + right-click folds it up | Sneak + tap > Pack up |
| "Edit my Bubie": a window with the Bubie on the left wearing what is tried on, and Save | The same window; the Bubie itself is the preview, put beside it by the camera (which can be switched off in the world settings) |
| "Show in world" 3D editor | The area is outlined in the world for ten seconds. Areas are made with the Clipboard or with sliders |
| Station: fuel slot and FE from cables | A fuel tank filled from its menu (or from the redstone in its storage, if you allow it). No FE |
| Problem balloons with text | A balloon with a picture, and the text over the hotbar when you look at the Bubie |
| Ore experience drops as orbs | It is kept by the Bubie and given to its owner when they come within 4 blocks |
| Drops fall on the ground and are picked up | What a Bubie breaks goes straight into its cargo (no item entities: this is what keeps many Bubies cheap) |
| Advancements | A journal, kept per player |
| Key to highlight Bubies through walls | The tracker (Station menu or Wireless Station) lists where each one is |
| Server config file | `/bubie:config` |

Not in this version, and why:

- **Builder**: it needs the Base Blueprint mod, which is Java only.
- **Carrying a Bubie on your back** and the backpack passives: they need the player's own model and inventory.
- **Courier (Sort): the item frame rule**: scripts cannot read what an item frame holds. The other two rules (a
  chest that already holds the item, else an empty one) are there.
- **FE and tech mod compatibility, Jade, JEI, FTB**: Java mods.
- **Station keeps its chunks loaded**, the `/bubie demo` command, cracks on the block being broken, music that
  follows a walking DJ (the disc plays where the Bubie stood when it started).

## Many Bubies at once

- One tick loop for all of them. Each Bubie thinks every 4 ticks and looks after itself once a second, on its own
  turn, so they never all land on the same tick.
- Path searches and area scans share one budget per tick (`tickBudgetMs`, 4 ms by default, and 3 scans). A Bubie asks
  and gets its answer a few ticks later.
- An area scan is one native block search over at most 32x32x32 blocks. Its results are remembered and used up before
  the area is looked at again.
- Sounds, particles, gestures and the screensaver only run for a Bubie that has a player within 48 blocks.
- The client is told about a change only when something changed (entity properties are written on change).
- Drawing: one baked texture per body (casing x hoodie or outfit), one face layer, and hats, outfits and headphones
  only when worn and within 64 blocks.

`tests/sim_many.test.mjs` runs thirty Bubies (twelve Lumberjacks in one grove, twelve Quarries in one pit, six
followers) and prints what the scripts cost per tick.

## Building and checking

    npm install
    python3 tools/build_assets.py /path/to/bubie-mod    # textures, models, sounds (needs Pillow)
    python3 tools/build_rp.py                           # client entity, render controllers, animations
    python3 tools/build_bp.py                           # manifests, entities, items, block, recipes
    python3 tools/build_ui.py /path/to/bubie-mod        # pictures for the menus and the status line
    python3 tools/build_screens.py /path/to/bubie-mod   # the drawn screens and the HUD cards, from design/
    python3 tools/build_extra.py                        # particles, and the texts from lang/ (see lang/README.md)
    npm run check                                       # type-check the scripts (strict) against the manifest's API
    python3 tools/check_packs.py                        # every file something points at is there
    python3 tools/check_molang.py                       # Molang in the resource pack
    npm test                                            # the scenes
    tools/check_ui.sh out-folder [bedrock-samples]      # draws the screens and compares them with design/
    python3 tools/pack.py                               # dist/Bubie-Bedrock.mcaddon

The scripts are plain JavaScript with JSDoc types, checked by TypeScript in strict mode against Mojang's typings.

### The tests

Minecraft cannot be started from a test, so `tests/sim/` is a small stand-in for the game: a block world, entities
that fall and collide, containers, items, events and a tick clock. The real scripts run against it, whole scenes at
a time: a Lumberjack clearing a grove and replanting, a Quarry leaving its staircase, a branch tunnel with torches,
a Bubie walking home on a flat battery, thirty Bubies together, and a crawler that presses every button of every
menu. The stand-in is strict: a member the API does not have, a change to the world from inside a "before" event, an
entity property outside the range the behavior pack declares, an animation, sound or particle the packs do not
define, or text without a line in the language file fails the test.

What the tests cannot tell: how the real game moves, draws and sounds. See the checklist below.

## Checking it in the game

This add-on has not been run in Minecraft yet. These are the things to look at first, most important first:

1. **It loads.** Both packs on, no red errors in the content log (Settings > Creator > Content Log GUI).
2. **Placing.** Craft or take a Bubie from the creative inventory, tap the ground: it appears, boots like an old TV
   and follows you.
3. **Walking.** It follows smoothly, steps up one block, turns the way it walks, teleports when you are 20 blocks
   away. Bedrock scripts cannot give a mob a destination, so the scripts move it themselves: this is the part most
   worth watching.
4. **Tapping.** A tap opens the drawn menu (not a grey list of buttons). Sneak + tap opens the plain list of extras.
5. **A job.** Give it an axe (Items tab: tap the axe, tap Tool), tap a chest with the
   Clipboard, tap the Bubie, pick Lumberjack. It fells trees, replants and fills the chest.
6. **The tool in its hand** shows, and swings while it works.
7. **The Station.** Place one: a tap opens its storage (touch: its menu), sneak + tap its menu, a pickaxe hit picks it up (touch: only the menu does).
8. **Looks.** Status > Edit my Bubie: the camera puts the Bubie at the left, beside the window; a tap puts the thing on
   at once; Save keeps it, the X does not; either way your own view comes back.
9. **Balloon and status line** when it has a problem (take its tool away).
10. **Power.** Push it into lava: it switches off instead of dying, and a tap brings it back. (It has 20 health of
    its own and a hidden reserve of 20 under it, so this does not hang on the last point of health.)
11. **Sounds**, the DJ (tap it with a music disc), the Bubie Cam (sneak + tap): a step, a swipe or a jump ends it.
    The status line and the menus use small pictures from the pack's own font page (`font/glyph_EB.png`): a row of
    empty boxes there means that page did not load.
12. **Many.** Ten or more working at once: the game stays smooth.

## Layout

    packs/Bubie_BP/            behavior pack
      scripts/main.js          events and the tick loop
      scripts/bubie.js         one Bubie: settings, energy, cargo, face, power
      scripts/behavior.js      flee, charge, follow, stay, social, weather, screensaver
      scripts/runner.js        the work loop: seek, move, work, deposit, fetch a tool
      scripts/jobs.js          the jobs
      scripts/mover.js path.js sched.js   walking, path finding, the shared budget
      scripts/scan.js claims.js           area scans, who works on what
      scripts/station.js items.js registry.js journal.js
      scripts/menu.js slots.js the drawn screens; moving items
      scripts/cards.js         the cards on the HUD
      scripts/ui.js hud.js     plain menus; status line, balloons, outline, camera
    packs/Bubie_RP/            resource pack (model, baked textures, animations, particles, sounds, text,
                               font/glyph_EB.png and textures/bubie/ui/ for the menus)
    tools/                     the build and check scripts
    tests/                     the game stand-in and the scenes
