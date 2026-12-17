# Porting notes (versions and loaders)

## Test harness (our copy of Fabric's client game test API)
The test code in `src/gametest` is written against Fabric's client game test API. Fabric has it only for Minecraft
1.21.4+ and only on Fabric, so there is a small copy of the part the tests use:
`src/gametest/java/com/itsthejimjam/photomode/test/harness` (same class and method names, package
`com.itsthejimjam.photomode.test.harness` instead of `net.fabricmc.fabric.api.client.gametest.v1`).
It follows the design of Fabric's API (Apache-2.0; the Phaser lockstep idea, the window size trick) but is written
afresh; private parts of the game are reached by reflection, version differences sit in `impl/Mcx.java`.

- **What it does:** the test runs on its own thread in lockstep with the client (and integrated / dedicated server):
  one `waitTick()` = one client tick + one server tick (`impl/Lockstep.java`); `runOnClient` / `computeOnClient` /
  `runOnServer` hand a task to those threads; keys, mouse and typing go to the game's own handlers (never the OS);
  the window the game sees has the size the test asks for; worlds are made through the Create World screen.
- **Switching it on:**
  - NeoForge and old Fabric versions: always (Stonecutter replaces the import package, `stonecutter.gradle.kts`).
  - Fabric with Fabric's API (1.21.11 .. 26.4): `PM_HARNESS=1` in the environment (also for `tools/bgtest.sh` /
    `suite.sh`). The run then has `-Dpm.harness=1` instead of `-Dfabric.client.gametest`; the harness mixins
    (`photomode-harness.mixins.json`, plugin `HarnessPlugin`) apply only with that property. Without `PM_HARNESS` the
    harness sources are left out of the compile.
  - For the active Stonecutter version (26.2) the sources are not rewritten: `build.fabric.gradle.kts` compiles a copy
    with the import replaced (`build/generated/harness`).
- **Tests run:** `-Dpm.harness.tests=<class,...>` (default `com.itsthejimjam.photomode.test.PhotomodeClientTest`).
- **Differences from Fabric's API:** no screenshot comparison, no network-sync helpers
  (`waitForClientboundPackets` ...), `TestServerConnection.getClientLevel()` gives the waiting methods of the older API
  (the tests' `<26.2` branches use that). `TestInput.lookAt` is not there (unused).
- **Per version:** the harness mixins and `Mcx` are written for 26.2; other versions need their own `//?` lines
  (Window constructor, input events, panorama, create-world screen, SDL window since 26.3).

## Windows in test runs
Nothing may show on screen. See the brief: hidden window (GLFW_VISIBLE false / SDL hidden), not only off-screen.

## NeoForge and Forge (branch mv-neoforge, 2026-12-16)
- **One helper for the loader:** `src/main/java/.../Loader.java` (start, client tick start / end, client stopping, key
  mappings, HUD layers, config folder, is-mod-loaded), one Stonecutter variant per loader (`fabric`, `neoforge`,
  `forge` constants). Fabric's entrypoint is now `Loader` (fabric.mod.json); the mod's start is `Photomode.init()`.
  - NeoForge and Forge make the mod object before the game exists (NeoForge: in Main, `Minecraft.getInstance()` is
    null; Forge: on worker threads), so `Photomode.init()` runs in the game's RegisterKeyMappingsEvent, which the
    game's constructor fires on the render thread, as Fabric's client entrypoint runs.
  - HUD: NeoForge `RegisterGuiLayersEvent.registerAboveAll`, Forge `AddGuiOverlayLayersEvent` (ForgeLayeredDraw.add).
  - Client stopping: NeoForge `ClientStoppingEvent`; Forge 26.2 has no such event on the client, so
    `mixin/ForgeStopMixin` (Forge only; the other loaders' builds skip it) calls `Loader.stoppingNow()` at the head of
    `Minecraft.exitWorldAndClose`, the place Fabric's CLIENT_STOPPING and NeoForge's event are fired from.
  - Key category: NeoForge `registerCategory`, Forge `KeyMapping.Category.register(id)`.
  - Forge 26.2's `ModList.isLoaded` is static (older Forge: `ModList.get()`).
- **Builds:** `build.neoforge.gradle.kts` (ModDevGradle 2.0.150), `build.forge.gradle.kts` (ForgeGradle 7.0.42 +
  net.minecraftforge.jarjar 0.2.3). Why FG7: ForgeGradle 6 needs Gradle 8, this build is Gradle 9.9; FG7 needs
  Gradle 9.3+ and supports Forge for 1.20.6+ natively (its own welcome text); 1.20.4 and older only with its
  experimental renamer, so Forge 1.20.1 is to use ModDevGradle's `legacyforge` plugin (declared in settings).
  FG7's "Mavenizer" makes the patched game at CONFIGURATION time of the first build after a Forge version is
  added (about 2 minutes each, output in `<work copy>/.gradle/mavenizer`): run `./gradlew help` once after adding
  one, or the first test run spends its time limit on it.
- **Resource steps shared:** `gradle/resources.gradle.kts` (expand, mixins.skip, old depth, screentriangle, SPIR-V),
  applied by all three build files with their values set in `extra["pm.*"]`. `mixins.skip` now sits in the per-version
  tables `["26.2"]` etc. of stonecutter.properties.toml (all loaders).
- **Metadata:** NeoForge `META-INF/neoforge.mods.toml` (no displayTest key in FML 11; a mod with no network payloads
  does not block joining any server), `@Mod(dist = CLIENT)`. Forge `META-INF/mods.toml` with `clientSideOnly = true`
  and `displayTest = "IGNORE_ALL_VERSION"` (both read by Forge 26.2's FML); Forge reads mixin configs from the jar
  manifest (`MixinConfigs`), in dev runs from `--mixin.config` arguments.
- **MixinExtras:** NeoForge ships it. Forge 26.2 also lists `mixinextras-forge` 0.5.4 among its own libraries (its
  dependency metadata), so it is not bundled there; `deps.mixinextras` in stonecutter.properties.toml switches the
  jar-in-jar (mixinextras-forge, starts itself) on for a Forge version that lacks it.
- **Test runs:** run `clientGameTest` (task `runClientGameTest`, folder `build/run/clientGameTest`, `--username
  Player0` as Fabric's test client, `-Dpm.harness=1`), test mod `photomode_test` (TestItems registers in RegisterEvent).
  Windows: both loaders' early loading window is switched off by `config/fml.toml` (earlyWindowControl = false,
  versionCheck = false; FMLConfig reads no system property), written before each run. NeoForge shows a Swing or
  tinyfd message box on a fatal start error (FatalErrorReporting): the test agent `src/testagent` (-javaagent, built
  by `gradle/testrun.gradle.kts`) rewrites those methods to print and end the process, and fixes AWT to headless.
  Forge 26.2 has no such dialog (only the early window shows windows). The game's own window: NeoForge / Forge both
  still create it in `Window.createGlfwWindow` (Forge through ImmediateWindowHandler's reflection) and show it in
  Minecraft's constructor, which the test mixins catch.
- **Checker:** `tools/check_mixins.py <v>-neoforge|-forge` reads that loader's patched game. NeoForge splits the
  vanilla `Hud.extractHotbarAndDecorations` into layers: `HudSuppressMixin` names them there.
