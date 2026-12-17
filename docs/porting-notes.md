# Porting notes (versions and loaders)

## Test harness (our copy of Fabric's client game test API)
The test code in `src/gametest` is written against Fabric's client game test API. Fabric has it only for Minecraft
1.21.4+ and only on Fabric, so there is a small copy of the part the tests use:
`src/gametest/java/com/itsthejimjam/photomode/test/harness` (same class and method names, package
`com.itsthejimjam.photomode.test.harness` instead of `net.fabricmc.fabric.api.client.gametest.v1`).
It follows the design of Fabric's API (Apache-2.0; the Phaser lockstep idea, the window size trick) but is written
afresh; private parts of the game are reached through accessor mixins (no reflection: works on every loader), version
differences sit in `impl/Mcx.java` and in `//?` lines of the harness mixins.

- **What it does:** the test runs on its own thread in lockstep with the client (and integrated / dedicated server):
  one `waitTick()` = one client tick + one server tick (`impl/Lockstep.java`); `runOnClient` / `computeOnClient` /
  `runOnServer` hand a task to those threads; keys, mouse and typing go to the game's own handlers (never the OS);
  the window the game sees has the size the test asks for (`mixin/WindowMixin`: OS focus / resize events are ignored,
  a test's resize goes through the game's own resize handlers and the hidden real window gets the size too); worlds
  are made through the Create World screen; a dedicated server's world too (`mixin/LevelDataMixin` writes the level
  data into the server's folder instead of opening it).
- **Switching it on:**
  - NeoForge / Forge and Fabric before 1.21.4 (1.20.1, 1.21.1): always (Stonecutter replaces the import package,
    `stonecutter.gradle.kts`; `build.fabric.gradle.kts` `harness`).
  - Fabric with Fabric's API (1.21.11 .. 26.4): `PM_HARNESS=1` in the environment (also for `tools/bgtest.sh` /
    `suite.sh`). The run then has `-Dpm.harness=1` instead of `-Dfabric.client.gametest`. The harness mixins
    (`photomode-harness.mixins.json`) are only listed in the test mod's metadata when the harness is compiled in.
  - For the active Stonecutter version (26.2) the sources are not rewritten: `build.fabric.gradle.kts` compiles a copy
    with the import replaced (`build/generated/harness`).
  - `PM_HARNESS_ONLY=1`: compiles only `test/harness/**` (main and the tests left out), to check the harness on a
    version whose port of the mod does not compile yet: `PM_HARNESS_ONLY=1 ./gradlew :1.21.1-fabric:compileGametestJava`.
  - `tools/check_mixins.py <version-loader>` now also checks the test mixins and the harness mixins.
