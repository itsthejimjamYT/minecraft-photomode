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

## Minecraft before 1.21.2 (1.21.1, and the base for 1.20.1)
1.21.1 has none of the newer GPU layer (GpuDevice, GpuTexture, CommandEncoder, RenderPipeline), no frame graph and the
old PostChain. Chosen approach: the mod's 26.2 code stays as it is and talks to **its own OpenGL stand-ins with the same
names**, in `src/main/java/com/itsthejimjam/photomode/legacy` (compiled only below 1.21.2, `build.fabric.gradle.kts`).
Stonecutter maps the imports there (`stonecutter.gradle.kts`, the `< "1.21.2"` block). So no file needed rewriting
for the GPU part, and 1.20.1 can reuse it as is.
- **Stand-ins:** GpuTexture / GlTexture (own textures, or a wrapper of a game texture id, one per id), GpuTextureView,
  GpuBuffer (uniform buffers as GL buffers; MAP_READ buffers in CPU memory), Std140Builder, GpuQuery (timer queries),
  GpuDevice, CommandEncoder (copies by glBlitFramebuffer, reads by glGetTexImage: synchronous, the "done" callback runs
  at once), FrameGraphBuilder / FramePass / ResourceHandle (passes run in order when executed), LevelTargetBundle.
- **PostChain stand-in:** reads the mod's own `post_effect/*.json` (the 26.2 format), compiles each fragment shader with
  `#moj_import` resolved (`shaders/include/...`) and a vertex shader equal to 26.2's `core/screenquad`, binds inputs with
  sampler objects (bilinear or nearest, clamp), uniform blocks by name, draws one triangle. The mod's Params classes
  swap their uniform buffers in through the same accessor names (`legacy.PostChainAccessor` / `PostPassAccessor`: a
  class in the mixin package can't be loaded as a plain class, so the stand-ins have twins outside it).
  `FilterSession.inputOverride` = what PostPassInputMixin does on 26.2 (mask, shader-pack depth, long exposure).
- **OpenGL state:** every state the stand-ins change is read first and put back exactly (`legacy/GlState`), so the
  game's GlStateManager cache stays true and Iris's state locks are never fought.
- **Hook points on 1.21.1:** the effect chain at the end of `LevelRenderer.renderLevel` (the hand is drawn later after
  its own depth clear); shader-pack path and video frames at the first `RenderSystem.clear` in `GameRenderer.render`
  (the depth clear that starts the GUI); held frame = the blit shader's DiffuseSampler in `RenderTarget._blitToScreen`
  (main target only); tile matrix on `getProjectionMatrix(D)`; zoom on `getFov` (returns double); block outline
  `renderHitOutline`; character mask: `Minecraft.shouldEntityAppearGlowing` says yes for living things, the outline
  render type gets LEQUAL depth (`RenderType$CompositeRenderType.method_34844`), the outline chain is
  `PostChain.process(F)` ordinal 0 in renderLevel. HUD: Fabric's `HudRenderCallback` (no HudElementRegistry).
- **Iris 1.21.1** hands out GL ids (`getDepthTexture()` an int, the others a `DepthTexture` with `getTextureId()`):
  `ShaderPackCompat` wraps them in GlTexture.
- **Stonecutter keys:** the longest key wins even when its group is off, so a key that is also a prefix of a 26.3 key
  must be written the same way (`com.mojang.blaze3d.buffers.Gpu`, `com.mojang.blaze3d.opengl.`). Never write
  `com.itsthejimjam.photomode.legacy.` literally in shared code (going back it is ambiguous): use the 26.2 name.
- **Tests:** the harness (1.21.1 variant merged from mv-harness); only the chunks the server really sends (a circle,
  `ChunkTrackingView`) are waited for.
- **Harness screenshot frame before 1.21.5:** `Minecraft.runTick` binds the main picture (`bindWrite(true)`) before
  `GameRenderer.render` and unbinds it after; the harness's own frame must do the same (`Mcx.screenshotFrame`). Without
  it the level went to the window's framebuffer, the effects worked on the last frame's finished picture (exposure
  applied twice: Replay-tab shots far too bright or dark) and the depth view showed only what was drawn after the
  outline target rebound main (characters, particles). The live frames were right all along.
- **Pose edits before 1.21.2:** the game does not reset every model part each frame (setupAnim leaves some alone), so
  Studio's joint edits piled up; `McWorld.keep` stores each part's pose before the edit and `drawEnd` puts it back.
- **Sky darkness before 1.21.2:** the client world works `skyDarken` out only when it is made; `McWorld.skyDarken`
  works it out per frame as `Level.updateSkyBrightness` does (time, rain, thunder) for the exposure's scene light.
- **Shown time before 26.1 (also 1.21.11):** `ClientLevel.tickTime` does `setDayTime(levelData.getDayTime() + 1)`
  through the getter ClockOffsetMixin changes, so the Time / Weather offset was written into the clock every tick (TIME:
  12:11 instead of 12:06 after Hold Daytime off). `ClockTickMixin` makes that one read the world's own clock.
- **Tilt-shift before 1.21.2:** `GameRenderer.renderLevel` asks `getProjectionMatrix(D)` twice: ordinal 0 = drawn
  (Lens.shift, tiles), ordinal 1 = culling (wider FOV, into `prepareCullFrustum`; Lens.shiftCulling).
- **Iris on 1.21.1 in the test runs:** iris-fabric-1.8.14-beta.1+mc1.21.1 does not start in the dev (named) runtime:
  its `MixinLevelRenderer.iris$writeRainAndSnowToDepthBuffer` targets `class_761;method_22714` with no descriptor and
  Fabric Loader's dev-time mixin remapping throws "desc is null" (before any of our code runs). A production install
  does not remap and is not affected. For the tests, `tools/iris_descriptors.py <mod.jar> <intermediary-v2.jar> <out>`
  writes the full descriptor into such selectors (class constant pool) of a TEST-ONLY copy: patched Iris in
  `_scratch/pm_iris/1.21.1-fabric/mods`, untouched jars in `originals/` (2 selectors; Sodium 0.8.15, Iris 1.7.6 for
  1.20.1, 1.20.4, 1.20.6, 1.21.4: none). With it FOCUS / SCENE / LOOK / full pass with Iris on 1.21.1.
- **FOCUS day_7 / day_9 pictures depend on meter timing** (all versions, seen with Iris): they are taken ~100 ms after
  scrubbing from night, while auto exposure still steps (one 1/3 stop per fresh meter reading). Logged shutter at day_7:
  1.3 s on 1.21.1, 25 s on 1.21.11 (same scene, meter +0.75 / +0.88): 1.21.1's readings arrive sooner, so its pictures
  are darker (marker green) where others are blown out. Test and baselines left as they are (coordinator, 2026-12-17).
- **Blur distance before 26.2** has a finite far plane (render distance x 64): DofConfig's DepthMap (A, B), distance =
  B / (t + A). Without it TILT on 1.21.1 put the plane ~1 % too far (2 fails); with it all TILT checks pass.
- **Before 1.20.3** `ServerLevel.tick` calls WorldBorder.tick and Raids.tick: LegacyServerLevelTickMixin has one
  WrapWithCondition per receiver type (one handler with an Object receiver crashed 1.20.1 at start).
- **Before 1.20.5** `SynchedEntityData.itemsById` is an Int2ObjectMap, not an array: SyncedDataAccessor is typed per
  version and `Takes.syncedItems` makes the array (ids run from 0 without gaps).
- **Differences that are the game's, not the mod's:** explosions send no block particles before 1.21.2-ish
  (`ClientboundExplodePacket` has no `blockParticles` list: TAKE records 35 particles, not 481);
  `ParticleEngine.countParticles()` text format; the set of entity kinds (LOOK); no saddle slot before 1.21.2.

## Minecraft 1.20.1 (Fabric) on top of the 1.21.1 port
Everything in the section above holds (same OpenGL stand-ins). What 1.20.1 adds, all checked in its classes:
- **No tick rate manager** (/tick came in 1.20.3): `legacy/TickRateManager` (SERVER and CLIENT, what the server is
  set to reaches the client as the game's packet would) + `mixin/Legacy*TickMixin` / `LegacyTimerMixin` make the game
  follow it the way 1.20.3 does: frozen = no time, weather, world border, block / fluid ticks, raids, block events,
  block entities, random ticks or spawning, and only players (and what carries them) tick; the server's 50 ms steps
  and the client timer's `msPerTick` follow the rate (the client's also the Replay timeline above 1x, as FastTickMixin).
  Mapped by replacement keys (`server.tickRateManager()` -> `TickRateManager.of(server)` ...).
- **Skins** were a texture + model name: `legacy/PlayerSkin` record; the player copies override
  `getSkinTextureLocation` / `getModelName`; `McWorld.skin(...)`, `skinLookup` (SkinManager.getInsecureSkinLocation).
- **No stream codecs / registry buffers** (1.20.5): `legacy/ByteBufCodecs` (GAME_PROFILE, ITEM, PARTICLE from the
  buffer's own calls) and `legacy/RegistryFriendlyByteBuf` (a plain FriendlyByteBuf). So take files of 1.20.1 are
  not readable by newer versions (and the other way).
- Identifiers by constructor (`new ResourceLocation(..)`), `EquipmentSlot.Type.ARMOR`, no BODY slot (a horse's armor
  is its CHEST slot: `McWorld.wearable / animalArmor / animalSlots`), no scale attribute (`McWorld.scale` = 1), leads
  only on mobs (`McWorld.leashable / leashHolder / setLeash`), HangingEntity for things on a block
  (`McWorld.attachedTo`), `ClientLevel.putNonPlayerEntity` (`McWorld.addEntity`), BufferBuilder `vertex().endVertex()`,
  `renderBackground(GuiGraphics)`, `mouseScrolled(x, y, delta)`, `HudRenderCallback (GuiGraphics, float)`,
  `GameRenderer.render(FJZ)V`, model `renderToBuffer(... IIFFFF)`, Gui has no `renderHotbarAndDecorations` (its parts
  are hidden one by one), authlib 4 (`findProfilesByNames(names, Agent.MINECRAFT, cb)`, `fillProfileProperties`).
- **Java 17:** players of 1.20.1 often run Java 17, which has no `java.lang.foreign`: video recording (Com /
  VideoRecorder) is then switched off (`VideoGrab.supported()`; the recorder's classes are never loaded). With
  `-Pcheck21` (javac 21, `--release 17`) only those two files fail, as expected. No Java 17 runtime is installed here:
  a run on Java 17 is NOT checked.
- GLFW 3.3 (LWJGL of 1.20.1) has no window position hints: the test's BackgroundWindowMixin moves the hidden window
  off-screen with glfwSetWindowPos instead. 1.20.1 has no glfwShowWindow / Focus / Restore calls (checked).
- **Stonecutter rule learned the hard way:** a replacement's VALUE must never appear in the sources: with the group
  off, stonecutter turns it back into the key (an `instanceof Mob` became `instanceof Leashable` on 1.21.1). Version
  differences that would need such a value go into a helper (McWorld) instead.
  The same holds for `com.itsthejimjam.photomode.legacy.`: the value of several keys of the <1.21.2 group, so on
  newer versions it is "ambiguous" and generation fails. Legacy-only mixins write `PmTickRate.` (a key of its own).
- Test commands: game rules have their old names before 1.21.11 (`doMobSpawning` ...); worn things are `ArmorItems` /
  `SaddleItem` (1.20.1: `Count:1b`), by replacement keys in stonecutter.gradle.kts.
- Fabric before 1.21.2 keeps one key mapping per key: `mixin/KeyShareMixin` presses photo mode's mappings that share
  a key with the game's (P is Social Interactions there). Forge / NeoForge have their own key lookup: skip it there.

## Minecraft 1.21.4, 1.21.8, 1.21.10, 1.20.4, 1.20.6 (Fabric, branch mv-between, 2026-12-16)
Fabric API: 1.21.4 0.119.4, 1.21.8 0.136.1, 1.21.10 0.138.4, 1.20.4 0.97.3, 1.20.6 0.100.8 (newest for each in
Fabric's maven metadata, read with a throwaway Gradle project). Java: 17 for 1.20.4, 21 for 1.20.6 .. 1.21.10.
Classes read with javap (`minecraft-merged` jars in the loom cache) for 1.20.4, 1.20.6, 1.21.4, 1.21.8, 1.21.10,
1.21.11. **Boundaries at 1.20.5, 1.21.5, 1.21.6 and 1.21.8 were set from those versions only** (1.20.5, 1.21.5,
1.21.6, 1.21.7, 1.21.9 were not read): a later port of such a version must check them.
- **GPU layer, three eras.** Up to 1.21.4: no GpuDevice / CommandEncoder / `com.mojang.blaze3d.textures`; 1.21.4 has a
  frame graph, LevelTargetBundle and the 1.21.2 PostChain format, but the game's PostChain can't run the mod's
  uniform-block shaders, so **1.21.4 uses the legacy stand-ins for the whole GPU layer, frame graph and PostChain
  included** (stonecutter group and the build files' legacy exclusion are `< 1.21.5` now, every loader). 1.21.8 /
  1.21.10: GpuDevice etc. exist but `createBuffer(.., int size)`, `copyTextureToBuffer(.., int offset, ..)`, no timer
  queries (GpuTimer uses its own GL query there), no sampler cache (`setClamp` / `setFilter`). Helpers: `Mc.buffer`,
  `Mc.copyToBuffer`, `Mc.target`.
- **Entities 1.21.2 .. 1.21.8:** render states, but drawn at once (no submit queue): EntityRenderDispatcher.render ->
  `createRenderState(E, F)`, `LivingEntityRenderer.render(state, ..)` calls `setupAnim(EntityRenderState)` then
  `renderToBuffer`; Model is not generic, `root()` / `allParts()`. Poses / joint edits: StudioTagMixin wraps that
  setupAnim, StudioPoseMixin (Model.renderToBuffer HEAD / RETURN) puts edits on layer models (Studio.layerIn / Out).
  No outline colour in the states before 1.21.9: CharMaskGlowMixin (Minecraft.shouldEntityAppearGlowing).
  1.21.9 brought: `handle()` (was `getWindow()`), `startRiding(.., boolean, boolean)`, `setScreenAndShow`,
  `ModelPart.Vertex.x()` (was `pos()`), `getPlayerRenderer`, outline colour, the submit queue, LevelRenderer particle
  invoker. 1.21.11 brought: `net.minecraft.util.Util` (was `net.minecraft.Util`), Camera `yRot()` etc. (were
  `getYRot()` ..), `ArmPose.SPEAR` / `THROW_TRIDENT` (was `THROW_SPEAR`), `attackTime` on the avatar state.
- **1.21.4 only (vs 1.21.8):** `Entity.moveTo` (not snapTo), no `EquipmentSlot.SADDLE`, `Camera.getPosition()`,
  ClientInput `leftImpulse` / `forwardImpulse` (no moveVector), NativeImage `setPixelRGBA` (ABGR), equipment NBT
  `ArmorItems` / `SaddleItem` (stonecutter test group `< 1.21.5`), no HudElementRegistry / `GuiGraphics.nextStratum`
  (HudRenderCallback, `Loader.hud`; boundary 1.21.6), GUI blits with `RenderType::guiTextured`.
  Hooks: effect chain at the end of renderLevel (as 1.21.1), shader-pack path / video frames at the first
  `RenderSystem.clear(I)` in GameRenderer.render, held frame = cancel `RenderTarget.blitToScreen(II)` of the main
  target and glBlitFramebuffer the kept frame, outline: the 1.21.1 CompositeRenderType lambda (NO_DEPTH_TEST ->
  LEQUAL) and CharMaskChainMixin (the outline `PostChain.addToFrame` adds nothing while the mask needs the outlines).
- **1.20.4 / 1.20.6 vs 1.20.1:** 1.20.5 brought body armor (`EquipmentSlot.BODY`, `Mob.isBodyArmorItem`; slot type
  still `ARMOR`, `HUMANOID_ARMOR` from 1.21), `Gui.renderHotbarAndDecorations`, `Minecraft.disconnect(Screen,
  boolean)`, `GenericMessageScreen`, `CommonListenerCookie.createInitial(profile, boolean)`, `openWorld`. 1.20.4 has
  authlib 6 (`fetchProfile`, no `Agent`; 1.20.1 authlib 4), `ServerData.Type`, `checkForBackupAndLoad`,
  `disconnect(Screen)` (no clearLevel). Window: all five create the window only through `glfwCreateWindow` in Window
  (no show / focus calls in the jars), so BackgroundWindowMixin covers them.
- **Found in runs:** LivingEntity.getItemBySlot is abstract before 1.21.5 (DrawnGearMixin failed at start on 1.21.4;
  check_mixins now reports injections into methods with no body). KeyMapping.MAP holds ONE mapping per key up to
  1.21.8 (a list in 1.21.10): KeyShareMixin is on for Fabric below 1.21.10, else P (Social Interactions) never opens
  photo mode. 1.21.5 .. 1.21.9 name the full-screen vertex shader `minecraft:post/screenquad` (a quad with the
  SamplerInfo block, drawIndexed); `core/screenquad` (a triangle) from 1.21.10: the post_effect files are rewritten
  at build time (`pm.postQuad`, gradle/resources.gradle.kts). 1.21.8's `copyTextureToBuffer` with a region rejects a
  buffer smaller than the whole texture.
- **More boundaries found in runs:** `ClientLevel.tickTime` reads the day time through `ClientLevel$ClientLevelData`
  from 1.21.4 (read 1.21.4 / 1.21.8 / 1.21.10; `WritableLevelData` in 1.20.4 / 1.20.6), ClockTickMixin; the harness's
  `Minecraft.doWorldLoad` has no level-name String from 1.20.4 (1.20.4 / 1.20.6 read). check_mixins missed both: it
  skipped fully qualified annotations (`@com.llamalad7...WrapOperation`) and never compared @WrapMethod handler
  parameters; both are checked now, and `method = "*"` is understood.
- **Found in the 1.21.4 run (2026-12-17):** `EntityRenderDispatcher.render(E, x, y, z, ...)` (1.21.2 .. 1.21.8) draws at
  the x / y / z handed in, not at the render state's position: the posed own character in FB / studio was missing
  (only its gizmo) until TakeDrawMixin adds `Studio.ownOffset` there. No saddle slot before 1.21.5 (the saddle is in
  the horse's own inventory), no body slot before 1.20.5 (horse armor is the chest slot): GearSteps. Fabric's
  `HudRenderCallback` (before 1.21.6) runs inside `Gui.render` even with the HUD hidden, so the take's REC badge was in
  the test's screenshots: `Loader.hud` checks `options.hideGui` there.
- **Found in the 1.20.4 run:** `SynchedEntityData.itemsById` is an `Int2ObjectMap` before 1.20.5 (1.20.1 / 1.20.4
  read; an array in 1.20.6): `SyncedDataAccessor` per version, `Takes.syncedItems` turns the map into the array; the
  game did not start. check_mixins now compares the types of Accessor getters too.
- **1.21.4 compared with 26.2 (all parts but TILT, exit 0 except GEAR before its fix):** FOCUS numbers identical;
  REPLAY, TIME, MP numbers identical; TAKE: explosions give 35 block particles against 481 (the game sends fewer);
  SCENE / SWING: auto exposure 1/3 against 1/4 (steady); LOOK: other entity kinds (178 tracks against 214); MP:
  the copy's gear slots carry other item counts (version's registry). Differences in pictures: the version's own
  textures / mobs. "full": camera placements 1 against 2 (TILT before it leaves a saved placement in 26.2's run).
- **Shader mods for Iris runs (Modrinth, sha1 checked, in `_scratch/pm_iris/<v>-fabric/mods`):** 1.21.10 Iris 1.9.7 +
  Sodium 0.7.3; 1.21.8 Iris 1.9.6 + Sodium 0.7.3; 1.21.4 Iris 1.8.8 + Sodium 0.6.13; 1.20.6 Iris 1.7.2 + Sodium
  0.5.11; 1.20.4 Iris 1.7.2 + Sodium 0.5.8 (Iris's own `depends` lists those Sodium versions; nothing in the run
  folders is in their `breaks`). `tools/iris_descriptors.py` found no selector without a descriptor in any of the
  1.21.4 / 1.20.6 / 1.20.4 jars (the copies equal the originals, kept in `originals/`). Sodium's nested jars carry a Windows message box (`MessageBox`, `LaunchWarn`) for
  start-up warnings: an Iris run must make sure none can show.
- **Camera roll before 1.21:** the camera's axes are forward +z / left +x (forward -z / left -x from 1.21), so
  FreeCamCameraMixin turns the other way about z there; the view is built from the two angles, not Camera.rotation
  (1.20.6: `Matrix4f.rotationXYZ`, 1.20.4: PoseStack after `Camera.getXRot`): CameraTileMixin adds the roll there.
- **1.20.4 run (Java 17):** the fake second player of MP needs the channel's play-protocol attributes before 1.20.5
  (Connection reads ATTRIBUTE_SERVERBOUND / CLIENTBOUND_PROTOCOL when sending; LongSteps sets them); FastTickMixin
  was skipped by mistake (getTickTargetMillis(float) is there and feeds the Timer): the live world at 4x ticked 20 a
  second, now 79.5. No video export on Java 17 (no java.lang.foreign: export button stays shut, REPLAY / TAKE export
  nothing), as 1.20.1. Pictures named after exposure land in screenshots/ until a part sets the photo folder (Iris
  "full" before REPLAY ran: run-order only).
- **Compared with 26.2 after the merges (all parts exit 0):** 1.21.4, 1.20.6, 1.20.4 Fabric and their Iris FOCUS /
  SCENE / LOOK / full: only version facts (explosion particles 35 against 481, exposure 1/3 against 1/4, registry and
  slot numbers, fewer entity kinds, sky of the shader pack) and run order (photos with the same name paired
  differently, camera placements left by an earlier part). TILT passes on 1.21.4 / 1.20.6 / 1.20.4 with the same
  pixel shifts as 26.2.
- **1.21.10 + Iris 1.9.7 OPEN:** autofocus clicks near the camera read ~1.84 m too far (gold 6.01 against 4.17,
  camera 3 back 9.00 against 7.16; the wall at 25.80 is right); the clicked point lands at -1.66 200.71 -0.04
  instead of -1.00 200.98 -1.86, i.e. behind the gold. The depth view (sc9_depth) is the same as 26.2's, so the
  captured texture looks right; the probe (AutoFocus.process with the pack's depth) is the suspect. 1.21.4, 1.20.6
  and 1.20.4 with Iris read 4.17.
- **1.21.8 depth (was OPEN below): reads right after merging multiversion 9092702** (SCENE's depth view matches 26.2).
- **1.21.8 autofocus read 0.15 m everywhere although the depth view was right: FIXED (2b19e3b's parent).** On
  1.21.5 .. 1.21.9 the chains draw with `minecraft:post/screenquad`, which places its quad with the orthographic
  matrix `PostChain.addToFrame(frame, w, h, ..)` builds from w, h (`CachedOrthoProjectionMatrixBuffer.getBuffer(w, h)`,
  read in 1.21.8's bytecode) times `OutSize`. The probe writes a 1x1 picture: with the window's size the quad covered
  1/854 of it and the pixel stayed 0 (logged raw bits 0). `AutoFocus` now passes 1, 1 there (stonecutter
  `>=1.21.5 && <1.21.10`); from 1.21.10 `core/screenquad` ignores the matrix. After it: 4.17 / 25.80 / 7.16 / 28.80,
  TILT AF points PASS. NeoForge / Forge builds had no `pm.postQuad` at all (their 1.21.8 runs failed: "Couldn't find
  source for VERTEX shader (minecraft:core/screenquad)"): set the same way as Fabric's now.
- **The 1x1 probe size above made whole pictures one colour on 1.21.5 .. 1.21.9: FIXED.** ShaderManager has ONE
  `CachedOrthoProjectionMatrixBuffer` ("post") for every effect chain (1.21.8 bytecode), written when a chain is
  ADDED to the frame graph; the probe is added after the film chain, so with (1, 1) the film passes of that frame ran
  with ortho(1, 1) and drew one texel over the screen (MP name_6_both, SCENE pl2a_creeper_side). Now the probe has
  its own vertex shader there (`shaders/post/probequad.vsh`, no matrix, put into afprobe.json by
  gradle/resources.gradle.kts only when pm.postQuad) and the chain is added with the window's size again.
  1.21.10 and later: the probe uses `core/screenquad`, which ignores the matrix, and always had the window's size:
  not affected. Test part FLAT (PhotomodeClientTest, PM_FLAT=1, PM_FLAT_N): n new focus points with the camera
  moved, the game's picture of each frame until the probe answered, share of the commonest colour. 1.21.8 with the
  (1, 1) size: 12 of 150 frames over 60 % one colour (the rest up to 59 %); with the fix: 0 of 150 (at most 30 %)
  and 0 of 400 (at most 58 %: that run's scene never got its sky light, see below).
- **Sky light can stay missing for good:** in that 400-point run the wait gave up after 600 ticks and the
  scene stayed dark (0_plain 146, 1_f1.4 106); the report then says "scene: the sky light never reached ...".
  Not fixed (it is the game's light engine on blocks filled at y 199 .. 212 by commands).
- **1.21.8 Fabric full, once:** "Network synchronizer in invalid state" (Fabric's client game test API, "interfacing
  with packets at a lower level") as the world closed after the fps checks; the rerun of full passed (exit 0, 105
  lines, matches). Seen only once; Fabric's API sets it off with `fabric.client.gametest.disableNetworkSynchronizer`,
  which our build sets only for PM_MP runs.
- **Before 1.21.5 our chains go to `assets/photomode/pm_post_effect` in the jar** (`pm.legacyPost`,
  gradle/resources.gradle.kts; legacy/PostChain reads there): 1.21.2 .. 1.21.4 scan `assets/*/post_effect` with
  their older format and logged "Failed to parse post chain" for each of ours. 1.21.1 and older scan
  `shaders/post`, so nothing of ours was read there either way.
- **ForgeGradle 7 + PM_JAVA:** the run task has both a toolchain launcher and our `executable`; Gradle refuses
  ("Toolchain from `executable` property does not match toolchain from `javaLauncher` property"). With PM_JAVA the
  launcher is cleared (build.forge.gradle.kts). That is why every Forge 1.21.x FOCUS run in mv-between failed at once.
  It must be cleared in `gradle.taskGraph.whenReady` (in doFirst it is final already), and only for the Forge
  project's own tasks: the graph holds every version's tasks, and touching Fabric's (Loom finalizes it) failed every
  Fabric run ("Failed to notify task execution graph listener").
- **Dark first photos (1.21.8 SWING twice, 1.21.4 GEAR once; brightness 112 / 99 against 138 / 157): not the
  mod.** The game's own picture with photo mode off (0_plain) already has the brick wall and the floor before it
  black with a hard edge: the sky light of the area buildScene fills had not reached the client. PhotomodeClientTest
  now waits (up to 600 ticks) until six open-sky points read sky light 15, logs "[pmtest-setup] sky light ... after N
  more ticks" when it had to wait, and notes it in the report only if it never came.
- **Iris 6.01 instead of 4.17 on 1.21.8 / 1.21.10 (the OPEN item above): found on multiversion** (new textures are
  AddressMode.REPEAT on 1.21.5 .. 1.21.10, so the click at u = 1.0 read the left edge of our depth copy; Mc.edges()).
  1.21.8 Iris FOCUS after the merge: gold 4.17.
- **1.21.8 was: every depth sample in the mod's post chains reads 0** (focus 0.15 m everywhere, whole picture blurred)
  while colour inputs work and exposure matches 26.2. Checked: the projection taken by CameraTileMixin is right
  (ordinal 0 is the drawn one; the second getProjectionMatrix is the culling one); PostPass / TargetInput / sampler
  naming / texture creation / copyTextureToBuffer are the same bytecode as 1.21.10, where depth works. Not checked
  yet: whether the main depth is attached to the framebuffer of a pass that samples it (post/screenquad writes z
  0.2), and the depth format of the main target in 1.21.8.

## Minecraft 1.19.2 and 1.18.2 (Fabric, branch mv-legacy, 2026-12-17)
Everything in the two sections above holds. Boundaries below were read in the 1.19.2 / 1.18.2 classes; the versions
between 1.19.3 and 1.20 are never built, so where a boundary is put at 1.19.3 / 1.19.4 / 1.20 inside that gap it is
the best knowledge (the old side is checked, the new side is 1.20.1's).
- **Before 1.20: no GuiGraphics.** `legacy/GuiGraphics` wraps the PoseStack (fill / vLine / drawString / scissor via
  GuiComponent; 1.18.2 has no GuiComponent.enableScissor: RenderSystem.enableScissor with 1.19.2's own sum).
  Replacement key `net.minecraft.client.gui.GuiGraphicsExtractor` -> the stand-in; HUD through
  `HudRenderCallback (PoseStack, float)`; screens' `render(PoseStack ...)` / `renderBackground(PoseStack)` make one.
  Also `Entity.level` field (`McWorld.level(e)`), `isOnGround` (`McWorld.onGround`), no `getFps` (`Mc.fps()` reads
  the debug text), creative tabs as `CreativeModeTab.TABS` + `fillItemList` (`McWorld.creativeTabs / tabItems`),
  ConnectScreen.startConnecting without the transfer flag.
- **Before 1.20, a model box always has all six faces** (`Cube(..., Set<Direction>)` came in 1.20) and 1.18.2 keeps
  its Polygon class private: `mixin/CubeFacesMixin` gives cut boxes a mask and skips the masked faces' four vertices
  in `Cube.compile` (faces are made in the order east, west, down, up, north, south: read in both versions).
- **Before 1.19.4:** no display entities: a Studio item is `legacy/PropItem`, an ItemEntity of the client's world only
  (negative id, never sent, `tick()` does nothing: no bob / spin / fall / pickup), invisible (the game draws shadows only
  of visible entities: a display has none), `noCulling`, drawn to 64 blocks (Display's view range 1), and
  `mixin/PropItemMixin` draws it in ItemEntityRenderer.render as 1.20.1's DisplayRenderer draws an item display with
  Studio's transformation (Y 180 - yaw, X pitch, Z roll, size, then Y 180, ItemRenderer.renderStatic with TransformType
  NONE, the light handed in). PropItemMixin is in mixins.skip from 1.20.1 up, PropItem.java excluded from 1.19.4 in the
  four build files. SCENE 1.18.2: the item lines and sc1 / sc2 / sc6 / sc8 match 26.2 (placed sword and lantern, held
  sword and pumpkin, saved and loaded). WalkAnimationState is three LivingEntity fields (`WalkAnimationAccessor`,
  `McWorld.walk`), Create World screen without WorldCreationUiState (harness: `CreateWorldAccess`, `WorldGenAccess`,
  flat preset through WorldGenSettingsComponent.updateSettings), screens list `Widget` not `Renderable`, armor slot
  from `LivingEntity.getEquipmentSlotForItem`.
- **Before 1.19.3:** Mojang's own maths, not JOML (the mod bundles `org.joml:joml:1.10.5` jar-in-jar;
  `legacy/Joml` converts; key `PmJoml.`), registries are fields of `Registry` (`legacy/BuiltInRegistries`,
  `legacy/Registries`), SynchedEntityData has no DataValue (`legacy/DataValue`; items by an Int2ObjectMap before
  1.20.5: `SyncedDataAccessor` / `Takes.syncedItems`), Camera keeps a `Quaternion` (FreeCamCameraMixin; its axes as
  1.20.x: forward +z, left +x, so roll is `mul(ZP(-roll))`; the view's roll goes onto the pose stack as 1.20.4),
  `new SoundEvent(id)`, `readBlockState(nbt)`, Vector3f.ZP rotations. 1.19 .. 1.19.2: RemotePlayer / ServerPlayer
  take a ProfilePublicKey (null).
- **Before 1.19:** text by constructors (keys `Component.literal(` / `Component.translatable(`), Options are plain
  fields (`Mc.fov()`, `Mc.sensitivity()`, test `TestOptions`), `ResourceManager.getResource(..).getInputStream()`
  (`Mc.reader`), `BufferUploader.end(bb)` (`Mc.drawQuads`), no `setInitialPose` / `skipDraw` on ModelPart, no head
  turn in ClientboundAddEntityPacket (set after), FriendlyByteBuf without writeGameProfile / writeId
  (`legacy/ByteBufCodecs` writes the 1.19 layout itself), skins by `getInsecureSkinInformation` + `registerTexture`,
  server block changes through `ClientLevel.setKnownState`, sounds through `playLocalSound(DDD..FFZ)`,
  `KeyboardInput.tick(Z)`, world loading `Minecraft.loadLevel / createLevel -> doLoadLevel` (its last parameter's
  type is package-private: the harness defers the two public callers), commands `performCommand`.
- **Windows (checked in both jars):** the window is made in `Window.<init>` (glfwCreateWindow: the harness's
  BackgroundWindowMixin hint keeps it hidden and moves it off-screen) and re-placed in `Window.setMode`
  (glfwSetWindowMonitor: wrapped); neither version calls glfwShowWindow / Focus / Restore / Maximize /
  RequestAttention. tinyfd message boxes: `Window.bootCrash` and `Minecraft.<init>` (both wrapped to print in test
  runs before 1.20), `WorldGenSettingsComponent` (Import Settings button only). Fabric's own: `fabric.noGui`.
- **Test harness before 1.20.5:** `Minecraft.runTick` draws each frame on a pushed model-view stack (GameRenderer.render
  leaves it moved back 2000 for the GUI). The harness's screenshot frame now pushes / pops it the same way; without that
  every entity and particle was pushed out of sight after the first screenshot (the blocks set their own model view).
  Tests run on Java 17 (`PM_JAVA`), what the launcher gives these versions.
- **Run results (FOCUS on both, after the 3cb62d9 merge):** focus 4.17 / 25.80 as 26.2. The game's, not the mod's:
  the player is Steve (1.18.2 / 1.19.2 DefaultPlayerSkin has only steve.png / alex.png; 26.2 picks one of its nine for
  the UUID); `menu export: open false` = Export Video is greyed on Java 17 (VideoGrab needs Java 21's foreign API, as
  1.20.1); 26.2's baseline folder also holds the photos under their own names (its photo folder setting pointed at
  pmtest), and their shutter differs (1/1250 vs 1/1000 here: auto exposure); day_7 / day_9 as the meter-timing note above
  (here darker: the orange sunrise glow shows instead of a blown-out sky).
- **Test commands before 1.19.4 / 1.20.3 / 1.21.2:** no `damage` and no `ride` command before 1.19.4 (LOOK does what
  they do on the server: `hurt(DamageSource.playerAttack(p), 2)`, `startRiding(vehicle, true)`, `stopRiding()`); a
  primed TNT's fuse is `Fuse` before 1.20.3 (PrimedTnt reads it so in 1.20.1 / 1.19.2 / 1.18.2) and a boat is `boat` with a
  `Type` up to 1.21.1 (`oak_boat` from 1.21.2): stonecutter replacements, so 1.20.x / 1.21.1 runs summon them too now.
  Grep the run logs for "Unknown or incomplete command" after a new version's first runs.
- **Before 1.20 a slime is made at the type's full size:** 1.20.1's Slime constructor calls fixupDimensions, 1.19.2's
  does not, and a take's ghost of size 1 never gets told its size (same value as the default): Takes refreshes the
  ghost's dimensions after its first data.
- **Video export on Java 17 (before 1.20.5): through JNA.** Com / VideoRecorder / the sound loopback are written with
  java.lang.foreign (Java 21+). Before 1.20.5 a stonecutter replacement points their `java.lang.foreign.` imports at
  `legacy/foreign`: small stand-ins (Arena = malloc / free, MemorySegment = an address or a Java array, Linker = JNA
  `Function.invokeInt` / `Callback`s of 1..3 pointers, SymbolLookup = `NativeLibrary`) on the JNA every one of these
  Minecraft versions ships (version json: 1.18.2 / 1.19.2 5.10.0, 1.20.1 5.12.1, 1.20.4 5.13.0). The Media Foundation
  code is the same file on every version; from 1.20.5 `legacy/foreign/**` is excluded in all four build files and the
  real API is used. `VideoGrab.FOREIGN` is true before 1.20.5 (so the Export Video row is never greyed there).
  Checked on Java 17: 1.19.2 and 1.20.1 REPLAY exported a file (98 frames 852x480 H.264 + an AAC track of 3.3 s, as
  26.2's 96 / 3.3 s; frames looked at), TAKE exported (771 / 769 frames drawn) with "closing in an export: exporting
  true" and "closed: ... screen null", FOCUS "menu export: open true"; the lines are 26.2's. The sound track is there
  but near silent (mean -91 dB, peak -84.3 dB): the test game is muted. 26.2's own test mp4s (harness and neoforge
  copies, REPLAY / TAKE) measure exactly the same (-91.0 / -84.3 dB), so the loopback path behaves as on 26.2; real
  game sound through JNA is NOT heard by anyone yet.
- **Before 1.20 a floating camera did not see chunks that arrive** (LOOK: the player went 600 blocks away and back,
  the camera stayed: 0 of 2904 sections drawn 80 ticks later, sky only). The game rebuilds what the camera sees when
  the camera enters another chunk; 1.20.1 draws them. LegacyClientLevelTickMixin asks for a rebuild on every chunk
  that arrives while the camera floats (27 drawn after; pictures as 26.2).
- **TIME before 1.20.3:** "frozen, two steps: 495 -> 495 -> 497" on 1.19.2 (26.2: 505 -> 506 -> 507): the first step
  does not move the client world; mv-old's fix, merged here: TIME now matches 26.2 on 1.19.2 and 1.18.2.
- **MP before 1.19 (harness):** a dedicated-server world is not deferred (1.18.2 said "Server is already running").
- **GEAR before 1.20.5:** the head slot keeps the people's list (heads, helmets, pumpkins are drawn by the head layer,
  as on a villager); mv-old's `animal = !drawsArmor(e)` left a villager's head row empty (0 vs 26.2's 17). The chest
  slot lists only what the game draws there. Horse chest and item counts differ from 26.2 by the game's own lists.
- **FOCUS "auto exposure, Realistic Exposure off: [1/2] DIFFERENT"** (1.18.2, 1.19.2, also 1.20.1): the game's own
  picture is darker here (0_plain brightness 158 vs 26.2's 166). With Realistic Exposure on, auto exposure settles
  from the rendered picture, whose meter moves ~0.13 stops a shutter step near the target, so it needs about 3 more
  steps (1/1); off, it uses the modeled 0.33 stops a step and stays at 1/2. The test's "the same" only holds when the
  game's picture is as bright as 26.2's: not a port bug. EXPO the same way: each view settles 1..2 steps longer.

### Shader mods for 1.19.2 / 1.18.2 (Modrinth, 2026-12-17; set up, NOT run yet)
In `_scratch/pm_iris/<version-loader>/mods` (bgtest.sh `iris` takes them from there), newest for each version, sha512
checked against Modrinth: Fabric 1.19.2 Iris 1.6.11 + Sodium 0.4.4 (build 18), Fabric 1.18.2 Iris 1.6.11 + Sodium
0.4.1 (build 15); Forge 1.19.2 Oculus 1.6.9a + Rubidium 0.6.2c, Forge 1.18.2 Oculus 1.6.4 + Rubidium 0.5.6 (Oculus
needs Rubidium on these versions; Embeddium also exists for both, Oculus's Modrinth dependency names Rubidium).
Windows: no tinyfd / glfw window / AWT call in Sodium / Rubidium; Iris / Oculus have LaunchWarn (the jar's Main-Class,
only when the jar is started by itself) and FileDialogUtil (shader-pack menu's import / export buttons, never pressed).
Runs: `suite.sh <v> iris FOCUS SCENE full` (+ TILT on Fabric), against base_26.2_iris_ae.
- **Exposure reruns (current code):** 1.19.2-fabric FB, SWING, EXPO, GEAR, LOOK, MP, REPLAY settle at 0.8" as the
  other parts; the two 1/3 lines were runs from before 0acbe9b (06:39, 07:11).

### Fabric 1.16.5: first look (2026-12-17), NOT in settings.gradle
Tried with `match("1.16.5", "fabric")`, Fabric API 0.42.0+1.16: Loom fetches and maps 1.16.5 fine; compileJava gives a
first wave of 90 errors (javac stops attributing after these; more will follow). Read in the 1.16.5 jar:
- **Java:** the launcher gives 1.16.5 Java 8 (version json: jre-legacy 8). The mod is Java 17 bytecode and source
  (records, switch expressions, pattern matching, JNA / foreign stand-ins): players would have to pick Java 17 in the
  launcher profile. Making it Java 8 means rewriting the language level of the whole mod. Decision for James.
- **Models (the big one):** before 1.17 ModelPart has no names, no PartPose / storePose / getAllParts, no
  LayerDefinition / HierarchicalModel; children are an anonymous list and each model class keeps its parts in its own
  fields. Studio posing (Rig, PoseBank, StudioPoseMixin, ModelBakeMixin, McWorld poses) is built on the named tree:
  it needs a per-model field table (Mojang names in dev, intermediary in the release jar) or is left out on 1.16.5.
- **Rendering:** before 1.17 no shader-based RenderSystem (`setShaderTexture`, VertexFormat.Mode, TextureTarget, the
  RenderTarget constructor, colorTextureId private, GsonHelper.parseReader). The window asks for GL 2.0 with any
  profile (hints read in Window.<init>): NVIDIA gives a compatibility context, so our `#version 330` shaders may work,
  not checked; window hiding for 1.16.5 NOT checked.
- **Smaller:** Entity.isRemoved / RemovalReason / get/setXRot / setOldPosAndRot, BlockEntity.saveWithFullMetadata /
  loadStatic, Level.setBlockEntity, Block.UPDATE_* flags, recreateFromPacket, addDestroyBlockEffect,
  getEquipmentSlotForItem, Camera.getLeftVector, no slf4j (log4j), no SPYGLASS / ELECTRIC_SPARK, no
  net.minecraft.world.ticks: helper-class work as for 1.18.2.

### Forge 1.19.2 (43.5.2) and 1.18.2 (40.3.12), legacy Forge build (2026-12-17)
- `build.forge-legacy.gradle.kts`: pack formats 1.18.2 8, 1.19.2 9 (version.json); before 1.19.3 JOML 1.10.5 is
  `implementation` + `jarJar` + `additionalRuntimeClasspath` (+ gametestCompileOnly).
- Loader: Forge 43 = 47's events with `IGuiOverlay.render(ForgeGui, PoseStack, ...)` (`registerAboveAll`). Forge 40:
  keys by `ClientRegistry.registerKeyBinding` and the HUD by `OverlayRegistry.registerOverlayTop` inside
  FMLClientSetupEvent.enqueueWork; the big-photo frame cancels `RenderGameOverlayEvent.Pre` ALL; game HUD parts by
  `RenderGameOverlayEvent.PreLayer` (`ForgeIngameGui.*_ELEMENT`). Test items on Forge 40: `RegistryEvent.Register<Item>`.
- **Keys:** Forge 40 / 43 `KeyMapping.click` gives the press to the first active mapping of its lookup (a hash set's
  order on 43: the test's P went to Social Interactions, "photo mode did not open on key P"); `set` reaches all.
  KeyShareMixin (`forge && <1.20`) gives the press to photo mode's mappings on that key too, as on old Fabric.
- **Windows (read in the MDG-made Forge jars):** no early window before 1.20 (fmlloader's EarlyProgressVisualization
  is NoVisualization); the patched `Window.<init>` calls `EarlyProgressVisualization.handOffWindow`, which ends in
  forge's `NoVizFallback` glfwCreateWindow: BackgroundWindowMixin (`forge && <1.20`) wraps handOffWindow with the hidden
  hints and moves the window off-screen. Other GLFW / tinyfd callers in those jars: Window (setWindowMonitor,
  bootCrash), Minecraft.<init>, WorldGenSettingsComponent, as on Fabric. No glfwShowWindow / Focus anywhere.
- **MP on Forge 40 (1.18.2):** placeNewPlayer reads the connection's Forge network version from the channel attribute
  `fml:netversion` (NetworkHooks.getConnectionType -> ConnectionType.forVersionFlag, NPE on null). The test's second
  player gets `NetworkConstants.NETVERSION` (a Forge client). Forge 43 took the null. Shutdown of a Forge 40 dev run
  logs a ClassCastException in ModConfig.save (SimpleCommentedConfig, Forge's own, in every 1.18.2-forge run).
- **Results (Java 17, 2026-12-17):** every part ran on both. Against Fabric of the same version: the same lines and
  pictures (mean picture difference 0..1 except the auto exposure start value, which also varies run to run on Fabric).
  Against 26.2: as the Fabric notes above (Steve, auto exposure, GEAR list sizes, LOOK fields of the version).
  SWING "38 rows" vs 68 is run-to-run (seen on 26.2-fabric and 1.21.1-fabric too). 1.18.2-forge ran at 12..14 ticks a
  second at 12:30..13:40 while four test games ran at once (the old lock): the free camera moved further per held key
  (REPLAY), timed lines differ; rerun under the fixed lock below.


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
  Forge (ForgeGradle 7): a run takes its main class and arguments from Forge's `runs.json` BY NAME, so the run is
  `client`; FG makes one run task per source set that has the Minecraft dependency, so the test run is
  `runGametestClient` (the gametest configuration extends main's: FG refuses a second `minecraft.dependency`), and
  `runClientGameTest` only depends on it. Setting the run's `classpath` replaces Slime Launcher's own (class
  `net.minecraftforge.launcher.Main` then missing). Mixin lists in a dev run come from `--mixin.config` arguments
  (as the official FG7 MDK), and Mixin reads them from the run's classpath. Forge ships Mixin 0.8.7, which knows
  compatibility levels up to JAVA_21: the Forge build writes at most that into `photomode.mixins.json`.
  MP on NeoForge: the harness starts the server in the same process, and NeoForge's `ServerModLoader.load` builds
  the mods a second time ("Cannot register new entries to DeferredRegister after RegisterEvent has been fired").
  SWING picks the take named "jump dig & place" by name: in a reused run folder that is the first run's take, so
  move `photomode/takes` aside to test new recording code.
  Forge dev runs: Forge finds a dev mod by the `mods.toml` in a classpath folder and takes ONLY that folder, so the
  Forge build puts each source set's classes and resources into one folder (`build/sourceSets/<name>`, as the FG7
  MDK); otherwise the classes load outside the game's layer (LinkageError, Mcx in SECURE-BOOTSTRAP).
  Forge (all of 1.21.11 .. 26.4 checked in the sources):
  - It skips a mod's resources when the mod has no `pack.mcmeta` ("Missing metadata in pack mod:photomode": no post
    effects, "Could not find post chain photomode:dof"); the Forge build writes one (range = the version's resource
    .. data pack format from `SharedConstants`) into both mods.
  - Client ticks: a `TickEvent.ClientTickEvent.Pre/Post` listener (EventBus 7) was called only during the loading
    screen in the test client, then never again (no exception; cause not found). `ForgeTickMixin` fires the mod's
    tick at the start and end of `Minecraft.tick`, where Fabric's API fires it.
  - HUD: `AddGuiOverlayLayersEvent` comes from the `Hud` constructor, before `RegisterKeyMappingsEvent` (where
    `Photomode.init()` adds its HUDs): one layer draws the list at draw time. Forge draws the hotbar, health,
    contextual bar, XP level, item name and spectator parts as layers of the `hotbar` stack (`ForgeLayeredDraw`),
    not through `Hud.extractHotbarAndDecorations`: the Loader adds photo mode's hide condition to each
    (`addConditionTo`); crosshair and effects layers call the `Hud` methods `HudSuppressMixin` cancels.
  - Late key mappings: Forge adds mod keys to `options.keyMappings` after the Options constructor, so the harness's
    option restore (`OptionsMixin`) has no saved value for them and keeps them as they are.
  - Options: the game's constructor applies the saved graphics preset ("fancy" = render distance 16, chunks never
    finish within the test's wait); `Mcx.initOptions` sets the preset to CUSTOM (1.21.11+), as a fresh Fabric run.
  - After a failed test the game hangs until bgtest's 75 s silence kill (exit=124), and suite.sh retries once.
- **Per version (looked up in each version's jars):**
  - Compiling: ModDevGradle compiles with the Java of the Minecraft version (21 for 1.21.x), where java.lang.foreign
    is a preview: the build files use the build's Java 25 compiler with 21 bytecode there, as Loom does for Fabric.
  - NeoForge HUD: 26.4 `RegisterHudLayersEvent` / `HudLayer.render(GuiGraphicsExtractor)` (no delta); before,
    `RegisterGuiLayersEvent`. NeoForge before 26.1 names its HUD layer methods `render...` (`HudSuppressMixin`).
  - Forge `ModList.isLoaded` static from 26.1 (fmlcore), `ModList.get().isLoaded` before.
  - Breaking particles: NeoForge's `Minecraft.continueAttack` calls its own `addBreakingBlockEffect(pos, direction,
    HitResult)` (the vanilla two-argument one only forwards to it); Forge adds `(BlockPos, BlockHitResult)` which
    ends in the vanilla one. A name-only `@Inject` takes ONE overload, so `TakeLevelMixin` names it with its
    descriptor; the checker now reports any name-only selector on an overloaded method.
  - Forge stop hook: `Minecraft.destroy()` before 26.2 (where Fabric's lifecycle API fires CLIENT_STOPPING too),
    `exitWorldAndClose()` from 26.2.
  - Forge 1.21.11 .. 26.4 all list mixinextras-forge among their own libraries (their Gradle module metadata):
    no jar-in-jar. Forge 1.20.1 (47) has none: `build.forge-legacy.gradle.kts` bundles it.
  - Error windows: every FML loader in use (NeoForge FML 10 .. 13) has `FatalErrorReporting` and
    `ImmediateWindowHandler.displayFatalErrorAndExit` (the agent's targets); every Forge fmlloader (1.21.11 .. 26.4)
    has the `earlyWindowControl` key, and only its early window (off) shows dialogs.
  - Windows from 26.3 (SDL): NeoForge and Forge create the game window through the backend's `createWindow`, so the
    test mixin on `SDL_CreateWindow` applies; the checker checks the test mixins against each loader's game.
- **Checker:** `tools/check_mixins.py <v>-neoforge|-forge` reads that loader's patched game. NeoForge splits the
  vanilla `Hud.extractHotbarAndDecorations` into layers: `HudSuppressMixin` names them there.



### Lowest loader builds and release jars (2026-12-17)
- The metadata's loader range starts at `deps.<loader>_min` (stonecutter.properties.toml), not the line's major
  version: it must be a build this version was compiled and checked against. `-Ppm.loader.<node>=<build>` builds against
  another build (`PM_LOADER=<build>` for `tools/check_mixins.py`, which otherwise reads the toml's build).
- First stable builds (maven-metadata / promotions, read 2026-12-17). NeoForge: 21.11.42, 26.1.2.71, 26.2.0.57,
  26.3.0.76; 26.4 has only -beta builds. Forge builds are betas until x.1.0: 61.1.0, 64.1.0, 65.1.0, 66.1.0; 26.4 has
  only 67.0.x. (Forge recommended: 1.21.11 61.2.4, 26.1.2 64.1.7, 26.2 65.1.9, 26.3 66.1.12; 1.20.1 47.4.28,
  1.21.1 52.1.20.)
- `tools/check_jar.py <jar>...` checks a release jar: one loader's metadata, the mixin list named where that loader
  reads it (Fabric json, NeoForge / Forge `[[mixins]]`, Forge also the manifest's MixinConfigs), every listed mixin
  in the jar, the refmap when named (Forge 1.20.1: SRG names), no test / harness files, and prints the ranges.
  NeoForge jars carry no pack.mcmeta (NeoForge makes one); Forge's need theirs.
- Tried against the first stable build (compile main + tests, then check_mixins with that build's patched game):
  Forge 1.21.11 61.1.0 does NOT compile: `ForgeLayeredDraw.ITEM_HOTBAR` and the other hotbar layer names come with
  61.1.12 ("Split hotbar rendering into components", #10868, Forge changelog); 61.1.12 compiles, 0 problems.
  Forge 26.1.2 64.1.0, 26.2 65.1.0, 26.3 66.1.0, 26.4 67.0.0: compile, 0 problems. NeoForge 21.11.42, 26.1.2.71,
  26.2.0.57, 26.3.0.76: compile, 0 problems. These minimums are checked by compiling and check_mixins only, NOT by
  running the game on them (spot check 2026-12-17: FOCUS on Forge 65.1.0 and NeoForge 26.2.0.57 for 26.2, run with
  `env 'ORG_GRADLE_PROJECT_pm.loader.<node>=<build>'`: same lines and pictures as the reference). Both 26.4
  lines keep the compiled build: only betas exist there. A test run against a lower build: `env 'ORG_GRADLE_PROJECT_pm.loader.<node>=<build>'
  bash tools/suite.sh <node> ...` (Gradle takes project properties from such variables; the harness is unchanged).
- check_mixins loads only the patched jar of the build in use: ModDevGradle keeps the jars of every build it was
  pointed at in `build/moddev/artifacts`, and mixing them hid which build was checked.

### Forge game facts found in the 26.2 test runs (2026-12-17)
- **Camera roll:** Forge's GameRenderer sets the camera rotation a second time from `ViewportEvent.ComputeCameraAngles`
  (`mainCamera.setRotation(yaw, pitch, event.getRoll())`; `renderLevel` up to 26.2, `update` and `extractCamera` from
  26.3), and that roll starts at 0, so the world dropped the floating camera's roll while the mod's own passes kept it
  (SCENE: white floor through the backdrop). `ForgeCameraRollMixin` adds FreeCam's roll to that argument. Forge 47
  (1.20.1) rolls by the pose stack (`mulPose(ZP(roll))`) and calls `setAnglesInternal(yaw, pitch)`: the mixin is left
  out there (build.forge-legacy), roll on 1.20.1 not checked.
- **MP (the test's dedicated server in the client's process) on Forge and NeoForge, 2026-12-17:**
  - EULA: the server's Main stops without `eula=true` in `eula.txt`. James accepted the EULA for these local test
    servers (2026-12-17): the harness writes the file into the test run folder right before the server starts
    (`WorldBuilderImpl.startServer`); Fabric's runs get it from Loom (`eula = true`). Never in the released mod.
  - Both loaders' server Main calls `ServerModLoader.load` (NeoForge `load(Z)V`, 21.1 `load()V`; Forge `load()V`),
    which loads every mod a second time in the client's process; NeoForge fails ("Cannot register new entries to
    DeferredRegister after RegisterEvent has been fired"). `MainMixin` skips that call: the client's mods serve.
  - NeoForge's client applies the server's registry ids to `BuiltInRegistries` on joining
    (`ClientPayloadHandler.handle(FrozenRegistrySyncCompletedPayload)` -> `RegistryManager.applySnapshot`: unfreeze,
    clear, register again). In one process those are the server's registries too, so the server's block tags were
    gone when it sent them, and the client failed on "Missing tag: 'minecraft:infiniburn_overworld'".
    `NeoRegistrySyncMixin` (@Pseudo, so absent classes on Fabric / Forge are no problem) skips it while the test
    server runs. A server in its own process was not needed.
  - The server listens on 127.0.0.1 on a free port: the MP test passes `server-ip` / `server-port` to
    `createServer(Properties)` (Fabric API's runner takes them too; before, it listened on *:25565), and the harness
    sets the same defaults. A fixed 25565 once failed with "Address already in use" (the previous test game's server
    still closing).
  - netty's "Could not initialize class io.netty.channel.kqueue.Native" in Forge's log is a log appender failing on
    netty's macOS-transport probe: harmless.
- **Run-to-run variation, also on Fabric with the same code (not Forge's doing):** auto exposure settles at [1/3] or
  [1/4] (one step per meter reading, readings every 12 frames, so frame timing decides); the 2_f22 photo's brightness;
  GEAR once took a 4 s photo (Forge) where the base has 1 s: a rerun with the meter logged gave the same readings and
  steps on Forge and Fabric and a 1 s photo; TAKE zombie rows / stand-ins (515 / 529, 4 / 5) and SWING rows (37 / 72)
  differ between the two Fabric bases as well.
- **Old nodes from multiversion:** OutlineDepthMixin's pre-1.21.5 branch names the outline lambda `lambda$static$0`
  on NeoForge / Forge (`method_34844` is Fabric's intermediary; Forge 47's refmap turns it into SRG `m_285705_`).
  Forge 1.21.11 makes its window through FML's `ImmediateWindowHandler.setupMinecraftWindow` like Forge 47, so
  BackgroundWindowMixin's hand-off branch covers forge < 26.1.
- **NeoForge's GL validation breaks Iris in dev runs (26.2):** `GlRenderPass.VALIDATION` is
  `SharedConstants.IS_RUNNING_IN_IDE && !Boolean.getBoolean("neoforge.disableGlValidation")`, and NeoForge sets
  IS_RUNNING_IN_IDE in dev runs (Fabric does not; players' installs never have it). validateDraw loops over 16
  vertex-binding slots, and Iris pipelines have 1: ArrayIndexOutOfBounds in GlCommandEncoder.validateDraw from Iris'
  HandRenderer. The real draw path loops over the array's length and is fine. build.neoforge.gradle.kts sets
  `neoforge.disableGlValidation=true` for the clientGameTest run only when an iris jar is in its mods folder.
- **NeoForge 21.8 .. 21.11 wrap GPU objects (Blaze3D validation layer):** `enableB3DValidationLayer` in NeoForge's
  client config, default `!isProduction` (on in dev runs; a switch for players). The main color texture is then a
  `ValidationGpuTexture`, so `instanceof GlTexture` failed in TileBlit.id: no tiles (a 2x photo silently became one
  frame; TILT's own check still passed, one frame against one frame), and shader-pack depth / VideoGrab were off too.
  TileBlit.id unwraps `getRealTexture()`. Not in NeoForge 21.1 / 21.4 or 26.x. suite.sh prints WRONG when
  tiles_plain_tiled is not "2x2 tiles". Forge 1.21.11 has no such wrapper (2x2 tiles, difference 0.00).
- **NeoForge 26.3 / 26.4 show the window themselves:** NeoForge patches Window.createWindow to create the SDL window
  hidden (through `backend.createWindow`) and shows it at the early-screen handoff, with two `SDL_ShowWindow` calls in
  `EarlyWindowHandoff.completeWindowHandoff` (read in 26.3.0.119, 26.4.0.34-beta). The vanilla-path hooks did not
  cover that: the run guard caught a visible window on 26.3 and ended the game. NeoWindowHandoffMixin (test only,
  @Pseudo, require 2) skips both calls; a miss crashes at class load, before the show. Forge 26.3 has no
  SDL_ShowWindow in its sources (vanilla path, covered).

### Test status, NeoForge / Forge 1.21.11 .. 26.4 (end of 2026-12-17)
Parts: FOCUS TAKE FB REPLAY TIME SCENE LOOK GEAR MP SWING full TILT, compared with `_scratch/base_26.2_ae`
(tools/compare.py; TILT also in shooting order with `_scratch/ordercmp.py`; flat pictures with `_scratch/flatcheck.py`).
- **All 12 pass:** 1.21.11 NeoForge and Forge, 26.1.2 NeoForge and Forge, 26.2 NeoForge and Forge, 26.3 NeoForge and
  Forge, 26.4 NeoForge. The 1.21.11 NeoForge TILT pass is from after the validation-layer fix (89d1288); 26.3 NeoForge
  MP from after the white-list fix (71db3d6). Runs before 1d66b11 (`--offlineDeveloperMode`) and ef67d3c (shutter
  labels) were not repeated: those change no test result.
- **26.4 Forge: FOCUS TAKE FB REPLAY TIME SCENE ran (exit 0, not yet compared); LOOK was the last run; GEAR MP SWING
  full TILT open.**
- **Shaders (Iris + Sodium, NeoForge):** 26.2 FOCUS + SCENE ran on 2026-12-17 07:47, BEFORE the auto exposure fix
  reached this branch: shader-pack depth line and focus 4.17 / 25.80 right, exposure differs from
  `base_26.2_iris_ae` (1/1 vs 1.6"): rerun needed. Open: FOCUS SCENE full on NeoForge 1.21.11, 26.1.2, 26.2, 26.3
  (Iris jars in `_scratch/pm_iris/<v>-neoforge`; 26.4 has Sodium only, no Iris). Forge has no Iris build.
- **Not run:** Forge 1.20.1 / 1.21.1 and NeoForge 1.21.1 builds from mv-old here; minimum loader builds checked by
  compiling + check_mixins, with FOCUS on 26.2 only (Forge 65.1.0, NeoForge 26.2.0.57).
- Known run-to-run variation, not faults: auto exposure step timing (Forge TIME's time_window once at 1.6" vs 1/2 on
  26.1.2 and 1.21.11, both reruns clean), zombie path / burning, TNT knockback in TAKE (replay always equals the
  recording), LOOK mob random states, SWING animation frame, SCENE / full camera-placement leftovers. Since ef67d3c
  shutters 0.4 .. 0.8 s read 0.4" .. 0.8" where base_26.2_ae says 1/2: the same.
- 26.3 changed the server default `white-list` to true: the test server sets it false (71db3d6).

### NeoForge 1.21.1 and Forge 1.20.1 (mv-old, 2026-12-17)
- **NeoForge 21.1.268 / FML 4.0.45:** no ClientStoppingEvent (ForgeStopMixin at the head of Minecraft.destroy, as on
  Forge); key categories are names in each mapping before 1.21.9; HUD parts are VanillaGuiLayers method handles in
  Gui's constructor (HudSuppressMixin's list for `neoforge && <1.21.11`); server Main.main declared to throw (harness).
- **Window in test runs, NeoForge 21.1 and Forge 47:** Window.<init> does not call glfwCreateWindow; it hands the
  creation to FML's `ImmediateWindowHandler.setupMinecraftWindow` (early window off: the loader's NoVizFallback makes
  it). BackgroundWindowMixin wraps that call and sets the hints first (Forge 47: glfwSetWindowPos after, GLFW 3.3).
- **Early window off, checked in bytecode:** FML 4.0.45 and Forge 47.4.29 fmlloader: `earlyWindowControl = false` in
  `config/fml.toml` -> DummyProvider. Message boxes (tinyfd / JOptionPane / MessageBoxW): Forge 47 only in
  fmlearlydisplay's DisplayWindow (not loaded then); none in the patched Forge 1.20.1 game jar; none in FML 4 / NeoForge 21.1.
- **Forge 1.20.1 build (ModDevGradle legacyforge):** needs a Java 17 install Gradle can find (machine-local
  `GRADLE_USER_HOME/gradle.properties`: `org.gradle.java.installations.paths` with
  `E:/Claude/shared-tools/jdk/jdk-17.0.21.1+2`). Compiled by Java 25 at Java 17 bytecode (java.lang.foreign); skipped
  mixins are left out of the compile (Mixin's annotation processor reads every @Mixin); MixinExtras on the gametest
  classpath; check_mixins.py reads `build/moddev/artifacts/forge-<mc>-*.jar`.
- **Forge 47 HUD:** drawn by ForgeGui's overlays (Gui.render is not called): Loader cancels RenderGuiEvent.Pre during a
  big photo and RenderGuiOverlayEvent.Pre for the vanilla parts Fabric hides; HudSuppressMixin is skipped there.
  Mod-loading events on `FMLJavaModLoadingContext.get().getModEventBus()` (no-argument mod constructors).
- **MP on Forge / NeoForge:** James agreed to eula=true for the local test servers (test run folders only); MP passes on
  1.21.1 NeoForge and 1.20.1 Forge, recording counts equal to base_26.2_steady ([4, 0, 0, 13, 0, 0, 1, ...]).
- **Forge 47 runs with SRG names in a real install; its refmap has no lambdas.** OutlineDepthMixin named the lambda
  `lambda$static$0` (the dev name): the release jar crashed at start. Forge before 1.20.2 lists both names
  (`m_285705_`, read from the installed client-srg jar). check_mixins accepts an `m_NNNN_` name listed beside a
  Mojang one. Which loaders run SRG names in production (from the production universal jars' bytecode): Forge 1.20.1
  yes (2087 SRG names); NeoForge 20.4 .. 26.4 no (0); Forge 26.x no. Forge 1.21.4 .. 1.21.11: only the userdev's
  `universal-srg` is cached, which points to a Mojang-named production jar: NOT proven in a real install.
- **Oculus + Embeddium on Forge 1.20.1 (Complementary):** FOCUS, SCENE, LOOK, full: pictures equal to 1.21.1 Fabric
  with Iris (mean difference 0 in every part). Oculus / Embeddium have SRG names: bgtest copies them to
  `run/clientGameTest/mods_srg`, the build remaps each with a RemapJar task (createRemappingConfiguration refuses
  file dependencies); Oculus reads `config/oculus.properties`. The release jar needs pack.mcmeta (pack_format 15) and
  `MixinConfigs` in its manifest (Forge 47 reads mixin configs only from there).
- **Before 1.20.3, frame step:** the tick-rate stand-in (legacy/TickRateManager) decides once a tick whether the world
  runs (as the game's runGameElements), at ClientLevel.tickEntities on the client (Minecraft.tick calls it once a tick
  while not paused, before ClientLevel.tick) and at the head of tickServer. TIME: 466 -> 467 -> 468 -> 468. FB's
  "released: +1 in 20 ticks" is the client clock catching up with the server's (server 371 -> 371, client 370 -> 371).
- **Studio gear before 1.20.5:** an animal's armor slot is CHEST, whose type is the people's armor type: "animal" is
  decided by the renderer (no HumanoidArmorLayer), so a cow gets no Chest row.
- **st6_night_rain (1.21.1 and older):** dark shadow ovals = the game: before 1.21.2 the client computes skyDarken only
  when the level is made (ClientLevel's constructor), and entity shadows use it, so a world loaded by day keeps day
  shadows at night. The warmer, less blue night is the version's light map: the same without photo mode's point light
  (actors 6.6 / 6.5 / 22.1 against 6.4 / 6.4 / 21.6 with it).

## Release-jar smoke test (tools/prodtest.sh, 2026-12-17)
- `bash tools/prodtest.sh <version-loader>` starts the RELEASE jar in a real install under `_scratch/prod/<v>`: only
  our jar in mods (plus Fabric API), an offline user, quick play into a copy of the dev test world (`PM_WORLD`), the
  launcher's class path from the installer's version json (`tools/prodlaunch.py`; vanilla files and libraries from
  the Gradle cache; anything fetched is listed in `fetched.txt`), the shared lock, the window guard, the quiet end.
- Installs: Forge / NeoForge by their own installers (`--installClient` / `--install-client`, headless; James's OK
  2026-12-17 for Forge 1.20.1 and 26.2, NeoForge 1.21.1 and 26.2 only); Fabric made from the Gradle cache by
  `tools/prodfabric.py` (no installer). A version that inherits runs the game jar as `versions/<id>/<id>.jar`
  (Forge's ignoreList names that file).
- The test agent (`src/testagent`, args `hide,drive`): `hide` rewrites GLFW (windows hidden, unfocused, at -20000;
  show / focus / attention / iconify / restore / maximize do nothing) and LWJGL's tinyfd dialogs (answer at once);
  no-op methods get a whole new body (a return in front of the old one fails verification); a failed rewrite ends the
  JVM (98). Checked by verifying and initialising the rewritten classes of LWJGL 3.3.1 .. 3.4.1 in a plain JVM.
  `drive` reaches photo mode's classes by reflection (Loader.tickStart callback; on Forge / NeoForge the mod's module
  is opened to the agent): world, FilterSession.enter, FreeCam.goTo, the focus distance against where the + mark's ray
  meets the world's floor (within 5 %), PhotoCapture.request, the saved file. Fabric before 26.1 is looked at by
  intermediary class names (class_638 ClientLevel, class_746 LocalPlayer, class_442 TitleScreen).
- Quick play skips the title screen: "reached a world" stands for it.

### NeoForge and Forge for 1.21.10, 1.21.8, 1.21.4, 1.20.6, 1.20.4 (mv-between, 2026-12-17)
- **Builds (newest on maven, 2026-12-17; also each `_min`):** NeoForge 21.10.64, 21.8.57, 21.4.161, 20.6.144, 20.4.253;
  Forge 60.1.18, 58.1.26, 54.1.22 (no Forge for 1.20.4 / 1.20.6 in our list). FML loader: NeoForge 20.4 = 2.0.17,
  20.6 = 3.0.45, 21.4 = 6.0.18, 21.8 = 9.0.18, 21.10 = 10.0.32. All compile (main + tests), check_mixins 0.
- **Forge pack.mcmeta:** 1.21.4 resource 46 / data 61, 1.21.8 64 / 81, 1.21.10 69 / 88 (SharedConstants);
  `min_format` / `max_format` from 1.21.9, before that `pack_format` + `supported_formats` (build.forge.gradle.kts).
- **Forge event buses (read):** 54 = EventBus 6, `FMLJavaModLoadingContext.get().getModEventBus()` as Forge 47;
  58 = EventBus 7 with a bus group (`getModBusGroup()`, `IModBusEvent.getBus(group, X.class)`,
  `AddGuiOverlayLayersEvent.getBus(group)`); 60 = static `X.BUS`. Forge 54 / 58 draw the hotbar layer through
  `Gui.renderHotbarAndDecorations` (HudSuppressMixin's list cancels it); Forge 60 splits it into its own sub-layers
  (Loader adds conditions to them). Forge 54 / 58 do not come with MixinExtras (their library lists), 60 has 0.5.3:
  `deps.mixinextras = "0.5.3"` puts it into our jar (jarJar must be registered before the dependencies that use it).
  Forge's camera-roll call (`GameRenderer.renderLevel` -> `Camera.setRotation(FFF)`, ForgeCameraRollMixin) is there in
  54, 58 and 60.
- **Windows in test runs:** Forge 54 / 58 / 60 / 61 hand the window to `ImmediateWindowHandler.setupMinecraftWindow`
  (BackgroundWindowMixin's Forge branch now covers all Forge before 26.1, so 1.21.11-forge too); NeoForge 20.4 .. 21.4
  do the same through FML (NoVizFallback with the early window off; 20.4's read: glfwCreateWindow with the hints set
  before), NeoForge 21.8 / 21.10 call glfwCreateWindow in Window.<init> as 1.21.11. NeoForge 20.4 / 20.6 (GLFW before
  3.4): the window is moved off-screen after it is made. `earlyWindowControl` is in every FML from 2.0.17 to 13.0.0
  and in Forge 54 / 58 / 60's defaultfmlconfig. Message boxes in the loaders' jars: only the early displays'
  DisplayWindow (not loaded with the early window off) and FML 10's `net/neoforged/fml/startup/FatalErrorReporting`
  (21.10; NoDialogs already shuts it); FML 2 .. 9 have none.
- **NeoForge 20.4 (read):** `@Mod` has no `dist` (20.5); `TickEvent.ClientTickEvent` with START / END phases; Forge
  47's overlays (`RegisterGuiOverlaysEvent`, `RenderGuiEvent.Pre`, `RenderGuiOverlayEvent.Pre`, `VanillaGuiOverlay`;
  ExtendedGui draws them, Gui.render is not called); HudSuppressMixin uses Fabric's pre-1.20.5 list but its Gui has a
  second `renderSelectedItemName(GuiGraphics, int)`, so both are named with descriptors; FML 2 reads
  `META-INF/mods.toml` (same keys, `[[mixins]]` and `type`): the build renames neoforge.mods.toml for it.
- **NeoForge HUD lists:** 20.6 .. 21.4 have 21.1's layer methods (`maybeRender*`), 21.8 and 21.10 have 21.11's.

### mv-old, 2026-12-17 afternoon (1.20.1 Fabric / Forge, 1.21.1 NeoForge)
- **1.20.1 chunks drawn late:** 1.20.1's LevelRenderer has no `onChunkLoaded` (1.20.2 added it), so chunks arriving
  while a floating camera stays put were not drawn (LOOK's riding pictures sky only). LegacyClientLevelTickMixin's
  rebuild-on-arrival now covers everything before 1.20.2 (Forge refmap: m_171649_). Fixed on both loaders.
- **Fabric 1.20.1 test runs keep LWJGL 3.3.1:** Loom 1.20.2 swaps in LWJGL 3.3.2 when Gradle's Java is 19+; Sodium
  0.5.13 then shows its native "Unsupported LWJGL" box (it showed once on James's screen, 13:09). Fix:
  `fabric.loom.runtimeJavaCompatibilityVersion = 17` for 1.20 .. 1.20.1, and the test agent in Fabric runs too (it
  answers Sodium's / Embeddium's MessageBox at once). suite.sh stops its list at an exit=99.
- **prodtest:** a 2 s video export after the photo is part of PASS; the agent comes from `:1.20.1-forge:pmAgentJar`;
  tinyfd's `Global` getters are left alone (26.x reads tinyfd_version through them); a child version json's libraries
  replace the parent's of the same name (Forge 1.21.4: two failureaccess); no ASM in the fat agent on Fabric (Knot
  refuses duplicates). All six targets pass (1.20.1-forge, 1.21.1-neoforge, 1.21.4-forge, 26.2 fabric / neoforge / forge).
- **Forge 1.21.4 runs with Mojang names in production** (installed client jar: 0 SRG names), as NeoForge.
- **Native access:** NeoForge 26.2 / 1.21.1 and Forge 1.21.4 print the JVM's "restricted method ... use
  --enable-native-access" warning for our module (Forge 26.2 also for its own LWJGL); the loaders read no
  Enable-Native-Access from mods, so a mod can't silence it. Fabric 26.2 prints none. Harmless today.
- **1.21.4 logs "Failed to parse post chain"** for `photomode:post_effect/*.json` (mv-between's area, fixed there by
  moving them to pm_post_effect).
- **Open, test only: MP on Forge 1.20.1 hangs at login now and then** (today: pass, fail, fail, fail, pass on the same
  code; Java 17 and 21 both). The client connects, then nothing moves until the client's 30 s read timeout. The
  test's server runs inside the client's process, which a release player never does. Cause not found.
- **State at the end of 2026-12-17 (mv-old, HEAD after ca8cd36 + e4990c8):**
  - 1.20.1 Fabric: all 13 parts + Iris FOCUS SCENE full pass on current code; compared with base_26.2_ae, pictures looked at.
  - 1.20.1 Forge: all 13 parts + Oculus FOCUS SCENE full pass on current code (MP on its 4th try, see the flake).
  - 1.21.1 Fabric: all 13 parts + Iris FOCUS SCENE full pass.
  - 1.21.1 NeoForge: FOCUS SCENE full TAKE FB REPLAY + Iris FOCUS SCENE full pass on current code. LOOK TIME GEAR
    SWING TILT MP passed only this morning (before e4990c8 / the merges): rerun them. EXPO never run on NeoForge 1.21.1.
    Next: `bash tools/suite.sh 1.21.1-neoforge LOOK TIME MP SWING TILT GEAR EXPO`, then compare with base_26.2_ae.
  - prodtest (release jars, real installs): 1.20.1-forge, 1.21.1-neoforge, 1.21.4-forge, 26.2 fabric / neoforge / forge pass.
- **Iris on 1.21.1 NeoForge:** FOCUS day_7 / day_9 (dawn, 3 ticks after a jump from night) are much darker than
  base / Fabric (white there); game day tick and shader clock equal. Likely the pack easing its light over frames
  (timing); NOT proven.
### mv-between: test state at the wrap-up (2026-12-17 18:10, code 32cf8c2 + merges)
Compared with tools/compare.py against base_26.2_ae / base_26.2_iris_ae and the pictures looked at. "Current" = run
after the probe fix 32cf8c2 (15:11) where it matters (1.21.5 .. 1.21.9 only), after the edges merge for Iris.
- **1.21.8-fabric:** plain FOCUS (17:44) numbers right (4.17 / 25.80) but it hit the sky-light flake (dark pictures,
  rerun); TAKE (17:55) matches except 35 particles instead of 469 (1.21.4 has 35 too: version) and 64.6 instead of
  119 game ticks a second at 12x (1.21.4 / 1.21.10 reach 118: rerun before judging); FB (18:03) numbers right,
  pictures within 16. OPEN on current code: REPLAY TIME SCENE LOOK GEAR MP SWING TILT full, FOCUS again. FLAT (15:07)
  0 of 150 flat. Iris FOCUS SCENE LOOK full TILT (12:26 .. 12:48) match but were run before 32cf8c2: rerun FOCUS SCENE.
- **1.21.10-fabric:** all 12 plain parts and Iris FOCUS SCENE LOOK full TILT match (not touched by 32cf8c2).
- **1.21.4-fabric:** all 12 plain parts match; Iris FOCUS (17:46) and SCENE (18:05) match; Iris LOOK / full are from
  05:45 (before the pm_post_effect move and the exposure fix): rerun.
- **NeoForge:** 1.21.10 all parts done (10:11 .. 10:37), TILT to rerun for the 2x2 tiles; 1.21.8 only FOCUS / TILT,
  before 32cf8c2: all parts open; 1.21.4, 1.20.6, 1.20.4 all parts done and matching. MP on NeoForge / Forge: not
  tested (EULA).
- **Forge 1.21.10 / 1.21.8 / 1.21.4:** compile, check_mixins 0, but no successful run on current code (the FOCUS runs
  of 10:11 / 12:06 / 10:15 came before the launcher fix 2ce03d0): all parts open.
- **Fabric 1.20.6 / 1.20.4:** all parts ran 04:37 .. 08:04 (before the sky-light wait, pm_post_effect and the later
  merges); rerun all (1.20.4 with Java 17).
- **Flake still open:** the test world's sky light sometimes never reaches the floor and wall (600-tick wait does not
  help when it happens; 2 of the last ~6 runs today). The run notes "the sky light never reached the floor and the
  wall": such a run is NOT a pass, rerun it. Cause not found (light engine on blocks made by /fill at y 199..212).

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
  - 1.21.10: the same method (it came in 1.21.10; 1.21.8 and 1.21.4 do not have it)
  - 1.21.2 .. 1.21.9: `GameRenderer.renderLevel`, `getProjectionMatrix(F)` ordinal 1 (ModifyExpressionValue): the
    second call is the culling projection, handed to `LevelRenderer.prepareCullFrustum` (read in 1.21.4 and 1.21.8;
    ordinal 0 is the drawn one, where Lens.shift and the tile matrix go)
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

## 26.4: the sky below the horizon (2026-12-17) - the game's own change, not a fault
26.4 fades what lies below the horizon (SkyRenderer.renderSkyOccluder). FOCUS's day_0 / day_3 look east at tick 12000, so
the white square in 26.2's pictures is the rising MOON just under the horizon: 26.4 hides it. Checked with photo mode
closed on 26.2 and 26.4 (looking west and east, ticks 11000 .. 12300 and 23000): the moon is faded in the game's own
picture; the setting sun shows on both, also with photo mode open.
