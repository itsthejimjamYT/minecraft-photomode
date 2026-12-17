# Porting notes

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
