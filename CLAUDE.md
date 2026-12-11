# Minecraft Photomode

Goal (James, 2026-12-09): bring the features built for the PC photomode (`E:\Claude\Tools\photomode-universal`, itself
grown from the Zelda mod, whose UI was based on James's Minecraft camera mod) back into Minecraft: real lens blur, the
Editor / recipes / LUTs, lights, weather, photos, tiled photos, video, posing. **No camera movement** (Flashback covers
that). Two versions wanted: one **client side** that works on every server, and one with **everything built in** (server
side, "unless we can get it working entirely as client side"). Wish: Fabric, Forge, NeoForge ... on all popular releases.

## CORRECTION (James, 2026-12-11, after first trying the jar in his profile)
"this just seems like its my old screenshot mod? we should be using the same photomode stuff as my zelda mod. ui and
all ... isnt put me in freecam mode, missing most options, no studio/posing". So:
- **Free camera IS wanted** (opening photo mode puts him in a free camera). The "No camera movement (Flashback covers
  that)" line in the goal below is superseded.
- **Same UI and options as the Zelda photo mode** (its tabs, rows and layout), not the old screenshot mod's panel.
- **Studio / posing is expected.**
- What exists on 2026-12-11 is only: the old screenshot mod renamed + a Lights tab. Everything in "To bring over" is
  still not started. Order of the work not agreed yet (asked him).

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
1. Look at `s1..s4.jpg` of a fresh `bash tools/bgtest.sh` + `tools/sheets.py` run and judge the lights' look (default
   settings); James tries the Lights tab himself (jar swap in his profile only with a fresh backup and his OK).
2. Night with Alpha Piscium: a plain game screenshot at night without photo mode, then with it, to see where the
   black comes from. James tries shaders + lights in his own worlds.
3. Then item 1 (blur comparison against photomode) and the rest of the list.