- **Verified on 26.2-fabric (2026-12-16):** `PM_HARNESS=1 bash tools/suite.sh 26.2-fabric FOCUS TAKE MP full FB REPLAY
  TIME SCENE LOOK GEAR SWING`: all 11 parts exit 0, the same report lines as Fabric's API. Pictures and numbers checked
  against a Fabric API run in the SAME run folder (`_scratch/hv/fabric_*` vs `_scratch/hv/harness_all`): differences
  only where two Fabric runs differ too (LOOK's random mob animation, take row counts, sky brightness in time-lapse).
  Against `_scratch/base_26.2` (made in another work copy) some pictures differ more: that comes from the run folder
  (saved takes listed in SWING / TAKE, `photoDir` in config/photomode.json putting raw photos into pmtest, which
  shows as "picture missing"), the same for Fabric's API in this folder.
- **FOCUS on the harness, other versions (2026-12-16, `PM_HARNESS=1 bash tools/suite.sh <v>-fabric FOCUS`):** 26.1.2,
  26.3, 26.4 (SDL window, kept hidden) and 1.21.11 (on Java 21 with `PM_JAVA`): exit 0, the same 65 lines as the 26.2
  reference. Not run yet: 1.21.1 / 1.20.1 (their port of the mod is mv-old's), the other parts on those versions.
- **Loaders:** nothing under `test/harness` imports Fabric; the tests' Fabric API imports are swapped for the harness
  by `stonecutter.gradle.kts` (harness always on for NeoForge / Forge). The loader-specific parts are the test mod's
  item registration (`TestItems`) and metadata (`fabric.mod.json`, `META-INF/neoforge.mods.toml`, `mods.toml`), which
  mv-neoforge has. The harness starts the tests itself (ClientMixin, first title screen), so no entrypoint is needed.
  When merging mv-harness into mv-neoforge: take mv-harness's `test/harness/**` and `photomode-harness.mixins.json`
  whole (mv-neoforge holds an older copy; HarnessPlugin, GlEncoderMixin, MonitorManagerMixin and ScreenMixin are gone).
- **Tests run:** `-Dpm.harness.tests=<class,...>` (default `com.itsthejimjam.photomode.test.PhotomodeClientTest`).
- **Differences from Fabric's API:** no screenshot comparison, no network-sync helpers
  (`waitForClientboundPackets` ...), the title screen panorama is not held still (tests only take pictures in worlds).
  `restoreDefaultGameOptions` IS needed and runs before each test, as in Fabric: every option is kept right after the
  Options are made (with the test values set), and put back at test start. Reason (26.2+): the game applies its
  graphics preset ("fancy" by default) in Minecraft's constructor AFTER the options are made, which sets the render
  distance to 16; without the restore, chunk rendering never finished in time and pictures differ. The walk uses the
  game's own private `processOptions` through a proxy of its package-private `FieldAccess` (told apart by argument
  types, so it works with Forge's SRG names too). Chunk wait timeout is 1200 ticks, as Fabric's. `TestServerConnection.getClientLevel()` / `getClientWorld()` give the waiting methods of the
  older API (the tests' `<26.2` / `<26.1` branches use them). `TestInput.lookAt` is not there (unused).
- **Versions written for:** 1.20.1, 1.21.1, 1.21.11, 26.1.2, 26.2, 26.3, 26.4 (Fabric names; checked against each
  version's classes with javap). Boundaries used in `//?`: `>=1.20.2` GenericMessageScreen / hasRenderedAllSections,
  `>=1.20.5` ServerData.Type / openWorld / chunk.status.ChunkStatus, `>=1.21` DeltaTracker / disconnect(Screen, boolean)
  (1.20.1: clearLevel), `>=1.21.9` KeyEvent / MouseButtonInfo / Window.handle() / net.minecraft.util.Util /
  managedBlock in doWorldLoad, `>=1.21.11` new game rules and options, `>=26.1` Window.focused / advanceGameTime /
  doWorldLoad with game rules / level data with saved data, `>=26.2` Gui.screen(), `>=26.3` SDL window
  (onResize(int, int), onMove with 4 doubles, InputConstants.isKeyDown(int), grabMouse / releaseMouse).

### Merging the harness into the old-version branch (mv-old)
`git merge mv-harness` brings: the harness sources (no main code changed), `stonecutter.gradle.kts` /
`build.fabric.gradle.kts` (harness always on before 1.21.4, `PM_HARNESS_ONLY`), `settings.gradle.kts` /
`stonecutter.properties.toml` entries for 1.20.1 and 1.21.1 (the harness needs them to compile; their `mixins.skip`
values are copies of 1.21.11's: on a conflict keep mv-old's own values), `tools/check_mixins.py` (test mixins too).
Then `bash tools/suite.sh 1.21.1-fabric FOCUS` (Java 21 via `PM_JAVA`, see the brief) runs the tests on the harness:
nothing else to switch on. Not run in a game yet on 1.21.1 / 1.20.1 (only compiled and hook-checked); the same
harness ran FOCUS on 26.2, 26.1.2, 26.3, 26.4 and 1.21.11 and all parts on 26.2.

## Windows in test runs
Nothing may show on screen. See the brief: hidden window (GLFW_VISIBLE false / SDL hidden), not only off-screen.



## Tilt-shift lens (feature-tiltshift, 2026-12-16)
Everything lives in `Lens.java` plus a few lines in each place that turns the projection into positions.
- **State:** `Lens` (tilt -12..+12 deg, direction 0..180 deg, shift X / Y -12..+12 mm; menu indexes, 0 at index 24).
  Positive tilt = sharp plane nearer at the bottom (direction 0) / left (90). Saved with camera placements as the line
  `tiltshift <tilt> <dir> <sx> <sy>`; `FilterSession.resetAll()` calls `Lens.reset()`.
- **Shift = off-axis projection:** `Lens.shift(proj)` adds a clip-space translation (`mulLocal(translation(-ox, -oy, 0))`,
  ox = sx / f * m00). It is applied to the render projection BEFORE the tiled-photo matrix (`CameraTileMixin`), and to
  the culling projection by its own hook per version:
  - 26.1 .. 26.3: `Camera.createProjectionMatrixForCulling` (ModifyReturnValue)
  - 26.4: `Camera.createCullFrustum`, `Frustum.<init>(Matrix4fc, Matrix4f)` argument 1 (ModifyArg)
  - 1.21.11: `GameRenderer.getProjectionMatrixForCulling(F)` (ModifyReturnValue)
  The game culls with at least its own 70 deg field of view and moves the frustum 8 blocks back, so near things show
  even without the culling hook: test culling with far things (TiltSteps does).
- **Everything that rebuilds positions from the projection reads the off-axis centre m20 / m21:** `View.cx / cy`
  (project, ray: focus point, autofocus ray, gizmos, picking, name tags), `LightParams` second vec4 x / w ->
  `lights.glsl` `Misc.xw`.
- **Tilt = dioptres linear in uv:** `DofConfig` gained `vec4 Tilt` (xy = change of the focus dioptre per uv, zw = the
  pivot = focus point) at the end; `DofParams.SIZE` 48 -> 64; every post-effect JSON lists `Tilt` after `Quality`
  in its three DofConfig passes; the prefilter shaders declare it too (same block). `dof.glsl`: `focusAt(uv, 1/focus)`
  replaces 1 / focusDist in the circle of confusion, sky, foreground and Show Depth paths; untilted = unchanged.
- 26.3 / 26.4 use the mod's own `GLFW` constants class: `GLFW_KEY_RIGHT` (262) was added for the test.
- Test: `bash tools/suite.sh <version> TILT` (`PM_TILT=1`, `TiltSteps.java`).
