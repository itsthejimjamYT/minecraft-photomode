# Zelda photomode: UI and behaviour specification

Taken from the code of `E:\Claude\Mods\zelda-oot-photomode` at commit `5a18b69` ("Version 1.2.0"), read 2026-12-11. Nothing here was
run; every statement is from reading the source. All file references are relative to `core\src\` of that repo
(`CameraUi.cpp:97` = `E:\Claude\Mods\zelda-oot-photomode\core\src\CameraUi.cpp`, line 97). "not found" means the code read does not
say; the file looked in is named.

Conventions used in every section:

- **g** = the GUI scale. `g = max(0.75, screenHeight / 540 * k)`, k = 0.75 / 1.0 / 1.3 for UI Size Small / Medium / Large
  (`CameraUi.cpp:2578-2583`). At 1920x1080 Medium, g = 2. Every size below given in "px" is a GUI pixel and is multiplied by g.
- Colours are written as the code has them: `0xAARRGGBB` (alpha first), or RGBA(r,g,b,a) with 0..255.
- "Zelda build" = running in Hookshot / Longshot with its adapter (`HookshotAdapter.cpp`), where camera control is "Ours"
  (`Photomode.cpp:5213-5219`).
- Sections 6 and 7b were compiled by two helper passes over the lights / studio code and the replay / photo / recipe code; their
  line references into `logic\CameraModel.cpp` may be off by a line or two (noted there).

Contents: 1 Opening / closing · 2 Free camera · 3 Menu structure · 4 Layout and look · 5 Menu input · 6 Lights and Studio ·
7 Other features · 8 Zelda-specific versus generic · 9 Not found.

---

## 1. Opening and closing

Refs: `logic\Hotkeys.cpp:9-34` (default keys), `Photomode.cpp:1727-1849` (HandleKeys), `:1851-1985` (RunAction), `:1987-2111`
(SetCameraOn), `:2115-2139` (AutoRig), `:4190-4211` (SetPanelOpen), `:735-755` (input block), `CameraUi.cpp:4165-4296` (DrawUi).

### 1.1 Keys (defaults; all rebindable in the KEYS window)

| Action id | Label shown | Default | Repeats while held | Only while camera is up |
|---|---|---|---|---|
| camera | Camera | F10 | no | no |
| settings | Settings | Tab | no | yes |
| focus | Focus | F | no | yes |
| shoot | Shoot | F8 | no | no |
| freeze | Freeze Time | X | no | no |
| step_frame | Step Frame | F3 | yes | no |
| floating_camera | Float Cam | F4 | no | no |
| hide_hud | Game HUD | F6 | no | no |
| slow_motion | Slow-Mo | F7 | no | no |
| time_slower | Time - | Ctrl+Minus | no | no |
| time_faster | Time + | Ctrl+Equals | no | no |
| time_reset | Time 1x | Ctrl+0 | no | no |
| hotsample | Hotsample | Ctrl+F8 | no | no |
| zoom_in | Zoom In | Ctrl+PageUp | yes | no |
| zoom_out | Zoom Out | Ctrl+PageDown | yes | no |
| pose_mode | Pose Mode | Ctrl+P | no | yes |
| light_lines | Light Lines | Ctrl+M | no | yes |
| help | Help (Keys) | Ctrl+H | no | yes |
| add_light | + Light | L | no | yes |
| clean_view | Clean View | P | no | yes |
| preview_blur | Blur While Editing | B | no | yes |
| snap_light | Snap Light To Camera | K | no | yes |
| record_gameplay | Record Gameplay (Replay) | F11 | no | no |

Key repeat: first repeat after 0.40 s, then every 0.06 s (`logic\Hotkeys.h:85-86`). Modifiers must match exactly (Ctrl+F8 does not
fire F8). Hotkeys only fire while the game window has focus, and not while a file picker is open, a take is being named, or the
KEYS window is open (then only Help and Camera fire) (`Photomode.cpp:1751-1768, 1844-1848`). A hotkey is never passed on to the game
(`Photomode.cpp:1685-1700`).

### 1.2 What opening does (camera key, `SetCameraOn(true)`)

| Step | Detail | Ref |
|---|---|---|
| State shown | The **viewfinder** only (framing bars, grid, focus mark, meter, histogram, FPS, two text lines at the bottom). The menu is NOT open; the Settings key (Tab) opens it. Clean View is switched off. | `Photomode.cpp:2022`, `CameraUi.cpp:4204-4206` |
| Free camera | Switched on at once where the game allows it (`AutoRig`): the camera "floats" from the game camera. Closing puts the player camera back only if opening switched it on. | `Photomode.cpp:2130-2133, 2135` |
| Time | NOT frozen by default. Frozen on open only if `Freeze When Opened` = On (default Off); otherwise the Freeze key (X). | `Photomode.cpp:2126-2129`, `Photomode.h:395` |
| Time of day | Held: "Hold Daytime" starts On each time the camera opens (Zelda clock). | `Photomode.cpp:2001-2003` |
| Game HUD | Hidden (if the adapter can and it was visible); shown again on close only if opening hid it. | `Photomode.cpp:2010-2013, 2093` |
| Player input | Keyboard: while the free camera floats, or the menu / KEYS window / focus picker / an open list is up, **every key is kept from the game** (mode 2); with the camera up but not floating, only non-movement keys are kept from it (mode 1). Mouse movement is kept from the game while the menu / pickers are open or the camera floats; mouse buttons and wheel are photomode's the whole time the camera is up. | `Photomode.cpp:738-754`, `InputBlock.cpp:199-207` |
| Player safety | God mode on (no damage) while the camera is up. Zelda-specific. | `Photomode.cpp:1995` |
| Game's own far blur | Switched off while the camera is up. Zelda-specific. | `Photomode.cpp:1994` |
| Frame generation | Off while the camera is up unless Smooth Motion is on, time is running and the frame is not vertical. Zelda-specific. | `Photomode.cpp:1991-1992` |
| Lens | The FOV for the current focal length is applied (`ApplyFov`). | `Photomode.cpp:2021` |
| Pending take name | If a recorded take waits for a name, the name box opens. | `Photomode.cpp:1999` |

### 1.3 Opening / closing the menu

| Action | Effect | Ref |
|---|---|---|
| Settings key (Tab) | Menu open / closed; also leaves Clean View, closes any open list. | `Photomode.cpp:1863-1868` |
| On open | Focus picking ends; the menu pointer is placed at 50 % of the width, 55 % of the height. | `Photomode.cpp:4196-4199` |
| On close | Settings are saved (ini), any slider drag ends. | `Photomode.cpp:4200-4209` |
| Esc (one step per press, first that applies) | stop a playing camera path -> close the KEYS window -> close an open list -> leave focus picking -> leave pose mode -> close the menu (back to the viewfinder). Esc never closes the camera itself. | `Photomode.cpp:1775-1784` |
| Clean View key (P) or the `HIDE PHOTOMODE` button | Hides all photomode drawing (menu, viewfinder marks, toasts); only the framing bars stay. Ends drags / pose mode / focus picking and closes the menu. Pressing it again shows everything and reopens the menu if it was open. | `Photomode.cpp:1869-1883`, `CameraUi.cpp:4214-4230` |

### 1.4 What closing restores (camera key again, `SetCameraOn(false)`)

`Photomode.cpp:2023-2108`. Menu, KEYS window, focus picking, open list and pose mode close; then:

| Put back / cleared | Detail |
|---|---|
| Camera | free camera off (if opening started it), game FOV (`SetHorizontalFov(0)`), view roll 0 (vertical frames) |
| Time | unfrozen (if opening froze it); Hold Daytime off |
| Game HUD | shown (if opening hid it) |
| Weather | the game's own weather (index 0 `Game's`) |
| Lights | all world lights deleted, undo history cleared |
| Studio | all placed characters / items removed, Link back where he stood, joint editing off, hide Link / monsters / NPCs / animals off, backdrop off (style Sweep, edge Soft, distance +1 m) |
| Focus | Focus Follows back to Point, target forgotten |
| Editor | `SHOW EDIT` back to On (the edit itself stays) |
| Typing boxes | time-of-day and duration typing cancelled |
| Game effects | god mode off, far blur back, frame generation back |
| NOT restored on close | camera settings (aperture, recipe, grade, masks ...): they last until the game closes. At the next game start everything is default again except: UI Size, Camera Collision, FPS Counter, Smooth Motion, per-game depth calibration, side-window positions, folded Editor sections, hotkeys, photo folder, save states (`CameraUi.cpp:2460-2549`). |

---

## 2. Free camera

Refs: `HookshotAdapter.cpp:756-808` (Fly), `:11096-11138` (SetFlyScale, MouseLook), `WorldLights.cpp:2457-2481` (ModifierWheel),
`Photomode.cpp:1598-1602` (mouse look routing), `:2143-2189` (range), `:3908-4049` (collision), `:4727-4761` (FOV, zoom),
`CameraUi.cpp:2855-2869` (the key list shown to the user).

### 2.1 Controls (Zelda build)

| Input | Effect | Constant |
|---|---|---|
| W / S | forward / back along the view direction (pitch included) | 4.0 m/s base |
| A / D | strafe left / right (horizontal) | 4.0 m/s |
| E or Space | up (world up) | 4.0 m/s |
| Q or Shift | down. Shift does not move down while the left mouse button is held (gizmo drags). | 4.0 m/s |
| Ctrl held | fast | speed x4 |
| Alt held | slow | speed x0.2 (both held: x0.8) |
| Z / C | roll left / right; not while Ctrl is held (Ctrl+Z = undo) | 30 deg/s, clamped to -90..+90 deg |
| V | level the roll (roll = 0) | |
| Mouse move | look: yaw += dx * k, pitch -= dy * k | k = 0.1 deg per mouse count x look sensitivity x zoom factor; pitch clamped to -89.9..+89.9 |
| Zoom factor of the look | `clamp(sqrt(tan(halfFov) / tan(game halfFov)), 0.25, 1.0)` when photomode sets the FOV, else 1: looking slows down when zoomed in | `HookshotAdapter.cpp:11131` |
| Alt + wheel | flight speed x1.25 (up) or x0.8 (down), clamped 0.05..20, snaps to 1 within 0.03; toast `Flight speed x{:.2f}` (1.5 s) | `WorldLights.cpp:2461-2476` |
| Ctrl + wheel | look sensitivity x1.25 / x0.8, clamped 0.1..5; toast `Look sensitivity x{:.2f}` | same |
| Wheel (plain, over the picture) | zoom: next / previous focal-length stop | 2.4 |
| Zoom In / Zoom Out keys | same as wheel (Ctrl+PageUp / Ctrl+PageDown, repeating) | |
| Float Cam key (F4) | free camera on / off; toasts `Floating camera` / `Camera back on the player` | `Photomode.cpp:1948-1953` |

Movement is eased: velocity moves towards the wanted velocity with `k = 1 - exp(-dt / 0.08)` each frame (time constant 0.08 s);
a velocity under 0.001 m/s with no key held is set to 0 (`HookshotAdapter.cpp:786-791`). Speed unit: metres per second (the game's
unit is one metre). Flight speed and look sensitivity start at 1.0 at every game start (`CameraUi.cpp:2540-2542`); `RESET ALL` puts
them back to 1.

When the mouse looks: always with the menu closed; with the menu open only while the **right mouse button is held**; never while the
KEYS window is open (`Photomode.cpp:1598`). The Windows cursor is hidden and held at the window centre while flying
(`CameraUi.cpp:4261-4277`, `Photomode.cpp:1575-1578`). The fly keys keep working while the menu is open (flying is paused only by the
KEYS window, a file picker, take naming, or a playing camera path: `Photomode.cpp:1757, 1764, 1770`, `HookshotAdapter.cpp:771`), except
on the Replay tab, where they work only while the right button is held (see 7b.1). The arrow keys do not move the camera in the Zelda
build (they drive the menu).

**Gamepad:** not found for the Zelda build: `HookshotAdapter.cpp` `Fly` reads the keyboard only, and `CameraUi.cpp` `MenuKeys` reads
the keyboard only. (The universal camera for other games has one, `UniversalCamera.cpp:354-368`: left stick move, right stick look
at 90 deg/s, triggers up / down, shoulders roll, Y level, A x4, B x0.2, dead zone 0.24 with a squared response, base 5 m/s, arrow
keys look. Not used in Zelda.)

### 2.2 Limits

| Limit | Behaviour | Constants | Ref |
|---|---|---|---|
| Camera Range (cell, default `No limit`) | The origin is where the floating camera is 15 frames after it starts. Beyond the radius the camera is put back on the sphere (at 0.998 r). Toast once: `Camera range {r} m (Camera page: Cam Range)`. If the camera stays more than 2 r away for over 30 frames (teleport, new level) the origin moves there. | 5 / 10 / 15 / 30 m / none; slack 1.002 r | `Photomode.cpp:2143-2189` |
| Camera Collision (cell, default On) | From the picture's depth, an 8x8 grid of samples. Inner 4x4 samples: the 3rd-nearest distance is "nearest". A move that brings it under **0.35 m** and nearer than before has its forward part taken back (the camera slides along the surface; near the floor only the horizontal part of forward counts). | kLimit 0.35 m | `Photomode.cpp:4022-4045` |
| Floor | Bottom two grid rows, samples within 4.5 m and at least 0.08 m below the camera: their median height is the floor. The camera's Z may not go under floor + 0.25 m (never set above the camera's current Z). Floor rises at most 0.10 m per update and only while moving horizontally more than 0.40 m above it; a drop of more than 1.5 m while descending is ignored; forgotten after 3 m of horizontal travel without samples. | see text | `Photomode.cpp:3976-4019` |
| Off conditions | No collision while a photo sequence / tiled shot runs, while the live blur moves the lens, when fewer than 3 inner samples exist (sky), or after a jump of more than 2 m between two frames (ESTIMATE in source). A FOV change never triggers a push. | | `Photomode.cpp:3915-3966` |
| Distance from player | none other than Camera Range | | |

### 2.3 Reset

No single "reset camera" key was found. Float Cam (F4) off and on restarts the camera at the game camera; V levels the roll; Save
State / Load State stores and returns to a framing (3.6); middle-click on `Focal Length` returns to 50 mm. (Looked in
`logic\Hotkeys.cpp`, `Photomode.cpp` RunAction.)

### 2.4 Focal length and FOV

| Item | Value | Ref |
|---|---|---|
| Lens | one zoom, 14-600 mm, default 50 mm | `CameraUi.cpp:209-234` |
| Stops | 14, 16, 18, 20, 24, 28, 35, 40, 50, 58, 65, 85, 100, 105, 135, 150, 200, 300, 400, 500, 600 mm | `logic\CameraMath.cpp:25-26`, `logic\CameraModel.cpp` FocalStops |
| Zoom step | wheel up / Zoom In = next longer stop, down = next shorter; clamped at the ends | `Photomode.cpp:4742-4761` |
| FOV sent to the game | horizontal: `hfov = 2 * atan(sensorWidth / (2 * focal))`, sensor width 36 mm (Full Frame; the Sensor cell is hidden) | `Photomode.cpp:4727-4736`, `logic\CameraMath.cpp:46-47` |
| Examples | 14 mm = 104.3 deg, 50 mm = 39.6 deg, 600 mm = 3.4 deg horizontal (computed from the formula) | |
| Game cannot zoom | error toast at most every 3 s: `This game can't zoom yet: start it once with photomode (Always Ready), then the lens zooms for real`; the Focal Length cell is hidden | `Photomode.cpp:4744-4751`, `CameraUi.cpp:1403` |
| Vertical frames | aspect taller than wide: the view is rolled 90 deg and shown upright and centred, so the long side uses the full screen width (`Vertical` = Rotate, fixed in Zelda) | `Photomode.cpp:118, 4568-4597` |

---

## 3. Menu structure

Refs: `CameraUi.cpp:97-2445` (BuildTabs), `:2617-2679` (which cells show, paging), `:3259-3263` (side windows),
`WorldLights.cpp:4220-4224` (side-window row sources).

### 3.1 The tab bar, in order

Tab titles are drawn in upper case (`CameraUi.cpp:4489`). Built at `CameraUi.cpp:1850`, Studio inserted before Time / Weather at
`:2442-2443`.

| # | Title on screen | Internal name | Where its controls are | Shown when |
|---|---|---|---|---|
| 1 | `CAMERA` | Camera | bottom strip, 2 pages | always |
| 2 | `RECIPES` | Recipes | bottom strip, 3 pages | always |
| 3 | `SHOT` | Shot | bottom strip, 1 page | always |
| 4 | `STUDIO` | Studio | side window (strip row empty) | only where characters can be placed (`hookshot::CanBuildScene()`) |
| 5 | `TIME / WEATHER` | Time / Weather | side window (strip row empty) | always |
| 6 | `LIGHTS` | Lights | side window (strip row empty) | always |
| 7 | `EDITOR` | Editor | side window (strip row empty) | always |
| 8 | `SAVE STATE` | Save State | bottom strip, 1 page | always |
| 9 | `REPLAY` | Replay | timeline strip above a lowered bar (7b.1); no side window | always |
| 10 | `DISPLAY` | Display | bottom strip, 1 page | always |
| 11 | `ADVANCED SETTINGS` | Advanced Settings | bottom strip, 1 page | always |

There is no "Hotkeys" tab: rebinding is in the KEYS window (3.12). The strip shows no cells for Lights, Editor, Studio and Replay
(`CameraUi.cpp:2622`); Time / Weather has no cells at all (`:1844-1845`). On those tabs the bottom row holds only the shutter button
(not on Replay).

Right end of the bar, from the right edge leftwards: `RESET ALL`, `RESET PAGE`, `KEYS  <help key>` (e.g. `KEYS  Ctrl+H`),
`HIDE PHOTOMODE  <clean view key>` (e.g. `HIDE PHOTOMODE  P`) (`CameraUi.cpp:4475-4476, 4514-4517`).

### 3.2 Strip cell rules (all strip tabs)

| Rule | Detail | Ref |
|---|---|---|
| Hidden cells | A cell is left out when its `hidden()` is true or its lock is 2 ("needs something this game lacks"). No "n/a" is shown in the Zelda build. | `CameraUi.cpp:2624-2627` |
| Lock 1 | Value drawn grey; cannot be stepped. On the Camera tab ` · A` is appended (value set by the auto mode). | `CameraUi.cpp:4554-4560`, `:78-84` |
| Label | upper-cased label on the first line | `:4561` |
| Value | second line. Hovered and not a button: `< value >`. | `:4556-4562` |
| Kinds | list (wheel steps, click opens the list when more than 2 options, a 2-option cell flips on click) and button ("action": click runs it) | `:4036-4050` |
| Reset | middle-click = the cell's default | `:3951-3954` |
| Saved to ini | cells with a key, as the option text; but only preferences are read back at game start (1.4) | `:2551-2562, 2460-2492` |

### 3.3 CAMERA tab (strip; order after `prioritize`, `CameraUi.cpp:1396-1437, 1638`)

| # | Label (shown upper-case) | Options / format | Default | Notes / hidden when | Ref |
|---|---|---|---|---|---|
| 1 | `Shooting Mode` | `P`, `A`, `S`, `M` | `M` | | `:163, 1420` |
| 2 | `Focal Length` | the 21 stops as `{:.0f}mm` (`14mm` .. `600mm`); value `{:.0f}mm` | `50mm` | hidden when the game cannot zoom | `:209-234, 1402-1403` |
| 3 | `Aperture` | `f/1.4`, `f/1.6`, `f/1.8`, `f/2`, `f/2.2`, `f/2.5`, `f/2.8`, `f/3.2`, `f/3.5`, `f/4`, `f/4.5`, `f/5`, `f/5.6`, `f/6.3`, `f/7.1`, `f/8`, `f/9`, `f/10`, `f/11`, `f/13`, `f/14`, `f/16`, `f/18`, `f/20`, `f/22` (label rule in 7b.7: no decimals from 4 up) | `f/2.8` | lock 1 (` · A`) when the mode sets it | `:164` |
| 4 | `Shutter Speed` | 55 values `1/8000` .. `30"` (list and label rule in 7b.7) | `1/1000` | wheel direction reversed (up = faster); lock 1 when the mode sets it. Hint: `A slow shutter (1/30 or slower) with time running takes a real long exposure: what moves blurs. Freeze time (X) for a still scene.` | `:165-166, 1404-1407` |
| 5 | `ISO` | `AUTO`, `50`, `100`, `125`, `160`, `200`, `250`, `320`, `400`, `500`, `640`, `800`, `1000`, `1250`, `1600`, `2000`, `2500`, `3200`, `4000`, `5000`, `6400`, `8000`, `10000`, `12800`, `16000`, `20000`, `25600`, `32000`, `40000`, `51200`; value with auto: `AUTO {iso}` | `100` (auto off) | | `:167-187` |
| 6 | `Exposure Comp.` | -5.0 .. +5.0 EV in 1/3 steps (31 values), label e.g. `0.0 EV`, `+1.3 EV` | `0.0 EV` | | `:156, 188` |
| 7 | `White Balance` | `2500K`, `2900K`, `3200K`, `3600K`, `4000K`, `4400K`, `4800K`, `5200K`, `5500K`, `5900K`, `6300K`, `6800K`, `7300K`, `8000K`, `9000K`, `10000K` | `5500K` | | `:157, 189` |
| 8 | `Realistic Exposure` | `Off`, `On` | `Off` | Hint: `On: aperture, shutter and ISO change the brightness like a real camera. Off: they only change depth of field and motion blur.` | `:200, 1414-1416` |
| 9 | `ND Filter` | `Off`, `ND8`, `ND64`, `ND1000` | `Off` | | `:190` |
| 10 | `Focus` | `AF Point`, then `0.3 m`-style distances for 0.3, 0.5, 0.7, 1, 1.5, 2, 3, 4, 5, 7, 10, 15, 20, 30, 50, 100 m and infinity (label rule in 7b.6) | `AF Point` (manual default 3 m) | value `AF n/a` when no depth / trace is available | `:241-264` |
| 11 | `Focus Follows` | `Point (+)`, `Link`, `Target (what the + is on)` / `Target: <name>` | `Point (+)` | Hint: `Point: autofocus at the + mark. Link: stays on Link. Target: stays on what the + is on when you pick it (a monster, a character, the bomb in a replay; scenery: that spot).` | `:1423-1432`, 7b.6 |
| 12 | `Depth of Field` | `Off`, `On` | `On` | | `:265` |
| 13 | `Camera Range` | `5 m`, `10 m`, `15 m`, `30 m`, `No limit` | `No limit` | | `:203` |
| 14 | `Camera Collision` | `Off`, `On` | `On` | a kept preference | `:202` |
| 15 | `Freeze When Opened` | `Off`, `On` | `Off` | | `:201` |

15 cells = 2 pages of 8 (14 = 2 pages when Focal Length is hidden).

### 3.4 RECIPES tab (strip, `CameraUi.cpp:270-358`, renamed from Film at `:1663`)

| # | Label | Options / format | Default | Ref |
|---|---|---|---|---|
| 1 | `Recipe` | the 21 recipe names (7b.5), wheel direction reversed (`:3945`) | first recipe | `:272-274` |
| 2 | `Strength` | `0%` .. `150%` step 10 | `100%` | `:275-281` |
| 3 | `Highlights` | `-5` .. `+5` step 1, format `{:+}` (so `+0`) | `+0` | `:284-295` |
| 4 | `Shadows` | same | `+0` | `:296` |
| 5 | `Saturation` | same | `+0` | `:297` |
| 6 | `Warmth` | same | `+0` | `:298` |
| 7 | `Clarity` | same | `+0` | `:299` |
| 8 | `Grain` | `0%` .. `100%` step 5 | `0%` | `:300-310` |
| 9 | `Grain Size` | `1x`, `1.3x`, `1.6x`, `2x`, `2.5x`, `3x`, `4x`, `5x`, `6x` | `1x` | `:311-315`, `Photomode.h:629` |
| 10 | `Grain Roughness` | `0%` .. `100%` step 5 | `50%` | `:316-324` |
| 11 | `Vignette` | `-100` .. `+100` step 5; `0` without sign, others `{:+}` | `0` | `:325-333` |
| 12 | `Bloom` | `Off`, `On` | `Off` | `:348` |
| 13 | `Bloom Strength` | `0%` .. `100%` step 5 | `30%` | `:349` |
| 14 | `Bloom Size` | same | `50%` | `:350` |
| 15 | `Bloom Threshold` | same | `60%` | `:351` |
| 16 | `Chromatic Aberration` | `Off`, `On` | `Off` | `:352` |
| 17 | `CA Strength` | `0%` .. `100%` step 5 | `30%` | `:353` |
| 18 | `Save / Export Recipe` | button, value `Save`; opens a save-file dialog | | `:356` |
| 19 | `Import Recipe` | button, value `Open`; opens a file dialog (recipe or .cube) | | `:357` |

