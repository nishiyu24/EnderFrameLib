# Quarry for KubeJS

A small incremental game in scripts, without a mod to write. It has one of each kind of page.

## Start it

1. Install EnderFrameLib and [KubeJS](https://kubejs.com) (Minecraft 1.21.1 or 26.1.2), and start the game once.
2. Copy `startup_scripts`, `server_scripts` and `data` into the folder `kubejs` in the game folder.
3. Start the game again: a startup script registers a block. Then run `/quarry` in a world.

| Command | Opens | Files |
|---|---|---|
| `/quarry` | The screen with the 3D quarry and the upgrades, and a HUD with your ore | `quarry/screen.js`, `screen.html`, `hud.html` |
| `/quarry cart` | A container: put in coal, raw metal, diamonds or emeralds, and sell them for ore | `quarry/cart.js`, `cart.html` |
| `/quarry board` | A screen of 3 by 2 blocks in front of you with the best diggers. Operators only | `quarry/board.js`, `quarry/blocks.js`, `board.html` |

`quarry/rules.js` has the prices, the upgrades and the commands. Change them, save, and run `/reload`: open pages change at once.
The game of each player is saved with the player.

[Pages from KubeJS Scripts](../../docs/kubejs.html) explains every call.
