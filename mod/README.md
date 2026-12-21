# EnderFrameLib — Minecraft integration (NeoForge mod)

This directory is the **optional NeoForge 1.21.1 mod** built on the Bulix engine. It is a **standalone Gradle build**
(`settings.gradle`, its own Gradle wrapper): it does not read the engine checkout. The engine (`bulix-core`, `bulix-gl`,
`bulix-lwjgl`) is resolved from a Maven repository by version only (`bulix_version` in `gradle.properties`) and embedded
unchanged in the mod JAR with NeoForge Jar-in-Jar (`META-INF/jarjar/`). The mod runs on Java 21; the Java 25 engine modules
(`bulix-vulkan`, `bulix-desktop`) are not used. Dependencies point one way: the mod → the engine's public API.

For what the mod offers (GUI screens, HUDs, in-world block / hologram / item surfaces, `UIState` sync,
`/enderframe` commands, `<mc-*>` elements), see the [repository README](https://github.com/nishiyu24/EnderFrameLib/blob/dev/README.md#optional-minecraft-integration-neoforge-mod)
and the documents below. Engine documents (architecture, benchmarks, fidelity, the plan) are in the
[engine docs](https://github.com/nishiyu24/EnderFrameLib/blob/dev/docs/README.md).

## Layout

```text
mod/
  settings.gradle      standalone build (no engine projects, no includeBuild)
  build.gradle         NeoForge (ModDevGradle) build; resolves the engine by version and embeds it with jarJar
  gradle.properties    Gradle settings, Minecraft / NeoForge / mod metadata, bulix_version
  gradlew, gradle/     Gradle wrapper
  src/main/java        api/ client/ server/ network/ content/ gametest/ mixin/
  src/main/resources   assets, datapack UIs (data/enderframelib/enderframe_ui/*.html), mixins
  src/main/templates   neoforge.mods.toml template
  src/devTest          test site loaded only by development runs (never packaged)
  src/test/java        headless tests (no Minecraft client is started)
  src/test/resources   mod-only test data (Chrome-measured rectangles, server baselines, ratchet tables)
  docs/                mod guides, command reference, in-game test specifications (listed below)
  run/                 development game directory (not tracked)
```

## Engine artifacts

The build takes `io.github.bulixengine:bulix-{core,gl,lwjgl}:${bulix_version}` from one place only:

- default: the local Maven repository (`~/.m2`). In the engine checkout, `./gradlew publishForMod` publishes the three artifacts there;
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

From the engine checkout, `bash scripts/mod-standalone.sh` publishes the engine to an empty repository, copies this directory to a
place outside the checkout and runs the build, the tests and both GameTest servers there. With
`EFL_BULIX_CANDIDATE=<version>` it uses a published candidate from `build/candidates/<version>` instead (checked against its
`manifest.tsv`) and writes the MOD JAR's and the bundled JARs' SHA-256 to `mod-candidate.tsv` in the work directory.
`bash scripts/mod-manual-check.sh` prepares `mod/run` and `mod/build/packagedRun/client` for the hands-on checks
(a world `efcheck` with the `efcheck` data pack and resource pack, external media allowed).
For candidate runs follow the [release checklist](docs/TEST_SPEC_MANUAL_7H7.html) and pin the repository and version in both launch modes.
The dev-only samples are `/efdev container`, `/efdev speaker`, `/efdevc canvas` and `/efdevc drop`.

## Tests

The tests use only the engine's public API (`ModHealthRatchetTest` checks the sources and the class files) and run with this
directory as the working directory, so paths in tests are written from here (`src/...`, `docs/...`). They read no engine files.
`ModJarPackagingTest` checks the built JAR: exactly the three engine JARs, byte-identical to the resolved inputs, at
`bulix_version`, each an explicit module whose `provides` match its `META-INF/services`; nothing of the engine, LWJGL, Gson,
SLF4J or JNA expanded at the root; no development samples.

## Documents

Guides (English):

- [docs/getting-started.html](docs/getting-started.html) — installing the mod and a first server-driven UI
- [docs/headless-state.html](docs/headless-state.html) — machine UIs and in-world screens with `UIState`
- [docs/client-and-hybrid.html](docs/client-and-hybrid.html) — client-driven UIs, HUDs, and hybrid server/client DOM ownership
- [docs/commands-and-devkit.html](docs/commands-and-devkit.html) — `/enderframe` essentials and the DevKit browser preview

Reference and in-game test specifications (Japanese):

- [docs/COMMAND_GUIDE.html](docs/COMMAND_GUIDE.html) — all `/enderframe` (`/ef`) commands and datapack integration
- [docs/TEST_SPEC_DRAG_DROP.html](docs/TEST_SPEC_DRAG_DROP.html) — drag and drop on screens, display blocks and floating screens (dev-run test site)
- [docs/TEST_SPEC_BLOCKS_ITEMS.html](docs/TEST_SPEC_BLOCKS_ITEMS.html) — block and item rendering
- [docs/TEST_SPEC_MEDIA.html](docs/TEST_SPEC_MEDIA.html) — video, audio and images
- [Container and IME checks](docs/TEST_SPEC_CONTAINER_IME.html) — slot input, JEI and Japanese text entry
- [Release candidate checklist](docs/TEST_SPEC_MANUAL_7H7.html) — development and packaged client checks

## License

The mod is licensed under the `MIT` License (see [LICENSE](LICENSE)). The embedded engine JARs (`bulix-core`, `bulix-gl`,
`bulix-lwjgl`) are licensed under `Apache-2.0` and carry their own `META-INF/LICENSE` and `META-INF/NOTICE`; see [NOTICE](NOTICE).
