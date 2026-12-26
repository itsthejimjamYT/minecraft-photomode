# Minecraft Photomode

Goal (James, 2026-12-09): bring the features built for the PC photomode (`E:\Claude\Tools\photomode-universal`, itself
grown from the Zelda mod, whose UI was based on James's Minecraft camera mod) back into Minecraft: real lens blur, the
Editor / recipes / LUTs, lights, weather, photos, tiled photos, video, posing. **No camera movement** (Flashback covers
that). Two versions wanted: one **client side** that works on every server, and one with **everything built in** (server
side, "unless we can get it working entirely as client side"). Wish: Fabric, Forge, NeoForge ... on all popular releases.

## Multi-version work: handoff (2026-12-17, 03:40, work going on)
- **Rule (James): push nothing until James has tested and calls it complete** (push address of origin is blocked on purpose).
  Wanted: every popular Minecraft version, Fabric + NeoForge + Forge, with and without shaders, all compared with 26.2.
- **exit=0 is not a pass:** compare lines and pictures (`tools/compare.py`, `PM_BASE=E:/Claude/Minecraft/_scratch/` +
  `base_26.2_steady` without shaders, `base_26.2_iris_steady` with). Focus must read 4.17 (near) / 25.80 (wall).
- Tests: `bash tools/suite.sh <v>-<loader> [iris] <parts>`; parts FOCUS TAKE FB REPLAY TIME SCENE LOOK GEAR MP SWING TILT
  full; `PM_GFX=vulkan`; `PM_HARNESS=1` = our own test client (always on NeoForge, Forge, Fabric before 1.21.4);
  `PM_IRISDIR` = another set of shader mods. One game at a time (`_scratch/game.lock`), a game silent for 75 s is ended.
- **Passed and compared on Fabric (this branch):** 26.2, 26.3, 26.4, 26.1.2, 1.21.11 without shaders (before tilt-shift and
  the exposure fix; final rerun due); Iris FOCUS SCENE LOOK full on 26.4, 26.3, 26.2, 26.1.2 (1.21.11 before the depth fix);
  26.2 also with the newer Iris 1.11.4 (FOCUS SCENE); Vulkan on 26.4, 26.3, 26.2 (full FB TAKE SCENE LOOK; TILT on 26.3 /
  26.4; FOCUS on 26.4 / 26.2); TILT on all five, with Iris on 26.2 and 26.3.
- **Bugs found on the way, all also in James's installed build (9c8a782):** auto exposure swung between two shutters
  (229519b); newer Iris (1.11.4+ on 26.2, 1.12) keeps the game's reversed depth, so focus / blur / backdrop break when Iris is
  updated (2e7e641); with Realistic Exposure off auto exposure ran to a 30 s shutter (afdc968); before 26.1 a shifted
  time of day leaked into the clock (ClockTickMixin, on mv-old).
- Sodium 0.9.4 refuses Iris <= 1.11.4 (its own "breaks" entry): use Sodium 0.9.2 with those.
- 26.2 on Vulkan: the device was lost at a window jump to 4K, also with photo mode never opened; Fabric's test API only
  pretends the new size. With `PM_HARNESS=1` (real resize) 120 jumps and the full part pass.
- 26.4: Vulkan by default; no sun right at sunset = the game's own new horizon cover.
- Work copies in `E:\Claude\Minecraft\_wt` (agents, brief `_scratch/brief.md`): `old` mv-old (Fabric 1.21.1 done without
  shaders; its TILT rerun and Iris, then 1.20.1 Fabric + Forge), `neoforge` mv-neoforge (NeoForge 26.2 done but MP; Forge
  26.2 starts; then 26.1.2, 1.21.11, 26.3, 26.4), `between` mv-between (Fabric 1.21.10 nearly done, 1.21.8, 1.21.4, 1.20.6,
  1.20.4), `legacy` mv-legacy (Fabric 1.19.2, 1.18.2, just begun), `test` (queues, detached), `tilt` (merged, free).
- **Installed in James's profile 2026-12-17:** cd5a96e (tilt-shift, exposure, shader depth and blur distance fixes); the one before: `_scratch/installed-backup/photomode-0.1.0_9c8a782.jar`.
- Blur distance (cd5a96e): TILT 30/30 on 26.2 and 1.21.11, 29/29 on 26.2 with Iris. mv-neoforge merged (e.g. Loader.java), not yet rerun in the game on Fabric.
- **James's OK, 2026-12-17 ("yeah go ahead"):** eula=true for the local test servers (test run folders only, never in the mod); the official Forge 1.20.1 / 26.2 and NeoForge 1.21.1 / 26.2 installers for the release-jar test in `_scratch/prod`. Nothing more.
- **Dev runs hide release faults:** the Forge 1.20.1 jar named no mixin list in its manifest (would have done nothing); run `tools/check_jar.py` on every release jar. All 24 pass on the merge of ad5daa9.
- Merged here 2026-12-17: mv-neoforge, mv-between, mv-old (one source, 24 builds). Forge 26.2 passes all but MP; results per version are in the work copies' `build/suite*`.
- **James wants a public release** (2026-12-17), "widely available".
- Next: review + merge those branches here, rerun every version x loader x shaders on the merged code, NeoForge / Forge for
  the versions before 1.21.11, `collect` the jars, then James tests.

## CORRECTION (James, 2026-12-11, after first trying the jar in his profile)
"this just seems like its my old screenshot mod? we should be using the same photomode stuff as my zelda mod. ui and
all ... isnt put me in freecam mode, missing most options, no studio/posing". So:
- **Free camera IS wanted** (opening photo mode puts him in a free camera). The "No camera movement (Flashback covers
  that)" line in the goal below is superseded.
- **Same UI and options as the Zelda photo mode** (its tabs, rows and layout), not the old screenshot mod's panel.
- **Studio / posing is expected.**
- What exists on 2026-12-11 is only: the old screenshot mod renamed + a Lights tab. Everything in "To bring over" is
  still not started. Order of the work not agreed yet (asked him).

## The Zelda photo mode in Minecraft: state 2026-12-11 evening
Reference = `docs\zelda-ui-spec.md` (1692 lines, made 2026-12-11 by a read-only agent from
`E:\Claude\Mods\zelda-oot-photomode` at 5a18b69: keys, free camera constants, every tab / cell / label / value list,
layout, colours, input; file:line refs into that repo). **Copy from it, not from memory.** The old panel already had the
Zelda strip's sizes and colours (the Zelda menu was modelled on James's Minecraft camera mod).
- **Free camera: BUILT, VERIFIED in the background test (game's own renderer).** `FreeCam.java` + `FreeCamCameraMixin`
  (camera placed after `Camera.alignWithEntity`, so culling follows), `FreeCamInputMixin` (player gets no movement),
  `KeyStateMixin`. Opens floating; W/S/A/D, E/Space up, Q/Shift down, Ctrl x4, Alt x0.2, Z/C roll, V level, Alt+wheel
  flight speed, Ctrl+wheel look sensitivity, F4 float on/off, X freeze time (single player: `tick freeze` of the built-in
  server). Measured: W for 1 s = 3.99 blocks, Ctrl+D = 15.98, C for 1 s = roll 30, V = 0, the player moved 0.000; photos
  from above / rolled / from behind the wall show everything drawn and the player's body. While the camera floats every
  game key binding is dropped each tick (`KeyMapping.releaseAll`). The body is drawn only once the camera is 0.75
  block from the eyes (it starts inside the head). Different from Zelda on purpose: mouse look uses Minecraft's own
  sensitivity. NOT built: Camera Collision (cell left out), gamepad. NOT tried: with Iris, on a server, mouse look
  by real mouse movement (the test window never holds the mouse).
- **Menu strip: REBUILT to the Zelda layout, VERIFIED by real clicks / wheel / keys in the test** (still the class
  `SettingsPanelScreen`): tabs CAMERA, RECIPES, SHOT, LIGHTS, DISPLAY, ADVANCED SETTINGS; shutter button in the
  centre (30 px gap each side), 8 cells a page with a 28 px page block at each end, bar buttons RESET ALL / RESET PAGE
  / HIDE PHOTOMODE <key> (left out where the bar is too narrow), a 2-option cell flips on click, middle click = default,
  Page Up / Down = tab, wheel over the picture = zoom, right button held = look, cells shrink text to fit.
  Camera tab cells as Zelda's: Shooting Mode, Focal Length (the 21 stops 14..600 mm, default 50; horizontal FOV of a
  36 mm sensor), Aperture, Shutter Speed, ISO, Exposure Comp. (now -5..+5), White Balance, Realistic Exposure (default
  Off = brightness follows Exposure Comp. only; this is also why night is no longer black at base settings), ND Filter,
  Focus (AF Point / fixed distances), Depth of Field, Camera Range, Freeze When Opened.
