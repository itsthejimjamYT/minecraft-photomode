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
