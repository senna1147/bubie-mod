# Bubie

Bubie is a small CRT robot in a hoodie that lives in your base and does the boring work: chopping trees, farming, digging quarries, sorting chests, guarding the door. You pick its job, draw its work area, hand it a tool and some redstone, and it gets on with it. It works in plain vanilla Minecraft, no other mods needed.

![Seven Bubies dressed up in Edit my Bubie](https://media.forgecdn.net/attachments/2376/574/bubie_lineup-png.png)

Available for Minecraft 26.3 and 1.21.1 (NeoForge) and 1.20.1 (Forge).

## Getting started

1. Craft a Bubie and click the ground to switch it on.
2. Craft the Bubie Clipboard, Shift + click a chest (or a Bubie Station), then click your Bubie. To mark an exact box, click two opposite corners first.
3. Pick a job in the Job tab, give it a tool and a few redstone dust, and press Work.

A new Bubie has no job: it just follows you or stays put until you choose one. If you want to see everything at once, run `/bubie demo` in a world you don't mind changing (needs cheats), then `/bubie demo confirm`. It builds a small town with a Bubie at every job.

![The Job tab](https://media.forgecdn.net/attachments/2376/579/bubie_menu_job-png.png)

## Jobs

Several Bubies in the same area split the work, so they don't fight over the same tree or block.

| Job | What it does |
|---|---|
| Lumberjack | Fells whole trees (leaves log cabins alone), picks up the canopy drops and replants the same sapling. |
| Courier | Gather: empties nearby chests, hoppers and furnace outputs into its home chest, or feeds a Builder what it still needs. Sort: files items into framed chests, then matching stacks, then empty chests, like a Copper Golem. |
| Farmer | Harvests and replants crops (modded ones too), sugar cane, cactus, bamboo, pumpkins, melons, cocoa, nether wart and sweet berries. |
| Digger | Digs out its area layer by layer. Everything empties it all and leaves a staircase on the walls; or tick only sand, gravel, dirt or clay. Plugs water and lava with cobblestone first. |
| Miner | Follows you and mines the ores it sees on the way (anything tagged `c:ores`), lighting dark places with its torches. |
| Collector | Picks up every dropped item in the area. |
| Guard | Patrols the area, fights monsters with the weapon you give it (leaves creepers alone) and keeps watch at night. |
| Rancher | Shears sheep, milks cows and mooshrooms, feeds pairs so they breed (up to 12 animals nearby) and brings the wool, eggs and milk to the chest. |
| Dummy | A training dummy. It takes every hit without losing health and logs the damage in its Job tab. |
| Builder | Builds base blueprints block by block from its chest, with ghost blocks so you can help. Needs [Base Blueprint](https://www.curseforge.com/minecraft/mc-mods/base-blueprint). |

![A quarry with its staircase](https://media.forgecdn.net/attachments/2376/582/bubie_quarry-png.png)

## Show in world

Open the Area tab and press Show in world: the camera flies out and orbits your Bubie in 3D. Click a chest or a Station to make it the home, Shift + drag on the ground to draw the work area, and use the mouse wheel to set how deep a Digger goes.

![Show in world](https://media.forgecdn.net/attachments/2376/701/bubie_world-gif.gif)

## Bubie Cam

Want to know what it is doing? Open the Bubie Cam from its menu or from the Tracker and you see through its eyes, live. Press Esc to go back to your own. There is no signal if it is too far away or in another dimension.

![Bubie Cam](https://media.forgecdn.net/attachments/2376/711/bubie_cam-gif.gif)

## It looks after itself

- It can't die. Players can't hurt it, and at 0 HP it shuts down into its item with its drive, tools, chips and colors intact. It runs from monsters.
- It opens wooden doors and closes them behind itself, walks around fire and lava, and picks the best tool in its storage for each block.
- When there is no path it digs steps, tunnels or bridges, and fills every hole back in afterwards.

## Energy and the Station

Bubies run on redstone: a dust lasts 5 minutes and a block 45. You can drop it straight into the Bubie or into a Bubie Station, or connect any FE cable or battery.

The Station charges nearby Bubies and stores loot (27 stacks). The Wireless Tracker shows every Bubie's face, job, status, battery, coordinates and direction, even in unloaded chunks. Shift + click a Wireless Station with it and you can also top up the Station's redstone with the Fuel button from anywhere.

## Drives and chips

Cargo is stored on a removable Hard Drive (18 slots) or SSD (36 slots). Pull the drive out to move items between Bubies or into your pocket. Chips go in four slots: Speed, Range, Magnet, Smelting and Efficiency. Servers can require a chip for the advanced jobs with `advancedJobsNeedChip` in `serverconfig/bubie-server.toml`.

## Edit my Bubie

Change the casing, hoodie and screen-glow colors, pick from 18 eyes and 10 mouths, add a 3D outfit (Santa, Elf or Maid) and a hat for every job, and give it a name. The inventory item is a little 3D copy of that exact Bubie.

| | |
|---|---|
| ![Edit my Bubie](https://media.forgecdn.net/attachments/2376/577/bubie_editor_pink-png.png) | ![The Area tab](https://media.forgecdn.net/attachments/2376/578/bubie_menu_area-png.png) |

Drop any music disc in the DJ tab and its screen turns into an equalizer, the song follows it around, and nearby Bubies in Stay mode dance along. Hold Alt + B to see all your Bubies through walls.

![At night every screen glows in its own color](https://media.forgecdn.net/attachments/2241/435/04-lineup_night-png.png)

## Compatibility

No dependencies. It also works with Sophisticated Storage, Functional Storage, Create vaults, Mekanism bins, AE2 (Storage Bus), FE cables (Voltaic Dynamics, Mekanism, Powah, Flux Networks, Pipez), Farmer's Delight, Mystical Agriculture, Jade, JEI and EMI.

On servers, Bubies break blocks as their owner, so FTB Chunks claims are respected, and FTB Teams teammates can command them.

For a full modpack built around Bubie, see [Bubie Pack](https://www.curseforge.com/minecraft/modpacks/bubie-pack).

| Minecraft | Loader | Bubie |
|---|---|---|
| 26.3 | NeoForge | 2.6.1 |
| 1.21.1 | NeoForge | 2.6.1 |
| 1.20.1 | Forge | 2.6.1 |

Found a bug or have an idea? Open an issue on [GitHub](https://github.com/yay99857/bubie-mod/issues).

## Português (Brasil)

O Bubie é um robozinho de tela CRT e moletom que faz o trabalho chato da sua base: corta árvores, planta, escava, organiza baús e vigia a porta. Funciona no Minecraft puro, sem outros mods.

Crie o Bubie e clique no chão. Com a Prancheta, Shift + clique num baú ou Estação e clique no Bubie. Escolha a tarefa na aba Tarefa, dê uma ferramenta e redstone, e clique em Trabalhar. O Bubie novo não tem tarefa até você escolher uma.

Em Mostrar no mundo a câmera voa em volta dele em 3D e você desenha a área de trabalho. A Câmera do Bubie deixa você ver pelos olhos dele, ao vivo. Ele nunca morre (desliga e vira item sem perder nada), abre portas, desvia de lava e tapa os buracos que cava. Para ver tudo, use `/bubie demo` (precisa de cheats) e depois `/bubie demo confirm`.

Tarefas: Lenhador, Entregador, Fazendeiro, Escavador, Minerador, Coletor, Guarda, Pecuarista, Boneco e Construtor (opcional, com Base Blueprint). Tem também Bubie DJ: coloque um disco na aba DJ e a tela vira um equalizador.

## Español

Bubie es un pequeño robot CRT con sudadera que hace las tareas aburridas de tu base: tala árboles, cultiva, excava, ordena cofres y vigila la puerta. Funciona en Minecraft vanilla, sin otros mods.

Crea el Bubie y haz clic en el suelo. Con el Portapapeles, Shift + clic en un cofre o Estación y clic en el Bubie. Elige el trabajo en la pestaña Trabajo, dale una herramienta y redstone, y pulsa Trabajar. Un Bubie nuevo no tiene trabajo hasta que elijas uno.

Mostrar en el mundo hace volar la cámara alrededor del Bubie en 3D para dibujar su área. La Cámara del Bubie te deja mirar a través de sus ojos, en directo. Nunca muere (se apaga como ítem sin perder nada), abre puertas, esquiva la lava y rellena los huecos que cava. Para verlo todo, usa `/bubie demo` (necesita cheats) y luego `/bubie demo confirm`.

Trabajos: Leñador, Mensajero, Granjero, Excavador, Minero, Recolector, Guardia, Ganadero, Muñeco y Constructor (opcional, con Base Blueprint). También hay Bubie DJ: pon un disco en la pestaña DJ y su pantalla se vuelve un ecualizador.