19 cells = 3 pages.

### 3.5 SHOT tab (strip, `CameraUi.cpp:1577-1602`)

| # | Label | Options / format | Default | Notes | Ref |
|---|---|---|---|---|---|
| 1 | `Photo Size` | `Screen`, `2x`, `3x`, `4x`; value shows the photo's pixel size: `Screen {w}x{h}`, `2x {w}x{h}` ... (the framed crop times the size) | `Screen` | keeps Tiled Shot in step (2x = 2x2 tiles ...) | `:464-479` |
| - | `Size Method` | `Auto`, `Hotsample`, `Tiled` | `Auto` | hidden in Zelda (always tiles) | `:1580, 1653` |
| 2 | `Aspect` | `Native`, `2.39:1`, `21:9`, `1.85:1`, `16:9`, `3:2`, `4:3`, `5:4`, `1:1`, `4:5`, `3:4`, `2:3`, `9:16` | `3:2` | | `:441` |
| 3 | `File Type` | `PNG 8-bit`, `PNG 16-bit` | `PNG 16-bit` | | `:495, 1601` |
| 4 | `Double Exposure` | button; value `Off` / `First shot` / `Second shot` / `Saving` | `Off` | click toggles; middle-click switches it off | `:1582-1585` |
| 5 | `Exposure Blend` | `Even`, `Screen`, `Lighten`, `Darken` | `Even` | shown only while Double Exposure is on | `:1589-1591` |
| 6 | `Second Shot` | `10%` .. `100%` step 10 | `50%` | shown only while Double Exposure is on | `:1592-1594` |
| 7 | `Save To` | button; value = the folder path, shortened to `...` + last 12 characters when longer than 15 | | click opens a folder picker; middle-click = default folder, toast `Photos go to {path}` | `:496-506` |

### 3.6 SAVE STATE tab (strip, `CameraUi.cpp:1812-1839`)

| # | Label | Value | Enabled | Ref |
|---|---|---|---|---|
| 1 | `Save State` | button `Save ({n} saved)` | always | `:1814-1817` |
| 2 | `State` | list of saved state names, or `none` | lock 1 when none saved | `:1818-1831` |
| 3 | `Load State` | button `Load` / `-` | lock 1 when none | `:1832-1834` |
| 4 | `Delete State` | button `Delete` / `-` | lock 1 when none | `:1835-1837` |

Notice (shown above the strip when the game camera is unknown): `Save states need the game's camera (Hookshot / Longshot adapter).`
What a state holds and its file: section 6.11.

### 3.7 DISPLAY tab (strip, `CameraUi.cpp:510-519`)

| # | Label | Options | Default | Notes |
|---|---|---|---|---|
| 1 | `Grid` | `Off`, `Thirds`, `Phi`, `Center`, `Diagonal`, `Grid 4x4` | `Thirds` | lines at 1/3, 2/3; 0.382, 0.618; 0.5; both diagonals; 0.25, 0.5, 0.75 (`:4326-4336`) |
| 2 | `Histogram` | `Off`, `RGB`, `Luma` | `RGB` | |
| 3 | `Meter` | `Off`, `On` | `On` | |
| 4 | `FPS Counter` | `Off`, `On` | `On` | a kept preference |
| 5 | `Metering` | `Matrix`, `Center`, `Spot` | `Center` | |
| 6 | `Overlay` | `Top Right`, `Top Left`, `Btm Right`, `Btm Left` | `Top Right` | the histogram's corner |
| 7 | `Opacity` | `100%`, `75%`, `50%`, `25%` | `100%` | histogram opacity; wheel reversed |
| 8 | `UI Size` | `Small`, `Medium`, `Large` | `Medium` | g x0.75 / x1.0 / x1.3; a kept preference |

### 3.8 ADVANCED SETTINGS tab (strip; what is visible in the Zelda build)

Built at `CameraUi.cpp:1606-1664`; Zelda hides most of it at `:1649-1652`; cells needing a missing capability are also dropped.

| # | Label | Options / value | Default | Ref |
|---|---|---|---|---|
| 1 | `Build Pose Bank` | button; value `not built yet` / `built (click: rebuild)` / while running `{job}/{jobs} {character} (click: cancel)` | | `:588`, `PoseBankBuild.cpp:99-109` |
| 2 | `Game HUD` | `Shown`, `Hidden` | hidden while the camera is up | `:649-658` |
| 3 | `Blur Quality` | `16 samples`, `32 samples`, `64 samples`, `128 samples` | `32 samples` | `:267`, `logic\CameraModel.h:66, 88` |
| 4 | `Settle Frames` | `0 fr` .. `8 fr` | `2 fr` | `:446` |
| 5 | `Live Blur` | `Off`, `On` | `On` | `:679` |
| 6 | `Smooth Motion` | `Off`, `On`, `Auto` | `On` | `:689` (a kept preference) |
| 7 | `Show Depth` | `Off`, `Depth`, `Focus` | `Off` | `:690` |

Cells that exist but are hidden in Zelda (do not copy as menu items): `Freeze Time (any game)`, `Hide HUD (any game)`,
`Flip Up/Down`, `Free Camera (any game)`, `Start With Photomode`, `Restart Game`, `Free Camera` (Player / Floating), `Game Time`
(Running / Frozen), `Game Speed` (1/64x .. 8x), `Slow-Mo` (x0.5, x0.25, x0.1, x0.05, x0.01), `Scene Light` (Auto, Daylight,
Overcast, Sunset, Dusk, Night, Moonlight), `Sensor`, `Motion Blur`, `Motion Blur Samples` (Auto, 4, 8, 16, 32, 64, 128, 256),
`Noise Clean-up Frames` (Off, 8 / 16 / 32 / 64 frames; default 16), `Camera Control` (Game's / Ours), `Tiled Photo` (Off, 2x2,
3x3, 4x4, 6x6, 8x8), `Depth Buffer`, `Find Depth`, `Depth Direction`, `Depth Near Limit`, `Depth Far Limit`,
`Game's Field Of View`, `Blur Boost`, `Blur Style`, `Hide HUD` (in photos, fixed On), `Vertical` (fixed Rotate), and all the old
round-the-subject light and screen-light cells (`:1659-1662`; listed in 6.12-6.13).

### 3.9 Tabs drawn as a side window

| Tab | Window title | Rows | Section |
|---|---|---|---|
| Lights | `LIGHTING` | 6.4 | 6.1-6.5 |
| Studio | `STUDIO`, or the selected character's name | 6.6, 6.8, 6.9 | 6.6-6.11 |
| Editor | `EDITOR` | 3.10 | 3.10, 7.3 |
| Time / Weather | `TIME / WEATHER` | 3.11 | 3.11 |

Window look, row kinds and input: 6.1 and 6.2 (they apply to all four).

### 3.10 EDITOR window rows (`CameraUi.cpp:360-436, 3270-3560`; chips `WorldLights.cpp:5141-5187`, add-mask menu `:5384-5399`)

Top of the window: title `EDITOR`, a square `+` button right of it (adds a mask; greyed at 4), then a chip row: `FULL FRAME`,
then one chip per mask `{n} RADIAL` / `{n} LINEAR` / `{n} SUBJECT` (too narrow: `FULL`, `1`, `2` ...). The picked chip is filled
accent with dark text; a disabled mask's chip is grey. `+` opens a small menu (150 px wide, rows 19 px): `+ Radial`,
`+ Linear Gradient`, `+ Subject (Depth)`, `+ Vignette`; at 4 masks the entries are grey and `Up to 4 masks` shows under it in
RGBA(242,92,92,255) (toast when tried: `Up to 4 masks: delete one first`).

Every section heading folds (click; state saved). Sliders show their value text left of the bar. Rows on the **Full Frame** layer,
in order:

| Section | Row label | Kind | Range / step / format | Default |
|---|---|---|---|---|
| `Basic` | `SHOW EDIT` | choice | `On (After)` / `Off (Before)` | On |
| | `EDIT OPACITY` | slider | 0..100 %, `{:.0f}%` (disabled while SHOW EDIT is off) | 100 % |
| | `Temperature` | slider | -100..+100 step 1, `{:+}` | +0 |
| | `Tint` | slider | -100..+100, `{:+}` | +0 |
| | `Exposure (EV)` | slider | -200..+200 steps shown as `{:+.2f}` of value x 0.025 (= -5.00..+5.00 EV) | +0.00 |
| | `Contrast`, `Highlights`, `Shadows`, `Whites`, `Blacks`, `Clarity`, `Vibrance`, `Saturation` | sliders | -100..+100, `{:+}` | +0 |
| `Tone Curve` | (graph) | point curve, 140 px high | click empty = add a point, drag = move (x kept between its neighbours), double-click a point = delete (`WorldLights.cpp:5730-5781`) | no points |
| | `Point Curve` | button `Reset Points` | | |
| | `Parametric Curve` | sub-heading (not clickable) | | |
| | `Darks`, `Shadows`, `Lights`, `Highlights` | sliders | -100..+100, `{:+}` | +0 |
| `Color Mixer / Hue` | `Red`, `Orange`, `Yellow`, `Green`, `Aqua`, `Blue`, `Purple`, `Magenta` | sliders | -100..+100, `{:+}` | +0 |
| `Color Mixer / Saturation` | the same 8 | sliders | -100..+100 | +0 |
| `Color Mixer / Luminance` | the same 8 | sliders | -100..+100 | +0 |
| `Color Grading` | `Shadows Hue` | hue slider | 0..359, `{} deg` | 0 deg |
| | `Shadows Saturation` | slider | 0..100, plain number | 0 |
| | `Shadows Luminance` | slider | -100..+100, `{:+}` | +0 |
| | `Midtones Hue`, `Midtones Saturation`, `Midtones Luminance` | as Shadows | | |
| | `Highlights Hue`, `Highlights Saturation`, `Highlights Luminance` | as Shadows | | |
| | `Balance` | slider | -100..+100, `{:+}` | +0 |
| `Effects` | `FILM GRAIN` | slider | 0..100 %, `{}%` | 0 % |
| | `GRAIN SIZE` | slider, 9 steps | `1x`, `1.3x`, `1.6x`, `2x`, `2.5x`, `3x`, `4x`, `5x`, `6x` | 1x |
| | `GRAIN ROUGHNESS` | slider, step 5 | 0..100 %, `{}%` | 50 % |
| | `VIGNETTE` | slider, step 5 | -100..+100; `0` or `{:+}` (left lighter, right darker) | 0 |
| | `BLOOM` | choice | `On` / `Off` | Off |
| | `BLOOM STRENGTH` | slider, step 5 | 0..100 %, `{}%` (disabled while Bloom is off) | 30 % |
| | `BLOOM SIZE` | slider, step 5 | 0..100 % | 50 % |
| | `BLOOM THRESHOLD` | slider, step 5 | 0..100 % | 60 % |
| | `CHROMATIC ABERRATION` | choice | `On` / `Off` | Off |
| | `CA STRENGTH` | slider, step 5 | 0..100 % (disabled while off) | 30 % |
| `Camera Calibration` | `Shadows Tint` | slider | -100..+100, `{:+}` | +0 |
| | `Red Hue`, `Red Saturation`, `Red Luminance`, `Green Hue`, `Green Saturation`, `Green Luminance`, `Blue Hue`, `Blue Saturation`, `Blue Luminance` | sliders | -100..+100, `{:+}` | +0 |
| `Imported LUT` | `LUT Amount (%)` | slider | 0..100, plain number (disabled without a LUT) | 100 |
| | `IMPORT .CUBE` | button `Open File` | | |
| | `REMOVE LUT` | button `Remove` (disabled without a LUT) | | |

Row order inside Color Grading as built (`CameraUi.cpp:426-435`): Shadows Hue, Shadows Saturation, Shadows Luminance, Midtones
Hue, Midtones Saturation, Midtones Luminance, Highlights Hue, Highlights Saturation, Highlights Luminance, Balance. Camera
Calibration as built: Shadows Tint, then Red Hue / Saturation / Luminance, Green ..., Blue ....

With a **mask** chip picked, a section comes first, headed `Mask {n}: Radial` / `Linear Gradient` / `Subject (Depth)` (plus
`, inverted`):

| Row | Kind | Range / format | Default |
|---|---|---|---|
| `MASK TYPE` | choice (wraps) | `Radial`, `Linear Gradient`, `Subject (Depth)` | as added |
| `MASK` | choice | `On` / `Off` | On |
| `INVERT` | choice | `On` / `Off` | Off |
| `FEATHER` | slider | 0..100 %, `{:.0f}%` | 50 % |
| `SIZE` (Radial only) | slider | ellipse width 2..150 % of the photo width, `{:.0f}%` | reset: 20 % |
| `DEPTH RANGE` (Subject only) | slider | 0.05..3.00, `{:.2f} stops` | 0.50 |
| `POSITION X`, `POSITION Y` (not Subject) | sliders | 0..100 %, `{:.0f}%` | 50 % |
| `Mask Outline` | button `Hide` / `Show` | | shown after adding |
| `Mask Edit` | button `Reset` | clears the mask's adjustments, grain 0, opacity 100 % | |
| `Delete Mask` | button `Delete` | | |

Then the same sections as the full frame, editing the mask's own values, with these differences: no `SHOW EDIT` / `EDIT OPACITY`;
Effects holds `MASK OPACITY` (0..100 %, default 100), `FILM GRAIN`, `GRAIN SIZE`, `GRAIN ROUGHNESS` only (no vignette, bloom,
chromatic aberration); Imported LUT holds only `LUT Amount (%)` (default 0 on a mask); no import / remove buttons.

Mask presets: a new mask from a non-Subject type gets start (0.50, 0.50) end (0.70, 0.70) for Radial, start (0.50, 0.25) end
(0.50, 0.75) for Linear (`CameraUi.cpp:3389-3392`); `+ Vignette` = Radial, inverted, centre 0.50 / 0.50, end 1.20 / 1.20, feather
80 %, Exposure -40 steps (-1 EV) (`WorldLights.cpp:5784-5797`, marked ESTIMATES in the source). Mask handles on the picture: 7.3.

Footer under the window: `Scroll for more  /  Double-click a slider to reset`.

### 3.11 TIME / WEATHER window rows (`WorldLights.cpp:3792-3927`)

Two section tabs: `Time Controls` | `Weather Effects` (headings become tabs, 6.1).

| Section | Row label | Kind | Range / format | Default | Shown / enabled when |
|---|---|---|---|---|---|
| Time Controls | `FREEZE TIME` | choice | `Frozen` / `Running` | Running | enabled when the game can be frozen |
| | `STEP FRAME` | button `Step` | one step of `step_seconds` (ini `[time]`) | | only if the game can step; enabled while frozen (not in Zelda: its hotkey is hidden as unusable, `CameraUi.cpp:1654`) |
| | `SLOW MOTION` | choice | `On` / `Off` | Off | only if the game has a time scale (not in Zelda, same reason) |
| | `DAY TIME` | slider, 24 steps, applied on release | hour 0..23; text `{:02}:00` while dragging, else the game clock `{:02}:{:02}`; while typing `__:00` or the typed digits + `_` | reset = the time when the camera opened | only where the game clock can be set (Zelda) |
| | `HOLD DAYTIME` | choice | `On` / `Off` | On while the camera is up | as DAY TIME; error toast `Could not change Hold Daytime` |
| Weather Effects | `GAME WEATHER` | choice + drop-down | `Game's`, `Clear`, `Cloudy`, `Rain`, `Thunderstorm`, `Snow`, `Dark Clouds`, `Dark Rain`, `Ash` | `Game's` | only where the game's weather can be set (Zelda; `Photomode.h:703-705`) |
| | `ATMOS FOG` | slider | 0..100 %, `{:.0f}%` | 0 | always |
| | `FOG BRIGHTNESS` | slider | 0..100 % | 75 % | enabled when fog > 0 |
| | `FOG SATURATION` | slider | 0..100 % | 0 | enabled when fog > 0 |
| | `RAIN` | slider | 0..100 % | 0 | always |
| | `SNOW` | slider | 0..100 % | 0 | always |
| | `WIND` | slider | -100..+100 %, `{:+.0f}%` | +0 % | enabled when rain or snow > 0 |
| | `LIGHTNING` | slider | 0..100 % | 0 | always |
| | `STORM CLOUDS` | slider | 0..100 % | 0 | always |
| | `FOG DISTANCE` | slider | 0.5..15.0 m, `{:.1f} m` | 3.5 m | enabled when any weather effect > 0 |
| | `WEATHER SEED` | slider | 0..20, `{:.1f}` | 1.0 | same |
| | `WEATHER TINT` | hue slider | 0..360, `{:.0f}°` | 32° | same |
| | `CLEAR WEATHER` | button `Clear` | sets fog, rain, snow, wind, lightning, clouds to 0 | | same |

Typing a time of day: digits (and one `:`), max 5 characters; Enter applies `HH:MM`, `HHMM`, `HMM` or `HH`; toast
`Time set to {:02}:{:02}`, error `Enter HHMM (e.g. 0530, 1234) or HH:MM`; Esc cancels (`Photomode.cpp:1455-1505`). How the typing
box is opened (which click) was not read: see `WorldLights.cpp` `LightWindowMouse` (`:5471-5710`).
`RESET PAGE` on this tab: unfreeze, slow motion off, Hold Daytime on, the opening time of day back, game weather `Game's`, all
sliders to the defaults above (`WorldLights.cpp:3955-3996`).

### 3.12 KEYS window (Help key, Ctrl+H, or the `KEYS` button) (`CameraUi.cpp:2795-3010`)

Modal: nothing behind it reacts. Title `KEYS & HOTKEYS`; sub-line `Click a keybind to change (combos supported)  -  Middle-click
resets`, while listening `Press any key or combo (Ctrl/Shift/Alt + key)  -  Esc to cancel`. `X` close button top right.

Left column (click a row to rebind, click again to cancel, middle- or right-click = default; toast `{label} reset to {key}`,
after a rebind `{label}: {key}`; a clash shows ` !` after the key in red):

| Group | Rows (label, default) |
|---|---|
| `CAMERA` | Camera F10, Settings Tab, Clean View P, Shoot F8, Focus F, Zoom In Ctrl+PageUp, Zoom Out Ctrl+PageDown, Game HUD F6 |
| `TIME & TOOLS` | Freeze Time X, Float Cam F4, + Light L, Snap Light To Camera K, Blur While Editing B, Record Gameplay (Replay) F11, Help (Keys) Ctrl+H |

While listening the key pill shows `Press key(s)...`.

Right column `MOUSE & FLYING` (fixed text, two columns):

| Key text | Description text |
|---|---|
| `Scroll` | `Zoom / change hovered setting` |
| `Hold Right-Click` | `Look around with menu open` |
| `Middle-Click` | `Reset a setting or hotkey` |
| `Click Scene` | `Focus there (menu open)` |
| `Click Light` | `Lights tab: pick / drag a light` |
| `Alt + Scroll` | `Camera flight speed` |
| `Ctrl + Scroll` | `Camera look sensitivity` |
| `WASD` | `Fly camera forward / strafe` |
| `E / Space` | `Fly camera up` |
| `Q / Shift` | `Fly camera down` |
| `Ctrl / Alt` | `Fast fly / slow fly` |
| `Z / C / V` | `Roll camera / level roll` |
| `Ctrl+Z / Ctrl+Y` | `Undo / redo in Studio` |

Footer: button `Reset All Keys` (toast `All hotkeys reset to defaults`), right-aligned `{help key} / Esc: close`.

### 3.13 Status lines, notices, toasts

| Element | Text / rule | Where | Ref |
|---|---|---|---|
| Readout line (menu closed) | `[{mode}  ·  ]{aspect}   ·   f/{N} · {shutter} · ISO {iso or AUTO iso}[   ·   {:+.1f} EV][   ·   {K}K][   ·   LONG][   ·   DOF][   ·   {ND}][   ·   FLOAT][   ·   FROZEN][   ·   HOTSAMPLE]   ·   ~{focal:.0f}mm`. Mode shown unless M; EV when not 0; K when not 5500. | centred, 29 px above the bottom edge | `CameraUi.cpp:2718-2739, 4426-4434` |
| Hint line (menu closed) | `{Tab} settings  ·  scroll zoom  ·  {F} focus  ·  {F8} photo  ·  {F10} exit` (current key names). Focus picking: `move mouse to aim  ·  L-click: set focus  ·  {F}: cancel` in accent yellow. | centred, 17 px above the bottom edge | `:3860-3869` |
| Summary line (menu open) | `[{mode}  ·  ]f/{N} · {shutter} · ISO {iso}[ · {K}K]  ·  {aspect} · {w}x{h}` (photo pixel size); replaced by the hovered cell's hint, or by the tab's notice | centred, 14 px above the menu's top edge; colour 0xFF6E6E6E (hint / notice 0xFFB0B0B0) | `:3871-3884, 4530-4542` |
| Tab notice with no cells | drawn inside the empty row, 15 px under the tab bar, label grey | Lights: `Lights need the game's camera (Hookshot / Longshot adapter).` | `:4541, 1808` |
| Meter caption | `[{mode} · ]{METERING}` upper-case under the meter | 24 px under the frame top | `:4414-4416` |
| Exposing | `EXPOSING  {n} / {total}` or `EXPOSING  {s:.1f} / {total:.1f} s`, accent | 38 px under the frame top | `:4420-4423` |
| FPS box | `{fps} FPS  ·  PM {ms:.1f} ms` (or `{fps} FPS`); green from 55, amber from 35, else red | top-left of the frame, 8 px in | `:4388-4398` |
| Blur loading (top centre) | `Blur: waiting for the game to finish loading` / `Blur loading: about {n s or m min ss s} left[ (first time: a guess)]` + bar / `Blur ready` (fades after 3 s). Zelda / Vulkan shader build. | 10 px from the top | `:5358-5387` |
| Take name box | title `NAME THIS TAKE`, text field with blinking `_`, hint `Enter: save with this name    Esc: skip (named by date and time)` | centred, 420 x 150 px min | `:5389-5411` |
| Toasts | centred, white (errors 0xFFF25C5C) with drop shadow; newest lowest; each line 11 px above the next; bottom line at 92 px above the bottom edge with the menu open (menu height + 30), 44 px with it closed; 2.5 s (errors 5 s; speed / sensitivity 1.5 s), at most 3, fade over the last 0.5 s. Hidden in Clean View. | | `:5413-5427`, `Photomode.cpp:6198-6204` |
| `RESET ALL` | toast `All settings reset` | | `:3999-4011` |
| `RESET PAGE` | toast `{Tab name} reset` | | `:4012-4025` |

Other toast texts are listed with their feature (2.1, 6, 7b).

---

## 4. Menu layout and look

Refs: `CameraUi.cpp:31-43` (constants), `:2578-2598` (scale, panel), `:2681-2716` (cell spans), `:4138-4162` (text painter),
`:4298-4435` (viewfinder), `:4443-4605` (panel), `:5284-5333` (list popup), `:5335-5353` (font).

### 4.1 Scale and font