- **Keys now as Zelda's:** **P camera (James 2026-12-11: F10 is smooth camera in Minecraft)**,
  Tab menu, F focus, **F8 photo (a left click no longer takes one)**, X freeze, F4 float, **H Clean View** (Zelda has P there; H is Claude's pick, told to James).
- **2026-12-11 night (James: "youre still entirely using the ui from minecraft. no windows open for lights, not seeing
  any scene building stuff. fps drops"; "it should look and act EXACTLY like our zelda mod"). Built, background-tested
  with the game's own renderer AND with Iris + Alpha Piscium (`bgtest.sh iris`, same checks pass; characters get
  the pack's shadows, lights show); NOT yet tried by James:**
  - **Own drawing layer `Ui.java`:** the menu no longer uses Minecraft's GUI scale or font. Units = Zelda's 960x540
    canvas (g = max(0.75, window height / 540 x UI Size)), font = Windows `segoeui.ttf` baked with AWT into an atlas
    (falls back to the game font if that fails), text 11.25 units, spec colours. `SettingsPanelScreen` (strip, tab bar,
    lists, shutter) and `SettingsOverlay` (bars, grid, focus mark, meter, readout / hint lines, notices 2.5 s) draw
    with it. Mouse positions go through `Ui.fromGui`; test hooks return GUI pixels (`testPoint`, `#LABEL` = a
    side-window row). Arrow keys / Enter work on the strip and in side windows; UI Size cell on Display.
  - **`SideWindow.java`** = the Zelda side window (spec 6.1 / 6.2): title bar, `< CAMERA`, fold, resize, rows (choice,
    slider, hue / saturation / temperature bars, button, two buttons, checkbox, heading), drop-down lists, wheel,
    double / middle click reset, Shift fine. Used by LIGHTING, STUDIO / character page, TIME / WEATHER, and the old
    Custom recipe controls (shown as a window while a Custom slot is the recipe).
  - **Lights (spec 6.3 - 6.5): `Lights.java` rewritten.** Up to 6 spots, added by the focus-point subject (L key, the
    ADD LIGHT row or strip cell), picked and dragged in the picture (fixture = free, X / Y / Z arrows, yellow dot aims),
    wheel while held, K snap to camera, Delete, Ctrl+Z / Y (50 steps), the 23 LIGHTING rows and the strip cells. Drawn
    by this mod's own `lights.glsl` (MIT, nothing pasted from photomode): 6 lights, half strength at RANGE and gone at
    4x, cone inner = outer x (1 - 0.9 x edge), Softness wraps the light round the surface, Highlights, Scene Darken.
    ESTIMATE (design values, Zelda's maths was not in the spec): wrap = 0.5 x softness, highlight power 24 x 0.12,
    power gain 1. Test: ADD LIGHT row -> 1 light; a 60-unit drag moved it 60.0 units on screen; Ctrl+Z put it back
    (0.000); L -> 2; Delete -> 1; light lands at uv 0.2244, 0.3714 (expected 0.2236, 0.3717). Closing photo mode
    deletes the lights (spec 1.4). B = blur off in the live view while placing lights.
  - **Studio (spec 6.6 - 6.9): `Studio.java`, Minecraft's own characters.** Add Yourself (a `RemotePlayer` copy with
    your skin and gear) or any living mob from the game's registry (Category: Main Characters / NPCs / Monsters /
    Animals, Quick Jump); placed by the focus point on the ground facing the camera; drag = move along the floor,
    Shift = turn, Ctrl = height; character page with POSITION X / Y, HEIGHT, ROTATE Z, LOOK AT CAMERA (Off / Head),
    Joint Editor (joints = the named parts of the game's model: Head, Body, shoulders, hips for people; a cow's legs
    ...; ROTATE / MOVE X Y Z sliders, drag a joint dot to turn it, G / R / H), RESET, REMOVE, undo. The characters are
    client-only entities (ids from -7,100,000 down) that exist only while photo mode is up: nothing is sent to a
    server and nothing is saved. Hooks: `StudioTagMixin` (LivingEntityRenderer.extractRenderState / submit),
    `StudioPoseMixin` (ModelFeatureRenderer.prepareModel), `ModelPartAccessor`. Test: yourself, a zombie and a cow
    added; drag 40 units = 0.33 blocks; right-arm joint drag 60 units = -60 degrees; gone from the world on close.
    **NOT there (told to James):** Zelda's pose and expression libraries, hands / fingers, faces (Minecraft's models
    have 6 joints and no face), rotate rings / move arrows on a joint (dots only), ROTATE X / Y (tilt), items, effects,
    backdrop, hide switches, saved poses, Scene Backup. ESTIMATE: head turn limits for Look at Camera (75 / 60 deg).
  - **Time / Weather window (`TimeWeather.java`):** FREEZE TIME, DAY TIME (hour slider), GAME WEATHER (Game's / Clear /
    Rain / Thunderstorm). Day time and weather change THIS CLIENT'S picture only (`ClockOffsetMixin` adds an offset to
    the client clock; rain level set client-side each tick): the world and its save are not touched; both go back on
    close. Not built: fog / rain / snow / lightning sliders (film-shader effects in Zelda), Hold Daytime, typing a time.
  - **FPS (James: "fps drops"): MEASURED and fixed.** At 3840x2160, plain game, one run (so the numbers compare):
    photo mode off 1326; on with blur off 569; blur at 50 mm f/2.8 **248 (52 with every sample, as before)**; f/1.4 140
    (was 21); histogram + meter 360; one light 576; defaults 201; menu open on Lights 174. Cause: the blur gather took
    180-400 samples x 3 texture reads per pixel in the live view. Now the live view takes a share (`Quality` in
    DofConfig: 0.5 up to 1080 lines, less above, never under 0.12; the pre-blur takes fewer steps too) and a photo
    takes them all. ESTIMATE: the shares are a design choice; the live blur is grainier than the photo.
    With Iris + Alpha Piscium at 4K the pack is most of the cost: photo mode off 42; on with blur off 33-36; blur
    f/2.8 34 (22 with every sample); f/1.4 30-32 (was 14); defaults 33 (was 21); menu open on Lights 32.
  - **FIXED 2026-12-12: a big photo with a shader pack closed the game.** Cause PROVEN: the NVIDIA driver's event
    in the Windows Application log, "A TDR has been detected. The application must close. Error code 7" (the card
    ran out of memory and timed out; Java writes nothing). Measured (`GpuMemory`, free before minus lowest during,
    over the added pixels, RTX 5070): plain game 61-62 bytes a drawn pixel at every size; Iris + Alpha Piscium
    603-639 (422 once at 9.8 megapixels). So 7680x5120 with that pack needs about 24 GB: not possible in one frame.
    `PhotoCapture.plan()` now decides the drawn size when the shutter is pressed: asks the driver for free memory
    (NVIDIA GL_NVX_gpu_memory_info, AMD GL_ATI_meminfo), keeps 1 GB back (this mod's choice), then drops the
    supersampling, then makes the photo smaller until it fits, and says so in the toast ("Supersample x1 used: not
    enough graphics memory for x2" / "Photo made WxH: ..."). The per-pixel figure for a pack is re-measured at each
    photo. Long exposures go through the same plan. Drivers with no query (Intel): 2560x1708 at most with a pack
    (ESTIMATE). Log lines "photo size:" and "photo memory:". With 8 GB free and Alpha Piscium: 4K x2 becomes 4K x1,
    8K becomes about 4160x2776. Checked: `PM_BIG=1 bash tools/bgtest.sh iris "<pack>"` (six growing sizes, twice)
    and both full runs. Free memory on this PC swung 1.5..10 GB between runs (James's other programs).
    NOT built: photos larger than memory allows with a pack (would need tiles, as the Zelda build does).
- **NOT like Zelda yet (the list to work through, in this order unless James says otherwise):**
  1. Studio: the parts listed above as not there; poses could come from the Skin Renderer's 48 (not looked at).
  2. Recipes: only Recipe + Strength (+ the Custom slot window); Zelda has 19 cells and 21 recipes (spec 3.4, 7b.5).
  3. Shot: Photo Size is still the old FHD..8K + Supersample pair; Zelda: Screen / 2x / 3x / 4x, its aspect list,
     File Type, Double Exposure, Save To.
  4. Editor side window (grade, masks), Save State, Replay tabs: nothing (tabs left out, hide rule).
  5. KEYS window (Ctrl+H), FPS Counter, Camera Collision, Focus Follows, the menu pointer placed at 50 % / 55 % on
     open. (Section tabs and saved side-window places: built 2026-12-15.)
  6. Advanced Settings holds the old mod's tuning knobs plus Clip Warning, Focus Peaking, Polarizer, Mist (kept so
     nothing of the old mod is lost; not Zelda rows).
  7. Lights: fixture kinds other than Spot, reflectors, real shadows from blocks (the shadow is a short screen-space
     contact shadow), light on shader-pack pictures not re-checked after the rewrite.

## Decisions
- **Fabric first, one version** (James, 2026-12-09: "Yes, Fabric first"). Other loaders / versions are added one at a
  time, only where wanted: each loader x version pair is its own upkeep (told to James up front; the universal PC
  photomode was paused the same day over exactly that).
- **Version = Minecraft 26.2**, not 1.21.11 as first proposed to James (Claude's correction, same day, TOLD to him;
  CONFIRMED by him "Yes, 26.2"): 26.2 is what he plays (profile `E:\Minecraft\profiles\Another One`: Iris 1.11.2,
  Sodium 0.9.1, Flashback 0.43.4, his camera mod and Jims Better Screenshots).
- **Base = `E:\Claude\Minecraft\Jims Better Screenshots`** (his client-only sibling of the camera mod: blur, exposure,
  film recipes, high-res shutter, the camera's panel UI, Iris depth path). Copied 2026-12-09, renamed: mod id
  `photomode`, package `com.itsthejimjam.photomode`, entry class `Photomode`. Config files are now
  `config/photomode.json` / `photomode-recipes.json` (own files, not shared with the old mod). MIT as the source was.
- **Never change `Jims Better Screenshots`, `Realistic Digital Camera` (uncommitted work in it) or
  `Minecraft Skin Renderer`** (Electron app: reference for the player rig and its 48 poses, not code for a mod).
  Photomode's own sources are read-only reference at `E:\Claude\Tools\photomode-universal` (GPL-3.0: if its shader
  code is ported here, this mod's licence has to become GPL-3.0; James's call, not decided).

## Build
```
export JAVA_HOME="/e/Claude/shared-tools/jdk/jdk-25.0.5+8" GRADLE_USER_HOME="E:/Claude/Minecraft/.gradle-home" \
       TEMP="E:/Claude/Minecraft/_scratch" TMP="E:/Claude/Minecraft/_scratch"
./gradlew build --console=plain        # -> build/libs/photomode-0.1.0.jar (30 s)
```
Gradle 9.5.1, Loom 1.17-SNAPSHOT, Fabric API 0.158.0+26.2, Java 25. Keys as in the base: P photo mode, Tab panel,
left click shutter, F focus point.

## Testing (background only: James uses this PC)
`bash tools/bgtest.sh` = Fabric's client game test (`src/gametest`, never in the shipped jar): a dev client whose window
is created unfocused at -20000,-20000 and with no sound device, builds a small scene at y 200 in a fresh world, opens
photo mode with the real P key, takes photos, drives the Lights tab with real clicks / scrolls. Pictures + `report.txt`
in `build/run/clientGameTest/pmtest`, log `E:\Claude\Minecraft\_scratch\pm_gametest.log`; then run `tools/sheets.py`
inside that folder (py-venv of the toolchain) for contact sheets `s1..s4.jpg` and measurements. One run = about 1 min.
- The run is capped at 7 min: on 2026-12-09 one run HUNG after the test had finished (at world close; not looked
  into, seen 1 time in 7) and sat 26 min. After a timeout check for a left-over `java.exe` test client.
- In the unfocused test window the left mouse button mostly does not reach the shutter (the game only takes clicks
  while it holds the mouse); the test then starts the capture in code and says so in the report.
- **With Iris:** `bash tools/bgtest.sh iris ["pack.zip"]` copies Iris 1.11.2 + Sodium 0.9.1 and the pack from
  `E:\Claude\Minecraft\_scratch\pm_iris` (copies from James's profile, which was only read; Complementary Unbound
  r5.9.3 is the default, Alpha Piscium v1.10.0-Beta2 is there too) into the run folder and writes `iris.properties`;
  without `iris` it takes the two jars out again. `clearRunDirectory = false` in build.gradle (the task wiped the folder
  before each start, so nothing put there was ever loaded). With Complementary the run hung at world close again (1 of
  1; with Alpha Piscium it closed): the 7 min cap ends it, pictures and report are complete by then.

## State (2026-12-09, paused for the night at James's word)
- **Step 1, the renamed base: VERIFIED on the game's own renderer (OpenGL, no Iris).** The game starts with the mod,
  P opens and closes photo mode, the blur shows (55 mm f/1.4: log sharp, background soft; f/22 all sharp), photos are
  saved at 1920x1080 (one of them through the real left mouse button), Tab opens the panel. **NOT verified: Iris / a
  shader pack** (not run), James's real profile, 4K / supersampled sizes.
- **Step 2, lights: BUILT, seen working and placement measured on the game's own renderer; NOT judged for look by
  James, NOT run with Iris.** `Lights.java` (4 lights, world positions,
  session only), `LightParams.java` (uniform block), `shaders/include/lights.glsl` (written for this mod, MIT; nothing
  pasted from photomode), a `lit` target as the first pass of both effect chains, a Lights tab (2 pages: Light, State,
  Move To, Sideways, Up / Down, Near / Far, Brightness | Range, Colour, Colour Amount, Type, Shadows, Cone for a spot).
  Markers (rings) show where the lights are while the Lights tab is open, never in a photo.
  - Seen in photos of the 17:40 run (default settings, no recipe): by day a white light at 400 % brightens the floor
    next to the log and the log throws a shadow away from it; at night (1/60, ISO 6400) the same light gives a lit pool
    by the gold block with the log's shadow; a small light 0.75 block over open floor gives a pool on the left where
    expected by eye; a blue spot from the camera colours the log blue. The Lights tab worked by real clicks / scrolls
    (tab click, Light, State, Near / Far 16 steps = +4.00, Up / Down = +0.50).
  - **Measured in the 18:07 run (test pickup fixed, pictures under the right names):** a small light 0.75 block over
    the floor point 5.5 / 200 / 9.5: brightest added light at picture position 0.2767, 0.3973; expected from the camera
    alone 0.2781, 0.3970 (off by 0.14 % of the width). Day, 400 %: up to +93 of 255 on the floor. Night: up to +136.
    Those pictures were not LOOKED at again after the fix (only measured): look at `s1..s4.jpg` first next time.
  - Depth: the game's projection is reversed with far 2048 (logged: m22 = 2.44e-5, m32 = 0.05); distance =
    m32 / (depth + m22), read from the matrix each frame. The shader-pack variant (1 - depth) is NOT tested.
  - Design values of this mod, not measurements (marked in the code): 100 % = 4.0 at the light / (d^2 + 1), range
    window, 8x most surface-colour lift toward 18 % grey, shadow march 24 steps / 8 blocks / 1.2 thick.
  - The base's camera model darkens night to 13 % at base settings (pictures are black at f/2.8 1/1000 ISO 100):
    lights sit BEFORE exposure, so at night the exposure has to come up first, as with a real camera.
- Also changed: photos taken in the same second no longer overwrite each other (`_2`, `_3` ...);
  `PhotoCapture.lastSavedFile()` / `savedCount()`; the tab bar shortens RESET on narrow screens.
- Not installed anywhere (the old `jimsbetterscreenshots-0.1.0.jar` is still in his profile: swap, don't add).
- What the base has (from its notes): aperture blur with autofocus / picked focus, P/A/S/M exposure, film recipes +
  3 custom slots, grain, ND, histogram / meter, grids, high-res shutter (FHD..8K x supersample), Iris depth path.

## To bring over from photomode (nothing started)
Sizes for scale: photomode's film shader is 2732 lines of GLSL (+ 306 fast blur, 960 lights in HLSL); this mod's
shaders are 569 lines.
1. Lens blur as in photomode (film.glsl gather / the multi-pass blur) vs the base's own blur: compare first, port
   only if it is visibly better.
2. Editor (masks, grade LUT rows), recipes and LUT files in photomode's format.
3. Lights: screen-space lights from depth (+ bounce light). Client side. Real shadows from block light would need
   the server version (real light blocks) or a shader pack.
4. Time / weather: fog, rain, snow as a look, local time-of-day override (client, visual only); real time / weather
   = server version.
5. Photos: tiled photos, vertical frames. Video: Flashback already exports; decide whether ours is needed at all.
6. Posing: own player and other entities, rendered on this client only (poses from the Skin Renderer's set);
   visible to everyone = server version.
7. Frozen world: single player yes; on a server only a held picture.
8. The server-side companion (shared poses, real time / weather / lights): only after the client mod stands.

## Open questions for James
- Does this replace Jims Better Screenshots in his profile, or live beside the camera mod only?
- Licence if photomode shader code is ported (GPL-3.0) or rewritten for this mod (stays MIT).

## Iris / shader packs (2026-12-11, James: "i want it to work with shaders!") - VERIFIED where said
Background test client, Iris 1.11.2 + Sodium 0.9.1, 854x480 window, photos 1920x1080. Sheets kept in
`build\run\pm_iris_complementary` and `build\run\pm_iris_alphapiscium`.
- **Both packs:** game starts, "shader pack active: true", the pack's depth texture is found (D32_FLOAT), P opens,
  blur shows (f/1.4 against f/22), all 10 photos saved, all through the real left mouse button, panel + Lights tab work.
- **Lights did nothing with Iris at first: FIXED.** With Iris the camera's projection matrix is the OpenGL kind
  (logged: m22 = -1.0000978, m32 = -0.10000488 = near 0.05, far 1024, depth 0 near .. 1 far), not the game's reversed
  one; `LightParams` threw it out as unusable. It now takes distance = (-m32 / 2) / ((1 - depth) + (-m22 - 1) / 2).
- **Complementary:** light pool by the gold block at night with the log's shadow; placement check 0.2748, 0.3967
  against the expected 0.2781, 0.3970 (0.33 % of the width off); blue spot colours the log.
- **Alpha Piscium (the pack James's profile is set to):** by day the light shows on the floor with the log's shadow
  (up to +203 of 255). **At night every photo is pure black, also without lights, at 1/60 ISO 6400** (about 135x
  the base exposure after the mod's night factor): the pack's picture itself is 0 there. Cause NOT known (the pack's
  own exposure not settled 3 s after `time set midnight`, or a really black night on a lit-by-nothing test floor).
  Our lights colour a surface from the picture's own pixels, so on a black picture they can show nothing: a real limit
  of lights as a post pass. Not judged: how the lights sit in the pack's lighting (they are added after the pack's
  tone mapping).
- Seen, not fixed: "capturing without a confirmed effect-chain pass" on every photo with Iris (the capture waits its
  frame limit instead of seeing the chain run; photos are processed all the same); in the 854-wide window the Lights
  tab's labels run into each other ("NEAR / FARBRIGHTNESS") and the "saved" line prints over the status line.

## Exact next step
2026-12-16: James tries the build with the fixes of his 12-16 play test and the three things built after it (last
section: gameplay takes on J, timeline speed, Focus on). Older text below.
James tries the 2026-12-11 night jar (Zelda-look menu, LIGHTING window, Studio, Time / Weather, faster blur). Then the "NOT like Zelda yet" list from item
1, reading the spec section before each; run `bash tools/bgtest.sh` and `bash tools/bgtest.sh iris "Alpha Piscium
v1.10.0-Beta2.zip"` after each step.

## 2026-12-12 afternoon: James's list ("THE SAME EXACT MENUS, FUNCTIONS, AND UI AS OUR ZELDA MOD") - what was done
All checked by `bash tools/bgtest.sh` plain and with Iris + Alpha Piscium (both BUILD SUCCESSFUL); James has NOT tried it.
- **Your own character is in the Studio scene** (first row, named after the player, `Actor.real`): Edit only, no Remove;
  moved / turned / posed in the picture only (render state offsets; the player itself moved 0.000 blocks). The body is
  drawn once the camera is 0.75 block from the head as it stands in the picture. "Add Yourself" is no strip button
  any more; a copy of yourself is still the "+ Add" row under Main Characters.
- **Strip as Zelda (spec 3.1): Studio, Time / Weather and Lights have NO strip cells**, only the shutter; all their
  controls are in the side windows.
- **Shader packs: focus and lights on players FIXED, measured A/B** (`PM_CHAR=1 bash tools/bgtest.sh iris "<pack>"`,
  pictures `char_*`): players are in neither of the pack's spare depth pictures (NO_TRANSLUCENTS, NO_HAND), and the
  pack's "full" depth is already cleared when our effects run (blur and lights did nothing at all with it). Now
  `ShaderPackCompat.captureDepth` copies the game's depth in a frame-graph pass (`photomode_depth`, LevelPostMixin)
  after the world is drawn; `DepthKind.FULL` = that copy. Result: focus on a character holds, a light lights it and
  it throws a shadow.
- **Shot tab = spec 3.5:** Photo Size (Screen, 2x, 3x, 4x of the framed picture), Aspect (Native + the 12 ratios,
  default 3:2; tall frames use the window's long side), Double Exposure (+ Exposure Blend, Second Shot while on),
  Save To (folder dialog; kept in `config/photomode.json` `photoDir`). **Supersample and the FHD..8K tiers are gone.**
  File Type: built 2026-12-15 (see the checklist). Double exposure's Screen / Lighten / Darken weighting
  by Second Shot is an ESTIMATE (Zelda's formula not looked up). Double exposure and Save To were NOT run by the test.
- **Tiled photos (plain game only):** when the photo does not fit one frame (free graphics memory, max texture size),
  it is drawn as N x N frames of the screen's size, each with a 48 px margin, by an off-centre projection
  (`CameraTileMixin` on `Camera.extractRenderState`), picture AND depth copied into big textures (`TileBlit`), then blur
  / lights / look run ONCE over the whole photo (`PhotoCapture.runFinal`). Time is frozen for the shot. Measured:
  a 2x2 tiled photo is pixel-identical to the one-frame photo (mean difference 0.00); 4x4 saved; about 25..50 bytes a
  pixel against 62 for one frame. `PM_BIG=1 bash tools/bgtest.sh` runs the sizes (`PhotoCapture.testRoute`: 1 one
  frame, 2 tiles, 3 tiles without effects).
  - **With a shader pack tiles are NOT used** (measured, Alpha Piscium: every tile has its own brightness and shadows,
    also with 60 settle frames a tile). There the photo stays one frame, sized to the free graphics memory as before.
  - The game's `copyTextureToTexture` passes width / height as the far corner (26.2): only right for 0,0 -> 0,0 copies.
    `TileBlit` does the copy itself (OpenGL only; on another backend tiles are not offered).
- **Fixed in passing:** a plain-game photo with an Aspect narrower than the window showed MORE than the bars (the
  field of view was worked out from the photo's size, not the window's). Now from the window as it was at the shutter.
- **Camera tab:** + Focus Follows (Point (+) / the player; the spec's Target is NOT built), + Camera Collision (stop
  gap 0.15 block = ESTIMATE; a kept setting). **Advanced Settings = Game HUD, Settle Frames, Live Blur** (spec 3.8;
  the old mod's knobs are out of the menu: Clip Warning, Focus Peaking, Polarizer, Mist, blur / highlight knobs, Grain
  ISO, Star Trails; they keep their saved values). Recipes: + Grain, Grain Size (the old knobs, not Zelda's ranges).
- **Still NOT the same as Zelda (told to James):** Editor tab / window, Save State, Replay; the KEYS button and window;
  Recipes rows 3-7, 10-19 (Highlights .. Import Recipe); Display's FPS Counter; Advanced's Blur Quality, Smooth
  Motion, Show Depth; Focus Follows Target; Studio's pose / expression libraries, items, effects, backdrop; 16-bit PNG.
- Known, unchanged: Alpha Piscium night photos are black in the test world (see above). The Lights test's
  "nothing called 'Brightness' on this page" note is expected (that strip cell is gone).

## 2026-12-12 evening: posing rebuilt, Editor tab, Recipes rows, KEYS window (James: "do both, as well as fix the posing")
All built; `bash tools/bgtest.sh` and `bash tools/bgtest.sh iris "Alpha Piscium v1.10.0-Beta2.zip"` both pass
(pictures `ed*`, `st*` in `build/run/clientGameTest/pmtest`). James has NOT tried it yet.
- **Posing (`Rig.java`, new; `Studio.java` calls it).** A model with head, body, two arms, two legs gets ten joints
  with plain names: Head, Torso, Left / Right Arm, Left / Right Elbow, Left / Right Leg, Left / Right Knee. Other
  models (cow ...) keep the game's parts, names capitalised.
  - Elbows / knees: the game's arm and leg are one box each. The box is rebuilt as two at its middle (a whole
    texture row) with the game's own `ModelPart.Cube` constructor (upper half: same texture offset; lower half: one
    box for the four sides with the offset moved down by the upper height + one box for the two end faces with the
    original offset) and the lower half hangs on the upper as a new child part. The box's declaration (texture
    offset / size, inflation, mirror) is not stored by the game: `derive()` finds it by building candidates and
    comparing faces; no match = that limb stays in one piece (log "keeps one piece"). Done through the constructor
    because Sodium (needed by Iris) draws boxes from the constructor's numbers, not from the faces. Sleeve / pants
    layers are cut the same way. Models are shared by all characters of a kind: the new parts are set straight on
    every model set-up and bent only for posed characters.
  - Torso = body + head + arms turned together about the waist (their place and rotation are recomputed).
  - Drag: in Rotate, the dragged handle sits at the END of what the joint moves (elbow for Arm, hand for Elbow, a
    point in front of the face for Head) and the joint turns so that end follows the mouse (each axis tried by 1
    degree, damped least squares; elbows / knees bend on one axis). Before, a drag was "1 degree per unit" on fixed
    axes whatever the camera angle: that is why nothing moved properly. Test: handle dragged (-40, -20) moved
    (-25, -26).
  - Still not Zelda's: pose and expression libraries, Look at Camera for eyes, saved poses.
- **Editor tab (`Editor.java`, spec 3.10 / 7.3).** Rows, ranges, defaults, chips, + menu (Radial, Linear Gradient,
  Subject (Depth), Vignette; up to 4), folding sections, tone-curve graph (click adds, drag moves, double click
  deletes), mask handles on the picture, Imported LUT (.cube). Each layer's colour edit is baked on the CPU into a
  32x32x32 table (texture `textures/effect/editor_lut.png`, 1024x160, five layers; written with
  `writeToTexture` whenever a value changes) read by `blit.fsh`; clarity, grain, bloom, vignette, chromatic
  aberration, mask shapes are in the shader (uniform block `EditConfig`). Masks are in photo coordinates (the
  framed part in the live view, the whole picture in a capture): checked, the saved photo matches the live view.
  - **ESTIMATE: the colour maths is this mod's own** (photomode's is GPL and the spec did not transcribe it): how
    strong a slider step looks will differ from the Zelda build. Also ESTIMATES: SHOW EDIT / EDIT OPACITY cover the
    colour edit and masks but not grain / bloom / vignette / CA; linear-gradient feather; the Subject mask uses the
    blur amount of each pixel (it needs blur on: at f/22 everything counts as subject); SIZE = radius in % of width.
  - Not built: undo in the Editor; 8-bit table (fine for 8-bit photos).
- **Recipes tab (spec 3.4): all 19 cells.** Highlights / Shadows / Saturation / Warmth / Clarity (-5..+5) are added
  to the recipe's own values (ESTIMATE: 1 step = 1 unit of the recipe scale; Warmth = WB red +1, blue -1; on
  "Standard" the tweaks alone show). Grain / Grain Size / Grain Roughness / Vignette / Bloom x4 / CA x2 are the
  Editor's Effects values. Save / Export and Import use the system file dialog, `.pmrecipe` (INI, folder
  `photomode/recipes`) or `.cube`; the file's keys are this mod's own, so files are NOT interchangeable with the
  Zelda build's. The old Grain / Grain Size knob cells are gone (ISO grain itself is unchanged). The old
  custom-recipe-slot window still opens on the Recipes tab for Custom slots (its own window now).
- **KEYS (`Keys.java`, spec 3.12).** Bar button `KEYS  Ctrl+H`, window with CAMERA / TIME & TOOLS rows, MOUSE &
  FLYING text, click to rebind (combos with Ctrl / Shift / Alt), middle / right click = default, clash mark,
  Reset All Keys. Hotkeys are still the game's key mappings (also in Options > Controls) plus a modifier mask in
  `config/photomode_keys.properties`; modifiers must match exactly. New keys: Zoom In / Out (Ctrl+PageUp / Down,
  repeat while held), Game HUD (F6), Help (Ctrl+H). Record Gameplay row left out (no replay). Not exercised by the
  test: rebinding by real key presses (only the bar button, the window and a bind in code), zoom keys, F6.
- Editor state is kept in `config/photomode_editor.ini`; RESET ALL clears it.
- **Still NOT the same as Zelda:** Save State, Replay, Display FPS Counter, Advanced Blur Quality / Smooth Motion /
  Show Depth, Focus Follows Target, pose / expression libraries, items, effects, backdrop, 16-bit PNG.

## Save Scene tab, Studio items / effects / backdrop / pose library (2026-12-13) - tested plain and with Alpha Piscium
James: "Save state" becomes **Save Scene**, plus **Save Camera Placement** (set a composition, edit the scene, go back to
it); "finish getting the zelda mod stuff built into MC"; "no expressions needed, characters dont really have faces".
- **Save Scene tab** (after Editor): Save Scene / Scene / Load Scene / Delete Scene and Save Camera Placement / Camera
  Placement / Load Camera Placement / Delete Camera Placement (`SaveStates.java`). Files in `<game dir>/photomode/states/`:
  `scenes.txt` (lights + every Studio character, item, pose, backdrop, effect), `cameras.txt` (camera position, turn, roll,
  lens, aspect, focus point), `poses.txt` (custom poses). Each record carries its world + dimension; only the current
  world's are listed. Names are automatic (`Scene {n}`, `Camera {n}`).
- **Studio list sections** (spec 6.6): Scene | Add Character | Add Items | Add Effects | Backdrop; Scene Backup Save /
  Load Last. **Items**: any game item as an ItemDisplay entity (move, ROTATE X / Y / Z, SIZE), or put in a placed
  character's right hand / left hand / head (not the real player's). **Effects** (`Effects.java`): 8 kinds, each a spot
  that emits the game's own particles while time runs (rates ESTIMATE; PATTERN / TINT left out; nothing new appears while
  time is frozen). **Backdrop** (`Backdrop.java` + `lights.glsl` B0..B4): Flat wall or Sweep (wall + floor), 8 colours +
  custom, lit by photomode lights; this mod's own shader code, look is ESTIMATE (edge fade distances too).
