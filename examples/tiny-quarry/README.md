# Tiny Quarry

A small incremental game that shows how a mod uses EnderFrameLib. Place the block, use the ore that floats above it to dig, and use the
pedestal to open the page where you buy upgrades. The quarry on the page is in 3D and grows with what you buy.

## Start it

You need Java 21 and Git. On Windows, run the commands in Git Bash.

```bash
git clone https://github.com/nishiyu24/EnderFrameLib.git
cd EnderFrameLib
bash scripts/engine-repo.sh build/engine-repo     # downloads the engine and checks it
./gradlew publish                                 # builds EnderFrameLib into build/repo
cd examples/tiny-quarry
./gradlew runClient
```

Create a creative world, take **Tiny Quarry** from the tab "Functional Blocks", and place it. Use the lower half of the block to open the page.

## What is where

| File | What it does |
|---|---|
| `Quarry.java` | The rules: what a hit yields, what an upgrade costs, which blocks the 3D picture has. No Minecraft world, no page. |
| `QuarryBlockEntity.java` | Keeps and saves the game, gives the page its values, and receives its buttons. **All the code for the page is here.** |
| `assets/tinyquarry/enderframe_ui/quarry.html` | The page: HTML and CSS. Save it while the game runs from Gradle, and the open page changes within about a second. |
| `QuarryBlock.java` | The block. The place that was clicked decides between digging and opening the page. |
| `client/QuarryRenderer.java` | The ore that turns in the world. Ordinary Minecraft code. |
| `QuarryCommand.java` | `/ef tinyquarry reset <pos>`: a command of your own below `/ef`. |
| `TinyQuarry.java`, `client/TinyQuarryClient.java` | Registration. A page needs none. |
| `QuarryGameTest.java` | Tests in a Minecraft server: `./gradlew runGameTestServer`. |
| `src/pageTest/quarry.json` | A test that uses the page and compares a picture: `./gradlew runPageTests`. After you change the look of the page, look at the new picture in `build/pageTests/enderframelib/test-results/`, and accept it with `./gradlew runPageTests -Paccept`. |

## The 3D parts

| In the page | Shows |
|---|---|
| `<mc-scene data-blocks="{{blocks}}" auto-rotate="true">` | Blocks as a model. `Quarry.blocks()` writes the list: `0,0,0:minecraft:stone;0,1,0:minecraft:barrel`. Players can turn it with the mouse. |
| `<img src="item:{{vein}}">` | An item or a block, as in an inventory slot. |
| `<mc-entity entity="minecraft:villager">` | A creature that turns slowly. |

## Rules worth keeping

- The page sends only `dig` or `buy:miner`. The server decides what that does and what it costs. A changed client can send anything.
- `set` the values whenever something changes. Only what differs is sent, and only to players who have the page open.
- The values of the page are not the saved game: `saveAdditional` writes the numbers, and the page is filled from them.

## Make it your own

1. Copy this folder. In `gradle.properties`, point `enderframelib_repo` and `bulix_repo` to the two folders in your EnderFrameLib checkout (`build/repo` and `build/engine-repo`).
2. Replace `tinyquarry` (the mod id, also in the folder names under `assets` and `data`) and the package `com.example.tinyquarry`.
3. Change `neoforge.mods.toml`.

The block is drawn with Minecraft 1.21.1 code. The page itself is the same on newer versions.
