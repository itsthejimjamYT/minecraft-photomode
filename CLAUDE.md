# Minecraft Photomode

Goal (James, 2026-12-09): bring the features built for the PC photomode (`E:\Claude\Tools\photomode-universal`, itself
grown from the Zelda mod, whose UI was based on James's Minecraft camera mod) back into Minecraft: real lens blur, the
Editor / recipes / LUTs, lights, weather, photos, tiled photos, video, posing. **No camera movement** (Flashback covers
that). Two versions wanted: one **client side** that works on every server, and one with **everything built in** (server
side, "unless we can get it working entirely as client side"). Wish: Fabric, Forge, NeoForge ... on all popular releases.

## Decisions
- **Fabric first, one version** (James, 2026-12-09: "Yes, Fabric first"). Other loaders / versions are added one at a
  time, only where wanted: each loader x version pair is its own upkeep (told to James up front; the universal PC
  photomode was paused the same day over exactly that).
- **Version = Minecraft 26.2**, not 1.21.11 as first proposed to James (Claude's correction, same day, TOLD to him;
  not yet confirmed by him): 26.2 is what he plays (profile `E:\Minecraft\profiles\Another One`: Iris 1.11.2,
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

## State (2026-12-09)
- Milestone 0: project made, renamed, git repo started, **BUILDS**. NOT run in the game. Not installed anywhere
  (the old `jimsbetterscreenshots-0.1.0.jar` is still in his profile: both at once would double the effect; swap,
  don't add).
- What the base has (from its notes, not re-verified here): aperture blur with autofocus / picked focus, P/A/S/M
  exposure, film recipes + 3 custom slots, grain, ND, histogram / meter, grids, high-res shutter (FHD..8K x
  supersample), Iris shader-pack path (depth from the pack).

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
- OK with 26.2 as the first version? (His reply named Fabric; the version was Claude's pick and then changed.)
- Does this replace Jims Better Screenshots in his profile, or live beside the camera mod only?
- Licence if photomode shader code is ported (GPL-3.0) or rewritten for this mod (stays MIT).

## Exact next step
Start a session IN THIS FOLDER. Run the built jar once in a test profile in the background (copy of the 26.2
profile's needed mods; never his live saves without a fresh backup) to confirm the renamed base works: enter photo
mode, blur, one photo, with and without an Iris pack. Then item 1 (blur comparison against photomode on the same
scene) and item 3 (lights), which is the feature the base lacks most.