- **Poses** (`Poses.java`): the Zelda pose labels (39) with angles written for the ten Minecraft joints: OWN values, not
  Zelda's data (different skeleton). Checked by picture on a contact sheet (`pose_00..38.png`); custom poses save / delete;
  ROTATE X / Y tilt the whole character (hidden `root` joint in `Rig.java`). Fixed on the way: `Rig.eulerZYX` (the
  library's reading lost a limb's twist at exactly 90 deg under a torso turn: hand-on-hip poses came out wrong).
- **Display**: FPS Counter + FPS box (spec colours / size). **Advanced**: Blur Quality (Zelda's four labels; here they
  scale the live view's share of samples x0.5 / 1 / 2 / 4, NOT a literal tap count), Show Depth Off / Depth / Focus
  (rides in the tens of the `Quality` uniform, live view only). **Focus Follows**: third option Target (Studio character /
  item under the +, else that world spot). Smooth Motion left out (Zelda's frame generation).
- **Test:** `SceneSteps.java`; `PM_SCENE=1 bash tools/bgtest.sh` runs only those steps (48 s). Verified in pictures, plain
  and shader pack: poses, placed + held items, backdrop with a light (live and photo), effects, Load Scene and Load
  Camera Placement by real mouse clicks restore scene and camera exactly, Show Depth.
- **Not checked:** an ItemDisplay / effects with time FROZEN in a real world; Sweep vs Flat side by side; item list
  Quick Jump by mouse; mobs with poses (humanoids only get the list); saved scenes across a game restart.
- **Still differs from Zelda / not built:** Replay tab (gameplay recording, timeline, video export: its own large job),
  expressions (dropped at James's word), IDLE ANIMATION, hands / fingers, NO COLLISION (Pose Bank and 16-bit PNG built 12-15),
  effect PATTERN / TINT.

## James's first play test of the 12-13 build, and the fixes (2026-12-13, later) - tested plain, shader pack, and with his model mods
His profile runs **Entity Model Features + Entity Texture Features + Not Enough Animations with the Fresh Animations and
FA+Player packs**: EMF swaps its own boxes / children into the very same model parts and animates after the game. That
was why "poses and joints do nothing on the player" and "mobs have way too many joints".
- **Posing with EMF:** `ModelMods.java` registers, by reflection, EMF's own `EMFAnimationApi.registerVanillaModelCondition`
  + `registerPauseCondition`: a Studio character with any joint edit / pose, or with Edit Joints open, is drawn with the
  GAME's model (so it loses the Fresh Animations look while posed). `Rig.apply` now re-checks a posed model every frame
  (`LOWERS` finds the halves it made again, `NOCUT` remembers boxes it can't rebuild); `Studio.applyPose` re-reads the
  joint list every frame for the main model. Test: `PM_EMF=1 bash tools/bgtest.sh` (mods + packs copied to
  `_scratch/pm_emf`): player 10 joints + elbows, creeper 6 joints (were 6 without elbows / 30+ EMF parts).
- **Torso / head handles** were on one spot: the torso's handle is now mid-chest (`Rig` tip = half the body).
- **Alt + wheel** (flight speed) also works with the menu open and when not floating (the menu ate the wheel before).
- **Block outline** hidden in photo mode (`BlockOutlineMixin`, `LevelRenderer.submitBlockOutline`).
- **Freeze Time** additionally holds the game's moving textures (`WorldFreezeMixin`, `TextureManager.tick`) and, with a
  shader pack, the pack's clock (`ShaderClockMixin` on Iris `SystemTimeUniforms$Timer.beginFrame`: waving leaves, water,
  clouds). NOT checked by picture (needs two frames compared in his world). Other mods' own motion (Physics Mod, Sway,
  interactive foliage) is not touched. **Frame accumulation (Zelda's frozen-view blending / real lens positions) is NOT
  built**: this mod's blur is a one-pass gather; a persistent accumulation target is its own job.
- **Effects with time frozen:** the game moves no particles then, so nothing appeared. Now a new / changed effect is
  developed in one go (particles cleared, 60 ticks run), then stands still (`Effects.tick`). Seen in a picture.
- **Backdrop "covers too much":** starts 10 m wide, 5 m high, floor 5 m (own sizes, ESTIMATE; Zelda starts Endless; the
  sliders still go to Endless); new row FLOOR DEPTH (Sweep only, not in Zelda); the floor only replaces ground within
  8 cm of it, so grass / blocks / trunks standing on it are no longer cut (was a 1 % depth tolerance).
- **Add Character** groups are Minecraft's: All (with headings) / Players / Villagers & Golems / Hostile Mobs / Animals /
  Water Animals (from each mob's spawn group), A to Z, Quick Jump kept.
- **Blur (dof.glsl):** thin line round sharp subjects / grass = the nearest-of-neighbours depth made a 2 px ring of
  background count as the subject; now the pixel's own depth or the neighbourhood's, whichever blurs more. New
  "foreground spread" pass: a blurred nearer object spills over what is behind it (24..128 depth taps a pixel: costs
  frame rate, NOT measured). Checked on the test log at 85 mm. Still there: the depth-blind pre-blur lets a sharp
  subject's colour leak a little into the blurred background next to it.
- The test run hung once at exit (7 min timeout) and passed on the next three: not explained.

## James's second play test (2026-12-13, 09:25..09:28 in his log), and the fixes
- **Middle-click reset:** side-window sliders with no reset of their own (every Editor slider, many Lights / Studio
  rows) did nothing on a middle click; now they go to their default like a double-click; a custom row (tone curve)
  gets the double-click action. Test: Saturation +60 -> 0 by a real middle click.
- **Studio window:** the corner grip now sizes height too (`SideWindow.userH`, Zelda's `lay.hgt`; double-click on the
  title puts size back; not saved, as width). The hint line ("Select a character ...") sits on a strip of window
  background under it, indented 10, label colour (Zelda's Studio notice; `footerBox`). Height drag NOT tested by mouse.
- **Tone curve:** a tall row partly in view is drawn clipped (`enableScissor`), not left out ("invisible unless i
  scroll"). The fixed corners can be taken: a click on (0,0) / (1,1) adds a point ON the edge, which replaces the corner
  (Zelda's `PointCurve` does the same), so no extra bend; points may go to x 0 / 1. Test: (0,0.2),(0.5,0.6) gives
  0.2 .. 1.0 in even steps.
- **Mobs:** a turned / moved `body` of a non-humanoid model carries every other top-level part except legs
  (`Rig.apply`, `carry`); picture: creeper tipped 35 deg, head follows, legs stay. Look at Camera shook some mobs: the
  mob's own tick turns its body after its head; the render state of a placed character now gets body / head turns
  directly (`Studio.tag`); two pictures 15 ticks apart identical but for the toast.
- **Drag a character:** now moves by how far the ground (at the character's height) moved under the mouse, at most
  64 blocks away and at most max(0.25, 5 % of the distance) a mouse event (was a speed that grew with distance).
- **Photo vs preview (shader pack):** the photo was taken on the first frame at the photo's size; the pack starts its
  exposure / clouds again on a resize. Measured with Alpha Piscium (PM_MATCH=1): frame 0 wall 76 vs live 92, no clouds
  at the top; 30 frames 91; 90 and 180 frames 97 (stopped changing). Now 90 frames at the photo's size before the shot
  when a pack is on and the size differs from the live picture (`packSettleFrames`, toast "Developing...").
- **Photo size with a pack: FIXED (James: "fix. the. problems.") - tiled photos now work with a shader pack.**
  His log: 2x and 4x had both come out 2272x3410 (4.7 GB free, the pack needs ~630..800 bytes a pixel, tiles were off).
  `TileMatch.java`: before the tiles one frame of the WHOLE photo is drawn (tile -1, `tRef`, toast "Metering the whole
  photo"), settled like a one-frame photo, read back at the tile size. Each tile is then read back (glReadPixels; the
  game leaves a pixel-pack buffer bound: unbind it, else the driver crashes) and given the reference's broad light:
  out = local mean of the reference + gain x (tile - local mean of the tile), per colour, display values, gain from
  the local spread of brightness (0.5..2), all measured at the reference's resolution with a box blur x3 of radius
  `TileMatch.sigma` = 6 reference pixels (ESTIMATE, checked by picture), then uploaded into the big picture. A plain
  brightness factor (first try) left the tiles flatter: the pack's tone curve squeezes a brighter-metered tile.
  Plain game: no reference, tiles as before. Measured (Alpha Piscium, 3:2): raw 4x4 tiles patchy with seams; the
  assembled matched tiles within 0.6 / 0.7 of 255 of the reference (2x2 / 4x4); finished photos 4x4, 2x2 and one
  frame 155.6 / 155.7 / 155.5 mean, live view the same picture. (A first run in the order 1x, 2x2, 4x4 had the 4x4
  9 darker: the game's daylight moved between shots; in reverse order all three equal.) Plain 4x4 / 2x2 / 1x: 127.0
  each. Test: `PM_BIG=tiles` (now 4x4, 2x2, one frame); `TileMatch.dumpDir` writes the reference and raw / fixed tiles.
- **"tiling is broken" (James, 2026-12-14, his 2x2 `2026-12-14_17.39.32_tiled2x2.png`, 21:9 3840x1606 base, 4.3 GB
  free): ghost copies of the character in the sky, faint lines, the character smeared, against a sharp one-frame
  photo 26 s later. FIXED (background tests only):**
  - Cause 1: the pack blends every frame with the ones before (temporal smoothing, cloud build-up) and those were
    other tiles' views. Now every other frame of a pack's tiled photo is drawn 2 pixels bigger all round
    (`PhotoCapture.bump()`, `Minecraft.framebufferSizeChanged()` between tiles), so Iris makes the pack's buffers
    again and each tile starts with no history.
  - Cause 2, seen once the history was gone (raw tiles, `PM_BIG_SCENE=sky`): Alpha Piscium draws its clouds
    differently in every view (solid small clouds, cut at the tile edges, where the whole-photo frame has soft
    wisps). So the picture is now built from the whole-photo frame, enlarged, plus each tile's finer detail only where
    the tile (matched as before) agrees with that frame: per reference pixel the summed colour difference, under 0.06
    the tile's detail in full, over 0.16 none (`TileMatch.AGREE / DISAGREE`, ESTIMATE set by picture).
  - Result, sky scene with a gold block close by: one frame, 2x2 and 4x4 show the same sky and clouds, no ghosts, no
    lines; the 4x4's block edges are sharper than the one-frame photo's. NOT tried in his world / at 4K yet (the CPU
    work per tile at 3938x1648 is not measured).
- **REPLACED the same day (James: "idk if changing the entire method of tiling is the move... maybe we just go back to
  hotsampling" / "we had it working fine with my camera mod"):** with a shader pack a photo is now ONE frame at the
  asked size, as Realistic Digital Camera does it (read only: its `Framing.MAX_CAPTURE_EDGE` 8192, its note "a heavy
  shader pack at 4K x SS4 (15360 px) hard-crashed a 12 GB card"): no free-memory cut (`most` unlimited), long edge
  capped at `PhotoCapture.PACK_MAX_EDGE` 8192, no tiles (TileMatch and the 2-px size change removed). There was no
  supersampling to remove (planSs was already 1). The plain game keeps the memory plan and tiles. Test (`PM_BIG=tiles
  PM_BIG_SCENE=sky`, pack): 4x = one 2880x1920 frame, same picture as 1x / 2x. NOT tried at his sizes (2x at his 21:9
  4K = 7680x3212, about 16 GB at the measured ~640 bytes a pixel on a 12 GB card: works only if the driver pages it, as
  his camera mod showed; 4x there is capped to 8192 wide).
- **The real size is shown (James: "so people dont think theyre taking a 10,000 pixel photo and end up with 8k"):**
  the Photo Size row and the strip (`Framing.sizeLabel`) show the size the photo will be saved at, from
  `PhotoCapture.realSize()` = the shutter's own plan run without side effects (shader-pack cap, graphics memory, tiles),
  with "(max)" when it is smaller than asked, e.g. "4x 8192x3426 (max)". Worked out again when size / frame / pack
  change and once a second. Test (`PM_BIG=tiles`, `PM_BIG_CAP=2000` lowers the cap): pack row "4x 2000x1332 (max)",
  photo 2000x1332; plain rows 2880x1920 / 1440x960 = the photos.
- **Freeze with a pack:** the Iris timer's frame still runs (frameTime real), only frameTimeCounter is held, so no
  jump when unfreezing.
- **Double exposure "seeing through water":** Even (the default) is a 50/50 mix in linear light in Zelda too, so each
  shot shows through the other everywhere, water included (his `..09.27.38_double.png`: the second shot's bright water
  band over the first shot's character and logs). Screen / Lighten / Darken were NOT Zelda's: ours used a guessed
  weighting in linear light. Now exactly Zelda's `Accumulator::Blend` (Shutter.cpp): display values, second shot x
  2 x share. `PhotoCapture.testBlendText()` gives the same 24 numbers as Zelda's formulas worked by hand. `PM_DOUBLE=1`
  (water pool, two views, plain photos and doubles, `doublePartsDir` writes the two shots): the saved double = blend
  of its two shots within 0.26 of 255. Its first shot was 26 darker than the plain photo of that view taken right
  after the world loaded (the pack still adapting then, seen before), not a double-exposure fault.

## "100% done" checklist (James, 2026-12-15: "all features that worked in zelda need to work in minecraft")
Gap list made 2026-12-15 by comparing `docs\zelda-ui-spec.md` section by section with the code (read-only agent).
Tick each when built AND checked by `bash tools/bgtest.sh` (plain + Iris). Order = the order worked in.
- [x] Video recording (7b.2): Media Foundation H.264 + AAC through Java FFM (`VideoRecorder.java`), game sound by
      Windows process loopback; 30 / 60 fps, real time, frames dropped never waited. Frames are read at INVOKE
      `GuiRenderer.render()` (no overlay in the file), 4 PBOs with fences (`VideoGrab.java`). FIXED 2026-12-15: the
      first read after the PBOs were made in the same frame came back all zeros (3 of 3 runs; FBO complete, no GL
      error): buffers are now made one frame before the first read. Checked plain + Iris (852x480: H.264 + AAC, 0
      frames left out). NOT checked: real game sound (test runs are muted), 4K speed, the start / stop hotkey (Zelda
      has none: video comes from EXPORT VIDEO only). One native crash 0xC0000409 during recording in 1 of ~8 runs,
      not reproduced since (standalone stress: 27 clean).
- [x] Replay tab + timeline (7b.1): `Timeline.java` (model, eases, Catmull-Rom with yaw / roll unwrapped, cuts
      between cameras, zoom in log space, focus Point / player / Target, In / Out, Stop / Loop / Ping-pong, wait
      0..5 s, hide menus, 50-step undo, `photomode/timelines/*.pmtimeline` in Zelda's text format) + `TimelineUi.java`
      (strip, ruler, rows, group headers at 2+ rows, key menus, mouse / keys per the spec; right mouse = fly).
      Tab between Save Scene and Display; the bottom menu shrinks to the tab bar there. `FilterSession` got a
      continuous focal override (any mm) for the Zoom row. Zelda's "Link" = the player's name here. Export holds the
      first key 1 s before recording (Minecraft only: shader packs re-adjust exposure after the jump and washed out
      the start). Checked by `PM_REPLAY=1` plain + Iris: midpoint pose / zoom exact, save round trip equal, 3 s
      range exported (97 frames, menus hidden, camera moves and cuts). NOT clicked by hand: drop-downs, key drag,
      double-click, scrubbing with Ctrl / Shift, row scroll. Gameplay takes: built 2026-12-16, last section.
- [x] Weather overlays (3.11): all rows of the spec with its ranges and defaults (`TimeWeather.java`), drawn in this
      mod's own lights pass (`shaders/include/lights.glsl`, `weather()`; uniforms W0..W5 in `LightsConfig`, fed by
      `LightParams`). Written for this mod after Zelda's described behaviour, no photomode code: fog clear to FOG
      DISTANCE then thicker (tint = WEATHER TINT hue x FOG SATURATION, x FOG BRIGHTNESS); rain (9 m/s) and snow
      (1 m/s) as drops on rings 0.9..25 blocks round the camera, hidden by nearer scene, wind slants them, mist far
      off; STORM CLOUDS = 3.5 stops down + a cloud sheet over the sky; LIGHTNING = one held bolt 400 blocks out in the
      direction the camera faced when it went up, a fork, a flash on the scene; seed moves patterns. All look numbers
      ESTIMATE (design values). GAME WEATHER: Game's / Clear / Rain / Thunderstorm / Snow (`SnowWeatherMixin`: this
      client draws snow everywhere); Zelda's Cloudy, Dark Clouds, Dark Rain, Ash have no Minecraft weather: hidden.
      Save Scene now also keeps `scene_weather`, `day_time` and the Replay timeline (as Zelda's Save State).
      Checked by `PM_WEATHER=1` plain + Iris (Alpha Piscium): every effect shows; Iris does NOT show the game's own
      snow (the pack draws its own weather; rain level is 1 there). Bugs found on the way: `pow(negative, 2.0)` gave
      no bolt (undefined in GLSL: squares now); the bolt's direction was mirrored (view space x right, y up, z
      forward is left-handed: a cross product there gives world +Z).
- [x] Frame accumulation (7b.3): NOT BUILT, James's decision 2026-12-16: "Keep current blur". Photos keep this
      mod's tuned blur (the same as the viewfinder); do not add Zelda's accumulated lens blur. Was asked because: this mod's blur is the
      tuned look of his camera mod (`DofParams`, not a physical lens); Zelda's photo blur averages 32 real camera
      positions across the aperture, which would give photos a different blur from the viewfinder. Long exposure
      (real-time sub-frames) already exists here.
- [x] Hold Daytime + typing a time (3.11); STEP FRAME / SLOW MOTION. HOLD DAYTIME On when the camera opens (the shown
      time stands still; Off = it runs); DAY TIME's reset = the time when the camera opened; typing: a digit with the
      pointer on the DAY TIME row starts it (Zelda's opening click was not read), value shows the digits + `_`, Enter
      applies HH:MM / HHMM / HMM / HH with Zelda's toasts, Esc cancels, Backspace. STEP FRAME = the game's own
      `/tick step 1` (enabled while frozen), SLOW MOTION = tick rate 5 (x0.25; since 2026-12-16 a choice of 0.75x / 0.5x / 0.25x / 0.1x), put
      back on close / Reset Page. Both only in single player. Checked by `PM_TIME=1`: held 100 ticks unchanged, Off
      +6 min in 100 ticks, five typed times incl. the error, key typing, two steps = +1 tick each, slow motion 40 ticks
      in 8.0 s and back to 20.
- [x] Studio extras (2026-12-15). Scene page: `Hide Players`, `Hide Monsters`, `Hide Villagers`, `Hide Animals`
      (Zelda's Hide Link / Monsters / NPCs / Animals; Off / On; players = every Player, villagers = the game's Npc
      kind, monsters = Enemy, animals = any other living kind but MISC; Studio's own characters never hidden;
      `StudioHideMixin` on EntityRenderDispatcher.shouldRender; Clear Scene turns them off). Add Items: `Type` = the
      game's own creative-inventory tabs (All + 10, e.g. Building Blocks 462 items, Combat 79). Character page:
      `IDLE ANIMATION` Off (Held) default / On (Held = the model's clock `ageInTicks` stands still: breathing, arm sway,
      tails); `RESET ANIMATION` for monsters (spawned again in place); Reset Actor clears idle. Left out (hide rule):
      NO COLLISION (Studio characters are drawn only on this client and never collide anyway) and Look at Camera
      Eyes / Both (Minecraft models have no eyes to turn). Checked by `PM_STUDIOX=1` (plain): each switch removes
      exactly its kind in pictures; idle held = 0 pixel change over 17 ticks, On = arms move. One run of three
      stalled with no log line after the item counts (game hung, 420 s timeout); not reproduced, cause not known.
- [x] Gizmos in the picture for effects and backdrop (`Gizmo.java`, 2026-12-15): Backdrop section open = dark disc +
      yellow ring, X / Y / Z arrows 0.6 m, `Backdrop (drag / Shift: turn / Ctrl: height)`; Add Effects section = an
      orange disc on each effect, the edited one with ring + 0.5 m arrows + `{Kind} (drag / Shift: size / Ctrl:
      height)`; clicking a disc edits that effect. Ring drag = along the floor, Shift = wall turn 1 deg / unit or
      effect size x e^(0.006 / unit), Ctrl = height, arrow = that world axis, wheel while held 0.25 m towards / away
      (0.35..120 m), Shift + wheel up / down, Esc puts it back, Delete removes the effect / backdrop last clicked
      (`Effect removed` / `Backdrop removed`). Checked by `PM_GIZMO=1` (plain): every drag moved only what it should
      (X arrow: x only; Shift 30 = turn 30.0; Shift 50 = size 2.00 -> 2.70), Delete, pictures of both.
      Not clicked by a real mouse; wheel and Esc not exercised by the test.
- [x] Joint rings / arrows (2026-12-15): on the selected joint's pivot, 0.28 m, X / Y / Z in (240,70,70) /
      (110,220,80) / (70,130,255). Rotate = three rings (32 segments, 2.6 px, active 4.2) with three beads each, each
      ring about the true axis its ROTATE value turns (Euler ZYX: Z = the parent's z, Y after Z, X after Z and Y);
      drag a ring (within 16, not within 12 of the centre) = 1 deg per unit along the ring's screen tangent where it
      was grabbed (tangent measured by turning that point 1 deg, so mirrored models turn the right way). Move = three
      arrows along the MOVE axes (the parent's axes: in Minecraft model space +Y points down, the arrow shows it);
      drag (within 16, from 30 % along) = 0.28 m per arrow length. Shift = 0.25x, Esc puts the joint back. The free
      drag on a joint dot is kept as before for Rotate (the limb's end follows the mouse; Zelda's is X -= dy, Y += dx)
      and is now on the plane facing the camera for Move (was the parent's X / Y). `PM_JOINTS=1`: every ring and arrow
      changed only its own value; pictures of rings, arrows and the moved head. Not dragged by a real mouse.
      The test game hung while CLOSING in 2 of ~10 runs today (all pictures already written; the 420 s timeout
      killed it): cause not known.
- [x] Effect PATTERN (0..100, default 1: the seed of where particles come from; frozen time develops the same
      picture for the same pattern) / TINT (hue 0..360, the kind's spec start; at the start value the game's own
      particle colour, else the particles are coloured hue at 65 % saturation: this mapping is this mod's own),
      Duplicate = same place, pattern +17. Saved in scenes (`fx` line gets two more numbers; old lines still load).
      Pictures: tint 200 turns the smoke blue, pattern 50 a different cloud. A black square shows at the tree's edge
      in tinted shots: most likely a particle inside the log block (the game draws those unlit), not proven.
- [x] Hands / fingers: LEFT OUT under the hide rule (2026-12-15). Minecraft's models have no finger parts, so the
  LEFT / RIGHT HAND presets, finger joints and OPEN / CLOSED have nothing to move.
- [x] 16-bit PNG + File Type cell (2026-12-15). Shot > FILE TYPE `PNG 8-bit` / `PNG 16-bit` (default 16-bit, saved
  in the config as `png16`). While a photo is taken the effect chain runs as its copy `dof16` / `dof_shaderpack16`
  (`Photo16.java`): `PostChainFormatMixin` makes that chain's work targets RGBA16_UNORM and builds its passes for a
  16-bit output (the game builds every post pipeline for RGBA8: "attachment format doesn't match" otherwise); the look
  (`blit`) writes into our 16-bit picture `photomode:photo16`, and `copy.fsh` copies it back to the game's picture for
  the screen. The photo is read from the 16-bit picture and written by our own PNG writer (RGB, 16 bits, no alpha,
  Sub filter). The game's picture going in is still 8 bits; blur, lights and the look are 16-bit from there.
  Checked (bgtest plain and Iris + Alpha Piscium, PM_BIG): every photo is `rgb48be` (normal, long exposure, 2x / 4x
  hotsample, 2x2 / 4x4 tiled, aspect crops), 59056 distinct levels in one photo (98.5 % of values between 8-bit steps);
  8-bit and 16-bit photos of the same shot differ by 0.4..0.5 of 255 on average (the film grain). Still 8-bit:
  double exposure (its blend is 8-bit), photos taken with downscaled supersampling, the test route that skips effects.
  The 16-bit Editor look table is not built (the table itself is 8-bit; the look's maths runs at 16 bits).
- [x] Lights: LIGHTS row (2026-12-15). `Characters + Scene` / `Characters Only` / `Scene Only` per light, with the
  drop-down; saved in scenes (23rd field of a `light` line; old lines read as Characters + Scene). How
  (`CharMask.java`): while a light wants it, every living thing gets the game's outline colour, so it is drawn a second
  time into the entity-outline picture; `OutlineDepthMixin` gives the outline pipeline a depth test and write (the
  game's has none, so that picture held no depth); the light pass reads that depth (`Mask` input of the lights pass,
  swapped in by `PostPassInputMixin`) and where it equals the scene's depth a character is the surface seen. The game's
  outline effect and its blit to the screen are skipped (`CharMaskMixin`) unless something really glows (then real
  glowing things AND the masked characters show outlines while such a light is on: known). Tiled photos copy the mask
  tile by tile like the depth. Under a shader pack the row is HIDDEN (Iris draws entities its own way; not tried).
  Checked (bgtest PM_AFFECT, a husk in front of a wool wall, Scene Darken 30 %): Characters Only lights the husk and
  not the wall, Scene Only lights the wall and not the husk (its shadow on the wall stays), Both lights both; a 2x
  tiled photo matches; no outline on screen.
  **Fixed 2026-12-18 (James: "Characters Only basically turns off, every character counts as scene", all versions):**
  (1) before 26.2 the game's depth is 0 near .. 1 far and `gradle/resources.gradle.kts` builds the lights shader
  with `PHOTOMODE_SHADERPACK_DEPTH` there, but the mask's depth was read as 26.2's kind, so every character was
  placed at the camera and none was found (seen with a debug view: mask distance ~0.05 everywhere, scene distance
  right). The 26.2 check passed only because 26.2 has the reversed kind. The mask now goes through the same
  `depthToZ` as the scene. (2) Under a shader pack the row is hidden, but a light's saved LIGHTS value still
  applied with no mask: Characters Only lit nothing, Scene Only lit everyone (James's 5 profiles all run Iris +
  Complementary). Now no mask = the light lights everything (`LightParams`, `maskOn`). Making the mask under Iris
  was tried (Iris 1.11.4 + Complementary, 26.2): the outline picture holds no characters there; left hidden.
  Checked (bgtest PM_AFFECT, which now also has a player copy and your own moved character in front of an oak
  leaves wall, a spot, Scene Darken 95 %): Characters Only lights both characters and not the leaves, Scene Only
  the leaves and not the characters, 2x tiled photo too, on 1.21.11 Forge, 1.21.1 NeoForge, 1.20.1 Forge,
  1.18.2 Fabric, 26.2 Fabric (failed on the first two before the fix, same pictures); with Iris the light lights all.
- [x] Lights: character edges under a shader pack (2026-12-18, James on 26.2 Iris: "the edge of my character looks
  weird with lights on him, it's showing leaves/grass through him"). With Iris + Complementary the picture's
  outlines and the depth's differ by about a pixel (temporal anti-aliasing blends frames; seen with a debug view
  that tinted near depth red over the picture: a column of blended outline pixels with the background's depth), so
  those pixels got the background's light. Now, only under a shader pack (`W5.w` = 1), a pixel at a jump in depth
  (3x3, farther side 15 % + 0.05 block behind) is lit as both the nearer surface and the nearest surface behind the
  jump, mixed by how close its colour is to each side's average colour. Without a shader pack nothing changes
  (picture and depth agree pixel for pixel there). Not reproduced at James's size (8192x3426 photo, 3840x1606
  window); test window 854x480.
  ROLL: not built, and not needed: Zelda shows it only for Rim / Softbox / Favela Bar fixtures, which its menu cannot
  add (ADD LIGHT adds a Spot; the TYPE row is removed). Our lights are all Spots, so the row would never show there.
- [x] Side-window positions / sizes saved; TIME / WEATHER section tabs (2026-12-15). Each side window (lights,
  studio, time, editor, custom) keeps its place and size in the config (`sideLayout`, "x y width height", x / y as
  screen fractions) after a title drag or a corner drag; a title double-click puts it back to default and forgets
  it. Time / Weather shows `Time Controls` | `Weather Effects` as section tabs (`SideWindow.tabs`, drawn as Studio's
  list-page tabs). Checked (bgtest PM_SIDEWIN): both sections in pictures; a window moved to 0.05, 0.3 at 330 wide
  came back at the same place after the config was read again (as at a game start).
- [x] Autofocus hold / re-measure, "Focus <distance>" toast, Target errors, focus-key error toast (2026-12-15).
  `AutoFocus.java`, after Zelda's UpdateFocusLock: the distance at the + mark is measured once and held; zoom keeps
  it; moving / turning the camera (> 1e-3 blocks, > 0.02 deg) or moving the mark lets go (then the blur focuses at the
  mark each frame, as before); measured again once still 0.25 s; not while still; a Studio character appearing /
  going / moving (10 cm steps) lets go and measures 0.5 s later; Replay playing = every frame; a photo in progress
  keeps it. Measuring = a depth probe: `post_effect/afprobe.json` writes the raw depth under the mark, its 32 bits
  packed into one RGBA8 pixel of a 1x1 picture of ours, read back (this game's GPU layer cannot read a depth picture
  back: it attaches the source as a colour target). Sky = infinity. A new point (F pick, click, focus key with the
  menu open) toasts `Focus <distance>` with Zelda's FocusLabel rounding. Target: `Aim the + at something first`
  (red error toast, 5 s, mode stays) when nothing is under the mark; `Focus follows the spot (7.00 m)`; `Camera
  unavailable for focus lock` when the view is unknown. Focus key with the menu open over the strip / a side window
  / the timeline: `Point at the scene, then press the focus key`. Errors are now red and last 5 s (spec). `AF n/a`
  is not needed: this game always has depth. Checked (bgtest PM_AF): husk 5.37 m (its chest at z 8.375, camera z 3:
  exact), wall 7.00 m; zoom kept 5.37; husk teleported away with the camera still: still 5.37 (held); camera moved
  0.4 m: let go, re-measured 6.60 m after 1 s; Studio husk added: let go, re-measured; Target at the sky: error;
  pointer over the picture true, over the strip false.
- [x] Lock marker, readout, PM ms, menu pointer, file names (2026-12-15). Camera-tab values set by the mode are grey
  with ` · A` (Aperture in S mode, Shutter in A). Readout line in Zelda's order: `[mode  ·  ]aspect   ·   f · shutter ·
  ISO [AUTO ]n[ · EV][ · K][ · LONG][ · DOF][ · ND][ · FLOAT][ · FROZEN][ · HOTSAMPLE]   ·   ~50mm` (recipe name and
  photo size dropped from it, as Zelda; LONG = shutter of 1/40 s or longer, HOTSAMPLE = a Photo Size above Screen).
  Summary line (menu open) `[mode  ·  ]f · shutter · ISO n[ · K]  ·  aspect · WxH`, keeping ` (max)` when the size is
  capped (James asked for that). FPS box `120 FPS  ·  PM 0.4 ms`: `GpuTimer` puts two GPU timestamps around our
  passes (read a few frames later, never waits). Menu opens with the pointer at 50 % / 55 % of the window. Photos are
  named `Minecraft_YYYYMMDD_HHMMSS_f28_1-1000s_iso100.png` (`_2` when taken; `double` for double exposures; no
  `tiledNxN`, this mod hotsamples). Checked (PM_READOUT, plain and Iris): the lines, ` · A` in the picture, PM 0.4 ms,
  pointer 0.500 / 0.550; base test photo names.
- [x] Pose Bank (2026-12-15; 12-16 James: "we dont need to build pose bank for minecraft mods. they should just be
  included": NO button, no file; read from the game's models the first time a POSE list is shown, instantly).
  `PoseBank.java` sets the game's own humanoid models up for each of the game's states and reads their parts: Player
  (Walk, Crouch, Sit, Swim, Swing, Hold Item, Block, Aim Bow, Throw Trident, Crossbow Charge / Aim, Spyglass, Horn,
  Brush, Spear), Zombie (Arms Out, Attack), Piglin (Admire, Dance, Crossbow Charge / Aim, Attack); 22 poses (the
  skeleton's aim showed no change on its model and is left out). POSE list:
  Default, the character's own kind's poses by name, the others as `Aim Bow (Player)`, then the shared poses. A pose
  is the game's own angle less the character's own (so Crouch brings a zombie's raised arms down), plus the source's
  moves (crouch). Checked (PM_BANK): 8 poses on the player's copy and a zombie, pictures right
  (`build/run/clientGameTest/screenshots/*bank_*`). Not checked: a model replaced by Entity Model Features.

## James's play test of 2026-12-16 (15 points, six screenshots) - fixes; checked by `PM_FB=1 bash tools/bgtest.sh`
Test steps in `src/gametest/.../FeedbackSteps.java` (real clicks / wheel / held button through the test input). Also
run with `PM_EMF=1` (Fresh Animations). Pictures `build/run/clientGameTest/pmtest/fb_*.png`. Not run with Iris.
- **1 PLAY click did not pause: FIXED, checked.** The strip stopped playback on any click, then PLAY started it again.
  Now only clicks that are not PLAY stop it. Test: click = playing, second click = stopped at 1.94 s.
- **2 Pause jumped to the hand-set zoom: FIXED, checked.** `Timeline.stop()` cleared the zoom the keys set; it keeps it
  now while photo mode is on. Test: paused at 1.94 s, zoom 24 mm = the keyed 24 mm.
- **4 Zoom the strip out with no keys: BUILT, checked.** Wheel over the time ruler (or Ctrl + wheel over the strip):
  10 / 20 / 30 / 60 / 120 / 300 / 600 s (`Timeline.VIEW_SPANS`, toast "Timeline shows N s"). Test: 3 steps = 60 s.
- **8 Creeper head shaking while frozen: NOT reproduced.** Two shots 20 ticks apart while frozen are identical on the
  entities, plain and with Fresh Animations. Changed anyway (from reading EMF's API, not from a seen shake): EMF
  animations now pause while time is frozen (`Studio.holdsAnimation` in the EMF pause condition, `ModelMods`).
  Whether his shake came from that is not proven: ask James if it is gone.
- **9 STEP FRAME -> HOLD TO UNFREEZE: BUILT, checked.** Time runs while the button is held, frozen again on release
  (`SideWindow.Row.whileHeld`, `TimeWeather.holdRun`; released also when the menu / photo mode closes). Test: +21
  ticks in 20 while held, +0/+1 after.
- **10 Photo size: BUILT, checked.** The list stops at the largest size that is really bigger (no wrap); options and
  label are only "WxH" (no 2x / "(max)"). Test: 852x480 | 1704x960 | 2556x1440 | 3408x1920, six steps up stop at 3.
- **11 Double exposure preview: BUILT, checked.** After the first shot it lies over the live view at the blend share
  (`DoubleGhost`); gone after the second. It is an overlay, NOT the exact blend of the saved photo.
- **12 Broken frame on a photo: FIXED in code, checked only by counter.** A bigger-than-window photo resizes the game
  frame, and the window showed its top-left corner. The window now shows a copy of the frame taken at the shutter
  (`HeldFrame` + `HeldFrameMixin` on `renderFrame`'s `blitFromTexture`). Test: the kept frame was shown for the 2
  frames of a 2x photo. The test can't capture the window surface itself: James to confirm.
- **13 IDLE ANIMATION row: REMOVED** (characters stay held).
- **14 Joint editing moved the character / own character invisible: FIXED, checked.** A drag that misses the joints
  no longer moves the actor (test: 150-unit drag = 0.000 blocks). The player's own actor moved away was culled at
  the player's real spot: `Studio.ownCull` checks the moved box (`StudioHideMixin`). Test picture `fb_own_moved`:
  visible 3 x / 8 z away.
- **15 Text fit: FIXED, checked in pictures.** Drop-down values fit inside the box left of the arrow; TIME / WEATHER
  tab titles in a 16-high box that shrinks when too narrow; Studio section tabs smaller.
- **3, 5 / 6, 7 (recording, speed, focus):** James: "build them all" + a key to record in the game: next section.

## Gameplay takes, timeline speed, Focus on (2026-12-16) - checked by `PM_TAKE=1 bash tools/bgtest.sh`, NOT yet tried by James
James: "build them all, but i do want a hotkey for starting and stopping the recording process so it can be done on the
fly in game".
- **Recording (`Takes.java`, files `TakeFile.java`):** J (`key.photomode.record`; free in his profile) or RECORD on the
  Replay tab starts / stops; starting closes photo mode, "REC 0:12" at the top. Kept tick by tick from what THIS client
  sees: every entity's place, pose, gear and synced data, block changes, particles, sounds, the clock. No time
  limit (see "No limits" below). Saved to `photomode/takes/<date>.pmtake` (6 s = 30 KB) and put on the timeline (GAMEPLAY row; its
  ... menu: Live world, this world's takes, delete).
- **Playing:** stand-ins (entity ids -6,900,000..-6,000,000) in the real world; live entities hidden and not ticked,
  server frozen, live blocks put back afterwards; nothing is sent and the save is not changed. Every frame lies between
  samples n and n + 1 with the take's own fraction (`TakeDrawMixin`). A jump (scrubbing) clears particles. Sounds only
  at 0.45x..2.05x. The sun follows the take only with HOLD DAYTIME off. A take plays only in its own world and near
  where it was recorded (toast says so).
- **Not recorded:** text / contents changes of block entities, fishing lines, who shot a projectile, entities out of
  the client's range, weather. A take belongs to the Minecraft version and mods it was made with.
- **SPEED button:** quick choices and any typed speed or length (see "No limits" below); the export menu shows the
  resulting length. Live world: the server's tick rate (lowest 1); `FastTickMixin` lets the client tick faster than
  20 a second. Measured: 4x = 80 ticks/s, 0.5x = 10. **12x reached only 119 ticks/s, not 240, in the test** (timeline
  itself ran 12x; one client tick per drawn frame at 120 fps looks like the limit, not looked into).
  Very fast timelapses of the live world therefore run the world slower than the keys; a take does not have this limit.
- **Focus on:** "+" on the focus row lists Point, you, and the characters near by (Studio, live, or the take's); the key
  stays on it. "Pull focus over": Jump, 0.25..3 s (0.5 default, ESTIMATE), From the last key; even in 1 / distance.
  Row menu "Focus follows" is gone; one focus row (old files with several still load). `Focusable.java`.
- **Checked:** zombie, player, block and crater at 12 moments identical to what was live; read back from its file;
  rack 15.4 -> 10.6 blocks over 0.5 s; speeds above; export in 3 s = 98 frames; real J key, real click on RECORD; also
  with Fresh Animations and with Iris + Alpha Piscium (`PM_EMF=1`, `iris`). PM_FB, PM_REPLAY, PM_TIME still pass.
  **Not checked:** multiplayer, Iris pictures against the live game, vehicles / riding, long takes (memory, saving
  time), the menus clicked by hand, how the sound and motion feel.
- **Bug found and fixed:** closing photo mode in the middle of an export left the menu open over the game.
- **Test trap:** the gametest framework runs one client tick to one server tick: with the server at 20/s a faster client
  drops to 20 frames a second and exports lose frames. The test speeds the frozen server up for that; not a mod bug.
  The old hang at exit came once more (Fresh Animations run, all steps done; the next run passed).

### No limits on length (James 2026-12-16: "we shouldn't have limits. if i wanna do a 20 minute timelapse i should be able to ... a massive build that could take an hour") - checked by `PM_TAKE=1`, NOT yet tried by James
- **Recording:** no time limit. It is written to its file every 5 minutes while it runs (a crash loses at most that) and
  when the game closes (`Takes.finish`). Only when takes fill 45 % of the game's memory is it saved and ended by itself;
  "memory N%" shows beside REC from 70 %. Size: 68 bytes per moving entity and tick = about 5 MB an hour each in memory
  (calculated), so 100 that never stand still = about 0.5 GB an hour, plus particles and sounds.
- **Speed / play length:** quick choices, "Type a speed" and "Type a length" (45, 20:00, 1:00:00); no upper limit.
- **Strip:** wheel over the ruler / Ctrl + wheel zooms from 1 s to everything (and past the end, without end) around the
  pointer; Shift + wheel or the bar at the bottom scrolls; the view follows the playhead. Times from a minute up read
  2:05 / 1:00:00.
- **Measured on an hour made by repeating the 6 s test take 576 times** (5184 characters, 306,000 events): 84 MB in
  memory, file 5.7 MB, written in 0.4 s, read in 0.2 s, jumps 0..4 ms; played in 20 min / 1 min / 10 s at the right
  speed, longest frame 9 ms at 120 fps. Memory-full stop, autosave and save on closing checked.
  **Not checked:** a real hour of play (more characters and particles than the test, walking far away), Shift + wheel
  with a real keyboard, dragging the scroll bar.
- File format is now PMT2; takes of the first build (never in James's profile) are not read.
- Still limited: live-world timelapses (the server ticks no faster than it can), the lists of takes and saved timelines
  show the newest 12.

## Takes compared with the live game, Gear, Players list (2026-12-16) - background-tested, NOT yet tried by James
- **Live against playback (`PM_LOOK=1`, `LookSteps`, `tools/look_diff.py`):** 107 kinds at 11 moments (walk, sneak,
  swing, hurt, riding, 600 blocks away and back): none missing, places and angles match. Run plain, with Fresh Animations,
  with Complementary and with Alpha Piscium. Left: hits / removals up to a tick late, random phases (wing flap, squid,
  guardian), the cape's sway, a dropped item by up to about 0.2 block.
- **Takes fixes for it:** `settle()` (after a jump stand-ins live through the second before the playhead), leads recorded
  (`LEAD` in `Track.rides`, file format unchanged), synced values only set when they differ.
- **Item frames ARE recorded** (they are entities).
- **On a server without the mod (`PM_MP=1`, `LongSteps`):** record, play, photos, P all work. Vanilla pop-ups wait while photo
  mode is open (`GameToastMixin`). Other players' name tags show in photos; no option to hide them.
- **Long takes (`PM_LONG=1200`):** 20 min, 60 mobs: 5.8 MB, read in 0.22 s, jumps <= 18 ms.
- **Gear (`PM_GEAR=1`, `GearSteps`):** character page rows for each slot the model can draw, on you, copies and mobs; drawn
  only (`DrawnGearMixin`), the real inventory is untouched. Armor = every item with the EQUIPPABLE component; hands =
  Combat + Tools tabs, then every non-Minecraft item that is not a block or worn. `TestItems` = a made-up mod's items.
- **Players list:** Add Character > Players offers everyone the server lists, in sight, or in the take shown. The copy
  has their skin and gear; the real one (or the stand-in) is not drawn while the copy is there. Saved scenes keep skin + gear.
- **Test traps:** Minecraft's AFK limiter (10 FPS after 10 min); PMTest2 is nobody's client, so its gear must be sent by
  hand; with the profile's mods use `-Ploader_version=0.19.5`, leave ModernFix out (its dev-only mixin crashes) and set
  `JAVA_TOOL_OPTIONS=-Djava.awt.headless=true` (else Fabric's error window opens on James's screen).
- **With the profile's own mods (all enabled ones but ModernFix):** PM_GEAR passes, shaders off.
- **The hang at the end of some test runs: cause FOUND, not the mod.** Thread dump: the render thread waits in
  `IntegratedServer.halt` while the server thread waits in Fabric's gametest `ThreadingImpl.enterPhase`: a deadlock of the
  test framework when the world closes (seen in about 1 run in 4 with the profile's mods). The framework is not in his game.
- **Installed in "Another One" 2026-12-16** at James's word; the jar before it is in the profile's `_old-jars`.
  Next: his own try (photo frame, creeper shake, controls); open: hide name tags, weather / sign text in takes.

## Hide Name Tags, players by username (2026-12-16) - background-tested (`PM_MP=1`), installed in "Another One" 2026-12-16, NOT yet tried by James
- **Studio > Scene > Hide Name Tags:** no names over players / named mobs (`TakeDrawMixin` clears the tag while the picture
  is extracted). Off after Clear Scene, like the other Hide rows.
- **Studio > Add Character > Username:** click, type (or Ctrl+V), Enter: the name is looked up at Minecraft's own servers
  (`services().profileRepository()` / `sessionService()`, off the render thread) and the copy is added with that player's
  current skin, no gear. Looked-up players stay in the Players list until the game closes; a saved scene keeps the skin.
  Unknown name: "No player named X". While typing, keys don't fly the camera. Checked with two real names and a
  made-up one. **Not checked:** no internet ("Can't reach Minecraft's servers"), Ctrl+V.

## Replay tab: WASD flies without the right mouse button (James 2026-12-16) - checked by `PM_REPLAY=1`, NOT yet tried by James
- W A S D, E (up), Q (down) move the camera; Ctrl faster, Alt slower as elsewhere. Space (play), Shift, Z / C / V stay the
  timeline's unless the right mouse button is held. Off while exporting and while a speed / length is typed. While keyed
  camera playback runs, the keys have no say (the track places the camera). This replaces the spec's 7b.1 rule.
- The hint line drops its last entries when the bar is too narrow (it vanished whole before).

## Replay: free movement, play key, arm swings, naming takes, take menu (James 2026-12-16) - background-tested, NOT yet tried by James
- **Replaces the section above:** on the Replay tab EVERY fly key works without the right mouse button (Space / Shift / Z / C / V
  too). Play / Pause has its own hotkey, **Y** (`key.photomode.play`, on the KEYS page; free in his options.txt: R, G, K are
  other mods' keys). X still pauses a shown take. Checked by `PM_REPLAY=1`.
- **Missing arm swings: cause found and fixed.** Only with his Fresh Animations player pack: it swings the arm only while
  `body_yaw == sin(sqrt(swing_progress)*pi*2)*0.2` exactly. The body turn came from the take's fraction of a tick, EMF's
  `swing_progress` (`getAttackAnim(getTickDelta())`) from the game's. `TakeSwingMixin`: a stand-in's `getAttackAnim`
  always uses the take's fraction. The takes themselves were right, so old takes swing too. LIMIT: the pack fades the swing
  in over time, so a paused moment jumped to (not played to) can show the arm at rest.
- **After a recording** the timeline is on the live world (`stopRecording` -> `useTake(null)`); the take waits in `TakeNames`.
  NAME THIS TAKE (text as Zelda's) opens in the game as soon as J stops the recording (James, same
  day; `TakeNames.Ask`, pauses single player); only takes that ended by themselves (memory full, world left) are asked for on the Replay tab; Enter saves, Esc keeps the date;
  a used name gets " (2)". `Takes.rename` runs on SAVER after the file is written; `TakeFile.NEW_NAMES` maps old names
  for timelines / undo. The list of takes to name is lost when the game closes (they keep their dates).
- **Take menu:** the button right of RECORD (LIVE WORLD / the take's name). All takes and saved timelines are listed
  (12 before); long menus scroll with the wheel.
- `PM_SWING=1` (add `PM_EMF=1`): live and replayed arm side by side, naming, menu, Y. Also run with his own mods.
- Next: James tries it; open from before: his word on the photo frame fix, creeper shake, feel of the controls.

## Focus tracks, speed track, timeline wheel (2026-12-16, James's 5th list) - checked by `PM_FOCUS=1 bash tools/bgtest.sh` (also with Iris), NOT yet tried by James
Replaces what the sections above say about the SPEED button, "Play it all in", the "Focus on" list and one focus row.
- **Focus could not be changed, cause (from the code):** a focus key of the timeline set the Camera page's own Focus Follows to
  your character / a target and left it there; a click then said "Focus <distance>" but focus stayed. Not caused by dying
  (tested: killed and respawned in camera mode, clicks focus). Now the timeline keeps its focus apart (`Timeline.focusM`,
  read in `FilterSession.pushParams`); it lets go when the camera moves or focus is set by hand. A click on the picture always wins:
  also over Focus Follows your character (back to Point) and over a fixed distance (`FilterSession.newFocus`).
- **+ TRACK:** Camera, Zoom, Speed, Focus: my character / focus point / selected mob, object or spot; as many of each as wanted.
  "+" adds the key at once. Keys of all enabled focus rows are merged by time (`merged`): the newest has the focus until the next.
  Point keys are a place in the world (so a moving camera keeps them), and focus racks over all the time from one point key to
  the next. To / from a character or selected thing: held, then a 0.5 s pull (ESTIMATE) that ENDS on the next key; "Pull focus
  over" in the key menu changes it. A selected thing that is gone: focus stays where it was last.
- **Speed keys:** hold until the next key (key menu: ramps), 1x before the first; "Type a length" = that stretch played in m:ss.
  Camera, take and live world follow (`rate()` = speed at the playhead, `advance` never jumps over a key).
- **Menus:** a second click on what opened a menu closes it. **Wheel:** over the time = zoom, over the tracks = along in time (all
  shown: through the rows), over the names = through the rows. No Ctrl / Shift wheel.
- Files: `tl_format 2`, `tl_speedtrack`, `tl_speedkey t speed ease`; older files load (one speed -> a speed key at 0).

## Speed keys make a timelapse (2026-12-16, James: "its not making a timelapse") - checked by PM_FOCUS (also with Iris), NOT yet tried by James
- **Why it looked like nothing:** HOLD DAYTIME is on while the camera is up, so sun, shadows and sky stood still at any speed;
  shader packs' own clock (clouds, water) ran in real time; and over the live world a 10x stretch was itself played 10 times
  as fast (3 s of timeline gone in 0.3 s).
- **Now:** stretches faster than 1x move the held time of day on (`Timeline.timelapseTicks`, a function of the playhead, so scrubbing,
  looping and exporting agree; 1x and slower stay held); Iris's frameTimeCounter and this mod's weather clock run at `rate()`.
- **Live world: timeline seconds = video seconds** (camera keys keep their timing, only the world runs faster / slower); a TAKE is
  retimed as before (its stretch plays 10 times as fast). Replaces "camera, take and live world follow" above for the live world.
- **Type a length:** take = that stretch played in m:ss; live world = the stretch lasts m:ss (moves the next speed key, or adds a 1x
  key; from "+" it starts at 10x). Last speed key with nothing after it: the live world plays on to the end of the strip.
- Frozen live world with speed keys: runs while the timeline plays, frozen again after.
- Limit: the live world's game ticks go only as fast as the PC manages (10x = 200 a second); the sun is exact anyway. The test
  framework ties server ticks to frames (about 60 a second), so ticks above that are NOT measured.

## Daytime track (2026-12-16, James's idea) - checked by PM_FOCUS (Iris) and PM_TAKE, NOT yet tried by James
- + TRACK > Daytime. "+" = as it is now, Sunrise / Noon / Sunset / Midnight, or a typed time. One key holds the time of day for the
  whole timeline (and does not count as the timeline's end); from key to key the sun moves evenly (key menu: other eases), always
  forward, past midnight if need be. Picture only, as DAY TIME: live world, frozen world and takes.
- Wins over HOLD DAYTIME, a take's own clock and the sun of speed stretches (`Timeline.dayAt`, read in `TimeWeather.shownTicks`).
  DAY TIME set by hand shows until the timeline plays or the playhead moves. File: `tl_daytrack`, `tl_daykey t ticks ease`.
- A jump from night to day looks washed out / black for a moment with a shader pack: its exposure adapting, not the track.

## 2026-12-17 morning: one source, 34 builds (multiversion 78d8dc6)
- Builds: Fabric 1.18.2 .. 26.4 (14), NeoForge 1.20.4 .. 26.4 (11), Forge 1.20.1 and 1.21.4 .. 26.4 (9). `bash tools/checkall.sh` =
  build all + check_mixins + check_jar: 0 problems, all jars ok. **Run it after EVERY merge**: compiling alone missed a
  broken roll hook on 1.21.1 and CubeFacesMixin left on in five versions.
- Compiles and hooks checked is NOT tested in the game: see docs/porting-notes.md for what ran.
- **Auto exposure fixed (0acbe9b):** the same view settled up to 2.3 stops apart, by whether it was reached from bright or dark
  (it held anywhere within 1/3 stop of the meter; the tone curve makes that 1 to 2 stops). Now within one 1/3 step (test
  part EXPO). References since then: `_scratch/base_26.2_ae` (plain), `_scratch/base_26.2_iris_ae` (Iris, being made).
  James's installed build (cd5a96e) does NOT have it.
- **Release jars in a clean install (tools/prodtest.sh): 6 of 6 pass** (world, photo mode, focus, photo, 2 s video, 0 mixin
  problems): Forge 1.20.1 (Java 17, video through JNA), 1.21.4, 26.2; NeoForge 1.21.1, 26.2; Fabric 26.2. It found one real
  fault (a lambda's SRG name on Forge 1.20.1, 9cf1004). Java prints one native-access WARNING on NeoForge / Forge (our
  java.lang.foreign use; harmless, a mod can't switch it off): mention it in the release notes.
- Video export before 1.20.5 runs on Java 17 through Minecraft's own JNA (legacy/foreign); loose Studio items before 1.19.4
  are our own client-only entity (legacy/PropItem).
- NeoForge 1.21.8 .. 1.21.11 have a Blaze3D validation layer that wraps textures (always on in dev runs): TileBlit.id
  unwraps it; before that a tiled photo silently came out as one frame.
- suite.sh prints WRONG when the key numbers are off: exit 0 alone proves nothing (Fabric 1.21.8 exited 0 with every focus
  distance 0.15; being fixed on mv-between).

## 2026-12-17 evening: where it stands at shutdown (multiversion, 36 builds; nothing pushed)
- **James's jar folder `E:\Minecraft\Photomode\{Fabric,NeoForge,Forge}\Photomode <MC version>.jar`: ONLY versions that
  passed everything** (his rule). 20 jars, all from the build of 682a983 (checkall 36 / 36 "0 problems | jar: ok"):
  Fabric 26.4, 26.3, 26.2, 26.1.2, 1.21.11, 1.21.10, 1.21.4, 1.21.1, 1.20.1; NeoForge 26.4, 26.3, 26.2, 26.1.2, 1.21.11,
  1.21.1; Forge 26.3, 26.2, 26.1.2, 1.21.11, 1.20.1. Add a jar when its version passes, replace all when shared code
  changes, and tell him which. Order he wants: recent popular versions first (1.20.1, 1.21.1, then 26.x / 1.21.x; 1.20.6,
  1.20.4, 1.19.2, 1.18.2 last).
- **Built this evening (James's list), checked only by GEAR + REPLAY on 26.2-fabric and 1.21.11-forge (the new things
  themselves are NOT exercised by a test, NOT tried by James):** Play with the playhead at the end starts from the start
  (`Timeline.play`); Studio `Search` row on the gear page and Add Items (`Studio.searchRow`, `typedItem`: part of an
  item's name; Enter / Esc ends typing, middle click clears); Add Items Quick Jump starts on All (about 1,400 rows with
  Type All: watch the frame time); middle click on a gear row = Default.
- **Decided by James:** lights stay before exposure (dim at night with a short shutter is right).
- **His Forge 1.21.11 freeze on a 4x photo (8072x12112, 17:29):** the window hung and Windows closed it (exit
  0xCFFFFFFF), no Java error. NOT reproduced (3 hidden runs, 6 s a photo, render thread never blocked over 0.7 s); his
  later big photos worked. Likely the graphics card shared with our test game + a video (free 2.4 GB). Branch
  `huge-photo` (ded239f, work copy `_wt\test`, NOT merged, checkall not run): "photo time" log lines, `PM_HUGE` test,
  `PM_XMX`. Next: wait for the card in short slices so the window keeps answering (fence), more reserve than 1 GB.
  Before 26.2 the 16-bit path never runs (`Mc.has16Bit()` false); the File Type row is already hidden there (his config kept png16 from 26.2).
- His "Camera Test" profile (26.2, older jar `realcamera`?) crashed 17:16 in SHELL32.dll (0xC0000005) with photo mode
  open: NOT looked into.
- **Open per version (details in docs/porting-notes.md, the wrap-up sections of each branch):**
  - NeoForge 1.21.1 (jar is in his folder on the morning's runs): rerun LOOK TIME MP SWING TILT GEAR, EXPO never ran;
    Iris day_7 / day_9 dawn pictures differ (not explained).
  - Fabric 1.21.8: plain REPLAY TIME SCENE LOOK GEAR MP SWING TILT full + FOCUS / TAKE again, Iris FOCUS SCENE again.
  - Forge 26.4: MP SWING full TILT. NeoForge shaders (1.21.11, 26.1.2, 26.2, 26.3): FOCUS SCENE full, none valid yet.
  - NeoForge 1.21.10 (TILT rerun), 1.21.4, 1.20.6, 1.20.4: plain matches, MP + shaders open. NeoForge 1.21.8: all open.
  - Forge 1.21.10 / 1.21.8 / 1.21.4: build only, no good run. Fabric 1.20.6 / 1.20.4: rerun everything.
  - 1.19.2 / 1.18.2 (Fabric + Forge): plain matches 26.2; shader runs set up in `_scratch/pm_iris`, not run; Forge
    1.18.2 FB (player's back in fb_studio_page) and TAKE to look at.
  - Fabric 1.21.4 Iris LOOK / full are old runs. 1.16.5 / 1.12.2: not started (1.16.5 first look in porting-notes).
- **Test flakes, unsolved:** sky light never arriving (about 1 run in 3; such a run is not a pass); Forge 1.20.1 MP
  login hang (test's in-process server only).

## 2026-12-18 early morning (multiversion 79a75c9; nothing pushed)
- **Middle click resets every side-window option** (James: "any menu option ... not just gear"): 28 choice / check
  rows got `.reset` (Lights, Studio, Editor, Effects, Backdrop, Time). Test `PM_MIDDLE=1` (`SideWindow.testMiddleAll`):
  lights / hold daytime / mask rows changed, then reset to their defaults: VERIFIED on 26.2-fabric.
- **NeoForge 21.11+ with Iris in dev runs:** `ValidationGpuDevice` (NeoForgeClientConfig.enableB3DValidationLayer,
  default on outside production) makes Iris crash at start (cast to GlDevice). `runClientGameTest` now writes
  `enableB3DValidationLayer = false` to `config/neoforge-client.toml` when an iris jar is in the run folder. Players
  are not affected (production = off).
- **Passed today:** NeoForge 1.21.1 all parts; Forge 26.4 all parts; NeoForge Iris FOCUS / SCENE / full on 26.2,
  26.3, 1.21.11, 26.1.2; Fabric 1.21.8 plain (all parts). Jar folder: 22 jars from 79a75c9 (Forge 26.4 added).
- **Open:** Fabric 1.21.8 Iris FOCUS (sky-light flake: rerun), then queue `_scratch/day18b.sh`: NeoForge / Forge
  1.21.10, 1.21.8, 1.21.4 all parts; Fabric 1.21.4 Iris LOOK / full. Then Fabric 1.20.6 / 1.20.4 reruns, 1.19.2 /
  1.18.2 shaders, Forge 1.18.2 FB / TAKE.

## 2026-12-18 morning, second part (multiversion 05d7a10; nothing pushed)
- **Passed (all parts, plain; shaders where a shader mod exists):** NeoForge + Forge 1.21.10 / 1.21.8 / 1.21.4, Fabric
  1.21.8, Fabric + NeoForge 1.20.6 / 1.20.4, NeoForge Iris on 1.21.10 / 1.21.8 / 1.21.4 (Iris + Sodium from Modrinth,
  sha512 checked, in `_scratch/pm_iris/<v>-neoforge`). Jar folder: 32 jars, all from 05d7a10 (copied 09:58).
- Known harmless now also: day_7 / day_9 sky colour of the game version (1.21.8 and older are yellower at sunrise);
  "picture #4" pairs shifted by a `_2` file name (two photos in one second); GEAR has 7 more lines than the base
  (search / middle click / Add Items checks added after the base was made).
- **Shader clock on old Iris / Oculus (1.6, game 1.18.2 / 1.19.2) FIXED:** their Timer is
  `net.coderbot.iris.uniforms.SystemTimeUniforms$Timer` (same fields); ShaderClockMixin now targets both names. Freeze
  Time held no shader animation there before. VERIFIED: FOCUS shader clock lines on Fabric 1.19.2 and Forge 1.18.2.
- **1.18.2 (Fabric AND Forge) ran at 12..13 fps in tests: test-only.** Vsync in the hidden test window waits ~80 ms a
  frame on 1.18.2 (render thread in glfwSwapBuffers, ~10 % CPU); 1.19.2+ are not held by it (4000+ fps with vsync on).
  `tools/suite.sh` sets `enableVsync:false` in the run folder's options.txt before every part on 1.18.*: 117 fps, and
  FB (creeper drag, replay stop), FOCUS (20 ticks/s) and TAKE then match 26.2. (An earlier note blamed Forge not saving
  options.txt: wrong, the file is saved.)
- Tests log the GL renderer at start (`[pmtest-setup] graphics card:`): RTX 5070 in every run checked.
- **1.19.2 and 1.18.2, Fabric + Forge: PASS** (all parts plain, Iris / Oculus FOCUS SCENE full, shader clock moves and
  holds). Jars added: 36 in the folder (Fabric 14, NeoForge 11, Forge 11). Extra known difference on all old versions:
  TILT picture `T_f14_1-6400s` 852x480 vs 720x480 (paired by name; also on 1.20.4 / 1.21.4, which passed).
- **Next:** 26.2 Iris FOCUS once (two-target ShaderClockMixin on new Iris), then 1.16.5 / 1.12.2 (not started).

## Worn and held things follow poses and joint edits (branch fix-pose, 2026-12-18) - checked by `PM_POSE=1` (suite part POSE)
James found by hand: a bent elbow left the sword / shield where the straight arm holds it; poses ignored boots.
- **Held things (all versions): FIXED.** The game places a held thing by the arm's own part only (`translateToHand`),
  and the forearm is our own part (Rig's `*_arm_lower`). `StudioHandMixin` wraps that call in `ItemInHandLayer`
  (`submitArmWithItem` from 1.21.9, `renderArmWithItem` before) and adds the lower half (`Rig.handFollows`: its turn
  about the elbow pivot). Nothing changes while the elbow is straight.
- **Armour on 1.21.2 .. 1.21.8: FIXED (this was the boots bug there).** `HumanoidArmorLayer` copies the character's
  model, which StudioTagMixin had already posed, then StudioPoseMixin posed the armour again: every edit twice (Sit =
  boots and leggings far off the legs, Torso = helmets and chestplates off the body). `StudioCopyMixin` now also runs
  there (removed from mixins.skip of 1.21.4 / 1.21.8): the armour gets the game's own set-up back (`Studio.copied`,
  noted in `Studio.drawing`, which StudioTagMixin now calls before applyPose).
- **Armour before 1.21.2: FIXED, before / after VERIFIED on 1.18.2-fabric.** The layer draws one model for
  chestplate, boots and helmet, copying before each, but McWorld.layer posed a model once per character: boots and
  helmet kept the game's pose under a chestplate. `McWorld.copied` now lets the next piece be posed again.
- **Elytra: follows Torso / body edits now** (`Rig.carry`: the body's change from `Rig.apply`, kept in
  `Actor.bodyCarry`, put on a model that has two wings and no body; the game draws it 2 px behind). Mob heads follow
  the head (the game reads the posed head part). Capes: from 1.21.2 the cape is part of a humanoid model and follows
  the torso; **before 1.21.2 the cape is not moved by Torso edits: not fixed, not testable** (the test player has no cape).
- **Checked (pictures `versions/<v>/build/suite/p_POSE/pose_*_{front,side,back}.png`):** copy of you, zombie,
  skeleton, armor stand in diamond helmet, gold chestplate, iron leggings, netherite boots, iron sword + shield;
  elbows -70, shoulder, Sit (Pose Bank), knees + torso + head, elytra + creeper head. 26.2-fabric, 1.18.2-fabric,
  1.21.1-neoforge, 1.21.4-fabric, 1.20.1-forge: all exit 0, 9 `pose:` lines each, pictures looked at: swords and
  shields stay in the hands with elbows bent and shoulders turned; boots on the feet in Sit and with knees bent;
  helmets / creeper heads on the turned heads; chestplates and elytras turned with the torso. The same on all five.
- **Before / after pictures** (the fix taken out for one run): 1.21.4 before = Sit puts the boots and leggings off the
  legs, Torso puts helmets and chestplates off the body (`_scratch/pose_before_1.21.4`); 1.18.2 before = boots stay
  standing under the sitting legs, helmets left the turned heads (`_scratch/pose_before_1.18.2`). Sheets:
  `_scratch/pose1214_ba_side.png`, `pose1182_ba_side.png` (left before, right after).
- Not run: Iris / Oculus with POSE, 1.21.8 / 1.21.10+ / 26.x other than 26.2 (1.21.8 shares 1.21.4's code; 1.21.9+
  share 26.2's), the cape before 1.21.2, other mods' armour models (Forge's armour model hook gives its own model:
  copyPropertiesTo is still called, so it should behave the same; not checked).
## Three hand-found bugs (James 2026-12-18; branch fix-misc)
- **Rain 100 % was one long static line:** `precipitation()` in `shaders/include/lights.glsl`: at rain 1.0 the period of a drop
  (0.45 x 0.6..1.4) was shorter than the streak (0.35 long) and every cell got a drop, so the streaks of a column joined
  into a continuous line (moving or not). Now the shortest period always leaves a gap (period 1.1 x 0.6..1.4 at 100 %),
  at most 85 % of the cells hold a drop, and heavier rain has narrower columns (more streaks side by side) and a
  stronger streak. Look numbers are ESTIMATE. Test `PM_WEATHER=1`: `wx_rain_w0` (100 %, no wind, time running),
  `wx_rain_w0_frozen`, `wx_rain_50`, `wx_rain` (before / after pictures looked at, 26.2).
- **Double exposure preview follows Exposure Blend / Second Shot:** the old preview was a plain alpha overlay (every blend
  looked the same). Now the first shot goes into a fixed texture (`textures/effect/double_first.png`, 1920x1080, input
  `DoubleFirst` of the last pass `post/blit` in all four chains; filled by `DoubleGhost.shaderValue()` from
  `Editor.apply`) and `blit.fsh` blends the live picture with it by the same four blends as `PhotoCapture.blend`
  (`E2.w` = 0 off, else blend + 1 + Second Shot step / 10). Off while a photo is taken (`wantsBigFrame`), so the second
  shot is not blended twice. Test `PM_DOUBLE=1`: `dx_live<mode>_bal4 / _bal8` (live view) next to `dx_double<mode>` (saved):
  Screen, Lighten, Darken differ by 0.4..0.6 of 255 from the saved photo; Even by ~15 only because the photo's auto
  exposure had not settled (the second shot read 106 against 80 live; inverting the Even blend of the live picture gives
  80.8, equal to the settled photo 79.5 of the other modes).
- **Editor Tone Curve empty until scrolled (1.18.2 and every version before 1.21.6):** a row cut by the window's bottom
  edge is drawn inside a scissor; before 1.21.6 the game's scissor takes GUI coordinates and ignores the units transform
  of `Ui.begin`, so the rectangle (in units) clipped everything away. `Ui.scissor` converts (x k) before 1.21.6.
  Test `PM_EDITOR=1`: `ed0_plain` right after opening the tab.
## Camera / replay stutter on 1.18.2 .. 1.21.4 (James's hand test 2026-12-18) - FIXED, measured by `PM_STUTTER=1`, NOT yet tried by James
- **Cause (measured, `tools/suite.sh <v> [iris] STUTTER`, 3840x1606, blur on, defaults):** the histogram / meter reading,
  every 12th frame. Two parts: (1) before 1.21.5 `legacy/CommandEncoder.copyTextureToBuffer` read the texture with
  `glGetTexImage` into CPU memory at once, which waits for the GPU to finish everything queued (18-24 ms a reading with
  a shader pack, 22 ms without); (2) on every version the reading made a full-size NativeImage of the frame pixel by pixel
  (`Mc.screenshot`, the game's own `Screenshot.takeScreenshot` from 1.21.5): ~9 ms on 26.2. Shaders are NOT needed for it:
  plain 1.21.4 had 75 of 908 frames over twice the median before. Nothing else showed: no camera update twice a frame,
  camera moved by real time every frame (FreeCam.frame), autofocus probes only while the camera stands still.
- **Fix:** legacy copies go through a pixel-pack buffer (`glReadPixels` from a framebuffer for colour, `glGetTexImage`
  for depth) and a fence; `CommandEncoder.poll()` at the start of each frame (FrameEndCaptureMixin, before 1.21.5 only)
  hands them over once the GPU is through (2 frames later in the tests); up to 2 buffers of 64 MB or less are kept.
  `Histogram` copies the frame into one kept buffer and reads only its sampled pixels (every 4th, as before) from the
  bytes: no NativeImage. Assumes 4 bytes R G B A a pixel, rows bottom up (the same as the game's screenshot; Vulkan
  row order on 26.2+ NOT checked: the histogram would come out upside down, the meter is symmetric but for 1 pixel).
- **Measured, fly with W (6 s), frames over 2x median / longest frame / camera step spread, before -> after:**
  1.21.4-fabric Iris 41 -> 0 / 30.6 -> 14.2 ms / 42 -> 8 %; plain 75 -> 0 / 25.8 -> 9.2 ms;
  1.20.1-forge Oculus 40 -> 0 / 32.2 -> 14.2 ms; plain 65 -> 0 / 28.3 -> 10.1 ms;
  1.21.1-neoforge Iris 39 -> 0 / 31.2 -> 15.1 ms (82 -> 89 fps); plain 68 -> 1 / 26.6 -> 12.6 ms;
  1.18.2-fabric Iris 37 -> 0 / 32.9 -> 15.9 ms; plain 51 -> 0 / 38.8 -> 13.3 ms;
  26.2-fabric Iris 4 -> 0 / 22.5 -> 13.1 ms (p95 20.4 -> 11.9). Replay playing: the same (e.g. 1.21.4 Iris 20 -> 0).
  Files: `_scratch/stutter_res/` (first runs) and `_scratch/stutter_res/v2/` (final code).
- **Seen once, not again:** the first 1.20.1-forge Oculus run had one slow frame per game tick (119 of 474) in every
  phase, readings on or off; two later runs of the same had none. Cause not found (another program busy?).
- NeoForge 1.21.1 "low fps overall": in the tests it runs as fast as 1.21.4 (89-91 fps Iris at 3840x1606 after the fix);
  his lower number is not explained by anything measured here.
- Unchanged checks after the fix: FOCUS (4.17 / 25.80 on 1.21.4-fabric, 1.20.1-forge, 26.2-fabric), EXPO (same settle
  steps as before on 1.20.1-forge and 26.2-fabric; 1.21.4-fabric old vs new reading in one build: identical but one
  meter value 0.01 apart), TAKE on 1.21.4-fabric.
- Test tools: `PM_STUTTER=1` part (StutterSteps: BEFORE rows switch the old way back on, `Histogram.testOldWay` +
  `CommandEncoder.testAtOnce`), `PM_PROFILE=1` = a 1 ms stack sampler of the render thread in the no-readings phase,
  `PM_OLDHIST=1` = a whole run with the old reading.

## 2026-12-18 evening: James's hand-test fixes (five helpers, merged; multiversion, nothing pushed)
- Merged fix-gear (search inside the open drop-down, hands offer every item), fix-pose (held items follow the elbow,
  armor / elytra follow poses and joint edits), fix-lights (Characters Only before 26.2; no mask under a shader pack =
  light everything; softer character edges under a pack), fix-misc (rain 100 %, double-exposure live blend preview,
  Editor rows clipped before 1.21.6), fix-stutter (histogram reading no longer stalls the frame). Details in the
  sections above, written by each helper.
- After the stutter merge: the full legacy class name in a `//? if` comment broke Stonecutter on 1.21.8 .. 1.21.11
  ("Ambiguous replacement"): write legacy classes as `com.mojang.blaze3d.textures.X` (forward-replaced before 1.21.5).
- All 36 build (checkall 36 x "0 problems | jar: ok"). **James asked for all 36 jars untested** (usage at 92 % of the
  week; he tests himself): copied to `E:\Minecraft\Photomode` and to his six Modrinth profiles (`E:\Minecraft\profiles\
  Photomode <loader> <version>`, made from `.mrpack` files in `E:\Minecraft\Photomode\Profiles`). NO suite was run on
  the merged code: the helpers each tested only their own branch.
- **Next:** wait for James's bug reports. Do not run test suites unless he asks (save usage). Open: capes before
  1.21.2 don't follow torso edits; halo beside characters under a pack only partly fixed; 1.16.5 / 1.12.2 not started.
## 2026-12-19 (James's hand tests; no suites except one lab run)
- Add Items: search bar across the top (`SideWindow.Row.field()`, drawn like the drop-down's bar). Players: first row
  "Add Player" bar (type, Enter = look up + add); each player has + Add and Remove (Remove = off the list via
  `REMOVED`, and their copies deleted from the scene). Two-button "+ " rows sit at the right edge (`buttonX`).
- Worn heads (skulls) on 1.21.2 .. 1.21.8: `Studio.layerIn` skips `SkullModelBase` (CustomHeadLayer already places it
  on the posed head; posing its own head part doubled every head edit). Not run in a game.
- Light edge under Iris (James 26.2, 3840x2019 window): leaf-shaped unlit patches 10..20 px inside the character's
  outline. Lab `PM_LIGHTDBG=1` (env) makes the lights pass tint depth within 10 blocks red; AFFECT part with it at
  854x480, 16:9 and 3:2 + 85 mm: depth matches the picture to the pixel, so NOT reproduced. Open: window size, his
  pack settings, or the light's screen-space shadow (asked James to try SHADOW Off). Outline pixels are now rebuilt
  from both sides' colours (lights.glsl edge branch): did not fix his case.
  James then: SHADOW Off makes no difference; with ANOTHER shader pack the band is gone: it is Complementary
  Unbound (r5.9.3) only, in his set-up (not seen at 854x480 in the test with the same pack). Left open.
## Release 1.0.0 (2026-12-19)
- GitHub (private) `itsthejimjamYT/minecraft-photomode`: `main` = multiversion; draft release v1.0.0 with the 36 jars.
- CurseForge: new project "ItsTheJimJam's Photomode", id 1886441 (Mods, Utility & QoL + Cosmetic, MIT, 3rd-party
  distribution allowed, logo = crop of James's portrait shot `release/logo/logo_c_portrait.png`). All 36 jars uploaded
  by `tools/cf_upload.py <token file> 1886441 release/1.0.0 --go` (API token made by Claude in James's Chrome, saved by
  James to `_scratch/cf_token.txt`). Waiting for CurseForge moderation.
- Release steps next time: bump `mod.version` in stonecutter.properties.toml, CHANGELOG entry, `tools/checkall.sh`,
  `tools/release.sh`, `tools/cf_upload.py` (list, then --go), `gh release create`.

## Typing on 26.3 / 26.4 (2026-12-22, James: could not type in the Add Items / Add Player search bars, 26.3 Fabric)
- Cause: 26.3 moved from GLFW to SDL, which sends typed characters only after `TextInputManager.startTextInput`. The
  game's own text boxes ask by themselves; ours are drawn by the mod and never did. Every loader on 26.3 / 26.4, also the
  drop-down searches and naming a take. 26.2 and older always send them. Release 1.0.0 has the bug.
- Fix: `TextInput.java` (every client tick while `SettingsPanelScreen.typingText()` or `TakeNames.open()`). A new typing
  field must be part of one of those two.
- The tests missed it because `typeChars` skips that switch. New part `TYPE` (`tools/suite.sh <v> TYPE`) asks SDL itself;
  without the fix it fails on 26.3 Fabric. Passed with it: see `sum.txt` of 26.3 / 26.4 all loaders, 26.2 Fabric; SWING
  (naming a take) on 26.3 Fabric.
- Installed in James's `Fabric 26.3` profile 2026-12-22 (`mods/Photomode 26.3.jar`); the one before: `_scratch/installed-backup/Photomode 26.3_before_20261222.jar`.

## Crashes with photo mode open (2026-12-22, James): resource packs changed, server left
- One cause, "Buffer already closed" in `DofParams.apply`: a resource reload closes the effect chains AND our uniform buffers
  put into them. The seven `ensureBuffer` / `pushProbe` places now make a new one when theirs `isClosed()`. Any new cached
  GPU buffer handed to a chain needs the same check.
- Leaving: a server's own pack is dropped on leaving = a reload; photo mode stayed on without a world, and with a shader
  pack `ShaderPackEffectMixin.afterLevel` also runs for the title screen. Now photo mode closes at the next tick once
  `mc.level` is null, and that hook does nothing without a world.
- Tests: suite parts `RELOAD` and `LEAVE` (both crash on 26.3 Fabric without the fix, with and without Iris). LEAVE joins the
  server once on Forge / NeoForge: server and game share one process there and the loader's own config sync fails on a second
  join (not our mod). The server pack is stood in for by a reload; a real server pack was not tested.
- 1.0.1 = these two + typing.
- Checked for 1.0.1: RELOAD + LEAVE on 14 builds from 1.18.2 to 26.4 (all three loaders, Iris on 26.3, 26.2, 1.21.11, 1.20.1),
  TYPE on 26.3 / 26.4, `full` on 26.3 Fabric; prodtest of the 1.0.1 jars on 26.2 Fabric, 1.20.1 Forge, 1.21.1 NeoForge: PASS.
  `prodtest.sh` and `checkall.sh` took the first (oldest) jar in `build/libs`; they now take the current version's.

## Release 1.0.1 (2026-12-22)
- GitHub release v1.0.1 (public, 36 jars, checked by checksum); CurseForge upload of the same 36: results in `_scratch/cf_upload_101.txt`.
- `release.sh` matched the version as a pattern (`1.0.1` also fits `0.1.0+1.18`), so 24 old 0.1.0 jars were on the GitHub
  release for a few minutes; replaced, script fixed. Read the `cf_upload.py` list before `--go`: it showed this.

## 2026-12-23: lit blocks and mobs looked see-through (James, in the trailer) - FIXED, in 1.0.2 (next section)
- Cause: `lights.glsl` guesses a surface's own colour from the average brightness of a ring round the pixel (3 % of the picture's height). Near an edge the ring took in the bright sky, so the
  rim was hardly lit and only the pale highlight lay on it: a haze with a solid middle. In 1.0.0 (its shader is the same as the 1.0.1 source had).
- Fix: `surroundings()` counts only pixels on the same face (a little for what is just beside it), never the sky; outline pixels are capped at 1.3 x the surface's average.
- Seen on 26.2 Fabric: Photon at sunrise, noon, night, and no shader pack. NOT tested on other versions or loaders, no test suite run.
- Cost at 3840x2160 with 3 lights: Photon 53 -> 48 fps, no pack 114 -> 96 fps. Lights off: the same code path as before.
- Known: very dark things (enderman) come out greyer in a strong lamp, because the guess lifts dark surfaces up to 8x (MAX_ALBEDO_GAIN); before, the bright sky partly held that back.

## 1.0.2 (2026-12-23 / 24): built, tested and RELEASED 2026-12-24
- The see-through light fix, 36 jars in `release/1.0.2` (`tools/release.sh`), checkall 36 x "0 problems | jar: ok". Only `lights.glsl` and the version differ from 1.0.1 (checked in the 26.3 / 26.4 jars).
- Shader after the review: the surface normal is worked out once (`gNormal`), 8 samples instead of 16 (same picture). 3 lamps at 4K, our passes: 1.0.1 3.24 ms, first fix 4.88, now 4.10; lamps off unchanged (0.95).
- New suite part **EDGE** (`EdgeSteps`): light gained at a face's rims against its middle (0.8 .. 1.25; with a shader pack only the lower limit, bloom adds light), lights off = no light, then mobs to look at. The 1.0.1 shader fails it, plain and with Iris.
- EDGE passes on all 36 plain, on all 25 builds with a shader mod (Iris / Oculus + Complementary; no shader mod here for NeoForge 1.20.4, 1.20.6, 26.4 and Forge from 1.21.4), on Vulkan 26.2 / 26.3 / 26.4 Fabric. `full` on 10 builds from 1.18.2 to 26.4. prodtest 26.2 Fabric, 1.20.1 Forge, 1.21.1 NeoForge: PASS.
- Enderman in a strong lamp: pale by night in 1.0.1 too; by day now evenly lit and paler. Left: the shader can't tell a dark surface from an unlit one, a lower MAX_ALBEDO_GAIN would dim lamps at night.
- Test fixes: `full` clicked the old place of "+ Add Light" since 12-19 and so skipped the brightness / drag checks (ExtraSteps); the graphics-card note stopped the JVM on Vulkan.
- **Found by these tests, in 1.0.0 / 1.0.1 too, FIXED in 1.0.2 (2026-12-24, James: "yeah fix the bugs"):**
  - 26.3 on Vulkan: any Glowing mob crashed the game, photo mode closed (access violation in nvoglv64.dll in `LevelRenderer.executeOutline`), and Lights > LIGHTS did nothing on 26.3 / 26.4. One cause: `OutlineDepthMixin` gives the outline pipelines a depth test, but from 26.3 the game's outline picture has no depth. New `OutlineTargetMixin` gives the picture and its pass their depth back (as 26.2 has); on 26.4 the two outline pipelines are also compiled for a pass with depth (`OutlineDepthMixin`, `RenderPassLayouts.COLOR_DEPTH`). The two mixins belong together.
  - LIGHTS did nothing on 1.21.4: our effects run after the level there, when `entityOutlineTarget()` is null again; `Mc.outlineTarget` now reads the field (`LevelRendererAccessor`).
  - The suite now fails on it: AFFECT runs `tools/check_affect.py` on the pictures, GLOW needs "STILL RUNNING".
  - Only the code of the 9 jars for 1.21.4, 26.3 and 26.4 changed; the other 27 have the same instructions as before (javap compared).
  - Passed after the fix: GLOW + AFFECT on all 9 builds (26.3 / 26.4 also on Vulkan); on Fabric 26.3, 26.4, 1.21.4 also EDGE, `full`, RELOAD, and GLOW + EDGE with Iris; prodtest 1.21.4 Fabric + Forge. `release/1.0.2` holds the new 36 jars. No clean install tried for 26.3 / 26.4 (none set up in `_scratch/prod`).
  - `full` on 26.4 Vulkan with Fabric's own test client: device lost at the 4K window jump, photo mode closed (known, see 26.2 at the top); with `PM_HARNESS=1` it passes on 26.4 and 26.3.
- Released 2026-12-24 at James's word: GitHub release v1.0.2 (36 jars, checksums match), CurseForge 36 of 36 uploaded (`_scratch/cf_upload_102.txt`; CurseForge's review not checked).

## 1.0.3: built, tested and RELEASED 2026-12-25
- What was found and fixed: `docs/bug-hunt-2026-12-24.md`; for players: CHANGELOG 1.0.3. checkall: 36 x "0 problems | jar: ok".
- **Final tests = the real game (James: "using the real game to test every feature properly").** `PM_SLOT=2 bash tools/tourrun.sh <v-loader>
  [iris]` plays the release jar in a real install from the title screen to the end with real mouse / keyboard input (about 9 min) and
  writes `_scratch/tour/<v>/tour.txt` + pictures. By hand: `tools/play.sh` (background), then `tools/play.py` (click, drag, key, type, shot).
  A new feature needs a part in `tools/tour.py`. Pictures: the window's back buffer, or the game's own picture on Vulkan (26.4's default).
- **1.0.2 and older crash at start on Forge 1.19.2 and 1.18.2** (a lambda's SRG name in OutlineDepthMixin; confirmed with the published
  1.0.2 jars in real installs). Fixed; `check_jar.py` finds such names. A mixin on a lambda needs the SRG name of every Forge below 1.20.2.
- `PM_SLOT=2` = a second game at a time (starts with 11 GB free; James allowed it for the night of 12-24). STUTTER alone.
- Suite part HUNTC = the faults of this hunt. Don't edit a script (tourrun, play, suite) while a queued run is reading it.
- A test's own mistakes look like bugs: check the picture first (camera at the sky, the world's rain, wrong screen).
- Released 2026-12-25 at James's word: `main` and `multiversion` = b0b8f75; GitHub release v1.0.3 (36 jars, checksums match), CurseForge 36 of 36
  uploaded (`_scratch/cf_upload_103.txt`; CurseForge's review not checked). Not installed in James's profiles.
- **Next, only on James's go:** snap to a character in Replay, drone-style shots (follow, orbit), animations a beginner can use.
  Also no caps in the scene builder (James 2026-12-25: "we should not have limits"): `Studio.MAX` 32 is the one he hit; the others are
  `Effects.MAX` 12, `Lights.MAX` 6, `Editor.MAX_MASKS` 4 (lights and masks have fixed places in the shaders: more work, costs frame rate).
- **1.0.4 READY, NOT RELEASED (2026-12-26, branch `file-window`, worktree `_wt/filewin`, made by the camera session):** CurseForge held 1.0.3 for manual review; likely (not proven) because `SystemWindow`
  opened Windows' file window with PowerShell. Now `FileWindow`, a small program run with the game's own Java and LWJGL. Window check ok in 36 of 36 real games (beside the camera mod); jars in `_scratch/pm104`.
  Not checked: that the window comes in front of a visible game. Release only on James's word; then merge into `multiversion`.