| Item | Value |
|---|---|
| GUI scale g | `max(0.75, h / 540 * {0.75, 1.0, 1.3}[UI Size])`; reference: a 960 x 540 GUI at Medium, exactly like Minecraft's GUI scale 2 at 1080p |
| Font | Windows `segoeui.ttf` (fallbacks `tahoma.ttf`, `arial.ttf`, then ImGui's built-in), baked at 40 px and drawn scaled |
| Text size | 9 x g x 1.25 = 11.25 g px for the strip, popup, viewfinder, toasts (the constant `FONT = 9` is "the mod's font height") |
| Drop shadow | the same text 1 g px right and down, in the text colour at a quarter brightness (same alpha) |
| Text that is too wide for its cell | shrunk to fit, not below 55 % (then it overflows); moved down by `size * (1 - k) * 0.6` |
| Narrow window | the whole tab bar text is scaled down (not below 50 %) until tabs and buttons fit |

### 4.2 Colours (`0xAARRGGBB`)

| Name | Value | Used for |
|---|---|---|
| BG | `0xD8000000` | menu background (black, 85 %) |
| POPUP_BG | `0xF2000000` | option list background |
| BORDER | `0x33FFFFFF` | 1 px line on the menu's top edge, popup top / bottom |
| DIVIDER | `0x22FFFFFF` | line under the tab bar, lines between cells |
| LABEL_COLOR | `0xFF9A9A9A` | cell labels, page numbers |
| VALUE_COLOR | `0xFFFFFFFF` | cell values, hovered tab, toasts |
| ACCENT | `0xFFFFE24D` | active tab + its underline, hovered / open cell value, current list option, shutter button hover |
| TAB_DIM | `0xFF808080` | other tabs and bar buttons |
| HOVER_FILL | `0x26FFFFFF` | hovered / open cell, hovered list row, hovered page arrow |
| SELECT_FILL | `0x1AFFE24D` | current option in a list, page-arrow blocks |
| HINT_COLOR | `0xFF808080` | locked cell value |
| SUMMARY_COLOR | `0xFF6E6E6E` | summary line |
| OVERLAY_HINT | `0xFFB0B0B0` | hint line, meter caption, cell hint |
| BAR_COLOR | `0xFF000000` | letterbox / pillarbox bars |
| GRID_COLOR | `0x40FFFFFF` | composition grid (1 px lines) |
| TEXT_COLOR | `0xFFFFFFFF` | readout line |
| FOCUS_COLOR | `0x99FFFFFF` | focus mark |
| PICK_COLOR | `0xFFFFE24D` | focus-pick cursor |
| METER_TRACK | `0x88FFFFFF` | meter track and ticks |
| METER_OK / WARN / CLIP | `0xFF6BE06B` / `0xFFF2C14E` / `0xFFF25C5C` | meter pointer, FPS text |
| ERROR_COLOR | `0xFFF25C5C` | error toasts, clashing key |

Side windows use their own palette (6.1: background RGBA(12,12,16,222), accent RGBA(255,226,77,255), label RGBA(205,205,212,255)).
KEYS window: background RGBA(14,14,18,242), border and headings RGBA(255,210,77), labels RGBA(232,232,238), key names
RGBA(130,225,255), dim RGBA(165,165,178), error RGBA(255,100,90), corner radius 8 px, border 1.5 px (`CameraUi.cpp:2909-2919`).

### 4.3 The bottom menu ("panel")

All values x g. Reference 960 x 540 GUI (so at 1080p double every number).

| Part | Geometry |
|---|---|
| Panel | full width, docked to the bottom edge, height 62 (tab bar 16 + control row 46). On the Replay tab: height 18 (tab bar only + 2). The picture is not dimmed. |
| Background | BG over the whole panel; 1 px BORDER line along its top; 1 px DIVIDER line at the bottom of the tab bar |
| Tab bar | height 16. First tab text starts at x = 10; text y = panel top + 1. Gap between tabs = 18 (hit box: text +-4 horizontally, full bar height). Active tab: ACCENT text and a 1 px high ACCENT underline as wide as the text at y = top + 14..15. Hovered tab: white. Others: TAB_DIM. |
| Bar buttons | right-aligned, text ends at w - 10 for `RESET ALL`; each next button ends 14 left of the previous one's text start. ACCENT when hovered (KEYS also while its window is open), else TAB_DIM. |
| Control row | height 46, from top + 16 to the bottom edge |
| Shutter gap | 30 each side of the screen centre is kept free: cells never enter x = w/2 - 30 .. w/2 + 30 |
| Cell spans | n cells on the page: the first ceil(n / 2) share the space from the left edge (or 28 when paged) to w/2 - 30 equally; the rest share w/2 + 30 to the right edge (or w - 28). Edges rounded to whole pixels. |
| Cell divider | 1 px DIVIDER line at each cell's left edge from row top + 6 to bottom - 6, except the first cell and the first cell right of the shutter |
| Cell label | centred, y = row top + 6, LABEL_COLOR, upper case, max width = cell width - 8 |
| Cell value | centred, y = row top + 19, with drop shadow; colour: white; ACCENT when hovered or its list is open (text becomes `< value >` unless it is a button); HINT_COLOR when locked; ERROR_COLOR when a key value ends in ` !` |
| Cell hover | HOVER_FILL over the whole cell from row top + 1 to the bottom |
| Shutter button | circle centred at (w/2, middle of the control row), radius 17: fill RGBA(20,20,20,230), 1.5 px ring white (ACCENT when hovered or busy), inner disc radius 12.5 white (13.5 ACCENT when hovered; 9 RGBA(230,60,50,255) while a photo is being taken). Not drawn on Replay. |
| Paging | A tab is paged when it has more than 9 shown cells; 8 cells per page (`PER_PAGE = 8`). Then a 28 wide block at each end of the row: fill SELECT_FILL (HOVER_FILL when hovered), `<` / `>` centred at row top + 9 (ACCENT when hovered), page text `{page}/{pages}` centred at row top + 23 in LABEL_COLOR, a divider line on its inner edge. Clicking wraps round. |
| Summary / hint line | centred at y = panel top - 14, with shadow, max width w - 12 (not on Replay) |
| Empty-row notice | centred at y = row top + 15, max width w - 24, LABEL_COLOR |

### 4.4 Option list (popup) of a strip cell

| Part | Geometry |
|---|---|
| Rows | `min(options, 10)` visible rows of height 14; list height = rows x 14 + 2 |
| Width | max(cell width, 84, widest option text + 14) |
| Place | left edge = the cell's left edge (moved left to stay on screen); bottom edge 2 above the panel top (it opens upwards) |
| Look | POPUP_BG fill; 1 px BORDER lines at top and bottom; option text at x + 6, y = row top - 0.5, white, the current option ACCENT; hovered row HOVER_FILL, else the current option's row SELECT_FILL |
| Scroll marks | a 2 x 2 white square at the top right when rows are hidden above, one at the bottom right when hidden below |
| Opening | opens centred on the current option (`scroll = index - rows / 2`, clamped) |

### 4.5 Viewfinder overlay (drawn whenever the camera is up and not in Clean View)

| Element | Geometry / look | Ref |
|---|---|---|
| Framing bars | black bars filling everything outside the aspect crop of the view (letterbox or pillarbox). Stay in Clean View and during camera moves. | `CameraUi.cpp:4304-4316, 4214-4225` |
| Grid | 1 px GRID_COLOR lines across the frame at the fractions in 3.7 | `:4318-4336` |
| Focus mark | a `+` with 4 px arms, 1 px thick, FOCUS_COLOR, at the focus point (default frame centre) | `:4339-4343` |
| Focus-pick cursor | `+` with 8 px arms plus an 18 x 18 px square outline, PICK_COLOR, at the pointer | `:4349-4358` |
| Histogram | 80 x 40 box, 8 in from the chosen frame corner; fill `0x80000000`; three vertical quarter lines `0x18FFFFFF`; 64 bins, bars up to 36 high inside a 2 px margin; RGB mode: R `0x70FF4040`, G `0x7040FF40`, B `0x704060FF` drawn over each other; Luma mode `0xC0E0E0E0`. All multiplied by the Opacity setting. | `:4360-4385` |
| FPS box | top-left of the frame, 8 in: height 18, width text + 12, fill `0x90000000`, 1 px outline `0x55FFFFFF` | `:4387-4398` |
| Light meter | top centre of the frame: a horizontal track at y = frame top + 16, 102 either side of the centre (34 per stop, +-3 stops); ticks 3 high each stop, 6 at 0; pointer = a small filled triangle above the track (9 wide, 5 high, tip 4 above the track) at `clamp(stops, -3.15, 3.15)`; colour green within 1/3 stop, amber within 1 stop, else red. Caption 24 under the frame top. | `:4400-4417` |
| Bottom text | menu closed: readout line and hint line (3.13); both shrunk together if wider than w - 12 | `:4425-4434` |
| Menu pointer | drawn only when Windows shows no cursor of its own: a white triangle (0,0)-(0,11)-(7.5,8) with a 1 px black outline | `:4284-4295` |

Side windows: 6.1. Timeline: 7b.1. KEYS window: 507 wide (16 pad + 225 + 22 gap + 285 + 16 pad) by 28 head + 16.5 per row + 24
foot + 32 pad, centred, scaled down to fit above the menu; title text x1.45, rows x1.25, small text x1.05 of the 9 px base
(`CameraUi.cpp:2883-2906`).

---

## 5. Menu input

Refs: `CameraUi.cpp:3566-3643` (MenuKeys), `:3888-4132` (ProcessMouse), `Photomode.cpp:1566-1672` (mouse routing), section 6.2
(side-window input), 7b.1 (timeline input).

### 5.1 Keyboard

| Key | Effect | Ref |
|---|---|---|
| Tab (Settings) | menu open / closed | 1.3 |
| Page Up / Page Down | previous / next tab (wraps); page 1, first cell selected | `CameraUi.cpp:3607-3618` |
| Left / Right | strip tabs: select the cell left / right of the selected one; past the end goes to the next / previous page (wraps). The first press starts from the hovered cell. The keyboard selection is dropped as soon as the mouse moves. | `:3620-3627, 4525-4528` |
| Up / Down | strip tabs: step the selected cell's value like the wheel (Up = wheel up). Not on buttons. | `:3630-3631` |
| Enter | strip tabs: button = press; 2 options = flip; more = open its list. In an open list: Up / Down move (list scrolls to follow), Enter picks. 0.35 s guard so one press does not reopen. | `:3590-3605, 3632-3642` |
| Arrows / Enter with a side window up | go to the side window instead: Up / Down = row, Left / Right = step, Enter = press / toggle (6.2) | `:3575-3578` |
| Esc | closes list -> menu (chain in 1.3) | |
| F (Focus) with the menu open | focus at the pointer; toast `Focus set at the pointer` / error `Point at the scene, then press the focus key` | `Photomode.cpp:1917-1931` |
| F8 (Shoot) | takes the photo (also the on-screen shutter button) | |
| P (Clean View) | hides / shows the whole menu | 1.3 |
| Ctrl+H | KEYS window | 3.12 |
| Ctrl+Z / Ctrl+Y | undo / redo on the Studio tab and on the Lights tab (toasts `Nothing to undo` / `Nothing to redo`); on Replay: timeline undo / redo | `Photomode.cpp:1787-1838` |
| L, K, B, X, F4, F6, F11 | add light, snap light to camera, blur preview on / off (toasts `Blur off in the preview (photos keep it; B turns it back on)` / `Blur shown in the preview`), freeze (toasts `Time frozen` / `Time running`), float camera, game HUD, record gameplay | `Photomode.cpp:1893-1957` |
| WASD etc. | keep flying with the menu open (2.1) | |

There is no key that resets the selected cell (reset is middle-click or `RESET PAGE` / `RESET ALL`). No gamepad menu input was
found (`CameraUi.cpp` MenuKeys).

### 5.2 Mouse (menu open)

| Input | Where | Effect | Ref |
|---|---|---|---|
| Move | anywhere | moves the menu pointer (raw mouse counts scaled by the Windows pointer-speed setting and by max(1, windowHeight / 1080); or follows the Windows cursor when one is showing). Kept inside the window. | `Photomode.cpp:1603-1629` |
| Hold right button + move | anywhere | look around (free camera) | `Photomode.cpp:1598` |
| Right click | menu | closes an open list | `CameraUi.cpp:3955-3958` |
| Left click | tab title | switch to that tab (page 1) | `:4026-4033` |
| Left click | `RESET ALL` | every keyed cell of every tab except Advanced Settings and Save State back to default, LUT and point curve removed, time / weather reset, flight speed and look sensitivity 1 | `:3999-4011` |
| Left click | `RESET PAGE` | the cells shown on this page with a key back to default; Editor: all sliders, LUT, point curve, all masks; Time / Weather: 3.11 | `:4012-4025` |
| Left click | `KEYS ...` | KEYS window open / closed | `:3913-3918` |
| Left click | `HIDE PHOTOMODE ...` | Clean View | `:3909-3912` |
| Left click | shutter button | take the photo | `:3919-3924` |
| Left click | `<` / `>` page blocks | previous / next page (wraps) | `:3995-3998` |
| Left click | a cell | button: run. Locked: nothing. More than 2 options: open its list (clicking the same cell again closes it). 2 options: flip. | `:4036-4050` |
| Left click | a list row | pick it and close; a click anywhere else closes the list (and is otherwise used normally) | `:3960-3971` |
| Wheel | a cell | step the value: wheel up = next option (`Recipe`: wheel up = previous; `Shutter Speed`, `Opacity`: reversed lists). Clamped at the ends, no wrap. | `:3943-3946`, `:78-84` |
| Wheel | an open list | scroll it one row per notch | `:3940` |
| Wheel | the picture | zoom (focal stops); Alt + wheel flight speed; Ctrl + wheel look sensitivity; with the left button held on a light: pull it towards / away (Shift: up / down) | `:3941-3948` |
| Middle click | a cell | reset it to its default | `:3951-3954` |
| Left click | the picture | by tab: Lights = pick / drag a light, empty space deselects; Studio = pick / drag a character or joint; Editor = mask handles only (never focus); every other tab = **set the focus point there** | `:4058-4090` |
| Drag | | no drag on strip cells. Drags exist on: side-window sliders and title / corner (6.2), lights (6.5), characters and joints (6.7, 6.9), Editor masks (7.3), tone-curve points, timeline keys (7b.1). | |

Menu closed (viewfinder): wheel = zoom (Alt / Ctrl + wheel = speed / sensitivity); mouse move = look; clicks do nothing (a photo is
taken with its key only) (`CameraUi.cpp:4128-4130`). Focus picking: left click sets the focus point and ends it, right click cancels
(`:4118-4126`).

---

## 6. Lights and Studio / posing in detail

Source root for every reference: `E:\Claude\Mods\zelda-oot-photomode\core\src\`. `g` = the GUI scale (`Photomode::Gui()`), all "px" below are multiplied by `g`. "upm" = game units per metre from the camera pose (100 when unknown). World axes: Z is up. Angles in degrees.

**Which code is live in the Zelda build.** The tab bar is built at `CameraUi.cpp:1850` (+ Studio inserted at `:2442`): Camera, Recipes, Shot, Studio, Time / Weather, Lights, Editor, Save State, Replay, Display, Advanced Settings. So:

| System | In the Zelda menu? | Where |
|---|---|---|
| World lights (`_wl`, "Lights" tab + LIGHTING side window) | YES | `WorldLights.cpp` |
| Studio = scene actors (`_sceneActors`, spawned characters / items, joints, faces, effects, backdrop) | YES (only where `hookshot::CanBuildScene()`) | `WorldLights.cpp`, `CameraUi.cpp:1853-2444` |
| Save State (camera + lights + scene + more) | YES | `WorldLights.cpp:2485-3213` |
| Old engine "studio lights" (`_sLights`, Spot/Fresnel/Softbox..., G/R Blender keys, setups `.pmlights`) | NO: needs `_adapter.CanStudio()` (Unreal adapter); its tabs are not in `_tabs` | `Photomode.cpp:5565-6186`, `CameraUi.cpp:2745-2791, 3041-3170, 3645-3804` |
| Old screen-light presets (`sl::Presets`, light scan) | NO tab in the bar (only `ApplyLightPreset` callers / lab) | `logic\ScreenLights.h:182-213`, `Photomode.cpp:5632-5805` |
| Old Pose tab / Pose Mode (Ctrl+P, `_poseMode`, ring gizmo, FACS expressions, `.pose` files) | NO: needs `CanPoseOnScreen()` (Unreal) | `Photomode.cpp:7249-7690`, `CameraUi.cpp:3806-3858` |
| Scene presets `.pmscene` ("Scenes" tab) | NO: tab not in `_tabs` | `ScenePreset.cpp`, `logic\SceneFile.h` |

The legacy systems are documented in 6.12-6.14 for completeness; copy 6.1-6.11 for the Zelda behaviour.

### 6.1 The side window (LIGHTING / STUDIO / CHARACTER ...): layout and look
Refs: `WorldLights.cpp:5015-5463` (DrawLightWindow), `:3540-3548` (colours), `CameraUi.cpp:3259-3263` (HasSidePanel), `Photomode.h:530-547` (LightRow).

Shown when the active tab is `Lights`, `Editor`, `Studio` or `Time / Weather` (`HasSidePanel`). (Replay draws nothing here by `HasSidePanel`, though the window code has a Replay branch.)

| Item | Value |
|---|---|
| Title text | `LIGHTING` (Lights), `STUDIO` (Studio list), the selected character's label (Studio while editing a character; fallback `CHARACTER`), `EDITOR`, `TIME / WEATHER`, `REPLAY` |
| Default width | 270 px (Editor 310 px); user width clamped 200 px .. screen width - 8 px |
| Default place | right edge: x = w - 14 px - width; y = max(10 px, 8 % of screen height) |
| Bottom limit | rows end 22 px above `panelTop = h - 62 px` (the bottom strip) when the window sits above it, else at h - 8 px |
| Title bar height | 26 px; Editor adds a 22 px chip row |
| Row height | 17 px (non-scrolling windows squeeze: min(17 px, available / rows)); heading row 23 px; section-tab strip = lines x 22 px + 8 px; tone-curve row 140 px |
| Font | the overlay font (`ImGui::GetFont()`), size `fs = 9 * g * 1.25`; title `fs * 1.35`; section tabs / chips `fs * 0.92`; long labels shrink to min 70 % |
| Label column | label at x0 + 10 px; value column starts `vx0 = x0 + 112 px` (Editor 140 px), ends `vx1 = x1 - 10 px` (16 px when a scrollbar shows) |
| Window shape | 5-point polygon with a 12 px cut top-right corner; fill `kWinBg`; 1 px outline RGBA(255,226,77,120) |
| Title line | 1 px RGBA(255,255,255,34) from x0+8 to x1-8 at y0 + titleH - 2 px |
| Lights title icon | a bulb: circle r 4.5 px + a 4 px line under it, `kAccent`; title text then starts at x0 + 24 px (else x0 + 10 px) |
| `< CAMERA` | text at the title's right (x1 - 18 px - its width); click = `SetActiveTab(0)` (back to Camera); hover `kAccent` else `kDim` |
| Fold button | 18 px wide, left of `< CAMERA`: a 9 px bar when open, a 9 px box when folded; click folds to the title bar |
| Resize grip | bottom-right 13 px square, three diagonal lines; drag resizes (width, height) |
| Move | drag the title; double-click the title = layout back to default. Layout (x, y as screen fractions, w, hgt in GUI px, min) is saved per kind (`_sideLayout[SideKind()]`: 0 Lights, 1 Editor, 2 Studio, 3 Time / Weather, 4 Replay) |
| Scrollbar | 3 px wide track at x1 - 7 px (`kTrack`), thumb `kAccent`, thumb = available^2 / content |
| Footer text (under the window, `kDim`) | Lights, no camera: `Lights need the game's camera (adapter)` in RGBA(242,92,92,255); no lights: `ADD LIGHT puts one by the focus point`; else `drag lights  ·  double-click slider to reset  ·  Shift: fine`. Studio: the tab's notice on a 17 px `kWinBg` bar (see 6.6). Editor: `Scroll for more  /  Double-click a slider to reset` |

Colours (`WorldLights.cpp:3540-3541`):

| Name | RGBA | Hex |
|---|---|---|
| kWinBg | 12,12,16,222 | #0C0C10 @ 87 % |
| kAccent | 255,226,77,255 | #FFE24D |
| kLabel | 205,205,212,255 | #CDCDD4 |
| kDim (disabled) | 110,110,118,255 | #6E6E76 |
| kValue | 255,255,255,255 | #FFFFFF |
| kTrack | 255,255,255,40 | white @ 16 % |
| row hover fill | 255,226,77,34 (selected / dragging: 20) | |
| selected row marker | 2 px wide `kAccent` bar at x0+2..x0+4 | |
| second ("Remove") button hover | 255,110,110,255 | #FF6E6E |

Row kinds (`LightRow::kind`) and how each is drawn (`WorldLights.cpp:5205-5370`):

| kind | Meaning | Drawing |
|---|---|---|
| 0 | choice | left / right triangle arrows (4 px high, 6.4 px long) at `vx0 + 2 px` and `vx1 - 2 px`, value centred. With an `options` list: a 1 px frame between the arrows (30 px in from each side) and a small down-triangle at its right = a drop-down |
| 6 | action with arrows | as 0, with a framed button in the middle |
| 1 | slider | value text at `vx0`, bar from `nx = vx0 + 40 px` (Studio 52 px) to `vx1`; bar 4 px thick `kTrack`, filled part `kAccent`, round knob r 3.5 px `kValue` |
| 2 | hue slider | bar 8 px thick, 6-segment rainbow; two triangle markers above / below at the value |
| 3 | saturation slider | 8 px bar white -> the selected light's hue |
| 4 | temperature slider | 8 px bar, stops RGBA (255,120,20) at 1500 K, (255,190,120) at 3000 K, (255,245,235) at 5600 K, (190,210,255) at 10000 K |
| 5 | button | 1 px frame round the text (text width + 20 px), RGBA(255,255,255,90); two buttons side by side when `text2` is set (left = main, right = `text2`, red hover). A lone button whose label is too long, or whose text starts with `+ `, moves to the right edge |
| 7 | heading | `kAccent` text + 1 px underline RGBA(255,255,255,45); a folding heading (count == 1) has a triangle (down = open, right = shut) at x0 + 14 px and text at x0 + 24 px |
| 8 | tone curve (Editor) | 140 px graph |
| 9 | section tabs | browser-style tabs, each text width + 16 px, 3 px gap, 22 px line height, wrap to new lines; open tab filled `kAccent` with dark text RGBA(20,20,24); others fill white @ 5 % + outline white @ 24 % (hover: accent) ; a 1 px accent line RGBA(255,226,77,110) under the strip |
| 10 | checkbox | box of side `fs * 0.95` at `vx0 + 6 px`, 1.5 px outline; ticked = inner `kAccent` fill + dark tick; optional text after it |

Drop-down list (opened from a kind 0 row with options): spans x0 + 6 px .. x1 - 6 px, opens under the row (above it when it would pass the screen bottom), up to 16 rows of 15 px, fill RGBA(16,16,20,248), 1 px `kAccent` outline; current option `kAccent`, hover row fill RGBA(255,226,77,40); entries starting `--- ` are group headers (accent text + line, not selectable); 3 px scrollbar at the right when more than 16.

Sections: on Lights the rows are one flat list. On Studio (list page) each heading becomes a section tab (kind 9 strip, label `Sections`); on Studio while editing a character the headings are foldable sections on one page (`Move and Rotate` moved first). `WorldLights.cpp:4022-4104`.

### 6.2 Side window input
Refs: `WorldLights.cpp:5471-5710` (mouse), `:6149-6204` (slider drag), `:6206-6229` (keys), `:3998-4020` (step).

| Input | Effect |
|---|---|
| Mouse wheel over a row | choice: previous / next option (wraps where `wrap`); slider: +-0.01 of the bar per notch (Shift: 0.002; rows with a fixed `step` use it); checkbox: toggles. Wheel up = +1 |
| Mouse wheel elsewhere in a scrollable window | scrolls 51 px per notch (not while Shift is held, except Editor); over a row the wheel steps the row instead only when the window does not scroll |
| Left click on a choice's left / right 30 px | previous / next |
| Left click on a choice's middle | opens its drop-down (if it has options); a 2-option row flips; else next |
| Left click / drag on a slider bar (from 4 px left of the bar) | sets the value to the pointer and drags. Shift held: relative drag at 0.12x speed (no jump); once Shift was used the drag stays relative |
| Double-click a slider (same row, within the system double-click time, within 8 px) | reset to default |
| Double-click the label side of a choice | reset |
| Middle click a row | reset |
| Left click a button | runs it (two-button rows: right half = second button) |
| Left click a checkbox row | toggles |
| Left click a heading (folding) / a section tab | folds / opens that section |
| Up / Down | previous / next row (wraps) |
| Left / Right | step the selected row -1 / +1 |
| Enter | presses a button / toggles a checkbox |
| Drop-down open | wheel scrolls 3 rows; left click picks; any other click closes |

While a side window is up, Up/Down/Left/Right/Enter go to it and not to the bottom strip (`CameraUi.cpp:3575-3578`).

### 6.3 World lights: data model
Refs: `Photomode.h:475-495` (WorldLight), `logic\ScreenLights.h:28-102` (sl::Light, Rig), `WorldLights.cpp:77-105`.

Maximum 6 lights (`sl::kMaxLights`; toast `6 lights is the most`). Each light:

| Field | Default | Meaning |
|---|---|---|
| pos[3] | set on add | world position (game units) |
| yaw, pitch, roll | aimed at subject, roll 0 | orientation, degrees |
| on | true | STATE |
| native | `type != 7 && CanUseNativeSpots()` | a real game spotlight (Longshot) instead of a screen-space light |
| fixture | 0 | 0 standard, 1 Softbox, 2 Ring Light, 3 Favela Bar, 4 Reflector |
| follow / followOff | false / (0, 0.12, 0) m | Snap to Camera: rides the camera 0.12 m above the lens, aims where it looks |
| reflSurface, reflSize | 0 (Silver), 1.0 m | reflector only; surfaces Silver (0.972,0.960,0.915; lobe 8), Gold (1.000,0.782,0.344; lobe 8), White (0.85 x3; lobe 1); size 0.3..2.0 m |
| look.type | Spot for ADD LIGHT | Soft(0)="Point", Rim(1)="Rim / Backlight", Spot(2)="Spot", Reflector(3) |
| look.power | Spot 2.7, Rim 2.5, Point 2.0 | brightness (slider 0..24) |
| look.radius | max(2, dist*2) m | range: where it falls to half (0.5..20 m) |
| look.kelvin | 5600 (Point 2700) | 1500..10000 K in the slider (shader clamps 1500..12000) |
| look.hue, look.sat | 0, 0 | tint 0..360 deg, 0..1 |
| look.coneDeg | Spot 20, Rim 16, Point 25 | outer half-angle; slider 3..80; shader clamps 3..85 |
| look.soft | Spot 0.15, Rim 0.3, Point 0.5 | cone edge softness; inner angle = coneDeg * (1 - soft) (shader: `coneDeg*(1 - soft*0.9)`) |
| look.diffuseSoftness | 0.65 | SOFTNESS |
| look.spec | true | HIGHLIGHTS |
| look.shadow | `!native` | SHADOW (depth-buffer contact shadow) |
| look.affect | Both | 0 Characters + Scene, 1 Characters Only, 2 Scene Only |

Rig-wide: `ambient` 1.0 (SCENE DARKEN, 1 = untouched, min 0.05), `bounce` 1.0 (0..2), `contact` 0 (set to 0.7 when a SHADOW is first switched on and it was < 0.5), `_rigGain` = clamp(6 * mean scene luma, 1, 3) measured when the first light is added (2.0 when no meter reading); Rim lights get x1.5 power in the shader.

Light colour = blackbody fit of kelvin (Tanner Helland), gamma 2.2 to linear, mixed towards the HSV hue by sat, normalised to luminance 1 (`ScreenLights.h:105-132`). Generic (no game data), but `native` lights and the character mask (capsules from Studio characters + Link) need the game.

### 6.4 LIGHTING window rows (Lights tab), in order
Refs: `WorldLights.cpp:3569-3790`. "has" = a light is selected. In Zelda `CanUseNativeSpots()` is true, which removes ENGINE, SHADOW, SOFTNESS, HIGHLIGHTS, BOUNCE LIGHT (`:3740-3743`); TYPE is always removed (`:3788`). Rows marked (S) exist only where the game has no native lights.

| # | Label | Kind | Value text / range / default | Enabled when |
|---|---|---|---|---|
| 1 | `LIGHT` | choice, wraps; drop-down `Light 1`.. when >= 3 lights | `none` / `Select a light` / `{n}  of  {count}` | any light exists |
| 2 | `ADD LIGHT` | button `+ Add Light` | adds a Spot (`AddWorldLight(2)`) | camera pose known |
| 3 | `DELETE LIGHT` | button `Delete` | | has |
| 4 | `ALL LIGHTS` | choice 2 | `-` (no lights) / `On` / `All Off`; On while any is on; sets every light | any light |
| 5 | `STATE` | choice 2 | `On` / `Off` / `-` | has |
| - | `TYPE` (removed) | choice 7 | Point, Rim / Backlight, Spot, Softbox, Ring Light, Favela Bar, Reflector | - |
| (S) | `ENGINE` | choice 2 | `Game Light (real shadows)` / `Screen Light` | has, native supported, not reflector |
| (S) | `SHADOW` | choice 2 | `On` / `Off` | has, not native |
| 6 | `LIGHTS` | choice 3 + drop-down | `Characters + Scene`, `Characters Only`, `Scene Only`; `-` when native | has && !native (so disabled, showing `-`, on Zelda's native lights) |
| 7 | `SNAP TO CAMERA` | checkbox | text `Follows the camera` when on | has |
| 8 | `BRIGHTNESS` | slider | t = sqrt(power / 24); shows `{t*100:.0f}` (0..100); default = sqrt(defaultPower/24): Spot 2.7, Rim 2.5, else 2.0 | has |
| 9 | `RANGE` | slider | radius = 0.5 + 19.5 t^2 m; `{:.1f} m`; default = the range at spawn | has |
| (S) | `SOFTNESS` | slider | 0..100 %, `{:.0f}%`, default 65 % | has, not native, not Rim |
| 10 | `DISTANCE` | slider | metres from the camera along the camera->light line: 0.25 + 119.75 t^2 m; `{:.1f} m`; default = distance at spawn | has, not following |
| 11 | `HUE` | hue slider | 0..360, `{:.0f}`, default 0 | has |
| 12 | `SATURATION` | sat slider | 0..100, `{:.0f}`, default 0 | has |
| 13 | `TEMPERATURE` | temp slider | 1500..10000 K, shown rounded to 50: `{:.0f} K`, default 5600 | has |
| 14 | `INNER ANGLE` | slider | t = 1 - soft; shows `coneDeg*(1-soft)` `{:.0f}`; default t 0.5 | Spot |
| 15 | `OUTER ANGLE` | slider | coneDeg = 3 + 77 t; `{:.0f}`; default 25 | Spot |
| 16 | `TURN` | slider | yaw -180..180, `{:.0f}`; default spawn yaw | has, not following |
| 17 | `TILT` | slider | pitch -90..90, `{:.0f}`; default spawn pitch | has, not following |
| 18 | `ROLL` | slider | -180..180, `{:.0f}`; default 0 (Favela Bar 90) | fixture Softbox / Favela Bar, or Rim |
| (S) | `HIGHLIGHTS` | choice 2 | `On` / `Off` | has, not native |
| 19 | `MOVE TO CAMERA` | button `Here` | light to the camera's place and aim | has, not following |
| 20 | `AIM AT FOCUS` | button `Aim` | aims at the focus-point subject | has, not following |
| 21 | `SCENE DARKEN` | slider | ambient = 1 - 0.95 t; `{:.0f}%` of (1 - ambient); default 0 % | always |
| (S) | `BOUNCE LIGHT` | slider | 0..200 %, default 100 % | always |
| 22 | `CLEAR ALL LIGHTS` | button `Clear` | removes all | any light |

Disabled rows show `-` as the value and draw in `kDim`. Reflector (fixture 4, unreachable from the menu since TYPE is hidden): removes SHADOW, BRIGHTNESS, RANGE, SOFTNESS, HUE, SATURATION, TEMPERATURE, INNER/OUTER ANGLE, ROLL, HIGHLIGHTS and adds after TYPE: `SURFACE` (Silver / Gold / White), `SIZE` (0.30..2.00 m, `{:.2f} m`, default 1.00), `STRENGTH` (0..300 %, default 100 %).

The Lights tab also defines bottom-strip cells (`CameraUi.cpp:1667-1809`; whether the strip draws them while the side window is up is the parent's section 3): `Add Light` (`+ {type}  ({n} of 6)`, types Point / Rim / Spot / Native Spot), `Light`, `Delete Light`, `Brightness` (x0.25, x0.5, x0.75, x1, x1.5, x2, x3, x4, x6, x8, x12, x16, x24), `Light Color` (Candle=1900K, 2700K, 3200K, 4300K, 5600K, 6500K, Red 0, Orange 30, Yellow 60, Green 120, Cyan 180, Blue 235, Magenta 300 at sat 1 / 6500 K), `Move L/R`, `Move Up/Down`, `Move Fwd/Back` (value text `< scroll >`; wheel = 10 cm, Shift 2 cm, camera-relative; hint `Scroll to move the light 10 cm (Shift: 2 cm), or drag it on screen.`), `Turn` (-180..175 step 5, `{} deg`), `Tilt` (-90..90 step 5), `Type`, `Reach` (Very short 1, Short 1.5, Medium 2, Normal 3, Long 4.5, Very long 7, Huge 10 m), `Beam` (8, 12, 15, 20, 25, 30, 40, 50, 60 deg; Spot only), `Beam Edge` (Hard 0, Firm 0.25, Medium 0.5, Soft 0.75, Very soft 1), `Highlights` (Off / On), `Shadow` (Off / Contact), `Scene Darken` (Off, 80%, 65%, 50%, 35%, 25%, 15%, 8%; hint `Darkens the game's own light so your lights stand out (low key).`), `Clear All Lights`; tab notice `Lights need the game's camera (Hookshot / Longshot adapter).`.

### 6.5 World lights: adding, placing, moving, deleting, markers
Refs: `WorldLights.cpp:1277-1407` (add), `:1489-1542`, `:1884-2060` (gizmo logic), `:2062-2453` (drawing), `CameraUi.cpp:4058-4070` (click), `Photomode.cpp:1900-1911` (hotkeys), `:1799-1808` (undo).

**Add** (`AddWorldLight(type)`; the menu always passes 2 = Spot). Subject point = the focus mark's ray at the depth-buffer distance there (accepted 0.3..60 m, else 3 m). `dist = clamp(z * 0.5, 0.8, 2.5)` m. Lights alternate sides: even count = camera's left, odd = right. Standard placement: subject + (side * 0.8 + towardCamera * 0.8) * dist along the floor, + 0.6 * dist up (Rim: behind the subject, + 0.4 * dist up); aimed at the subject. Range = max(2, dist * 2). Other types (not in the menu): Point = 2700 K at clamp(z*0.3, 0.6, 1.2) m; Softbox power 2.4, cone 62, soft 0.85; Ring Light on the camera axis clamp(z*0.45, 0.7, 1.8) m before the subject + 0.12 m up, power 1.8, cone 58; Favela Bar beside the subject clamp(z*0.3, 0.6, 1.2) m, roll 90, power 2.8, cone 76, 5400 K; Reflector clamp(z*0.4, 0.8, 1.5) m at 45 deg, 0.3 m below the focus point, strength 1.0. Toasts: `{Name} {n} added: drag fixture or arrows to move it`; no camera: `Lights need the camera's place in the world (the game's adapter)`.

**Hotkeys** (defaults, `logic\Hotkeys.cpp:27-32`): `L` "+ Light" adds a light (`_wlAddType`, default 2 = Spot); `K` "Snap Light To Camera" toggles follow on the selected (else last) light, adding one first if there is none (toast `Light {n} snapped to the camera` / `Light {n} left where it is`); `B` "Blur While Editing" toggles the live blur preview (toast `Blur off in the preview (photos keep it; B turns it back on)` / `Blur shown in the preview`); `Delete` or `Backspace` deletes the selected light (Lights tab open); `Ctrl+Z` / `Ctrl+Y` undo / redo light edits (50 steps; toasts `Undo`, `Redo`, `Nothing to undo`, `Nothing to redo`; one step per finished drag).

**Gizmo** (Lights tab open with the menu open; never drawn into photos):

| Part | Geometry | Hit reach |
|---|---|---|
| Fixture icon (part 0) | at the light; a real-size 3D model, `sz = 0.45 m` | 14 px from its centre |
| Move arrows X / Y / Z (parts 1-3), selected light only | world +X / +Y / +Z from the light, length `WlArm = max(0.05 m, distance * 0.12 * tan(hfov/2))` (roughly constant on screen); colours X RGBA(240,70,70), Y (110,220,80), Z (70,130,255); line 2 px (active 3.5 px), arrow head 7 px (active 9 px), letter `X`/`Y`/`Z` past the tip | 7 px from the shaft (outer 70 % of it) |
| Aim handle (part 4), Spot only | a dot r 5 px (hover 7 px) at 1.4 x arm along the aim, joined by a 1.5 px line; RGBA(255,230,140), hover (120,220,255), black outline | 9 px |

| Mouse | Effect |
|---|---|
| Left click a fixture | select + start a free move (on the plane through the light facing the camera; exact, measured from the drag start) |
| Left drag an arrow | move along that world axis (pointer travel projected on the arrow's screen direction, in arm lengths) |
| Left drag the aim handle | point the spot at the pointer (plane facing the camera through the handle) |
| Shift while dragging | fine: 0.25x (re-anchors, no jump) |
| Wheel while the left button holds a light | 0.25 m per notch towards / away from the camera (distance clamped 0.35..120 m); Shift + wheel: 0.25 m up / down |
| Left click empty picture | deselect (never sets the focus) |

Hover tips (white text at pointer + (16, 14) px): `click: select  ·  drag: move`, `drag: point the spot`, `drag: move along this axis`, `moving  ·  Shift: fine`, `moving along the arrow  ·  Shift: fine`, `pointing the spot`.

Banner (centred at view top + 34 px, white on a RGBA(0,0,0,170) pill, 4 px radius, padding 8 x 4 px): no lights: `Add Light puts a light by the subject (focus point)  ·  then drag it here, or use the sliders`; else `Click a light to select  ·  drag the ring to move  ·  arrows: X / Y / Z  ·  spot: drag the yellow dot to aim  ·  Del deletes`.

Fixture icon drawing (all oriented by yaw / pitch / roll; a front (lit) and a back (dark housing) view): outline colour = selected RGBA(255,210,77), hover (120,220,255), native light (255,190,95,225), else (215,222,232,210); edge 1.3 px (2 px selected / hover); body fills (34,38,46,252) and (20,23,30,255); the lit face = the light's own colour (alpha 195, selected 230, off 70) with a white core; label `{n} {type name}` at +18 px, -10 px in the outline colour. Shapes: Spot / native = a 12-sided barrel (back r 0.18 sz, front r 0.26 sz, length 0.5 sz) with four barn doors, plus a wire cone (24 segments, 4 spokes; length clamp(range * 0.38, 0.9, 2.4) m, half-angle clamp(coneDeg, 8, 75)); Rim = a vertical strip 0.32 x 1.3 sz; Point = a wire sphere r 0.28 sz (three circles) with a glow and a socket line; Softbox = a tapered hood with a 1.12 x 0.84 sz face; Ring Light = a ring r 0.33..0.50 sz with a stand line; Favela Bar = a bar 2.3 x 0.36 sz with wash rays; Reflector = a disc of its real size. Fallback when too near the clip plane: a ring r 8.5 px (11 px selected).

### 6.6 Studio tab: the list page (STUDIO window)
Refs: `WorldLights.cpp:4220-4629`, `CameraUi.cpp:1853-1917, 2383-2432`, `HookshotAdapter.h:104-134`, `Photomode.h:639-650, 428-432`.

Section tabs in order: **Scene (n/32)** | **Add Character** | **Add Items** | **Add Effects** | **Backdrop**.

**Scene ({count}/32)** (max `kMaxSceneActors` = 32):

| Row | Kind | Detail |
|---|---|---|
| one per character / item, label = its name | two buttons `Edit` / `Remove` | Edit opens the character page |
| `Scene Backup` | two buttons `Save` / `Load Last` | Save = a Save State; Load Last = the newest state (toast `No saved scene yet — click Save first`) |
| `Clear Scene` (only when anything is in the scene / hidden) | button `Clear`, then `Confirm Clear?` | first click arms for 3.5 s (toast `Click Clear Scene again within 3s to confirm`); second clears characters, backdrop, hide switches (toast `Scene cleared`) |
| `Hide Link`, `Hide Monsters`, `Hide NPCs`, `Hide Animals` | choice Off / On | default Off. Zelda-specific (game actor classes) |

**Add Character**: `Category` (choice + drop-down: `Main Characters`, `NPCs`, `Monsters`, `Animals`, `Shopkeepers`; `Items & Props` is left out here), `Monster Kind` (Monsters only: `All`, `Basic Enemies`, `Bosses`), `Quick Jump` (`All`, `A - D`, `E - H`, `I - L`, `M - P`, `Q - T`, `U - Z`), then one row per catalog entry: label = the character's name, button `+ Add` at the right edge (disabled at 32). Main Characters starts with a fixed featured order (`Player_Adult`, `Player_Child`, `Npc_Hylia_Zelda_Adult`, `Npc_Hylia_Zelda_Child`, `Npc_Hylia_Sheik_Adult`, `Npc_Kokiri_Saria_Child`, `Npc_Hylia_Malon_Adult`, `Npc_Hylia_Impa_Child`, `Npc_Zora_Ruto_Adult_001`, `Npc_Gerudo_Nabooru_Adult`, `Npc_Goron_Darunia_Adult`, `Dm_Npc_Gerudo_Ganondorf`). The catalog (`hookshot::SceneAssets()`) is the game's own data: Zelda-specific.

**Add Items**: `Type` (`All`, `Weapons`, `Gear`, `Bottles`, `Masks`, `Character Props`, `Furniture & Decor`), then item rows with `+ Add`.

**Add Effects** (max 12, `kMaxSceneFx`; generic: drawn by the film shader): placed effects as rows `{n}: {Kind}` with `Edit` / `Remove`; `Clear All Effects` button `Clear`; then one `+ Add` row per kind: `Smoke`, `Explosion`, `Sparks`, `Fire`, `Dust Cloud`, `Embers`, `Magic Glow`, `Steam`. A new effect goes to the focus point; starting size (m) 2.0, 2.5, 1.0, 0.6, 3.0, 1.2, 0.5, 1.0 and tint (deg) 32, 32, 32, 30, 35, 25, 200, 210 in that order; strength 60 %. Editing an effect:

| Row | Kind | Range / format / default |
|---|---|---|
| `Effects List` | button `Back` | |
| `KIND` | choice + drop-down | the 8 kinds |
| `STRENGTH` | slider | 0..100 %, `{:.0f}%`, default 60 |
| `SIZE` | slider, log scale | 0.05..30 m; `{:.0f} cm` under 1 m else `{:.1f} m`; reset 1.0 m |
| `Move Effect` | button `To Focus` | |
| `PATTERN` | slider | 0..100, `{:.0f}`, default 1 |
| `TINT` | hue slider | 0..360, `{:.0f}°`, default 32 |
| `Copy Effect` | button `Duplicate` | pattern + 17 |
| `Remove Effect` | button `Remove` | |

**Backdrop** (generic: a coloured wall drawn through depth): with none: `Add Backdrop` button `+ Add` (adds Grey). With one:

| Row | Kind | Values / default |
|---|---|---|
| `COLOUR` | choice + drop-down | `Black`, `White`, `Grey`, `Blue`, `Green`, `Warm`, `Teal`, `Custom`; reset Grey. Preset HSV: Black (240, 0.14, 0.08), White (55, 0.02, 0.90), Grey (0, 0, 0.46), Blue (220, 0.72, 0.58), Green (125, 0.78, 0.70), Warm (24, 0.58, 0.68), Teal (183, 0.78, 0.55) |
| `STYLE` | choice | `Flat`, `Sweep` (default Sweep) |
| `BEHIND SUBJ` | choice + drop-down | `+0.3 m`, `+0.5 m`, `+1 m`, `+2 m`, `+3 m`, `+5 m`, `+10 m` (default `+1 m`) |
| `EDGE` | choice + drop-down | `Hard`, `Soft`, `Softer`, `Softest` (default Soft) |
| `Place Wall` | button `Behind Subj` | 1.8 m behind the selected character / Link / focus point, facing the camera |
| `WALL WIDTH` | slider | 0.5..20 m, `{:.1f} m`; at 20 = `Endless` (default) |
| `WALL HEIGHT` | slider | 0.5..15 m; at 15 = `Endless` (default) |
| `WALL TURN` | slider | -180..180, `{:.1f}°`, default 0 |
| `WALL X`, `WALL Y`, `WALL HEIGHT Z` | sliders | origin +-10 (game units shown as ` m`), `{:.1f} m` |
| `WALL HUE` | hue slider | 0..360 `{:.1f}°` (sets colour to Custom) |
| `WALL SAT` | slider | 0..100 `{:.1f}%` (Custom) |
| `WALL LIGHT` | slider | 0..100 `{:.1f}%`, default 18 (Custom) |
| `Remove Backdrop` | button `Remove` | |

Studio notice line (under the window): list page `Select a character in the scene or the list to edit`; character page `Drag actor to move   Shift: turn   Ctrl: height`; joint editing `Click a joint   G: move   R: rotate   H: hide handles` / `Handles hidden: sliders only   H: show handles` / `No editable joints on this rig` / `Waiting for the character rig`.

### 6.7 Studio: placing and moving things in the picture
Refs: `WorldLights.cpp:249-319` (add), `:454-581` (click), `:1011-1102` (drag), `:1197-1273` (markers), `:2002-2031` (wheel), `CameraUi.cpp:3662-3699` (keys), `Photomode.cpp:1787-1798` (undo).

**Add a character / item**: at the focus-point subject, pulled to 1.8..5 m from the camera, offset sideways (camera right) by 0.9 m + 0.4 m per character already in the scene; height = Link's height, then the ground found from an 8x8 depth grid (samples within 1.5 m, else 3 m; lowest 0.25 m-deep cluster; re-checked for up to 60 s while its feet come into view; accepted only if 3 m down .. 0.5 m up). Faces the camera (yaw = camera yaw + 180). The new one is selected and its page opens.

**Markers** (list page only; hidden while a character page is open and for 120 ms after the camera moved):

| Marker | Look |
|---|---|
| character | circle r 7 px, 1.6 px line; white RGBA(255,255,255,200), selected RGBA(255,226,77,255), spawn failed RGBA(255,105,105,255) with `{name} (spawn failed)`; selected: a 0.9 m facing line + its name at (+11, +3) px |
| backdrop (Backdrop tab open) | dark disc r 7 px + ring r 9 px RGBA(255,226,77,235) (dragging (120,220,255)), X/Y/Z arrows 0.6 m, text `Backdrop (drag / Shift: turn / Ctrl: height)` |
| selected effect | orange disc r 7 px RGBA(255,110,30,200) + ring r 10 px RGBA(255,145,55,245), arrows 0.5 m, text `{Kind} (drag / Shift: size / Ctrl: height)` |

| Mouse / key (Studio tab, pointer on the picture) | Effect |
|---|---|
| Left click a character (inside its joints' screen box + padding max(11 px, 13 % of its height); nearest wins) | select it and open its page; click on nothing closes the page |
| Drag a character (after 3 px) | move along the floor (camera-relative) |
| Shift + drag | turn (1 deg per GUI px) |
| Ctrl + drag | height (stays where put; sets "hold height") |
| Drag backdrop / effect ring | move along the floor; Shift: turn the wall (1 deg / px) or scale the effect (x e^(0.006 * px)); Ctrl: height |
| Drag a backdrop / effect arrow (within 9 px of its line) | move along that world axis |
| Wheel while dragging a backdrop / effect | 0.25 m towards / away (0.35..120 m); Shift: up / down |
| Delete / Backspace | removes: the effect last clicked (`Effect removed`), else the backdrop last clicked (`Backdrop removed`), else resets the selected joint (joint editing), else deletes the selected character |
| Esc | cancels a drag in progress (a joint drag is put back) |
| Ctrl+Z / Ctrl+Y | undo / redo scene edits (50 steps; a whole drag is one step) |

An item held by a character cannot be dragged (a click only selects it).

### 6.8 Studio: the character page (rows in order)
Refs: `WorldLights.cpp:4630-5006` (rows), `CameraUi.cpp:1918-2382` (the cells they come from).

Sections fold (arrow headings). Order: `Character List` (button `Back`), status heading if not spawned (`Spawning...` / `Could not spawn in this location` / `Link loads when time is running`), then:

**Move and Rotate** (first; ranges are from the value when the page opened):

| Label | Range / step / format | Reset |
|---|---|---|
| `POSITION X` | origin +-10, `{:.2f} m` | origin |
| `POSITION Y` | origin +-10 | origin |
| `HEIGHT` | origin +-12 (sets hold-height) | origin |
| `ROTATE X` | -180..180, `{:.2f}°` | 0 |
| `ROTATE Y` | -180..180 | 0 |
| `ROTATE Z` | -180..180 | the spawn facing (or 0 when already there) |
| `NO COLLISION` | checkbox (characters only; after ROTATE Z) | off |

(The same six exist as bottom-strip cells `Position X`, `Position Y`, `Height`, `Rotate X`, `Rotate Y`, `Rotate Z` with options `Decrease` / `Current` / `Increase`: 0.25 m and 15 deg per step.) Rotation is kept as a quaternion once tilted.

**Pose and Expression** (not for items):

| Label | Kind | Values | Hidden when |
|---|---|---|---|
| `IDLE ANIMATION` | choice | `Off (Held)` (default) / `On` | - |
| `POSE` | choice + drop-down | `Default`; for people: the "m-" model / action poses; the character's own game poses; other characters' poses from the pose bank as `{label} ({source})`; then the other shared poses (see 6.10) | only `Default` available |
| `EXPRESSION` | choice + drop-down | `Default`; the 6 common faces `Happy`, `Sad`, `Angry`, `Surprised`, `Thinking`, `Hurt`; the character's own faces; bank faces `{label} ({source})` that fit its head; (where no common faces: the 15 shared shapes, 6.10) | not a person, or only `Default` |
| `EXPRESSION STRENGTH` | slider | 0..200 %, `{}%`, default 100 | no face chosen |
| `LOOK AT CAMERA` | choice + drop-down | `Off`, `Head`, `Eyes`, `Both` | rig has no joint edits |
| `LEFT HAND`, `RIGHT HAND` | choice + drop-down | `Default`, `Relaxed`, `Fist`, `Point`, `Peace`, `Open` | not a person |
| `BROWS`, `EYES`, `MOUTH` | choice + drop-down | `Default` + every bank face `{label} ({source})`: that part of the face from another expression | no face bank |
| `BROWS STRENGTH`, `EYES STRENGTH`, `MOUTH STRENGTH` | slider | 0..200 %, default 100 | part and face all Default |
| `SAVED EXPRESSION` | choice | `None saved` or names `Expression {n}`; picking applies it | not a person |
| `SAVE EXPRESSION` | button `Save` | toast `Expression {n} saved` | |
| `DELETE EXPRESSION` | button = the selected name (`None`) | toast `{name} deleted` | |

**Custom Face** (heading before `LEFT EYE`):

| Label | Range / format | Default |
|---|---|---|
| `LEFT EYE`, `RIGHT EYE` | 0..100 % closed: `Open`, `{n}% closed`, `Closed` | Open |
| `EYES LEFT / RIGHT` | -45..45 deg: `Straight`, `Left {n}°`, `Right {n}°` | Straight |
| `EYES UP / DOWN` | -20..20 deg: `Straight`, `Down {n}°`, `Up {n}°` | Straight |
| `BROW HEIGHT`, `BROW SHAPE`, `ONE BROW`, `SMILE` | -100..+100 %: `0` or `{:+}%` (down..up, angry..worried, left up..right up, frown..smile) | 0 |
| `MOUTH OPEN` | 0..100 % | 0 |

**Joint Editor** (heading before `EDIT JOINTS`; see 6.9), then `CUSTOM POSE` (choice: `None saved` / `Custom Pose {n}`; picking applies), `SAVE CUSTOM POSE` (button `Save`), `DELETE CUSTOM POSE` (button = the selected name / `None`).

End of page: `RESET ANIMATION` (button `Reset`; monsters only: spawns it again in place), `RESET ACTOR` (button `Reset`; clears tilt, pose, face, eyes, hands, fingers, joints, idle, no-collision; toast `Actor reset to default`), `REMOVE ACTOR` (button `Remove`; for items the label is `REMOVE ITEM`).

Items: no pose / face rows; an item with use states shows them as `STATE` (the pose list). A holdable item (pack not starting `Obj_`) gets a section **Put It On a Character**: `Add a character first` when alone; `CHARACTER` (choice, when more than one); `Move to Right Hand`, `Move to Left Hand`, `Move to Back` (button `Move`, or `Drop` when it is there; the hand closes to Fist if it was Default; a shield on the back starts at offset (-11, 0, 17) cm, turn (-88, 0, -15)). While held, **Move and Rotate** becomes `POSITION X/Y/Z` (-40..40 cm, `{:.0f} cm`) and `ROTATE X/Y/Z` (-180..180, `{:.0f}°`) in the hand's own axes.

All of this section needs Zelda's data (models, animation graphs, pose bank) except the slider / list mechanics.

### 6.9 Joint editor
Refs: `HookshotAdapter.h:135-168` (joint list), `CameraUi.cpp:2214-2338` (cells), `WorldLights.cpp:583-792` (drag), `:939-988` (drawing), `:4984-5004` (sliders), `CameraUi.cpp:3662-3673` (keys).

The 27 fixed joints (slot: bone name = label; parent slot):

| Slot | Bone | Label | Parent |
|---|---|---|---|
| 0 | Waist | Waist | - |
| 1 | Spine_1 | Lower spine | 0 |
| 2 | Spine_2 | Upper spine | 1 |
| 3 | Neck | Neck | 2 |
| 4 | Head | Head | 3 |
| 5 | Arm_1_L | Left shoulder | 2 |
| 6 | Arm_2_L | Left elbow | 5 |
| 7 | Wrist_L | Left wrist | 6 |
| 8 | Arm_1_R | Right shoulder | 2 |
| 9 | Arm_2_R | Right elbow | 8 |
| 10 | Wrist_R | Right wrist | 9 |
| 11 | Leg_1_L | Left hip | 0 |
| 12 | Leg_2_L | Left knee | 11 |
| 13 | Ankle_L | Left ankle | 12 |
| 14 | Leg_1_R | Right hip | 0 |
| 15 | Leg_2_R | Right knee | 14 |
| 16 | Ankle_R | Right ankle | 15 |
| 17-21 | Finger_A..E_1_L | Left thumb, Left index, Left middle, Left ring, Left pinky | 7 |
| 22-26 | Finger_A..E_1_R | Right thumb, Right index, Right middle, Right ring, Right pinky | 10 |

Plus up to 40 of a character's own joints (non-humanoids: tails, extra legs ...), listed only when it has none of the fixed ones (names containing "toe" left out).

Rows:

| Label | Kind | Values / default | Hidden when |
|---|---|---|---|
| `EDIT JOINTS` | choice Off / On | Off | rig has no joint edits |
| `JOINT` | choice + drop-down, grouped | `--- HEAD / NECK ---` Head, Neck; `--- TORSO ---` Upper spine, Lower spine, Waist; `--- ARMS / HANDS ---` slots 5..10; `--- LEGS / FEET ---` 11..16; `--- FINGERS ---` 17..26. Value `Select a joint` when none | no joints |
| `HIDE JOINT HANDLES` | checkbox | unticked (handles shown) | not editing joints |
| `JOINT TOOL` | choice | `Move`, `Rotate` (default Rotate) | no joint selected |
| `ROTATE X`, `ROTATE Y`, `ROTATE Z` (tool = Rotate) | sliders | -180..180, `{:.2f}°`, default 0 | inserted after JOINT TOOL when a joint is selected |
| `MOVE X`, `MOVE Y`, `MOVE Z` (tool = Move) | sliders | -0.5..0.5 m, `{:.2f} m`, default 0 | " |
| `OPEN / CLOSED` (finger joints 17..26 only) | slider | curl -25 %..100 % (`{:.0f}%`; -0.25 open .. 1.0 fist, bends all 3 finger segments), default 0 | " |
| `RESET JOINT` | button = the joint's label / `Select a joint` | zeroes that joint (and its finger curl) | not editing joints |
| `RESET JOINTS` | button `Reset` | zeroes all joints and finger curls | " |

Values are in the joint's own local axes; rotation wraps at +-180; translation clamps to +-0.5 m.

On screen while editing (handles shown): bones as 1.4 px lines RGBA(255,235,186,210) from each joint to its parent; joints as dots r 4 px RGBA(245,245,245,220) (fingers r 2.8 px RGBA(210,225,255,195)); the selected joint a dot r 6 px + ring r 11 px RGBA(255,226,77,255) with its label at (+9 px, 0). Handles on the selected joint, length `kSceneJointHandleMetres` = 0.28 m in the joint's own axes, colours X (240,70,70), Y (110,220,80), Z (70,130,255): tool Move = three arrows (2 px, active 3.5 px); tool Rotate = three rings (32 segments, 2.6 px, active 4.2 px), each with three bead handles r 4 px (active 5.2 px) with a dark outline.

| Input | Effect |
|---|---|
| Left click a joint (within 14 px) | select it; a drag from there: tool Rotate = free turn (rotation X -= dy, Y += dx, 1 deg per GUI px); tool Move = free move on the plane facing the camera |
| Drag an arrow (within 16 px; from 30 % along it) | move along that local axis (0.28 m per arrow length on screen) |
| Drag a ring (within 16 px; not within 12 px of the joint centre) | rotate about that axis, 1 deg per GUI px along the ring's tangent |
| Shift while dragging | fine, 0.25x |
| `G` / `R` (not with Ctrl) | tool Move / Rotate |
| `H` (not with Ctrl) | hide / show the handles |
| Delete / Backspace | reset the selected joint |
| Esc | cancel the drag (joint put back) |

Joints under the bottom strip's empty area can still be grabbed. Needs the game's skeletons (Zelda-specific); the editor mechanics are generic.

### 6.10 Pose and expression libraries
Refs: `HookshotAdapter.cpp:1748-1797` (shared poses), `:1838-1843` (shared expressions), `:2052-2064` (common faces), `:1893-1904` (hands), `:2387-2394`.

Shared poses (authored in the mod, as joint angles on the fixed joints; offered to people only, each only if the rig has the joints). Model / action poses (listed first), exact labels: `Model: Relaxed Stand`, `Model: Left Hand on Hip`, `Model: Right Hand on Hip`, `Model: Hands on Hips`, `Model: Hip Lean`, `Model: Hand Behind Head`, `Model: Hands in Hair`, `Model: Head and Hip`, `Model: Hand to Shoulder`, `Model: Thinker`, `Model: Hand on Chin`, `Model: Over the Shoulder, Hand on Hip`, `Action: Victory`, `Action: Cheer`, `Action: Fighting Guard`, `Action: Point Ahead`, `Action: Flex`, `Action: Wave`, `Model: Sitting`, `Model: Sitting Relaxed`, `Model: Laying Down (Back)`, `Model: Laying Down (Side)`. Listed last: `T-Pose`, `A-Pose`, `Respectful Bow`, `Over the Shoulder`, `Look Left`, `Look Right`, `Head Tilt`, `Chin Up`, `Chin Down`, `Angle Torso`, `Left Elbow Out`, `Right Elbow Out`, `Shoulders Out`, `Turn Torso Left`, `Turn Torso Right`, `Lean Forward`, `Lean Back`. The joint angles of each are in the source lines above. Some poses set a hand when it is on Default: Point Ahead = right Point; Flex / Victory / Guard = both Fist; Cheer = right Fist; Wave = right Open.

Hand presets = finger curl degrees per [finger thumb..pinky][segment 1..3]: Relaxed {15,12,8},{22,28,18},{26,32,20},{30,36,22},{34,38,24}; Fist {42,40,30},{78,88,65},{82,92,68},{84,92,68},{86,92,68}; Point {36,32,22},{0,0,0},{80,90,65},{82,90,65},{84,90,65}; Peace {40,35,25},{0,0,0},{0,0,0},{82,90,65},{84,90,65}; Open all 0 (marked ESTIMATE in the source).

Common faces (label = game animation command): Happy = Face_Def_Joy_Wait, Sad = Face_Def_Sad_Wait, Angry = Face_Def_Angry_Wait, Surprised = Face_Def_Surprise_Wait, Thinking = Face_Def_Think_Wait, Hurt = Face_Damage (Link: Face_Talk_Joy, Face_Talk_Sad, Face_Grab, Face_Damage_L, Face_Talk_Think, Face_Danger). Zelda-specific.

Shared expressions (made-up brow / lid / mouth offsets, used only where a character has no common faces): `Happy`, `Sad`, `Angry`, `Surprised`, `Worried`, `Determined`, `Relaxed`, `Smirk`, `Skeptical`, `Joyful`, `Shocked`, `Fierce`, `Sleepy`, `Confused`, `Serene` (7 offsets each at `:1846-1862`).

The characters' own poses / faces and the pose bank (`poses.pmbank` next to the DLL) come from the game's animation data: lists not enumerable from the code (not found as constants; built at run time from `SceneAssets()` in `HookshotAdapter.cpp`).

Look at Camera: `Off`, `Head`, `Eyes`, `Both`; the eye-direction sliders are added on top. How far the head turns: not found in the UI code (applied in `HookshotAdapter.cpp`; not read).

### 6.11 Saved poses, expressions and scenes (files)
Refs: `WorldLights.cpp:3215-3381` (poses), `:3401-3532` (faces), `:2485, 2834-3035` (states), `CameraUi.cpp:1812-1839` (Save State tab).

All under `<mod folder>\states\`, `<exe>` = the game's exe key:

| File | Content (plain text, one record after another) |
|---|---|
| `<exe>.poses.txt` | `pose <name>` (auto name `Custom Pose {n}`), optional `shared <key>`, optional `hands <left 0-5> <right 0-5>`, then `joint <bone> <rx> <ry> <rz> <tx> <ty> <tz>` per edited joint (`{:.3f}` deg, `{:.4f}` m; read back clamped to +-180 deg / +-2 m). Applies to any character by bone name. Toasts `{name} saved`, `{name} loaded`, `{name} deleted`, `Select a Studio actor first`, `No custom pose saved yet` |
| `<exe>.faces.txt` | `face <name>` (auto `Expression {n}`), `pack <character pack>`, `expression <n>`, `live <n>`, optional `shared <key>`, `bank <key>`, `part0..2 <key or ->`, `strength <f>`, `eyes <l> <r>`, `parts <b> <e> <m>`, `sliders <5 floats>`. A character's own expression only carries over to the same character |
| `<exe>.txt` | Save States (also the Studio's Scene Backup). Per state: `state <name>` (auto `State {n}`), `pose` (camera position, pitch, yaw, roll, hfov, units per metre), `focus u v`, `lights 1 ambient contact gain bounce` + one `light ...` line each (31 fields: place, aim, type, on, power, radius, kelvin, hue, sat, cone, soft, spec, shadow, softness, spawn values, fixture, roll, affect, follow + offset, reflector surface / size, native), `scene 1` + per character `actor_pack <pack> x y z yaw pose` and optional `actor_shared_pose`, `actor_shared_expression`, `actor_expression`, `actor_bank_pose`, `actor_bank_face`, `actor_face`, `actor_live_face`, `actor_eyes`, `actor_eye_aim`, `actor_face_sliders`, `actor_head_hand`, `actor_fingers`, `actor_idle`, `actor_rot`, `actor_place`, `actor_hold`, `actor_joint <bone> ...`; then `backdrop`, `backdrop_wall` (10 values), `editor_mask`, `scene_fx*`, `scene_weather`, `hide_link`, `day_time <minutes>`, `hide_world <bits>`, the Replay timeline, `lut`, and `cell <key>=<value>` for every saved cell of the Camera, Recipes, Shot and Editor tabs |

Save State tab cells: `Save State` (`Save ({n} saved)`), `State` (list of names / `none`), `Load State` (`Load` / `-`), `Delete State` (`Delete` / `-`); notice `Save states need the game's camera (Hookshot / Longshot adapter).`; toasts `{name} saved`, `{name} loaded`, `{name} deleted`, `No save state yet: Save State first`, `Save State needs the camera's place (the game's adapter)`. Loading moves the camera to the saved pose and restores everything listed.

### 6.12 Legacy: engine studio lights (`_sLights`; not in the Zelda menu)
Refs: `Photomode.cpp:5567-6186`, `CameraUi.cpp:2745-2791, 3041-3170, 3204-3237, 3645-3804`, `Photomode.h:1310-1330`.

Needs an engine adapter with real lights (`CanStudio`, Unreal). Max 16. Types: `Spot`, `Fresnel`, `Softbox`, `Bulb`, `Reflector`, `Backdrop`, `Prop`. Quick positions (angle deg, + = camera-left; height above head m; distance m): Key Left (45, 0.4, 1.5), Key Right (-45, 0.4, 1.5), Fill Left (45, 0, 2.0), Fill Right (-45, 0, 2.0), Side Left (90, 0.1, 1.3), Side Right (-90, 0.1, 1.3), Rim Left (135, 0.5, 2.0), Rim Right (-135, 0.5, 2.0), Back (180, 0.5, 2.2), Top (0, 1.4, 0.3), Front (0, 0.1, 1.6), Under (0, -0.8, 0.9).

Per-type defaults on add: Spot 1600 cd, 5600 K, cone 30, soft 0.1; Fresnel 800 cd, 3200 K, cone 50, soft 0.4; Softbox 400 cd, 60 x 90 cm, soft 0.3; Bulb 100 cd, 2700 K, soft 0.2; Reflector 50 cd, 80 x 80 cm, no shadows; Backdrop 800 x 400 cm at 2.5 m, grey 0.18. Lights are added in the order Key Left, Fill Right (x0.35), Rim Right, Rim Left, Top, Back. Each light is attached to an anchor (`@focus` = the focus point, a character's name, or free-standing) and orbits it by angle / distance / height, aimed at the head. Subject: `@player` resolves to the first character, else `@focus`; focus distance > 30 m or 0 falls back to 2.5 m; floor = 1.6 m below. Toasts: `{Type} added, attached to {the focus point | name}`, `Studio lights need an engine adapter (Unreal)...`.

Built-in setups (type: 0 Spot, 1 Fresnel, 2 Softbox, 3 Bulb, 4 Reflector; values = angle, distance m, height m, candela[, kelvin, hue, sat]):

| Setup | Lights |
|---|---|
| Three-Point | Softbox 45, 1.5, 0.4, 400; Softbox -45, 2.0, 0, 120; Spot 150, 2.0, 0.6, 900 |
| Studio Portrait | Softbox 40, 1.4, 0.4, 400; Softbox -50, 2.0, 0, 120; Spot 150, 2.0, 0.6, 700; Backdrop 2.2 m grey 0.18 |
| High Key | Softbox 30, 1.5, 0.4, 450; Softbox -30, 1.5, 0.4, 450; Reflector 0, 0.8, -0.6, 60; Backdrop 2.0 m grey 0.85 |
| Low Key | Softbox 80, 1.2, 0.5, 300; Spot -140, 2.0, 0.5, 400; Backdrop 2.5 m grey 0.01 |
| Rembrandt | Softbox 50, 1.2, 0.7, 500; Reflector -60, 1.0, -0.2, 50 |
| Butterfly | Softbox 0, 1.2, 0.8, 450; Reflector 0, 0.7, -0.6, 60 |
| Loop | Softbox 35, 1.5, 0.4, 400; Softbox -40, 2.2, 0, 100 |
| Split | Fresnel 90, 1.2, 0.1, 600 |
| Clamshell | Softbox 0, 1.0, 0.6, 350; Softbox 0, 0.9, -0.5, 157.5 |
| Rim Pair | Spot 135, 2.0, 0.4, 900; Spot -135, 2.0, 0.4, 900; Softbox 0, 2.5, 0, 60 |
| Neon Two-Tone | Spot 110, 1.8, 0.2, 1400, 6500 K, hue 300, sat 1; Spot -110, 1.8, 0.2, 1400, 6500 K, hue 185, sat 1; Bulb 0, 2.0, -0.3, 30, 6500 K, hue 230, sat 0.8 |
| Noir | Spot 70, 2.5, 1.2, 2500, 4300 K, cone 20, soft 0 |
| Candlelight | Bulb 30, 0.6, -0.25, 40, 2000 K; Bulb -150, 1.5, 0, 15, 2000 K |
| Silhouette | Softbox 180, 2.0, 0.3, 2000, 120 x 180 cm |
| Hazy Beam | Spot 120, 3.0, 1.5, 3000, 5600 K, cone 20, haze 6; Softbox -40, 2.0, 0.2, 120 |

User setups: `<mod folder>\setups\Setup {n}.pmlights`, a `#` comment line then one line per light: `type= angle= dist= height= cd= kelvin= hue= sat= w= h= cone= soft= shadows= haze= depth= r= g= b=`. Toast `Saved as Setup {n} (Setup list)`.

Markers: ring r 8 px (11 px selected / hover) + dot r 3 px, colour selected RGBA(255,210,77), hover (120,220,255), else (230,230,230,170); a 0.6 m beam line (backdrop 1.0 m) with a handle dot r 5 px (hover 7 px); label `{n} {Type}`. Mouse: drag ring = move on the floor plane (Shift: height; when nearly edge-on, screen plane with up/down x3 = away / closer; max 3 m per step); drag handle = point the light; wheel over a light = turn 5 deg (Shift: tilt 5 deg, +-89). Keys: `G` move, `R` turn (mouse 0.3 deg per px; X / Y lock = tilt), `X` / `Y` / `Z` lock axis (again = free; axis line 50 m in Blender colours), Shift fine 0.1x, Enter / left click keep, Esc / right click cancel, Delete removes, `L` adds. Banners: `Click a light to select  ·  drag to move (Shift: height)  ·  G move  ·  R turn  ·  wheel turn  ·  Del delete  ·  L add`; `+ Light (or L) adds a light at the subject  ·  + Backdrop adds a wall  ·  or pick a Setup`; `{MOVE|TILT|TURN} light {n}  |  axis: {free|X|Y|Z (height)|tilt|turn}  |  X / Y / Z lock an axis  ·  Shift fine  ·  click / Enter keep  ·  right-click / Esc cancel`. Tips: `drag: move  ·  Shift+drag: height  ·  wheel: turn  ·  Shift+wheel: tilt`, `moving  ·  hold Shift: up / down`, `moving up / down`, `drag: point the light`. `Ctrl+M` "Light Lines" shows / hides markers (`Light lines shown` / `Light lines hidden`). Rigs (visible light stands) hide during a photo.

Props: `+ Prop` copies the object at the focus point (adapter `CanProps`), placed at angle 30, 1.2 m; toasts `Prop: {name} (G move, R turn, Prop Size)`, `Focus on an object first (click it, or F), then + Prop copies it`, `Props need an engine adapter that can copy objects (Unreal)`.

### 6.13 Legacy: screen-light presets and light scan (no tab in the Zelda bar)
Refs: `logic\ScreenLights.h:182-213`, `Photomode.cpp:5632-5805`.

`LightPresetNames()` = `None` + presets. Each preset: ambient, floor shadow, backdrop index (-1 = leave), lights as (type, angle, dist m, height m, power[, kelvin, radius]); (S) = contact shadow on:

| Preset | Ambient | Lights |
|---|---|---|
| Rembrandt | 0.55 | Soft 50, 1.3, 0.7, 3.2 (S); Soft -60, 1.0, -0.2, 0.45 |
| Butterfly | 0.65 | Soft 0, 1.2, 0.8, 3.0 (S); Soft 0, 0.7, -0.6, 0.7 |
| Loop | 0.7 | Soft 35, 1.5, 0.4, 3.0 (S); Soft -40, 2.2, 0, 0.7 |
| Split | 0.4 | Soft 90, 1.2, 0.1, 3.8 |
| Rim | 0.5 | Rim 135, 2.0, 0.4, 2.0; Rim -135, 2.0, 0.4, 2.0; Soft 0, 2.5, 0, 0.5 |
| Clamshell | 0.75 | Soft 0, 1.0, 0.6, 2.4; Soft 0, 0.9, -0.5, 1.3 |
| High Key | 1.0, floor shadow 0.25, backdrop 2 | Soft 30, 1.5, 0.4, 2.6; Soft -30, 1.5, 0.4, 2.6; Soft 0, 0.8, -0.6, 0.8 |
| Low Key | 0.18, backdrop 1 | Soft 80, 1.2, 0.5, 3.4 (S); Rim -140, 2.0, 0.5, 3.0 |
| Neon Two-Tone | 0.25 | Rim 110, 1.8, 0.2, 2.2, 6500 K hue 300 sat 1; Rim -110, ..., hue 185 sat 1; Soft 0, 2.0, -0.3, 0.5, 6500 K hue 230 sat 0.8 |
| Noir | 0.12 | Spot 70, 2.5, 1.2, 5.0, 4300 K, radius 4, cone 20, soft 0.15 (S) |

Defaults per light: 5600 K, radius 3 m, cone 35, soft 0.5. Applying a preset with the camera on and depth working first runs a light scan (measures the scene for ~14 frames, power gain = clamp(6 * mean luma, 1, 3), else 2.0), then toasts `Lighting the subject nearest the middle of the frame; press F on someone to change`. A second, unused-in-menu set of world-light presets exists in `ApplyWorldLightPreset` (`WorldLights.cpp:1409-1487`): 3-Point Portrait, Cyberpunk Neon, Film Noir, Golden Hour, Moonlight Rim, Rembrandt (toasts `Applied {name} lighting`); no menu row calls it (callers not found in `CameraUi.cpp` / `WorldLights.cpp` row code).

### 6.14 Legacy: Pose tab / Pose Mode and scene presets (Unreal adapter; not in the Zelda menu)
Refs: `Photomode.cpp:7249-7690`, `CameraUi.cpp:3172-3202, 3239-3250, 3806-3858, 4094-4114`, `ScenePreset.cpp:19`, `logic\SceneFile.h`.

- Pose page: characters near the camera (max 16) get a clickable ring r 6 px (hover 9 px, RGBA(255,220,80)) + name (24 chars) at their heads; click picks one (`Finding that character...`). Banner `Click a character to pose them (presets in Pose, or Pose Mode / P to move joints)` / `Posing {name}  ·  pick a Pose, or Pose Mode (P) to move joints  ·  click another character to switch`.
- Pose Mode (`Ctrl+P` by default; toasts `Pose Mode: click a joint, drag to rotate` / `Pose Mode off` / `Pose Mode needs an engine adapter with bone editing`): closes the menu, shows the skeleton: bones 1.5 px RGBA white @ 69 % over a 3 px shadow; joints r 4 px (detail joints 2.5 px; hover / selected 6 / 4 px), hover #FFD24D-ish cyan (ABGR 0xFF4DD2FF), selected ABGR 0xFFFFE24D; selected joint label `{bone}  {x:+.0f} {y:+.0f} {z:+.0f}`. Gizmo: rings X red, Y green, Z blue in the bone's axes (radius 60 px, detail joints 34 px; 64 segments; 1.6 px, 3 px active) + a white view ring at 1.25x; a knob r 8 px (10 px active) on each. Mouse: click a joint (18 px) = select; drag = rotate about the view axis following the pointer; Ctrl + drag = tumble (0.5 deg per px about camera up / right); drag a ring / knob (12 px knob, 7 px ring) = turn about that axis; wheel = twist 5 deg about the view axis; right click = reset the joint. Hint line: `POSE  ·  click a joint  ·  drag: rotate  ·  Ctrl+drag: tumble  ·  wheel: twist  ·  R-click: reset joint  ·  {key}/Esc: done`.
- Pose files: `<mod folder>\poses\<character>\<name>.pose` (auto `pose_001`...): `base <animation> <percent>`, `bone <name> <x> <y> <z>`, `morph <name> <weight>`. Toasts `Saved pose {name}`, `Loaded pose {name}`.
- FACS expressions (`FaceExpressions`, morph weights; `_?` = both `_L` and `_R`): Neutral; Smile (lipCornerPuller 0.8, cheekRaiser 0.5); Grin (lipCornerPuller 1.0, cheekRaiser 0.8, upperLipRaiser 0.4, lipStretcher 0.3, jawOpen 0.15); Angry (browLowerer 1.0, noseWrinkler 0.5, lipTightener 0.6, lidTightener 0.5, upperLipRaiser 0.3); Snarl (browLowerer 0.8, noseWrinkler 1.0, upperLipRaiser 0.9, lipCornerDepressor 0.3, jawOpen 0.2); Fear (innerBrowRaiser 1.0, outerBrowRaiser 0.6, eyeOpen 0.8, lipStretcher 0.7, jawOpen 0.25); Scream (innerBrowRaiser 0.8, browLowerer 0.4, eyeOpen 0.6, lipStretcher 1.0, upperLipRaiser 0.5, jawOpen 0.9); Surprise (innerBrowRaiser 1.0, outerBrowRaiser 1.0, eyeOpen 1.0, jawOpen 0.5); Pain (browLowerer 0.9, eyeClosed50 1.0, cheekRaiser 0.6, upperLipRaiser 0.6, lipStretcher 0.6, jawClencher 0.6); Sad (innerBrowRaiser 0.9, lipCornerDepressor 0.8, eyeClosed50 0.4, lowerLipDepressor 0.2); Disgust (noseWrinkler 0.8, upperLipRaiser 0.8, browLowerer 0.4, lipCornerDepressor 0.3); Determined (browLowerer 0.5, lidTightener 0.5, lipPressor 0.7, jawClencher 0.5); Eyes Closed (eyeClosed 1.0); Wink (eyeClosed_L 1.0, cheekRaiser_L 0.6, lipCornerPuller_L 0.5). Toast when none fit: `This character's face has none of the expression shapes`.
- Scene presets: `<mod folder>\scenes\<exe>\<name>.pmscene`, text: `pmscene 1`, `game <name>`, `[cam]` key=option label lines, one `[item]` block per light / backdrop / prop, `[pose]`.

### 6.15 What needs Zelda's data
| Needs the game | Generic (rebuildable anywhere with a camera pose + depth) |
|---|---|
| Character / item / monster catalog, spawning, ground snap to the game world, Hide Link / Monsters / NPCs / Animals | World lights: all parameters, gizmo, sliders, undo, Snap to Camera, Scene Darken |
| Skeletons, the 27 joint names, own joints, pose bank, own poses and faces, common faces (animation commands), idle animation hold | The side window (layout, row kinds, input), section tabs, drop-downs |
| Look at Camera, eye sliders, face sliders, hand presets (applied to the game's bones) | Shared pose angle tables and hand curl tables (data in the mod; need a compatible rig) |
| Native game spotlights (`CanUseNativeSpots`), the character mask for "Characters Only / Scene Only" | Effects (8 kinds), backdrop wall, save-state file format |
| Holding items in a hand / on the back | Joint editor mechanics (rings, arrows, sliders, reset) |

---

## 7. Other features

The option lists of every menu cell are in section 3. This section adds behaviour that is not a cell list; 7b (after it) is the
detailed reference for the Replay timeline, video, photos, tiled shots, recipes / LUTs, the focus system and the camera model.

### 7.1 Lens, blur, exposure (where each control lives)

| Feature | Controls | Detail in |
|---|---|---|
| Aperture / depth of field | Camera: `Aperture`, `Depth of Field`; Advanced: `Blur Quality`, `Live Blur`; key B (`Blur While Editing`) hides the blur in the preview only | 3.3, 3.8, 7b.3 (photo), 7b.7 |
| Focus | Camera: `Focus` (AF Point or a distance), `Focus Follows`; F key; click on the picture with the menu open | 7b.6 |
| Zoom | Camera: `Focal Length`; wheel; Zoom In / Out keys | 2.4 |
| Exposure | Camera: `Shooting Mode`, `Shutter Speed`, `ISO`, `Exposure Comp.`, `White Balance`, `ND Filter`, `Realistic Exposure`; Display: `Meter`, `Metering`, `Histogram` | 3.3, 7b.7 |
| Long exposure | a slow shutter (1/30 or slower) with time running | 3.3 hint, 7b.3 |
| Show Depth | Advanced: `Show Depth` Off / Depth / Focus (debug views of the depth buffer / focus plane) | 3.8 |

### 7.2 Frames, aspect, vertical

`Aspect` (Shot tab) only draws black bars over the screen and crops the saved photo / video to that shape (`CameraUi.cpp:4304-4316`,
`:3875-3880`). For aspects taller than wide the game view is rolled 90 degrees so the picture uses the full long side of the
screen, and is shown upright and centred (`Photomode.cpp:4568-4597`); the Vertical choice (`Rotate` / `Crop`) exists but is fixed to
Rotate and not in the menu (`CameraUi.cpp:1571-1576, 2545`). The bars stay in Clean View and during camera moves.

### 7.3 Editor masks on the picture (Editor tab) (`WorldLights.cpp:5907-6040` mouse, `:6042-6100` drawing)

Up to 4 masks (`Photomode.h:579`). Drawn only when `Mask Outline` is shown; clipped to the picture.

| Mask | Drawing (active = the picked chip) | Mouse (pin radius 12 px) |
|---|---|---|
| Radial | active: ellipse outline 1.6 px accent (64 segments), an inner ellipse at `1 - feather` of the radius in RGBA(255,226,77,110) when feather > 3 %, four white handles (radius 4.5 px, dark outline) at the left / right / top / bottom of the ellipse; centre pin radius 6 px accent (inactive: 4.5 px RGBA(240,240,240,180)) | drag the centre pin or inside the ellipse = move; left / right handle = width; top / bottom handle = height (minimum 1.5 % of the photo); the end point = resize both |
| Linear Gradient | active: a line from start to end (1.3 px), a full-width line across the picture through each end (1.2 px) and through the middle (RGBA(255,226,77,110)), white dots radius 4.5 px at both ends; middle pin radius 6 px accent | drag the middle pin = move; an end dot = move that end |
| Subject (Depth) | nothing to drag; text at the picture's top-left (20 px in): `Subject mask: what sits at the focus distance (press F to set it)` / inverted `Subject mask (inverted): everything nearer or further than the focus distance` | - |
| Any | clicking another mask's pin picks that mask and starts moving it; a right click ends a drag; every click on the picture is used by the Editor (it never sets the focus) | |

Moving keeps the mask's centre on the photo; the shape may reach outside it.

### 7.4 Time and weather

Rows: 3.11. Freeze is the X key or `FREEZE TIME`. The fog, rain, snow, wind, lightning and storm-cloud sliders are photomode's own
overlay effects drawn from the depth buffer (generic); `GAME WEATHER`, `DAY TIME` and `HOLD DAYTIME` drive the game itself
(Zelda-specific). The game's weather and Hold Daytime are put back when the camera closes (1.4).

### 7.5 Save State, Display, Advanced Settings

Save State: 3.6 and 6.11 (file format, what is stored). Display: 3.7 (drawing in 4.5). Advanced Settings: 3.8.

### 7.6 Settings files

`photomode.ini` and `photomode.<exe>.ini` next to `pm_core.dll` (`Settings.cpp:10-11`); cells are written to section `[camera]` as
their option text under the cell's key, hotkeys to `[hotkeys]` by action id (1.1), the photo folder to `[capture]`
(`CameraUi.cpp:2551-2574`, `:2462-2465`). Saved when the menu closes and 1.0 s after the last change (`Photomode.cpp:4209, 6188-6196`; error toast `Couldn't save settings`).
A scripted command file `pm_command.txt` exists for tests (`Photomode.cpp:6206-6212`); not a user
feature.


## 7b. Reference: replay, video, photos, tiled shots, recipes, focus, camera model

### 7b.0 Shared constants used below

| Name | Value | Ref |
|---|---|---|
| BG / POPUP_BG | `0xD8000000` / `0xF2000000` | CameraUi.cpp:32 |
| BORDER / DIVIDER | `0x33FFFFFF` / `0x22FFFFFF` | CameraUi.cpp:32 |
| LABEL_COLOR / VALUE_COLOR / ACCENT | `0xFF9A9A9A` / `0xFFFFFFFF` / `0xFFFFE24D` | CameraUi.cpp:33 |
| HOVER_FILL / SELECT_FILL / HINT_COLOR | `0x26FFFFFF` / `0x1AFFE24D` / `0xFF808080` | CameraUi.cpp:34 |
| BAR_COLOR | `0xFF000000` | CameraUi.cpp:35 |
| FOCUS_COLOR / PICK_COLOR | `0x99FFFFFF` / `0xFFFFE24D` | CameraUi.cpp:36 |
| METER_TRACK / METER_OK | `0x88FFFFFF` / `0xFF6BE06B` | CameraUi.cpp:37 |
| ERROR_COLOR | `0xFFF25C5C` | CameraUi.cpp:38 |
| FONT (GUI px) | 9; TABBAR_H 16, ROW_H 46, PANEL_H 62 | CameraUi.cpp:40-43 |
| Toast life | normal 2.5 s, error 5 s, progress ("Shooting…") 2.0 s; max 3 toasts; fades over the last 0.5 s; centred, y = h − (PanelH+30)·g with the menu open, else h − 44·g; 11·g between lines; font FONT·1.25 | Photomode.cpp:6198-6204, 5090-5096; CameraUi.cpp:5413-5427 |

---

### 7b.1 Replay tab: the timeline strip

Refs: `DrawTimeline` CameraUi.cpp:4624-5162, `TimelineMouse` 5164-5281, design note 4607-4611; logic Photomode.cpp:3013-3906; keys Photomode.cpp:1809-1840, 3652-3678.

**Shown when** camera on AND menu open AND not hidden ("clean") AND active tab is `Replay` (Photomode.cpp:3013-3016). On the Replay tab the bottom menu is lowered to `TABBAR_H + 2` (18 GUI px) instead of 62, and the shutter-button circle is not drawn (CameraUi.cpp:4437-4438, 4565-4568).

**Generic vs Zelda:** camera / zoom / focus keyframes, In/Out, easing, save/load of timelines, export = generic (need only camera read/write, FOV, focus). The GAMEPLAY row's *takes* (world recording, `.pmworld`), take speed button, focus mode "Link", focus "Target" on game characters, and take-map check = Zelda/Longshot only (`ReplayAvailable()` = `hookshot::IsLongshot()`, Photomode.cpp:2506-2509).

#### Layout (all × g)

| Element | Geometry | Ref |
|---|---|---|
| Strip rect | x0 = 8, x1 = w − 8; bottom y1 = panelTop − 6; height = btnH(20) + 6 + rulerH(13) + rowH(17)·rows + 5 | 4653-4664 |
| Fill / top line | BG; 1·g line BORDER at the top | 4665-4666 |
| Label column | 128 wide; track area from x0+128 to x1−10 | 4669-4670 |
| Max track rows | `max(3, int((h·0.45 − 20g − 13g − 11g)/17g) − 1)`; GAMEPLAY row always shown above them; more rows = wheel scroll (ESTIMATE in source: "about 45% of the screen") | 4655-4660 |
| Scrollbar (if rows overflow) | x1−4..x1−1, track `0x20FFFFFF`, thumb `0xA0FFFFFF` | 4765-4770 |
| Fonts | buttons FONT·1.1; row labels FONT·0.95; ruler labels and hint FONT·0.9 | 4627, 4739, 4754, 4773 |
| Strip length (time axis) | 10 s minimum; or last key + 3 s; or Out point; or take duration (max of all). Held constant while a key is dragged | Photomode.cpp:3020-3035 |

#### Button row (left to right; y0+4, height 17, each width = text + 12, gap 3)

Button fill: hover HOVER_FILL, lit SELECT_FILL, else `0x14FFFFFF`. Text: disabled HINT_COLOR, lit ACCENT, hover ACCENT, else VALUE_COLOR (4676-4685).

| # | Text | Enabled | Action | Ref |
|---|---|---|---|---|
| 1 | `|<` | not playing | playhead to range start | 4715 |
| 2 | `<<` | not playing | previous key on any track (before head − 0.01 s); none: go to 0 | 4705-4716 |
| 3 | `PLAY` / `PAUSE` (lit while playing) | always | play / pause | 4717 |
| 4 | `>>` | not playing | next key on any track | 4718 |
| 5 | `{:g}x` speed (only when a take is used) | always | values 0.25, 0.5, 1, 2 (default index 2 = `1x`); left click or wheel up = next, right click or wheel down = previous, middle = 1x | 4719-4726; Photomode.h:952 |
| – | text `{:.1f} s` + `   CAMERA n` (live camera at the head) | – | readout, VALUE_COLOR | 4727-4732 |
| 6 | `+ TRACK` | not playing | drop-down (below) | 4733 |
| 7 | `EXPORT VIDEO` | not playing | drop-down | 4734 |
| 8 | `...` | not playing | drop-down | 4735 |
| – | right-aligned hint (if it fits) | – | `right mouse: fly   Space: play   I / O: range   Ctrl+Z: undo` (HINT_COLOR); while dragging the playhead without Ctrl: `hold Ctrl to see the keyed camera, Shift snaps to keys` (ACCENT) | 4736-4742 |

#### Ruler

Fill `0x10FFFFFF` across the track area, 13 high. Tick step = first of {0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300} s whose spacing ≥ 44·g. Tick 4·g tall, label `{:g}s` at x+2, LABEL_COLOR (4744-4760).

#### Rows (order top to bottom)

1. GAMEPLAY (always), 2. cameras, 3. Zoom rows, 4. Focus rows. A group with 2+ rows gets a header row that folds it (4641-4652). Every row: 1·g DIVIDER line on top; selected row filled SELECT_FILL (4821-4822).

| Row | Label text | Lane content | Ref |
|---|---|---|---|
| Group header | `v CAMERAS (n)` / `> CAMERAS (n)` (folded); same with `ZOOM`, `FOCUS`. Fill `0x12FFFFFF`; hover ACCENT else LABEL_COLOR. Click folds/unfolds. Folded: every key of the group as a small diamond (r 3·g, LABEL_COLOR) | 4823-4840 |
| Gameplay | `GAMEPLAY`; `GAMEPLAY (REC)` in ERROR_COLOR while recording | recording: `recording gameplay: {:.1f} s   (F11 or ... to stop)` (ERROR_COLOR); take in use: bar `0x6038A060` from 0 to its duration + take file name; else hint `take (plays with the timeline)` or `live world   (... to pick a recorded take, or F11 to record one)`. Only a `...` icon | 4841-4853 |
| Camera n | `CAMERA n` (ACCENT selected, LABEL_COLOR on, HINT_COLOR eye off) | where this camera is the one shown: tint `0x30FFE24D` (row inset 4·g); 1·g line between consecutive keys (DIVIDER after a Hold key, else LABEL_COLOR); keys as diamonds. Empty: `click + to keep the camera as it is now, at the playhead` (camera 1) or `(no keys)` | 4854-4876 |
| Zoom | `ZOOM` or `ZOOM n` (if several) | keys + label `{:.0f}mm` right of each key. Empty: `(no keys: the zoom stays as you set it)` | 4877-4900 |
| Focus | `FOCUS` / `FOCUS n`; a single empty row shows `FOCUS: <mode label>` (`Point (+)`, `Link`, `Target: name`) | key label: `+` (Point), `Link`, target name, or `{:.1f}m` (old fixed-distance keys). Empty: `(no keys: ... picks Point, Link or Target; + keys it so it can change)` | 4885-4900 |

Key marker (4774-4780): diamond half-size 4.5·g, VALUE_COLOR, ACCENT when selected; ease Linear adds a centre dot (r 1.4·g, BAR_COLOR); ease Hold draws a square (0.8 × size) instead.

Row icons at the right end of the label column, right to left (4781-4814): `...` (row menu; on left or right click), `+` (add a key at the playhead from the current camera/zoom/focus; not on Gameplay), eye (circle r 4·g; on = filled dot r 1.8·g VALUE_COLOR, off = HINT_COLOR with a slash). Eye toast: `Track on` / `Track off: left out when playing`. Icons disabled while playing.

In/Out range (4902-4915): outside the range shaded `0x70000000` from ruler top to rows bottom; bracket line 1·g + 5·g cap + text `IN` / `OUT`, colour `0xFF66CCFF`.
Playhead (4916-4921): 1·g line ERROR_COLOR from ruler top to strip bottom, with a triangle (8·g wide, 5·g tall) at the ruler top.

#### Drop-downs

Open upward from their button; POPUP_BG; row height 15·g; width = widest label + 22·g; header rows LABEL_COLOR (not clickable); current item `>` + ACCENT; hover HOVER_FILL; "asking" rows ERROR_COLOR; rows with a delete control show `x` at the right, `delete?` after the first click (confirm within 3 s) (5095-5127).

| Menu | Rows (exact text) | Ref |
|---|---|---|
| Gameplay (`...` on the GAMEPLAY row, or click/right-click its label) | header `Gameplay under the cameras:`; `Live world (no take)`; one `Take: <name>` per take (with x / delete?); `Record new gameplay (<key>)` / `Stop recording gameplay (<key>)` (key default F11) | 4943-4956 |
| Key (right-click a key) | header `<Camera n|Zoom|Focus> key at {:.1f} s: move to the next key`; ease options `Smooth`, `Linear`, `Hold (jump)`, `Ease In`, `Ease Out`, `Slow Smooth`; `Go to this key`; Focus keys only: header `This key's focus:`, `Point: the + mark (where it is now)`, `Link`, `Target: what the + is on now`; then `Set to the camera as it is now` / `Set to the zoom as it is now` / `Set to the focus as it is now`; `Delete key` | 4957-4994, 4619 |
| `+ TRACK` | header `Add a track:`; `Camera N (another angle: its keys cut to it)`; `Zoom (focal length keys)` or `Zoom N (another zoom row: its keys take over from there)`; `Focus (Point, Link or Target keys)` or `Focus N (another focus row: its keys take over from there)` | 4995-5004 |
| `EXPORT VIDEO` | header `Records {:.1f} s to {:.1f} s as a video (your In / Out range)` or `(... the whole shot: I / O set a range)`; `Export at 30 fps`; `Export at 60 fps`; header `Saves to <output folder>`; `Open the video folder` | 5005-5014 |
| `...` | header `When it reaches the end:` → `Stop` (default), `Loop`, `Ping-pong (live world only)`; header `Wait before moving:` → `No wait` (default), `1 s`, `2 s`, `3 s`, `5 s`; header `While playing:` → `Keep the menus up` (default), `Hide the menus`; header `Save for later:` → `Save this timeline`, then up to 12 × `Load: <file stem>` (newest first, with x / delete?); header `Clean up:` → `Clear the In / Out range` (only if set), `Clear the whole timeline` → `Click again to clear everything` (3 s). These option rows keep the menu open | 5015-5046 |
| Empty spot (right-click a lane) | header `At {:.1f} s:`; `Add a <row> key here` (not on Gameplay); `Move the playhead here`; `Set the In point here`; `Set the Out point here` | 5047-5058 |
| Row `...` | header `<Row name>:`; `Add a key at the playhead`; Focus rows: header `Focus follows (keys remember it):` → `Point: the + mark`, `Link`, `Target: what the + is on now` (or `Target: <name> (click to pick again)`); `Clear its keys`; cameras (if more than one): `Delete this camera` → `Click again to delete this camera`; Zoom/Focus: `Remove this track` | 5059-5093 |

#### Mouse

| Input | Where | Effect | Ref |
|---|---|---|---|
| Click outside strip / popup | – | closes an open drop-down (event passes on) | 5166-5170 |
| Wheel | over the track rows (below Gameplay) | scrolls rows by 1 | 5173-5176 |
| Left click while playing | anywhere on the strip | pauses, then acts as below | 5214-5217 |
| Left click / drag | ruler, Gameplay lane, or empty lane spot | moves the playhead (drag follows). The camera does NOT move unless Ctrl is held | 5246-5254, 5276-5278, 5145-5147 |
| Left click | row label | selects the row | 5256-5260 |
| Left click | a key (within 6·g) | selects it; drag moves it in time (starts after 3·g; one undo step; keys re-sorted on release) | 5203-5212, 5261-5274, 5148-5158 |
| Double-click (< 400 ms) | a key | go to that key: playhead, camera/zoom/focus take its value | 5264-5268; Photomode.cpp:3073-3099 |
| Shift while dragging | playhead → snaps to nearest key; key → snaps to playhead (within 8·g) | 5138-5144 |
| Right click | a key → Key menu; an empty lane spot → Spot menu; Gameplay label → Gameplay menu | 5219-5233 |
| Middle click | a key | cycles its ease (0..5), toast `Key: <ease>` | 5234-5245 |
| Right mouse held (anywhere) | Replay tab | the only way to fly the camera here: WASD/Space/Shift are held back otherwise; also allowed while playing | Photomode.cpp:3667-3677 |

#### Keys (Replay tab shown, no help/typing/take naming, game has focus)

| Key | Effect | Toast | Ref |
|---|---|---|---|
| Space | play / pause (also while the menus are hidden for playback; not while right mouse is held = fly up) | – | Photomode.cpp:3652-3666 |
| I / O | In / Out point at the playhead (not while playing). If Out < In + 0.05 the other point is cleared | `In point at {:.1f} s` / `Out point at {:.1f} s` | 1825-1826, 3062-3070 |
| Ctrl+I / Ctrl+O | clear In / Out | `In point cleared` / `Out point cleared` | same |
| Delete or Backspace | delete the selected key | `Key deleted` | 1827-1829 |
| Ctrl+Z / Ctrl+Y | undo / redo (50 steps) | `Undone` / `Redone` / `Nothing to undo` / `Nothing to redo` | 1830-1837, 3055-3060 |
| Home / End | playhead to 0 / to the end (take's end or last key); Home while playing restarts playing | – | 1815-1823 |
| Esc | stops playback (handled with the camera-path Esc) | – | Photomode.cpp:2437-2444 |

#### Behaviour

| Topic | Rule | Ref |
|---|---|---|
| Cameras / cuts | One or more camera rows. The camera shown at t = the enabled camera with the latest key at or before t; a key on another camera is a cut. Tie: the camera that still has a later key wins. Before the first key: the camera owning it | Photomode.cpp:3150-3174 |
| Camera interpolation | Catmull-Rom through the shown camera's keys (position, pitch clamped ±89.9, yaw/roll unwrapped the short way); Linear ease = straight lerp; Hold = stays at the key until the next | 3254-3305 |
| Ease of a key (move from it to the next) | 0 Smooth (default): f²(3−2f) when the segment is both first and last; ease-in only f²(2−f) on the first, ease-out 1−(1−f)²(1+f) on the last, constant speed through middle keys; 1 Linear f; 2 Hold; 3 Ease In f²; 4 Ease Out 1−(1−f)²; 5 Slow Smooth 6f⁵−15f⁴+10f³ | 3176-3191 |
| Zoom row | keys hold focal length (mm, 14..600), interpolated in log space | 3269 |
| Focus row | key modes: 0 Point (+ mark u,v; two consecutive Point keys move the mark between them, eased), 2 Link, 3 Target (holds until next key), −1 fixed distance (old saves; dioptre interpolation, 0.15..250 m) | 3218-3250, 3271-3278 |
| Several Zoom / Focus rows | the enabled row with the latest key at or before t is used | 3256-3266 |
| Add key (`+`) | camera: current pose + focal length; zoom: current focal; focus: current mode. A key within 0.05 s of the playhead is replaced (ease kept). Toasts: `Camera n key at {:.1f} s`, `Camera n key at {:.1f} s replaced`, `Zoom key {:.0f} mm at {:.1f} s`, `Zoom key at … replaced`, `Focus key (<mode>) at {:.1f} s`, error `The camera's place is not known` | 3374-3425 |
| Add camera | new row whose first key = current camera at the playhead; toast as add key. Delete: `Camera n deleted`; never fewer than 1 camera | 3444-3464 |
| Play | needs a key or a take, else error `Add a key first (+ KEY keeps the camera as it is now)`. Starts at the playhead (or range start if outside the range). Camera/zoom/focus stay as the user has them until the playhead reaches a key of that kind ("armed"). Optional start delay 0/1/2/3/5 s | 3581-3638, 3134-3148 |
| Range | start = In or 0; end = Out, else last key of enabled rows / take end, else strip length | 3037-3053 |
| At the end | Stop: holds 0.25 s if menus hidden, then toast `Timeline played to its end`; Loop: jumps to start; Ping-pong: reverses (live world only; with a take it loops) | 3696-3737; Photomode.h:876 |
| With a take | the take's clock drives the playhead (its speed applies) | 3699-3706 |
| Playing blocks | photo key (error `Camera motion is playing: stop it (Esc / Space) before taking a photo`), fly keys (unless right mouse held) | Photomode.cpp:5022-5025, 3606 |
| Export | plays range start→end once with recording on, menus hidden in the file, End forced to Stop; file tag `replay` | 3101-3114, 3610 |
| Undo scope | whole timeline snapshot per edit | 3055-3060 |
| Clear | toast `Timeline cleared (Ctrl+Z brings it back)` | CameraUi.cpp:5040-5046 |

#### Saved timelines

| Item | Value | Ref |
|---|---|---|
| Folder / extension | `<dll folder>\timelines\*.pmtimeline`; listed newest first | Photomode.cpp:3466-3478 |
| File name | `<take stem or "Live world"> YYYY-MM-DD HH.MM.SS.pmtimeline` | 3486-3491 |
| Format (text lines) | `photomode_timeline 1`; `tl_len <s>`; `tl_range <in> <out>` (−1 = unset); per camera `tl_cam` (or `tl_cam 0` = eye off) then `tl_key t px py pz pitch yaw roll unitsPerMeter hfov focalMm focusM ease`; per zoom row `tl_zoomtrack <0|1>` then `tl_zoom t mm ease`; per focus row `tl_focustrack <0|1>` then `tl_focus t v ease mode u v kind sx sy sz id track ox oy oz name`; optional `tl_take <take file name>` | 3481-3498, 3812-3837 |
| Toasts | `Timeline saved: <stem>`, `Could not save the timeline`, `Timeline loaded: <stem>`, `Timeline loaded, but its take (<name>) is gone: it plays on the live world`, `That timeline could not be read`, `Timeline deleted`, `That timeline could not be deleted` | 3499-3548 |

#### Gameplay takes (Zelda / Longshot only)

| Item | Value | Ref |
|---|---|---|
| Key | action `record_gameplay`, label `Record Gameplay (Replay)`, default F11; toggles recording | logic/Hotkeys.cpp:33; Photomode.cpp:1897 |
| Start | unfreezes time; file `<dll folder>\replays\take_YYYYMMDD_HHMMSS.pmworld` (+ `.wav`, `.emits`, `.map`); toasts `Recording gameplay: play, then press the key again to stop` / `Recording gameplay (no sound: the game's sound output is not known yet)`; errors `Gameplay recording needs Longshot`, `Could not start recording the world` | 2567-2600 |
| Stop | toast `Take saved: {:.1f} s (the Replay tab plays it)`; then the name box (at once if the camera is on, else when it next opens). A map change ends the take: `The take ended at the map change (a take plays in one map)` | 2571-2585, 2647-2650 |
| Name box | centred; width max(420, field+60, hint+60), height 150; BG at 0.92 alpha; 3·g ACCENT bar on top; title `NAME THIS TAKE` (ACCENT, FONT·1.25) at (24,18); field box (24..bw−24, 54..96) METER_TRACK at 0.6; typed text FONT·1.6 at (34,62) with `_` cursor blinking (on 0.55 s of each second); hint `Enter: save with this name    Esc: skip (named by date and time)` at (24,112) LABEL_COLOR | CameraUi.cpp:5389-5411 |
| Name input | Enter saves, Esc skips, Backspace deletes; allowed chars: ASCII letters, digits, space and `-_().'!&`; max 48; duplicate → ` (2)`…; toast `Take named "<name>"`, error `The take could not be renamed` | Photomode.cpp:1436-1454, 2533-2566 |
| Play | errors `No take yet: record gameplay first`, `Gameplay is being recorded: stop that first`, `That take could not be read`, `That take was recorded in <map>: go there to play it`; unfreezes time, sets the game clock to the take's time of day once; frozen time pauses the take | 2609-2633, 2715-2717 |
| Delete | `Take deleted: <name>` / `That take could not be deleted` | 3551-3569 |

#### Older camera-path code (A/B points) still in the file

`SetCamPathPoint` … `UpdateCameraPath` (Photomode.cpp:2195-2467, 2873-3008): up to 8 points (A..H) each for camera, zoom, focus; timing Total Time or Per Segment (default 5.0 s per segment, min 0.1); ease Smooth / Linear / Ease In / Ease Out / Slow Smooth; mode Once / Ping-Pong / Loop; Catmull-Rom; Space or Esc stops (`Camera motion stopped`). Toasts: `Camera Point A set`, `Moved to Point A`, `Zoom A set ({:.0f} mm)`, `Focus A set ({:.2f} m)`, `Set at least 2 points in Camera, Zoom, or Focus first`, `No focus distance measured yet (aim or click to focus first)`. Whether any menu cell still reaches these: not determined here (look for these calls in `BuildTabs`, CameraUi.cpp:97-2450). Generic.

---

### 7b.2 Video recording

Refs: Photomode.cpp:2469-2500, 2846-2871; VideoRecorder.h:1-62; VideoRecorder.cpp:189, 515-590; Photomode.h:981-983. Generic (in this build limited to the Vulkan renderer: error `Video recording works in Hookshot / Longshot (Vulkan) only`).

| Item | Value | Ref |
|---|---|---|
| How it starts | Export from the timeline (tag `replay`), the old camera path with "record" on (tag `motion`), or the test command `rec start` (tag `video`). No dedicated record hotkey found in logic/Hotkeys.cpp | Photomode.cpp:2414, 3610, 7154 |
| Container / codec | `.mp4`, H.264 High profile through Windows Media Foundation (hardware encoder when present), input NV12 | VideoRecorder.cpp:531-537 |
| Frame rate | `_recFps`, default 60; Export menu offers 30 / 60. Game frames in between are skipped; if the encoder is behind, frames are dropped (never waits) | Photomode.h:981; CameraUi.cpp:5007-5008; VideoRecorder.h:6-8 |
| Bitrate | `clamp(w·h·fps·0.12, 4 Mbit/s, 120 Mbit/s)` (marked ESTIMATE in source) | VideoRecorder.cpp:515-516 |
| Picture | the framing aspect's crop of the screen (no bars baked in), width and height forced even; menus hidden in the file | Photomode.cpp:2482-2486, 2412-2416 |
| Sound | AAC, 48000 Hz stereo 16-bit; `_recAudio` default on; `_recSystemAudio` default off (game's own sound only; on = everything on the speakers) | VideoRecorder.cpp:189, 545; Photomode.h:982-983 |
| File | `<output folder>\<exe stem>_YYYYMMDD_HHMMSS_<tag>.mp4` (`_2`, `_3` … if it exists) | Photomode.cpp:2479-2480; ImageWriter.cpp:22-31 |
| Start-up | the move waits until the encoder is ready (up to 3 s) so the file holds all of it | Photomode.cpp:2898, 3687-3688 |
| Toasts | `Saved <file> ({:.1f} s[, N frames left out]) in <folder>`; errors `Video recording could not start: <err>`, `Video recording ended early: <err>`, `Video recording saved no frames`, `Already recording`, `The last video is still being closed` | 2471-2493, 2867-2870 |
| On-screen recording indicator | not found (searched CameraUi.cpp for `_rec`, "REC": only the gameplay-take `GAMEPLAY (REC)` row label exists) | CameraUi.cpp |

---

### 7b.3 Photos

Refs: `Shoot` Photomode.cpp:5018-5088, `UpdateShoot` 5128-5211, `StartCapture` 4895-5007, `OnCaptureStep` 5009-5016, `FinishCapture` 5501-5551, `RestoreShot` 5112-5126, logic/CleanShot.h/.cpp, logic/Shutter.h, ImageWriter.cpp:22-44. Generic (HUD hide / freeze / light rigs go through the adapter).

**One press, step by step**

| Step | What happens | Ref |
|---|---|---|
| 0 | Ignored while a photo, tiled shot or double-exposure write is running. While a timeline/path plays: error toast (see 7b.1). No renderer: `Not ready: photomode hasn't attached to the game's renderer yet` | 5020-5029 |
| 1 | Decide size route: screen size, hotsample (game renders bigger) or tiles (7b.4). Long exposure never tiled | 5030-5055 |
| 2 | "Big" shot (tiled, resized, or Clean Shot ≥ 2 frames) and time running: freeze time (our camera) — or, with the game's camera, first probe whether the picture is already static | 5061-5071 |
| 3 | HUD hidden (if Hide HUD on and the adapter can) and studio light rigs hidden: prep wait 4 frames (default prep 3) | 5072-5082; CleanShot.h:69 |
| 4 | Toast `Shooting...` | 5087 |
| 5 | Probe (game's camera only): two 64×36 luma grids 0.3 s apart; changed-cell share < 0.0005 = already paused → nothing frozen by us; timeout 180 frames; then 3 more frames | CleanShot.h:53-56, 67; CleanShot.cpp:229-236 |
| 6 | Resize route: toast `Shooting: growing to WxH...`; 45 settle frames at the new size; no growth after 2 s → undo (20 frames) and fall back to tiles or screen size; 25 s hard limit → `This game can't be shot at a bigger size: try a tiled shot instead` | Photomode.cpp:5150-5156, 5179-5201; CleanShot.h:70; CleanShot.cpp:237-251 |
| 7 | Capture: frames are grabbed from the back buffer **before the overlay is drawn** (menu/viewfinder never in the photo), summed in linear light | Shutter.h:288, 322 |
| 8 | Restore: jitter off, window size back, time unfrozen (or frozen again if it was), HUD back | 5112-5126 |
| 9 | Save PNG on a background thread; toast `Saved <file name>` / error `Saving failed: <file name>`; `Capture failed (see pm_core log)` | 5539-5550 |

**How many frames**

| Setting | Values | Default | Ref |
|---|---|---|---|
| Clean Shot frames (averaged with time frozen) | Off (0), 8, 16, 32, 64 | index 2 = 16 | CleanShot.h:15-16 |
| Sub-pixel jitter per Clean Shot frame | Halton(2,3) in (−0.5, 0.5) × 2 × radius 0.3 px; tent weight (spread ×1.25); only where the picture can be offset | – | CleanShot.cpp:147-167; Photomode.h:305-306; Photomode.cpp:5098-5109 |
| Blur (aperture) samples | 16, 32, 64, 128 | index 1 = 32 | CameraModel.h:66, 88 |
| Sub-frames (motion) | Auto (0), 4, 8, 16, 32, 64, 128, 256; auto with time stepping = `clamp(round(shutter·960), 1, 256)`; live = `round(shutter·fps)` clamped 1..1024 | Auto | CameraModel.h:65; CameraModel.cpp:159-173 (SubframeCount) |
| Settle frames between samples | user setting, default 2 (jitter forces ≥ 2; Clean Shot without jitter 1) | 2 | CameraModel.h:93; CleanShot.cpp:137-143 |
| Total frames | `max(samples, CleanShot)` | – | CleanShot.cpp:126-131 |
| Long exposure | shutter ≥ 1/30 s: time runs (unfrozen for it, 4 settle frames, refrozen after), every frame for the shutter's duration is averaged; no aperture sampling | – | Photomode.cpp:4908-4946, 4959-4963 |
| Depth of field by camera sampling | camera k of n on a Vogel disk across the aperture (golden angle 2.39996322972865332, r = sqrt((k+0.5)/n)·D/2), re-aimed at the focus point; aperture diameter = focal/f-number (mm→m→units) | – | CameraModel.cpp:203-222 (ApertureSample); Photomode.cpp:4972-4986 |

**Progress toasts** (replace any earlier toast starting with "Shooting"; 2 s): `Shooting...`, `Shooting 0/N`, `Shooting 0/N (depth of field)`, `Shooting k/N`, `Shooting: exposing {:.1f} of {:.1f} s`, `Shooting: growing to WxH...`, tiled ones in 7b.4 (Photomode.cpp:5006, 5087, 5200, 1183-1184).

**Other toasts:** `No depth buffer found yet, so this photo has no depth of field` (once) (4987-4991).

**File**

| Item | Value | Ref |
|---|---|---|
| Format | PNG only. 16 bits per channel RGB (48-bit, no alpha) by default (`_png16 = true`), else 8-bit RGBA. No JPG writer found (ImageWriter.h has only SavePngAsync / SavePng16Async) | Photomode.cpp:5549-5550; Photomode.h:270; ImageWriter.h |
| Name | `<exe stem>_YYYYMMDD_HHMMSS_<tag>.png`, `_2`, `_3`… if taken. Tag = `f<f-number×10>_<shutter label with / → -, " removed>s_iso<ISO>` e.g. `f28_1-1000s_iso100`; double exposure `double`; tiled `tiledNxN` | ImageWriter.cpp:22-31; Photomode.cpp:4994-5001, 5539; TiledShot.cpp:480 |
| Folder | setting `[capture] output_dir`; empty = `<dll folder>\captures` | Settings.cpp:20, 51-55 |
| Folder picker | Windows folder dialog titled `Photomode: save photos and clips to`; toast `Photos and clips go to <path>` | Photomode.cpp:5262-5296 |
| Crop | the photo is the framing aspect's crop (`cam::CropRect`, centred) | CameraModel.cpp:175-186 (CropRect); Photomode.cpp:1097 |

**Double exposure** (Photomode.cpp:5478-5551; Shutter.h:329-332)

| Item | Value |
|---|---|
| Toggle on | toast `Double exposure: take two photos at screen size` (always screen size: no tiles / resize) |
| First photo | kept (also on disk as `<dll folder>\states\<exe>.exposure`); toast `First exposure saved. Reframe and take the second photo.`; error `Could not save the first exposure. Take it again to retry.` |
| Second photo | blended and saved with tag `double`; mode turns off after a successful save |
| Blend modes (`_doubleBlend`) | 0 Even (linear light), 1 Screen, 2 Lighten, 3 Darken; default 0 |
| Balance (`_doubleBalance`) | second shot's share = (index+1)×10 %; default index 4 = 50 % |
| Errors | `Use the first exposure's aspect and render size, or cancel Double Exposure`, `Could not discard the saved exposure`, `Photo saved, but the pending exposure could not be removed` |

---

### 7b.4 Bigger photos: tiled and hotsample

Refs: Photomode.cpp:4763-4893 (hotsample), 5030-5055, 5083; TiledShot.cpp; Photomode.h:186, 226, 239, 246.

| Setting | Values | Ref |
|---|---|---|
| Size method (`_photoMethod`) | 0 Auto, 1 Hotsample (game renders bigger), 2 Tiled | Photomode.h:246 |
| Tiles (`_tileCount`) | 0 off, then 2×2, 3×3, 4×4, 6×6, 8×8 (`kTiles = {0,2,3,4,6,8}`) | Photomode.cpp:5030, 5083; Photomode.h:226 |
| Photo size (`_photoSize`, hotsample index) | 0 screen; 1 = 2× the window's long side, 2 = 3×, 3 = 4×, 4 = 7680 long side, 5 = 15360; capped at 16384; short side from the framing aspect | Photomode.cpp:4778-4790 |
| Auto rule | a Photo Size > 0 becomes tiles (size 1/2/3 → 2×2/3×3/4×4) when the game can't render bigger but tiling is possible; a slow shutter (≥ 1/30 s) with tiles goes to hotsample instead | 5034-5048 |

**Tiled** (TiledShot.cpp)

| Item | Value | Ref |
|---|---|---|
| Output | N×N tiles of the screen size → (W·N)×(H·N), cut to the framing aspect, 16-bit PNG, tag `tiledNxN` | 459-484 |
| Two methods | (a) projection tile through the shader patch; (b) "pan tiles": the real camera is turned per tile with a narrower FOV (needs camera read+write, FOV, free camera natively) | 28-37, 204-213 |
| Overlap / seams (pan) | each tile is taken 48 px (`kFeather`) wider to the right and below and faded over that strip; tile FOV has 10 % extra margin (`×1.10`) | 147, 250-262 |
| Per tile | settle 8 presents (×3 for pan tiles) + 4 before the first; Clean Shot frames per tile (jittered), or with aperture blur `clamp(blur samples, 8, 32)` frames | 25, 172, 222, 228, 437 |
| Time | frozen for the shot if it can be, unfrozen after | 199-203, 456 |
| Progress | `Shooting tile 1/N² (WxH)`, `Shooting tile k/N²`, `Shooting tile k/N²  frame j/M` | 229, 340, 370, 386, 438 |
| End | `Tiled photo WxH captured, saving...` then `Saved <file>` / `Saving failed: <file>` | 482-484 |
| Errors | `Tiled photos need the free camera's shader patch: start the game with photomode ready (Always Ready), then try again`; `Tiled photos aren't available with a sideways vertical frame`; `Not enough memory for a tiled photo that big`; `Tiled photo cancelled: the game's resolution changed`; `Tiled photo failed (see the log)`; `Tiled photos can't be long exposures: this one has no motion blur (use Hotsample for that)`; `Tiled photos need the universal camera, which is off in this game: shooting at the screen size` | 158, 162, 194, 239, 487; Photomode.cpp:5048, 5051 |

**Hotsample** (game window resized past the screen; Windows-specific, not portable as-is)

| Item | Value | Ref |
|---|---|---|
| Ramp | at most double the pixels per step, 3 s between steps, video memory measured after each | 4820-4828 |
| VRAM limit | grows while projected use ≤ 0.85 of the budget; refuses to start above (limit − 0.15); stops above min(limit + 0.07, 0.92) | 4810, 4852, 4875; Photomode.h:186 |
| Toasts | `Hotsampling towards WxH (<aspect or window>), checking video memory...`; `Hotsampling WxH: shoot, then turn it off[ (video memory a of b GB)]`; `Hotsampling capped at about WxH to stay within video memory: shoot, then turn it off`; `Not enough free video memory to hotsample (a of b GB in use)`; `Video memory almost full (a of b GB): hotsampling stopped`; `Hotsampling failed (no game window yet?)` | 4813-4817, 4839, 4855, 4863, 4892 |
| Fallback toasts | `This game can't grow its window: shooting a NxN tiled photo instead`; `This game can't be shot bigger than the screen (no resize, no tiles): shooting at the screen size`; `This game can't render bigger than its window: the long exposure is shot at the screen size (tiles can't be long exposures)` | 5184-5191 |

Generic in idea; tiles need a camera that can be turned / FOV set, hotsample needs the game to render at an arbitrary size.

---

### 7b.5 Recipes and LUTs

Refs: logic/FilmRecipes.h:18-108, logic/FilmRecipes.cpp:54-101, 255-300; Photomode.cpp:5298-5476. Generic.

**Film bases** (FilmRecipes.cpp:56-68): label, contrast, pivot, saturation, mono, tint R G B

| # | Label | Contrast | Pivot | Sat | Mono | Tint |
|---|---|---|---|---|---|---|
| 0 | Standard | 1.00 | 0.50 | 1.00 | no | 1.000 1.000 1.000 |
| 1 | Soft | 0.94 | 0.48 | 0.92 | no | 1.010 1.000 0.996 |
| 2 | Muted Chrome | 0.90 | 0.44 | 0.74 | no | 0.990 1.000 1.030 |
| 3 | Classic Negative | 0.98 | 0.46 | 0.90 | no | 1.025 0.995 0.985 |
| 4 | Warm Negative | 0.90 | 0.46 | 0.86 | no | 1.045 1.000 0.930 |
| 5 | Natural Negative | 1.03 | 0.50 | 1.02 | no | 1.000 1.000 1.000 |
| 6 | Portrait Negative | 0.88 | 0.47 | 0.90 | no | 1.010 1.000 1.005 |
| 7 | Cine Flat | 0.82 | 0.46 | 0.72 | no | 1.010 1.000 1.012 |
| 8 | Vivid Slide | 1.16 | 0.50 | 1.35 | no | 1.000 1.000 1.010 |
| 9 | Fine B&W | 1.08 | 0.50 | 0.00 | yes | 1.000 1.000 1.000 |
| 10 | Monochrome | 1.00 | 0.50 | 0.00 | yes | 1.000 1.000 1.000 |

**Built-in recipes, in list order** (FilmRecipes.cpp:78-101). Columns follow `struct Recipe` (FilmRecipes.h:38-54). DR: Standard / Extended / Wide / PrioritySoft / PriorityStrong. Tri: Off / Weak / Strong. Split default Off, strength default 1.0 ("Standard" has strength 0 = the clean image).

| # | Name | Base | DR | Highlight | Shadow | Color | Clarity | Chrome | FX Blue | WB R | WB B | Grain | Large grain | Fade | Mono tone | Split (amount) |
|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|---|
| 0 | Standard | Standard | Standard | 0 | 0 | 0 | 0 | Off | Off | 0 | 0 | Off | no | 0 | 0 | Off (Off); strength 0.0 |
| 1 | Standard Slide | Standard | Standard | 0 | 0 | 1 | 0 | Weak | Off | 0 | 0 | Off | no | 0.00 | 0 | – |
| 2 | Muted Chrome | Muted Chrome | Extended | −1 | 1 | −1 | −1 | Off | Weak | 0 | 1 | Off | no | 0.02 | 0 | – |
| 3 | Portrait Neg 400 | Warm Negative | Wide | −1.5 | −0.5 | 1 | −2 | Weak | Off | 2 | −2 | Weak | no | 0.015 | 0 | – |
| 4 | Warm Gold | Warm Negative | Extended | −1 | 0 | 2 | −1 | Weak | Off | 4 | −4 | Weak | no | 0.010 | 0 | – |
| 5 | Cool Slide | Standard | Standard | 0 | 0.5 | 2 | 0 | Weak | Weak | −1 | 1 | Off | no | 0.00 | 0 | – |
| 6 | Vivid Slide | Vivid Slide | Standard | 0.5 | 1 | 3 | 1 | Strong | Weak | 0 | 1 | Off | no | 0.00 | 0 | – |
| 7 | Tungsten Night | Classic Negative | Wide | −1 | −0.5 | 1 | −1 | Weak | Strong | −2 | 3 | Weak | no | 0.020 | 0 | – |
| 8 | Teal & Orange | Muted Chrome | Extended | −1 | 1 | −1 | −1 | Weak | Off | 0 | 0 | Off | no | 0.015 | 0 | TealOrange (Strong) |
| 9 | Bleach Bypass | Portrait Negative | Extended | 2 | 2 | −3 | 2 | Off | Off | 0 | 0 | Weak | no | 0.00 | 0 | – |
| 10 | Faded | Muted Chrome | PrioritySoft | −2 | −1 | −1 | −3 | Off | Off | 1 | −1 | Weak | no | 0.080 | 0 | – |
| 11 | Fine B&W | Fine B&W | Extended | 0 | 1 | 0 | 1 | Off | Off | 0 | 0 | Weak | no | 0.020 | 0 | – |
| 12 | Noir B&W | Monochrome | Standard | 2 | 3 | 0 | 2 | Off | Off | 0 | 0 | Off | no | 0.00 | −2 | – |
| 13 | Portrait Neg 800 | Muted Chrome | Wide | −2 | −0.5 | 3 | −3 | Strong | Off | −1 | −3 | Strong | yes | 0.03 | 0 | – |
| 14 | Punchy Gold | Muted Chrome | Wide | −1.5 | 0.5 | 3 | −2 | Weak | Off | 4 | −5 | Strong | no | 0.02 | 0 | – |
| 15 | Symmetrical Pastel | Muted Chrome | PriorityStrong | 0 | 0 | 4 | −3 | Off | Weak | 6 | −8 | Weak | no | 0.02 | 0 | – |
| 16 | 1970's Summer | Warm Negative | Wide | −2 | −0.5 | −2 | −3 | Strong | Strong | −1 | −4 | Off | no | 0.03 | 0 | – |
| 17 | Gentle Natural | Natural Negative | Wide | −1 | 0 | 0 | 0 | Strong | Weak | 0 | 0 | Weak | no | 0.01 | 0 | – |
| 18 | Moonlit Blue | Cine Flat | Wide | −1.5 | 1 | −2 | 0 | Off | Weak | −3 | 5 | Off | no | 0.02 | 0 | BlueGold (Weak) |
| 19 | Autumn Copper | Classic Negative | Extended | −0.5 | 1 | 2 | 1 | Strong | Off | 4 | −3 | Weak | no | 0.01 | 0 | Sepia (Weak) |
| 20 | Soft Daylight | Soft | Wide | −2 | −1 | 0 | −1 | Off | Off | 1 | 1 | Off | no | 0.01 | 0 | – |

Split-tone kinds: Off, TealOrange, OrangeTeal, CoolWarm, BlueGold, Sepia (FilmRecipes.h:28). Recipe grain floor: Off 0, Weak 0.35, Strong 0.75 (FilmRecipes.cpp:499). The grade is baked into a 33³ lookup table (strip 33·33 × 33, RGBA8) (FilmRecipes.h:102-104). The grading maths itself (`Grade`, FilmRecipes.cpp:107-397) was not transcribed here.

**Export / import**

| Item | Value | Ref |
|---|---|---|
| Dialog | Windows file dialog; export title `Save photomode recipe`, default name `Look.pmrecipe`, filter `Photomode recipe (*.pmrecipe)`; import title `Import recipe or 3D LUT`, filters `Photomode recipe (*.pmrecipe)`, `3D color LUT (*.cube)`, `Recipe or LUT (*.pmrecipe;*.cube)` (default the third); start folder `<dll folder>\recipes` | Photomode.cpp:5320-5347 |
| `.pmrecipe` format | INI. `[photomode_recipe] version=2`; `[grade]`: `editor_point_curve=<encoded curve>` plus one `key=value` per cell of the Recipes and Editor tabs that has a settings key, value = the cell's shown value text; `[lut] name=…, cube=…` if a LUT is loaded; `[masks] count=N, mask_0…` (Editor masks) | 5298-5318 |
| Import rules | version must be 1 or 2 (`Unsupported recipe version`); every keyed cell must be present with a value from its option list, else `Recipe has a missing or invalid <label> setting` (missing `editor_mask_*` keys reset to default); version 1 resets all Editor cells; a recipe without `[masks]` clears masks | 5420-5474 |
| Toasts | `Saved recipe <file>`, `Could not save the recipe`, `Loaded recipe <file>`, `Could not read the recipe file`, `Recipe contains an invalid LUT`, `Recipe contains an invalid point curve`, `Recipe contains an invalid mask`, `Could not open the recipe file picker` | 5356-5475 |
| `.cube` import | text 3D LUT: `LUT_3D_SIZE` 2..65 required; optional `TITLE`, `DOMAIN_MIN`, `DOMAIN_MAX`, `LUT_3D_INPUT_RANGE`; `#` comments; UTF-8 BOM allowed; exactly size³ rows of 3 finite numbers (|v| ≤ 10000); file ≤ 16 MiB. On load LUT Amount is set to 100; toast `Loaded LUT <file name>`; error `Could not read a supported 3D .cube LUT` | FilmRecipes.cpp:255-300; FilmRecipes.h:91; Photomode.cpp:5403-5414 |
| Blocked while | a photo is being taken (import applied after) | 5373-5375 |

---

### 7b.6 Focus system

Refs: Photomode.cpp:4213-4554, 1917-1933; CameraUi.cpp:4089, 4118-4126, 4340-4358, 3860-3869; logic/Hotkeys.cpp:13.

| Item | Behaviour | Ref |
|---|---|---|
| Focus point | screen position (u, v) in the framed view, 0..1 from top-left, default 0.5, 0.5; clamped 0..1 | CameraModel.h:104; Photomode.cpp:4227-4228 |
| Focus mark | always drawn in the viewfinder: a `+` with 4·g arms, 1 px lines, FOCUS_COLOR `0x99FFFFFF` | CameraUi.cpp:4340-4343 |
| Autofocus (`_afMode`, default on) | distance measured at the focus point (depth probe / ray trace), then HELD: zooming keeps it; moving or turning the camera (> 1e-3 units or > 0.02°) or moving the focus point lets go; measured again after the camera has been still 0.25 s; not re-measured while standing still. Retry every 0.25 s if nothing measured; 0.5 s wait after a scene character appears/moves (ESTIMATE in source). While a timeline/take plays with focus on the + mark: measured every frame | Photomode.cpp:4501-4554 |
| Manual focus | distance list (m): 0.3, 0.5, 0.7, 1, 1.5, 2, 3, 4, 5, 7, 10, 15, 20, 30, 50, 100, infinity; default 3 m | CameraModel.h:64, 86 |
| Focus key (action `focus`, label `Focus`, default F), menu closed | enters focus-pick mode: mouse pointer shown and placed on the current focus point; game input blocked; cursor mark = `+` with 8·g arms plus an 18·g square outline, PICK_COLOR `0xFFFFE24D`; hint line `move mouse to aim  ·  L-click: set focus  ·  F: cancel` (in PICK_COLOR). Left click sets the point and leaves the mode; right click, F again or Esc cancels | Photomode.cpp:4213-4222, 1932, 1780; CameraUi.cpp:4118-4126, 4349-4358, 3863, 4433 |
| Focus key, menu open | sets the focus point at the mouse pointer if it is over the picture: toast `Focus set at the pointer`; else error `Point at the scene, then press the focus key` | Photomode.cpp:1918-1931 |
| Click with the menu open | a left click on the picture sets the focus point there, except on tabs where clicks do something else (Studio, Editor, Lights/Props pages, Pose) | CameraUi.cpp:4080-4089 |
| After a new point (AF) | Zelda path: probe deferred 0.12 s, up to 2.0 s; otherwise immediate trace, toast `Focus <distance>` using `FocusLabel` (`{:.1f} m` under 1 m, `{:g} m` rounded to 0.01 / 0.1 / 1 above; `infinity`) | Photomode.cpp:4229-4247; CameraModel.cpp:101-105 (FocusLabel) |
| Distance limits | 0.15 .. 250 m | Photomode.cpp:4280, 4291, 4448 |

**Focus follows** (3 modes; menu option labels from `FocusTrackOptions`, Photomode.cpp:4458-4461)

| Index | Option label | Label elsewhere (`FocusModeLabel`) | Behaviour | Toast | Needs |
|---|---|---|---|---|---|
| 0 | `Point (+)` | `Point (+)` | autofocus at the + mark | `Focus follows the + mark` | generic |
| 1 | `Link` | `Link` | focus plane through the player's head: player position + 1.35 m (adult) / 0.90 m (child); during a take 1.1 m (ESTIMATE in source) | `Focus follows Link ({:.2f} m)` / `Focus follows Link` | player position (Zelda-named; generic as "Player") |
| 2 | `Target (what the + is on)`, or `Target: <name>` once picked | `Target: <name>` / `Target` | picks what is under the + mark now: a Studio character within 1 m sideways / 0.5 m below .. 2.5 m above its root (or 0.5 m of a joint), else a take's recorded thing, else a live character, else the world spot itself (`the spot`). Follows it afterwards; if lost, falls back to the + mark's autofocus | `Focus follows <name> ({:.2f} m)`; errors `Aim the + at something first`, `Aim at a surface (or press F to pick a spot) first`, `Camera unavailable for focus lock` | spot = generic; characters = game data |

Reach values are marked ESTIMATES in the source (Photomode.cpp:4302). In Target mode a new focus point (F / click) re-picks the target (4226, 4259-4263). Target names are cleaned: prefixes `Enemy_`, `Npc_`, `Obj_`, `Animal_`, `Weapon_`, `Item_` dropped, `Player_…` → `Link`, `_` → space (4345-4355).

---

### 7b.7 Camera model constants

Refs: logic/CameraModel.h, logic/CameraModel.cpp, logic/CameraMath.h/.cpp, logic/Meter.h/.cpp. All generic.

**Option lists** (CameraModel.h:16-66)

| List | Values | Default |
|---|---|---|
| Aperture f-stops (25) | 1.4, 1.6, 1.8, 2.0, 2.2, 2.5, 2.8, 3.2, 3.5, 4.0, 4.5, 5.0, 5.6, 6.3, 7.1, 8.0, 9.0, 10, 11, 13, 14, 16, 18, 20, 22 | f/2.8 (index 6) |
| Shutter (55) | 1/8000, 1/6400, 1/5000, 1/4000, 1/3200, 1/2500, 1/2000, 1/1600, 1/1250, 1/1000, 1/800, 1/640, 1/500, 1/400, 1/320, 1/250, 1/200, 1/160, 1/125, 1/100, 1/80, 1/60, 1/50, 1/40, 1/30, 1/25, 1/20, 1/15, 1/13, 1/10, 1/8, 1/6, 1/5, 1/4, 1/3, 0.4, 0.5, 0.6, 0.8, 1, 1.3, 1.6, 2, 2.5, 3, 4, 5, 6, 8, 10, 13, 15, 20, 25, 30 s | 1/1000 (index 9) |
| ISO (29) | 50, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000, 2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600, 32000, 40000, 51200 | 100 (index 1) |
| White balance K (16) | 2500, 2900, 3200, 3600, 4000, 4400, 4800, 5200, 5500, 5900, 6300, 6800, 7300, 8000, 9000, 10000 | 5500 (index 8) |
| Exposure compensation | −5.0 .. +5.0 EV in 1/3 steps (31 values) | 0.0 (index 15) |
| ND filter | Off (0 stops), ND8 (3), ND64 (6), ND1000 (10) | Off |
| Mode | P, A, S, M | M |
| Metering | Matrix, Center, Spot | Center (index 1) |
| Scene light | Auto, Daylight (0), Overcast -3, Sunset -5, Dusk -8, Night -11, Moonlight -17 (stops below daylight; ESTIMATE in source) | Auto |
| Aspect (13) | Native, 2.39:1, 21:9, 1.85:1, 16:9, 3:2, 4:3, 5:4, 1:1, 4:5, 3:4, 2:3, 9:16 | 3:2 (index 5) |
| Grid | Off, Thirds, Phi, Center, Diagonal, Grid 4x4 | Thirds |
| Histogram | Off, RGB, Luma | RGB |
| Readout anchor | Top Right, Top Left, Btm Right, Btm Left | Top Right |
| Overlay opacity | 1.0, 0.75, 0.5, 0.25 | 1.0 |
| Other defaults | focal 50 mm; DoF on; Hide HUD on; meter on; Auto ISO off; motion blur flag on | CameraModel.h:70-105 |

Grid line positions: Thirds 1/3, 2/3 (not shown in the lines read); Phi 0.382, 0.618; Center 0.5; Diagonal = both diagonals; Grid 4x4 = 0.25, 0.5, 0.75; colour GRID_COLOR `0x40FFFFFF`, 1·g (CameraUi.cpp:4328-4336).

**Lens and FOV**

| Item | Value | Ref |
|---|---|---|
| Lens | one zoom `14-600mm`, widest f/1.4 at every focal length | CameraModel.h:44-46 |
| Zoom steps | 14, 16, 18, 20, 24, 28, 35, 40, 50, 58, 65, 85, 100, 105, 135, 150, 200, 300, 400, 500, 600 mm (from the focal table 8…800 limited to the lens) | CameraMath.cpp:25-26; CameraModel.cpp:65-75 (FocalStops) |
| Zoom in/out | steps to the next / previous stop; error if the game can't zoom: `This game can't zoom yet: start it once with photomode (Always Ready), then the lens zooms for real` (at most every 3 s) | Photomode.cpp:4742-4761 |
| Horizontal FOV | `hfov = 2·atan(sensorWidth / (2·focal))` (degrees); inverse `focal = sensorWidth / (2·tan(hfov/2))`; the sensor WIDTH maps to the frame width | CameraMath.cpp:46-47; CameraMath.h:2-3 |
| Vertical FOV | `vfov = 2·atan(tan(hfov/2) / aspect)`, aspect = width/height | CameraMath.cpp:49-52 |
| Sensors | Full frame 36 × 24 (default, index 0); APS-C Nikon/Sony/Fuji 23.5 × 15.6; APS-C Canon 22.3 × 14.9; Micro Four Thirds 17.3 × 13; Super 35 24.89 × 18.66; Medium format 43.8 × 32.9 (label `Medium format 44 x 33`); 1-inch 13.2 × 8.8. Labels exactly: `Full frame (36 x 24)`, `APS-C Nikon/Sony/Fuji (23.5 x 15.6)`, `APS-C Canon (22.3 x 14.9)`, `Micro Four Thirds (17.3 x 13)`, `Super 35 (24.89 x 18.66)`, `Medium format 44 x 33`, `1-inch (13.2 x 8.8)` | CameraMath.cpp:15-23 |
| Examples (full frame) | 14 mm = 104.3°, 50 mm = 39.6°, 600 mm = 3.4° horizontal (computed from the formula above) | – |
| Aperture diameter | focal / f-number (mm) | CameraMath.cpp:60 |

**Exposure** (CameraModel.cpp:16-24, 107-130)

| Item | Formula / value |
|---|---|
| Baseline | f/2.8 · 1/1000 s · ISO 100 = multiplier 1.0 (game picture unchanged) |
| Stops | aperture `−2·log2(N/2.8)`; shutter `log2(t / (1/1000))`; ISO `log2(ISO/100)`; plus EV compensation; 1 EV per stop each |
| Soft shoulder | raw ≤ 1.5: unchanged; above: `1.5 + 2·ln(1 + (raw−1.5)/2)` |
| Clamp, ND | clamp to −8 .. +10 EV, then minus ND stops; multiplier = `2^total` |
| Grain from ISO | `clamp((log2(ISO/100) − log2(16))/4, 0, 1)^1.1` (starts at ISO 1600, full 4 stops later) |
| White balance shift | log-scaled, 0 at 5500 K, −0.22 at 2500 K, +0.22 at 10000 K |
| Auto scene light | daylight(hour) = smoothstep(5.0, 6.5) · (1 − smoothstep(18.5, 20.0)); stops = `−log2(d + (1−d)·2^−6)` (night 6 stops down; ESTIMATE in source). Needs a game clock | CameraModel.h:126-137 |
| Labels | f-number: whole numbers ≥ 4 without decimals (`4`, `22`), else one decimal (`2.8`); shutter: `1/125`, `0.4"`, `2"`, `1.3"`; EV: `0.0 EV`, `+1.3 EV`; focus: see 7b.6 | CameraModel.cpp:85-105 |

**Meter and auto-exposure** (Meter.cpp:8-71; CameraModel.cpp:132-157)

| Item | Value |
|---|---|
| Sampling | every `max(1, min(w,h)/180)` pixels of the framed crop; luma = 0.2126 R + 0.7152 G + 0.0722 B (display values) |
| Matrix | all samples weight 1 |
| Center | samples within 40 % of half-width and half-height of the centre weight 4, others 1 |
| Spot | circle at the focus point, radius `max(5 % of min(w,h), 1.5 × step)`; inside 1, outside 0 |
| Histogram | 64 bins each for R, G, B, luma; normalised to the tallest bin |
| Meter reading | `log2(max(meanLuma, 0.001) / 0.45)` stops (target mean luma 0.45) |
| Auto step | when |meter| > 1/3 stop, one third-stop nudge: A → shutter then ISO; S → aperture then ISO; P → aperture (kept within f/2.8 .. f/10) then shutter then ISO; M → ISO only. ISO moves only with Auto ISO on |
| Live readback rate | not determined here (parent: see `Frame`, Photomode.cpp:528-1196) |

---

### 7b.8 Not found / not determined

- A JPG (or any non-PNG) photo format: not found (ImageWriter.h, ImageWriter.cpp).
- An on-screen "recording video" indicator: not found (CameraUi.cpp).
- A dedicated hotkey to start/stop plain video recording: not found in logic/Hotkeys.cpp (only `record_gameplay`, F11, which records a world take, not a video).
- Whether the old A/B camera-path points still have menu cells: not checked (belongs to `BuildTabs`).
- The Thirds grid's exact line positions (the `case 1` line lies just above the lines read, CameraUi.cpp ~4327) and the per-frame meter/histogram update rate: not read.
- The recipe grading maths (`film::Grade`, FilmRecipes.cpp:107-397) and `EncodePointCurve` / `EncodeEditorMask` text formats: not transcribed.

---

## 8. Zelda-specific versus generic

(See also 6.15 for lights / studio and the "Needs" notes in 7b.)

| Area | Generic (no game data needed beyond a camera pose, a depth buffer and the final picture) | Zelda-specific (needs that game's data or memory) |
|---|---|---|
| Opening | viewfinder, menu, hotkeys, input capture, Clean View | god mode, the game's far blur off, frame-generation switching, Hold Daytime |
| Free camera | all controls, speeds, roll, range limit, depth-based collision, FOV from focal length | how the camera is written into the game (the Hookshot adapter); view roll for vertical frames needs the game camera's roll |
| Menu | everything in sections 3-5 except the rows named in this column | `Build Pose Bank`, `Smooth Motion`, the Blur-loading notice, Studio tab, `GAME WEATHER`, `DAY TIME`, `HOLD DAYTIME`, Focus Follows `Link` |
| Camera / lens | exposure model, meter, histogram, aperture blur from depth, autofocus from depth, manual focus | Focus Follows `Link` / `Target` on game characters (a target "spot" is generic) |
| Recipes / Editor | all (recipes, grade, tone curve, HSL, colour grading, calibration, LUT import, masks, grain, vignette, bloom, chromatic aberration) | - |
| Shot | aspect bars, PNG 8 / 16-bit, photo size by tiles, double exposure, folder | - |
| Lights | world lights, gizmo, LIGHTING window, Scene Darken | native game spotlights, "Characters Only / Scene Only" (needs character positions) |
| Studio | backdrop wall, effects (smoke, fire ...), the side-window mechanics | character / item catalog, spawning, poses, expressions, joints, eyes, hands, Look at Camera, Hide Link / Monsters / NPCs / Animals |
| Time / Weather | freeze (needs a game clock hook), overlay fog / rain / snow / wind / lightning / clouds | the game's own weather list and time of day |
| Save State | file format, framing + lights + settings | the scene's characters |
| Replay | camera keys, zoom / focus rows, easing, range, saved timelines, video export | gameplay takes (`.pmworld`), take speed |
| Video | recorder, sound capture | refused unless the renderer is Vulkan in this repo (`Photomode.cpp:2475`) |

## 9. Not found / not determined

| Item | Looked in |
|---|---|
| Gamepad control of the free camera or the menu in the Zelda build | `HookshotAdapter.cpp` (Fly, `:756-808`), `CameraUi.cpp` (MenuKeys, `:3566-3643`): keyboard and mouse only |
| A "reset camera position" key | `logic\Hotkeys.cpp`, `Photomode.cpp` RunAction |
| Where exactly the floating camera starts (assumed: the game camera's pose) | `HookshotAdapter.cpp:938-957` (SetFreeCamera) not read in detail |
| Which click opens the DAY TIME typing box | `WorldLights.cpp:5471-5710` (LightWindowMouse) not read for this |
| Exact text `FormatCombo` gives for each key (the tables use the default-combo strings, e.g. `Ctrl+H`, `Ctrl+PageUp`) | `logic\Keys.cpp` not read |
| Recipe grading maths, point-curve and mask text formats | `logic\FilmRecipes.cpp:107-397`, `WorldLights.cpp:5833-5891` (not transcribed) |
| Characters' own pose / expression lists, Look at Camera turn amounts, shared pose angle tables | built at run time or in `HookshotAdapter.cpp:1748-1862` (see 6.10, 6.15) |
| JPG output, an on-screen "recording" indicator, a hotkey for plain video recording | none in `ImageWriter.h`, `CameraUi.cpp`, `logic\Hotkeys.cpp` (7b.8) |
| Whether a Replay side window is ever drawn | `HasSidePanel` (`CameraUi.cpp:3259-3263`) excludes Replay, so the Replay rows in `WorldLights.cpp:4107-4218` (MotionRows) are not shown; not listed here |
