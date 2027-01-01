# EnderFrameLib

**EnderFrameLib** is a NeoForge 1.21.1 mod that puts HTML/CSS documents into the game, rendered by the pure-Java engine
[Bulix](https://github.com/bulixengine/bulix). The engine (`bulix-core`, `bulix-gl`, `bulix-lwjgl`) is resolved from a Maven
repository by version only (`bulix_version` in `gradle.properties`) and embedded unchanged in the mod JAR with NeoForge
Jar-in-Jar (`META-INF/jarjar/`). The build reads no engine sources. The mod runs on Java 21; the Java 25 engine modules
(`bulix-vulkan`, `bulix-desktop`) are not used. Dependencies point one way: the mod → the engine's public API.

[Guides](https://nishiyu24.github.io/EnderFrameLib/) · [Contributing (Japanese)](CONTRIBUTING.md) ·
[Engine docs](https://github.com/bulixengine/bulix/blob/dev/docs/README.md)

> **NOT AN OFFICIAL MINECRAFT PRODUCT. NOT APPROVED BY OR ASSOCIATED WITH MOJANG OR MICROSOFT.**

## Features

- **Unified Document Surfaces:** Render the exact same HTML/CSS as player GUI screens, persistent HUD overlays, multiblock in-world block screens (`EnderScreenBlockEntity`), floating holograms (including interactive billboard menus), or held-item displays (`EnderScreenItem`).
- **Headless Server State (`UIState`):** For machine/block UIs, keep HTML templates on the client (`assets/<modid>/enderframe_ui/`) and hold only typed key/value state on the server. Only changed keys are synced per server tick; viewers automatically close when the owner block is removed.
- **Hybrid Client/Server Execution:** Drive documents locally on the client via `EnderFrameClientAPI` with zero network overhead, or work on a page the server sent: a new version changes only the parts that differ, so typed text, scroll and focus stay. Pages declare what they send back (`data-forward`, `onclick="server:..."`) and subscribe to `data-channel` pub/sub.
- **Minecraft Custom Elements & Data Binding:** Built-in `<mc-slot>`, `<mc-slot-grid>`, `<mc-inventory>`, `<mc-bar>`, `<mc-energy>`, `<mc-tank>`, `<mc-entity>`, `<mc-scene>`, `<mc-fluid>`, `<img src="item:...">`, game `lang/*.json` i18n (`{{i18n:key}}`), and reactive `data-*` attributes.
- **Pages in Other Places of the Client:** Put a page on a part of any screen, also of Minecraft or another mod (`EnderPageWidget`), and use a page as an item tooltip or as a part of one (`Surfaces.tooltip`).
- **Item Slots Without a Menu Type:** Open a page as a chest, a machine or a shop with `PageMenu`: list the slots and what they take. The server decides every move; there is no menu type, menu class or screen to write (`docs/headless-state.html#section-4`).
- **KubeJS:** With [KubeJS](https://kubejs.com) installed, server scripts open screens, HUDs, item boxes and screens in the world by name: `EnderFrame.open(player, 'mypack:shop').set('coins', 12)` ([docs/kubejs.html](docs/kubejs.html)). Client scripts open screens and HUDs of the player's own, also on servers without EnderFrameLib. KubeJS is optional and not bundled.
- **JavaScript in Pages:** With Rhino installed (KubeJS brings it), pages from the player's own files run their `<script>`, with `localStorage`, timers and the DOM ([docs/page-scripts.html](docs/page-scripts.html)). Pages sent by a server never run scripts. Rhino is optional and not bundled.
- **Recipe Viewers:** With JEI, EMI or REI installed, the item list keeps off your pages, the recipe keys work on slots and `data-item` elements, and items can be dragged from the list onto a page. A page can also show a recipe itself (`RecipeText`), with pictures that go through everything an ingredient accepts (`item:#minecraft:planks`), and open it in the viewer (`showRecipes`). No code in your mod; the viewers are optional and not bundled (`docs/MOD_COMPATIBILITY.md`).
- **In-Game Tooling:** `/enderframe` commands for live opening, updating and publishing, plus a separate JAR for page authors, **EnderFrameLib DevTools**: an F12 panel, on every screen of the game, to change the elements and styles of a page and save them to its files, to see its layers, console and mistakes, the parts of any other screen and the time of each frame, and to run every tool, display blocks and items to try pages on, sample pages, and `/enderframe dev devkit` to export a standalone browser preview kit (sharing the exact `ua.css`, the mod's element styles and built-in themes) so UI authors can iterate in Chrome/Edge/VS Code without launching the game. DevTools also runs [tests that use a page and compare pictures](docs/commands-and-devkit.html#page-tests), and lets [AI tools (MCP)](docs/commands-and-devkit.html#ai-tools) open, look at and use your pages.

### Entry Points Overview

1. **Server-driven HTML & HUDs (`EnderFrameAPI`)** — Open ad-hoc HTML strings (`Ui.html(...)`) or datapack UIs (`Ui.datapack("mymod:menu")`), attach persistent HUDs (`hud(...)`), and push live updates via pub/sub channels (`publish(...)`) with ACL checks (`addSubscriptionCheck(...)`).
2. **Machine UIs & In-World Surfaces with Headless `UIState` (Recommended)** — Ship the HTML template on the client (`assets/<modid>/enderframe_ui/<name>.html`), hold only key/value `UIState` on the server (`EnderFrameAPI.get().stateOf(blockEntity, "mymod:crusher")`), and bind values declaratively with `data-bind="key"` / `{{key}}` / `data-if`. The exact same model powers multiblock `EnderScreenBlockEntity` screens, interactive billboards (`Surfaces.hologram(...)`), and `EnderScreenItem` displays.
3. **Client-Driven UI (`EnderFrameClientAPI`)** — Open client-only documents with `ClientSession`, mutate the live `Document` directly, schedule `requestAnimationFrame` / `setTimeout` / `setInterval`, and send declared events to the server (`data-forward`, `onclick="server:name"`).
4. **In-Game Commands & Browser DevKit** — Use `/enderframe open`, `/enderframe hud`, `/enderframe state`, `/enderframe publish`, and with DevTools `/enderframe dev place`, `/enderframe dev desktop` and `/enderframe dev devkit` (exports `<gameDir>/enderframe_devkit/` for live authoring in a regular browser). See [COMMAND_GUIDE.html](docs/COMMAND_GUIDE.html).

### Minecraft elements and attributes

- **Custom Elements:** `<mc-slot>`, `<mc-slot-grid>`, `<mc-inventory>`, `<mc-bar>`, `<mc-energy>`, `<mc-tank>`, `<mc-entity>`, `<mc-scene>`, `<mc-fluid>`, `<img src="item:...">`, plus `var(--mc-*)` chat palette variables and `minecraft:default` / `minecraft:uniform` / `minecraft:alt` font families. Their default styles and the palette are the mod's user-origin stylesheet, so a document's own CSS overrides them.
- **3D Viewports (experimental):** `<viewport-3d>` places a lit 3D viewport in GUI screens, HUDs and in-world surfaces with ordinary HTML and CSS. The 3D world it shows is built in Java on the client with the engine's 3D extension (`Scene3D.createScene()`, then `viewport(id).setScene(scene)`); a page alone shows an empty viewport. The API may change in a later release.
- **Built-in Themes:** 16 themes with the same classes, such as `enderframelib:dark.css` and `enderframelib:light.css`. `enderframelib:vanilla.css` and `enderframelib:stone.css` look like the screens and the menus of Minecraft. A page can change its theme while it is open.
- **Controls:** Movable windows, right-click menus, tooltips, a colour picker and a file chooser for plain HTML, all usable with the keyboard alone.
- **Reactive Attributes & i18n:** `data-model`, `data-bind`, `data-if`, `data-show`, `data-for`, `data-key`, `data-row-key`, `data-class`, `data-channel`, `data-list`, `data-i18n` (`{{i18n:key}}`), `data-item`, `data-sound`, `data-syntax`, `data-hud`, `data-tracker`, `data-dropzone`, `data-slot`, `data-forward`, `data-forward-action`. Tooltips use the standard `title` attribute; item and fluid images (`<img src="item:...">`) get the item name as their `title` unless the page sets one. Drag and drop uses the standard `draggable` attribute; `ondrop` names the screen action that receives the drop.

To use the mod from your own mod, follow [Getting started](docs/getting-started.html), or copy one of the [examples](examples/README.md): a complete
sample mod and a set of KubeJS scripts, both a small incremental game with a quarry in 3D.

## Layout

```text
./
  settings.gradle      standalone build (no engine projects, no includeBuild)
  build.gradle         NeoForge (ModDevGradle) build; resolves the engine by version and embeds it with jarJar
  gradle.properties    Gradle settings, Minecraft / NeoForge / mod metadata, bulix_version
  gradlew, gradle/     Gradle wrapper
  src/main/java        api/ client/ server/ network/ mixin/ and others
                       (other mods may use api/ only; the rest is marked @ApiStatus.Internal)
  src/main/resources   assets (styles, themes, languages), mixins; no blocks, items or pages
  src/main/templates   neoforge.mods.toml template
  src/devtools         EnderFrameLib DevTools, a separate JAR for page authors: F12 panel, display blocks and items,
                       /ef dev, sample pages, browser preview kit (tests in src/devtoolsTest)
  src/devTest          test site loaded only by development runs (never packaged)
  examples/            a sample mod (its own Gradle project) and KubeJS scripts to copy (never packaged)
  src/test/java        headless tests (no Minecraft client is started)
  src/test/resources   mod-only test data (Chrome-measured rectangles, server baselines, ratchet tables)
  docs/                mod guides, command reference, in-game test specifications (listed below)
  run/                 development game directory (not tracked)
```

## Engine artifacts

The build takes `io.github.bulixengine:bulix-{core,gl,lwjgl}:${bulix_version}` from one place only:

- default: `build/engine-repo`, which `bash scripts/engine-repo.sh build/engine-repo` downloads and verifies against `engine.lock.tsv` (run it once, and again after `clean`);
- `-Pbulix.repo=<directory or URL>`: that repository instead (for example a fresh directory the engine was published to).

No other dependency is taken from that repository, and the engine is never taken from Maven Central.

## Tasks

Run in this directory:

```bash
./gradlew test                        # headless tests incl. ModJarPackagingTest (working directory = this directory)
./gradlew build                       # mod JAR with the engine JARs embedded (build/libs)
./gradlew runClient                   # development client (engine JARs on the run's legacy classpath)
./gradlew runServer                   # development server
./gradlew runGameTestServer           # server-side GameTests on the sources
./gradlew runPackagedGameTestServer   # the same GameTests on the built JAR, loaded from mods/ (engine only from jarjar)
./gradlew runPackagedClient           # client that loads only the built JAR from mods/
./gradlew -PefJei runClient           # dev client with JEI (dev-only container sample `/efdev container`; docs/TEST_SPEC_CONTAINER_IME.html)
```

### Checks with the pinned engine

`engine.lock.tsv` pins one engine version with the size and SHA-256 of every artifact. `bash scripts/check.sh` downloads those
files, verifies them, then runs the build, the tests and both GameTest servers against them only, and builds the experimental
Minecraft 26.1.2 and 26.2 JARs and runs their GameTest servers; CI runs the same script, one job per Minecraft version. Set
`BULIX_SOURCE=<directory or URL>` to take the files from somewhere else (they are verified the same way). The digests of the mod
JAR and of the embedded JARs are written to `build/mod-jar.tsv`.

`bash scripts/manual-check.sh` prepares `run` and `build/packagedRun/client` for the hands-on checks (a world `efcheck` with the
`efcheck` data pack and resource pack, external media allowed). For release candidates follow the
[checklist](docs/TEST_SPEC_MANUAL_7H7.html).
The dev-only samples are `/efdev container`, `/efdev machine`, `/efdev crusher`, `/efdev speaker`, `/efdevc canvas` and `/efdevc drop`.

## Tests

The tests use only the engine's public API (`ModHealthRatchetTest` checks the sources and the class files) and run with this
directory as the working directory, so paths in tests are written from here (`src/...`, `docs/...`). They read no engine files.
`ModJarPackagingTest` checks the built JAR: exactly the three engine JARs, byte-identical to the resolved inputs, at
`bulix_version`, each an explicit module whose `provides` match its `META-INF/services`; nothing of the engine, LWJGL, Gson,
SLF4J or JNA expanded at the root; no development samples. `DevToolsModTest` checks the second JAR, EnderFrameLib DevTools
(`src/devtools`): only its own classes, and it runs only with the same version of the mod. Its behaviour is tested in `src/devtoolsTest`.

## Documents

Guides (English; the first three also in [日本語](docs/getting-started.ja.html) and [中文](docs/getting-started.zh.html)):

- [docs/getting-started.html](docs/getting-started.html) — installing the mod and a first server-driven UI
- [docs/recipes.html](docs/recipes.html) — whole examples to copy: a shop, a machine, a HUD, a screen on a wall, a form, settings
- [docs/api.html](docs/api.html) — every public type and method, each with one line
- [docs/ai-guide.md](docs/ai-guide.md) — for AI tools, and for people: the rules, HTML, CSS and Java of a page in one file
- [docs/headless-state.html](docs/headless-state.html) — machine UIs and in-world screens with `UIState`
- [docs/client-and-hybrid.html](docs/client-and-hybrid.html) — client-driven UIs, HUDs, and client code on server pages
- [docs/kubejs.html](docs/kubejs.html) — pages from KubeJS server and client scripts, without writing a mod
- [docs/page-scripts.html](docs/page-scripts.html) — `<script>` in your own pages
- [docs/commands-and-devkit.html](docs/commands-and-devkit.html) — `/enderframe` essentials and the DevKit browser preview

Reference and in-game test specifications (Japanese):

- [docs/COMMAND_GUIDE.html](docs/COMMAND_GUIDE.html) — all `/enderframe` (`/ef`) commands and datapack integration
- [docs/MOD_COMPATIBILITY.md](docs/MOD_COMPATIBILITY.md) — results with recipe viewers, shaders and other mods, and how to repeat them (Japanese)
- [docs/TEST_SPEC_DRAG_DROP.html](docs/TEST_SPEC_DRAG_DROP.html) — drag and drop on screens, display blocks and floating screens (dev-run test site)
- [docs/TEST_SPEC_BLOCKS_ITEMS.html](docs/TEST_SPEC_BLOCKS_ITEMS.html) — block and item rendering
- [docs/TEST_SPEC_MEDIA.html](docs/TEST_SPEC_MEDIA.html) — video, audio and images
- [Container and IME checks](docs/TEST_SPEC_CONTAINER_IME.html) — slot input, JEI and Japanese text entry
- [Release candidate checklist](docs/TEST_SPEC_MANUAL_7H7.html) — development and packaged client checks

## License

The mod is licensed under the `MIT` License (see [LICENSE](LICENSE)). The embedded engine JARs (`bulix-core`, `bulix-gl`,
`bulix-lwjgl`) are licensed under `Apache-2.0` and carry their own `META-INF/LICENSE` and `META-INF/NOTICE`; see [NOTICE](NOTICE).
