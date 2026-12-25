package com.itsthejimjam.photomode;

import java.util.Locale;

import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.renderer.PostChain;

/**
 * All live state for the cinematic filter: on/off and every adjustable value. There is
 * no item and no networking — this is pure client state that the render mixins read
 * every frame. The world is never frozen; a slow shutter just means a brighter frame
 * (no motion blur / long exposure — that needs machinery this mod doesn't have).
 *
 * <p>Each setting is exposed the way the settings panel's cell model wants it: an
 * {@code *_OPTIONS} label list, plus {@code xIndex() / setXIndex(i) / stepX(dir) /
 * resetX()}. The render-facing getters ({@link #getAperture()} and friends) are what the
 * post-chain param classes actually read.
 */
public final class FilterSession {
	private FilterSession() {
	}

	private static boolean active = false;

	// ------------------------------------------------------------------ value tables

	/** f-stops in 1/3-stop steps, wide-open to stopped-down. */
	private static final float[] F_STOPS = {
			1.4f, 1.6f, 1.8f, 2.0f, 2.2f, 2.5f, 2.8f, 3.2f, 3.5f, 4.0f, 4.5f, 5.0f, 5.6f,
			6.3f, 7.1f, 8.0f, 9.0f, 10.0f, 11.0f, 13.0f, 14.0f, 16.0f, 18.0f, 20.0f, 22.0f};
	private static final int APERTURE_BASE = 6; // f/2.8
	/** P won't drift the aperture outside f/2.8 .. f/10. */
	private static final int AP_PROGRAM_LO = 6;
	private static final int AP_PROGRAM_HI = 17;

	/** Scroll-wheel zoom, exactly like the camera: base FOV / zoom, capped at the widest
	 *  FOV. All three knobs are user-configurable (JbsConfig); defaults 70° / 124° / 8x. */
	private static final float ZOOM_STEP = 1.06f;

	/** Shutter speed in SECONDS, 1/3-stop steps. Longer = brighter (no streak). */
	private static final double[] SHUTTER_S = {
			1 / 8000.0, 1 / 6400.0, 1 / 5000.0,
			1 / 4000.0, 1 / 3200.0, 1 / 2500.0, 1 / 2000.0, 1 / 1600.0, 1 / 1250.0, 1 / 1000.0,
			1 / 800.0, 1 / 640.0, 1 / 500.0, 1 / 400.0, 1 / 320.0, 1 / 250.0, 1 / 200.0, 1 / 160.0,
			1 / 125.0, 1 / 100.0, 1 / 80.0, 1 / 60.0, 1 / 50.0, 1 / 40.0, 1 / 30.0, 1 / 25.0, 1 / 20.0,
			1 / 15.0, 1 / 13.0, 1 / 10.0, 1 / 8.0, 1 / 6.0, 1 / 5.0, 1 / 4.0, 1 / 3.0, 0.4, 0.5, 0.6,
			0.8, 1.0, 1.3, 1.6, 2.0, 2.5, 3.0, 4.0, 5.0, 6.0, 8.0, 10.0, 13.0, 15.0, 20.0, 25.0, 30.0};
	private static final int SHUTTER_BASE = 9; // 1/1000

	/** Film speed in 1/3-stop steps (50 is an extended "pull" below base). */
	private static final int[] ISO_VALUES = {
			50, 100, 125, 160, 200, 250, 320, 400, 500, 640, 800, 1000, 1250, 1600, 2000,
			2500, 3200, 4000, 5000, 6400, 8000, 10000, 12800, 16000, 20000, 25600, 32000, 40000, 51200};
	private static final int ISO_BASE = 1;            // ISO 100
	private static final int ISO_AUTO_CEIL = 22;      // ISO 12800 — Auto-ISO noise ceiling
	private static final int AUTO_SHUTTER_FLOOR = 21; // 1/60 s — with Auto ISO on, the driver
	                                                  //          raises ISO rather than going slower

	/** White balance dial in Kelvin. Higher = warmer image, like a camera's WB. */
	private static final int[] WB_KELVIN = {
			2500, 2900, 3200, 3600, 4000, 4400, 4800, 5200, 5500, 5900, 6300,
			6800, 7300, 8000, 9000, 10000};
	private static final int WB_BASE = 8; // 5500 K, neutral
	private static final float[] FILTER_ND_STOPS = {0.0f, 3.0f, 6.0f, 10.0f};
	private static final float[] HUD_ALPHA = {1.0f, 0.75f, 0.5f, 0.25f};

	private static final int EXPOSURE_STEPS = 31;   // -5.0 .. +5.0 EV by 1/3
	private static final int EXPOSURE_BASE = 15;    // 0.0 EV
	private static final int STRENGTH_STEPS = 16;   // 0 % .. 150 % by 10
	private static final int STRENGTH_BASE = 10;    // 100 %

	// ------------------------------------------------------------------ option label lists

	public static final String[] SHOOT_MODE_OPTIONS = {"P", "A", "S", "M"};
	private static final int SHOOT_M = 3;
	public static final String[] METERING_OPTIONS = {"Matrix", "Center", "Spot"};

	public static final String[] APERTURE_OPTIONS = build(F_STOPS.length, i -> "f/" + fmtF(F_STOPS[i]));
	public static final String[] SHUTTER_OPTIONS = build(SHUTTER_S.length, FilterSession::shutterLabelAt);
	/** ISO cell options: {@code AUTO} then every 1/3-stop value. */
	public static final String[] ISO_MODE_OPTIONS =
			build(ISO_VALUES.length + 1, i -> i == 0 ? "AUTO" : Integer.toString(ISO_VALUES[i - 1]));
	public static final String[] WB_OPTIONS = build(WB_KELVIN.length, i -> WB_KELVIN[i] + "K");
	public static final String[] EXPOSURE_OPTIONS = build(EXPOSURE_STEPS, FilterSession::exposureLabelAt);
	public static final String[] STRENGTH_OPTIONS = build(STRENGTH_STEPS, i -> (i * 10) + "%");
	public static final String[] PERCENT_OPTIONS = {
			"0%", "10%", "20%", "30%", "40%", "50%", "60%", "70%", "80%", "90%", "100%"};
	public static final String[] FILTER_ND_OPTIONS = {"Off", "ND8", "ND64", "ND1000"};
	public static final String[] GRID_TYPES = {"Off", "Thirds", "Phi", "Center", "Diagonal", "Grid 4x4"};
	public static final String[] HISTOGRAM_MODES = {"Off", "RGB", "Luma"};
	public static final String[] HUD_ANCHORS = {"Top Right", "Top Left", "Btm Right", "Btm Left"};
	public static final String[] HUD_OPACITY = {"100%", "75%", "50%", "25%"};
	public static final String[] TOGGLE = {"Off", "On"};

	// ------------------------------------------------------------------ live indices

	private static int shootMode = SHOOT_M;
	private static int meteringMode = 1;               // 0 matrix, 1 centre, 2 spot
	private static int apertureIndex = APERTURE_BASE;
	private static int shutterIndex = SHUTTER_BASE;
	private static float zoom = 1.0f;
	private static int isoIndex = ISO_BASE;
	private static boolean autoIso = false;
	private static int exposureIndex = EXPOSURE_BASE;
	private static int wbIndex = WB_BASE;
	private static int ndIndex = 0;
	private static int recipeIndex = 0;
	private static int strengthIndex = STRENGTH_BASE;
	private static int polarizerIndex = 0;
	private static int mistIndex = 0;
	private static int gridIndex = 1;
	private static int histogramIndex = 1;
	private static int hudAnchorIndex = 0;
	private static int hudOpacityIndex = 0;
	private static boolean peaking = false;
	private static boolean clipWarning = false;
	private static boolean meterShown = true;

	// ------------------------------------------------------------------ photo mode session

	public static boolean isActive() {
		return active;
	}

	/** Enter photo mode: the overlay, DoF, and the rest of the panel's settings go live. */
	public static void enter() {
		if (active) {
			return;
		}
		active = true;
		Histogram.resetCadence();
		TimeWeather.onOpen();
		FreeCam.start();
		openingFroze = false;
		if (freezeWhenOpened && FreeCam.canFreeze() && !FreeCam.worldFrozen()) {
			FreeCam.setWorldFrozen(true);
			openingFroze = true;
		}
	}

	/** Leave photo mode: the overlay disappears and any in-flight capture is abandoned. */
	public static void exit() {
		if (!active) {
			return;
		}
		Timeline.leave();   // a take gives the live world back first
		active = false;
		focusPicking = false;
		FreeCam.stop();
		if (FreeCam.worldFrozen()) {
			FreeCam.letWorldGo();
		}
		Histogram.clear();
		PhotoCapture.reset();
		Editor.saveIfChanged();
		// as the Zelda build on closing: lights deleted, placed characters removed, the game's own weather back
		Lights.forget();
		Studio.onClose();
		TimeWeather.onClose();
	}

	// ------------------------------------------------------------------ focus point (screen UV,
	// origin bottom-left to match the depth sampler)

	private static float focusU = 0.5f;
	private static float focusV = 0.5f;
	private static boolean focusPicking = false;
	private static float cursorU = 0.5f;
	private static float cursorV = 0.5f;
	private static final float CURSOR_SENS = 0.0016f;

	public static float getFocusU() {
		return focusU;
	}

	public static float getFocusV() {
		return focusV;
	}

	public static boolean isFocusPicking() {
		return focusPicking;
	}

	public static float getCursorU() {
		return cursorU;
	}

	public static float getCursorV() {
		return cursorV;
	}

	/** Enter focus-pick mode (the {@code F} key): mouse now moves a reticle instead of
	 *  the camera. */
	public static void beginFocusPick() {
		if (!active) {
			return;
		}
		focusPicking = true;
		cursorU = focusU;
		cursorV = focusV;
	}

	public static void cancelFocusPick() {
		focusPicking = false;
	}

	/** Commit the reticle position as the focus point and leave focus-pick mode. */
	public static void commitFocus() {
		focusU = inFrame(cursorU, false);
		focusV = inFrame(cursorV, true);
		focusPicking = false;
		newFocus();
	}

	/** A focus point set by hand always wins: over the timeline's keys, Focus Follows your character and a fixed
	 *  distance (James 2026-12-16: focus could not be changed, a timeline key had left it on a character). */
	private static void newFocus() {
		Timeline.releaseFocus();
		focusMode = 0;
		AutoFocus.newPoint();
		if (focusFollows != 2 || !pickTarget()) {   // Target: the new point picks the target again
			focusFollows = 0;
		}
	}

	/** Set the focus point directly from a screen UV (origin bottom-left) — used when the
	 *  settings panel is open and the scene behind it is clicked directly. */
	/** The Replay timeline's focus key: the + mark moved without picking a target again. */
	public static void setFocusQuiet(float u, float v) {
		focusU = Mc.clamp(u, 0.0f, 1.0f);
		focusV = Mc.clamp(v, 0.0f, 1.0f);
	}

	/** Test hook: where focus is now, in blocks; below 0 = the autofocus at the + mark has it. */
	public static float testFocusDistance() {
		float d = Timeline.focusDistance();
		return d > 0 ? d : followDistance();
	}

	public static void setFocus(float u, float v) {
		focusU = inFrame(u, false);
		focusV = inFrame(v, true);
		newFocus();
	}

	/** Called from the turn-redirect mixin while picking: mouse delta moves the reticle. */
	public static void moveCursor(double dx, double dy) {
		cursorU = inFrame(cursorU + (float) dx * CURSOR_SENS, false);
		cursorV = inFrame(cursorV - (float) dy * CURSOR_SENS, true);
	}

	/** Keeps a focus point in the framed picture: in the black bars it measured things the photo doesn't show. */
	private static float inFrame(float t, boolean vertical) {
		var win = net.minecraft.client.Minecraft.getInstance().getWindow();
		int w = Math.max(1, win.getWidth());
		int h = Math.max(1, win.getHeight());
		int[] r = Framing.cropRect(w, h);
		float edge = vertical ? r[1] / (float) h : r[0] / (float) w;   // the frame is centred
		return Mc.clamp(t, edge, 1.0f - edge);
	}

	// ------------------------------------------------------------------ zoom (scroll wheel)

	private static float baseFov() {
		return JbsConfig.baseFov();
	}

	private static float maxRenderFov() {
		return JbsConfig.widestFov();
	}

	/** Lowest zoom factor — the point where the base FOV has opened out to the widest FOV. */
	private static float minZoom() {
		return baseFov() / maxRenderFov();
	}

	private static float maxZoom() {
		return JbsConfig.maxZoom();
	}

	/** The Zelda build's lens: one zoom, 14-600 mm in 21 stops, default 50 mm
	 *  (docs/zelda-ui-spec.md 2.4; logic/CameraMath.cpp there). */
	public static final int[] FOCAL_STOPS = {
			14, 16, 18, 20, 24, 28, 35, 40, 50, 58, 65, 85, 100, 105, 135, 150, 200, 300, 400, 500, 600};
	private static final int FOCAL_BASE = 8; // 50 mm
	public static final String[] FOCAL_OPTIONS = build(FOCAL_STOPS.length, i -> FOCAL_STOPS[i] + "mm");
	private static int focalIndex = FOCAL_BASE;

	public static int focalIndex() {
		return focalIndex;
	}

	public static void setFocalIndex(int i) {
		focalOverride = -1;   // the lens is used again
		focalIndex = Mc.clamp(i, 0, FOCAL_STOPS.length - 1);
	}

	public static void stepFocal(int dir) {
		if (focalOverride > 0) {
			// from the timeline's zoom: the next stop past it in that direction
			int i = dir > 0 ? 0 : FOCAL_STOPS.length - 1;
			if (dir > 0) {
				while (i < FOCAL_STOPS.length - 1 && FOCAL_STOPS[i] <= focalOverride + 0.01f) {
					i++;
				}
			} else {
				while (i > 0 && FOCAL_STOPS[i] >= focalOverride - 0.01f) {
					i--;
				}
			}
			setFocalIndex(i);
			return;
		}
		setFocalIndex(focalIndex + dir);
	}

	public static void resetFocal() {
		focalOverride = -1;
		focalIndex = FOCAL_BASE;
	}

	/** Wheel / zoom keys: the next longer (dir > 0) or shorter focal-length stop, clamped at the ends. */
	public static void adjustZoom(double dir) {
		stepFocal(dir > 0 ? 1 : dir < 0 ? -1 : 0);
	}

	public static void resetZoom() {
		resetFocal();
	}

	/** Vertical FOV for the lens. As in the Zelda build the focal length sets the HORIZONTAL
	 *  field of a 36 mm wide sensor, hfov = 2 atan(36 / (2 f)); Minecraft wants the vertical
	 *  one, which follows from the window's shape. */
	/** A focal length in mm set by the Replay timeline's Zoom row (any value 14..600, eased in log space); -1 = none. */
	private static float focalOverride = -1;

	public static void setFocalOverride(float mm) {
		focalOverride = mm <= 0 ? -1 : Mc.clamp(mm, 14.0f, 600.0f);
	}

	/** The focal length the picture has now (the timeline's, else the lens stop). */
	public static float currentFocalMm() {
		return focalOverride > 0 ? focalOverride : FOCAL_STOPS[focalIndex];
	}

	public static float effectiveFov() {
		var win = net.minecraft.client.Minecraft.getInstance().getWindow();
		int ww = PhotoCapture.wantsBigFrame() && PhotoCapture.savedWindowWidth() > 0 ? PhotoCapture.savedWindowWidth() : win.getWidth();
		int wh = PhotoCapture.wantsBigFrame() && PhotoCapture.savedWindowHeight() > 0 ? PhotoCapture.savedWindowHeight() : win.getHeight();
		double aspect = wh > 0 ? (double) ww / wh : 16.0 / 9.0;
		double tanH = 36.0 / (2.0 * currentFocalMm());
		return (float) Math.toDegrees(2.0 * Math.atan(tanH / aspect));
	}

	/** Vertical FOV to actually render at. Same as {@link #effectiveFov()} in the live
	 *  preview and for capture aspects up to the window's. When a capture's target aspect
	 *  is WIDER than the window, Minecraft would keep the vertical FOV and widen the
	 *  horizontal field to fill it — so the saved photo would show more than the
	 *  letterboxed preview did. Shrink the vertical FOV instead, so the capture frames
	 *  exactly the preview crop. */
	public static float renderFov() {
		float vfov = effectiveFov();
		if (!PhotoCapture.wantsBigFrame()) {
			return vfov;
		}
		int mw = PhotoCapture.savedWindowWidth();
		int mh = PhotoCapture.savedWindowHeight();
		if (mw <= 0 || mh <= 0) {
			return vfov;
		}
		double monitorAspect = (double) mw / (double) mh;
		double targetAspect = Framing.ratio();
		if (targetAspect <= monitorAspect) {
			return vfov;
		}
		double tanHalf = Math.tan(Math.toRadians(vfov * 0.5)) * (monitorAspect / targetAspect);
		return (float) Math.toDegrees(2.0 * Math.atan(tanHalf));
	}

	/** Mouse look slows down when zoomed in, as in the Zelda build:
	 *  clamp(sqrt(tan(half FOV) / tan(the game's half FOV)), 0.25, 1). */
	public static double lookZoomFactor() {
		double game = Math.toRadians(Mc.fov() * 0.5);
		double ours = Math.toRadians(effectiveFov() * 0.5);
		return Mc.clamp(Math.sqrt(Math.tan(ours) / Math.tan(game)), 0.25, 1.0);
	}

	/** Applied by {@code CameraZoomMixin}. In photo mode the render FOV is the computed
	 *  zoom FOV — the game's own FOV setting is deliberately ignored. */
	public static float applyZoomToFov(float gameFov) {
		return active ? renderFov() : gameFov;
	}

	// ------------------------------------------------------------------ shoot mode + metering

	public static int shootModeIndex() {
		return shootMode;
	}

	public static void setShootModeIndex(int i) {
		shootMode = Mc.clamp(i, 0, 3);
	}

	public static void stepShootMode(int dir) {
		shootMode = Math.floorMod(shootMode + dir, 4);
	}

	public static void resetShootMode() {
		shootMode = SHOOT_M;
	}

	public static String shootModeLabel() {
		return SHOOT_MODE_OPTIONS[shootMode];
	}

	/** Aperture is camera-controlled in P and S. */
	public static boolean autoAperture() {
		return shootMode == 0 || shootMode == 2;
	}

	/** Shutter is camera-controlled in P and A. */
	public static boolean autoShutter() {
		return shootMode == 0 || shootMode == 1;
	}

	public static int meteringIndex() {
		return meteringMode;
	}

	public static void setMeteringIndex(int i) {
		meteringMode = Mc.clamp(i, 0, 2);
	}

	public static void stepMetering(int dir) {
		meteringMode = Math.floorMod(meteringMode + dir, 3);
	}

	public static void resetMetering() {
		meteringMode = 1;
	}

	/** 0 matrix / 1 centre / 2 spot — read by {@link Histogram}. */
	public static int meteringMode() {
		return meteringMode;
	}

	public static int meterIndex() {
		return meterShown ? 1 : 0;
	}

	public static void setMeterIndex(int i) {
		meterShown = i != 0;
	}

	public static void stepMeter(int dir) {
		meterShown = !meterShown;
	}

	public static void resetMeter() {
		meterShown = true;
	}

	public static boolean meterOn() {
		return meterShown;
	}

	// ------------------------------------------------------------------ per-setting cell API

	public static int apertureIndex() {
		return apertureIndex;
	}

	public static void setApertureIndex(int i) {
		if (!autoAperture()) {
			apertureIndex = Mc.clamp(i, 0, F_STOPS.length - 1);
		}
	}

	public static void stepAperture(int dir) {
		if (!autoAperture()) {
			apertureIndex = Mc.clamp(apertureIndex + dir, 0, F_STOPS.length - 1);
		}
	}

	public static void resetAperture() {
		apertureIndex = APERTURE_BASE;
	}

	public static int shutterCellIndex() {
		return shutterIndex;
	}

	public static void setShutterIndex(int i) {
		if (!autoShutter()) {
			shutterIndex = Mc.clamp(i, 0, SHUTTER_S.length - 1);
		}
	}

	public static void stepShutter(int dir) {
		// Negated so "up / scroll-up" = a faster shutter (higher 1/x number), matching
		// how the aperture and ISO dials read.
		if (!autoShutter()) {
			shutterIndex = Mc.clamp(shutterIndex - dir, 0, SHUTTER_S.length - 1);
		}
	}

	public static void resetShutter() {
		shutterIndex = SHUTTER_BASE;
	}

	/** ISO dial as shown in the panel: "AUTO" then the 1/3-stop values. */
	public static int isoModeIndex() {
		return autoIso ? 0 : isoIndex + 1;
	}

	public static void setIsoModeIndex(int i) {
		if (i <= 0) {
			autoIso = true;
		} else {
			autoIso = false;
			isoIndex = Mc.clamp(i - 1, 0, ISO_VALUES.length - 1);
		}
	}

	public static void stepIsoMode(int dir) {
		setIsoModeIndex(Mc.clamp(isoModeIndex() + dir, 0, ISO_VALUES.length));
	}

	public static void resetIso() {
		autoIso = false;
		isoIndex = ISO_BASE;
	}

	public static boolean isoAuto() {
		return autoIso;
	}

	public static int exposureIndex() {
		return exposureIndex;
	}

	public static void setExposureIndex(int i) {
		exposureIndex = Mc.clamp(i, 0, EXPOSURE_STEPS - 1);
	}

	public static void stepExposure(int dir) {
		exposureIndex = Mc.clamp(exposureIndex + dir, 0, EXPOSURE_STEPS - 1);
	}

	public static void resetExposure() {
		exposureIndex = EXPOSURE_BASE;
	}

	public static int whiteBalanceIndex() {
		return wbIndex;
	}

	public static void setWhiteBalanceIndex(int i) {
		wbIndex = Mc.clamp(i, 0, WB_KELVIN.length - 1);
	}

	public static void stepWhiteBalance(int dir) {
		wbIndex = Mc.clamp(wbIndex + dir, 0, WB_KELVIN.length - 1);
	}

	public static void resetWhiteBalance() {
		wbIndex = WB_BASE;
	}

	public static int filterNdIndex() {
		return ndIndex;
	}

	public static void setFilterNdIndex(int i) {
		ndIndex = Mc.clamp(i, 0, FILTER_ND_STOPS.length - 1);
	}

	public static void stepFilterNd(int dir) {
		ndIndex = Mc.clamp(ndIndex + dir, 0, FILTER_ND_STOPS.length - 1);
	}

	public static void resetFilterNd() {
		ndIndex = 0;
	}

	public static void setRecipeIndex(int i) {
		recipeIndex = Math.floorMod(i, FilmParams.RECIPE_COUNT);
	}

	public static void stepRecipe(int dir) {
		// Negated so scrolling down walks toward Standard / the built-ins and up toward
		// the custom slots, matching the other dials (and the camera).
		recipeIndex = Math.floorMod(recipeIndex - dir, FilmParams.RECIPE_COUNT);
	}

	public static void resetRecipe() {
		recipeIndex = 0;
	}

	public static int strengthIndex() {
		return strengthIndex;
	}

	public static void setStrengthIndex(int i) {
		strengthIndex = Mc.clamp(i, 0, STRENGTH_STEPS - 1);
	}

	public static void stepRecipeStrength(int dir) {
		strengthIndex = Mc.clamp(strengthIndex + dir, 0, STRENGTH_STEPS - 1);
	}

	public static void resetRecipeStrength() {
		strengthIndex = STRENGTH_BASE;
	}

	public static int polarizerIndex() {
		return polarizerIndex;
	}

	public static void setPolarizerIndex(int i) {
		polarizerIndex = Mc.clamp(i, 0, PERCENT_OPTIONS.length - 1);
	}

	public static void stepPolarizer(int dir) {
		polarizerIndex = Mc.clamp(polarizerIndex + dir, 0, PERCENT_OPTIONS.length - 1);
	}

	public static void resetPolarizer() {
		polarizerIndex = 0;
	}

	public static int mistIndex() {
		return mistIndex;
	}

	public static void setMistIndex(int i) {
		mistIndex = Mc.clamp(i, 0, PERCENT_OPTIONS.length - 1);
	}

	public static void stepMist(int dir) {
		mistIndex = Mc.clamp(mistIndex + dir, 0, PERCENT_OPTIONS.length - 1);
	}

	public static void resetMist() {
		mistIndex = 0;
	}

	public static int gridIndex() {
		return gridIndex;
	}

	public static void setGridIndex(int i) {
		gridIndex = Mc.clamp(i, 0, GRID_TYPES.length - 1);
	}

	public static void stepGrid(int dir) {
		gridIndex = Math.floorMod(gridIndex + dir, GRID_TYPES.length);
	}

	public static void resetGrid() {
		gridIndex = 1;   // Thirds, the Zelda default
	}

	public static int histogramIndex() {
		return histogramIndex;
	}

	public static void setHistogramIndex(int i) {
		histogramIndex = Mc.clamp(i, 0, HISTOGRAM_MODES.length - 1);
	}

	public static void stepHistogram(int dir) {
		histogramIndex = Math.floorMod(histogramIndex + dir, HISTOGRAM_MODES.length);
	}

	public static void resetHistogram() {
		histogramIndex = 1;   // RGB, the Zelda default
	}

	public static int hudAnchorIndex() {
		return hudAnchorIndex;
	}

	public static void setHudAnchorIndex(int i) {
		hudAnchorIndex = Mc.clamp(i, 0, HUD_ANCHORS.length - 1);
	}

	public static void stepHudAnchor(int dir) {
		hudAnchorIndex = Math.floorMod(hudAnchorIndex + dir, HUD_ANCHORS.length);
	}

	public static void resetHudAnchor() {
		hudAnchorIndex = 0;
	}

	public static int hudOpacityIndex() {
		return hudOpacityIndex;
	}

	public static void setHudOpacityIndex(int i) {
		hudOpacityIndex = Mc.clamp(i, 0, HUD_OPACITY.length - 1);
	}

	public static void stepHudOpacity(int dir) {
		hudOpacityIndex = Math.floorMod(hudOpacityIndex + dir, HUD_OPACITY.length);
	}

	public static void resetHudOpacity() {
		hudOpacityIndex = 0;
	}

	public static int peakingIndex() {
		return peaking ? 1 : 0;
	}

	public static void setPeakingIndex(int i) {
		peaking = i != 0;
	}

	public static void stepPeaking(int dir) {
		peaking = !peaking;
	}

	public static void resetPeaking() {
		peaking = false;
	}

	public static int clipWarningIndex() {
		return clipWarning ? 1 : 0;
	}

	public static void setClipWarningIndex(int i) {
		clipWarning = i != 0;
	}

	public static void stepClipWarning(int dir) {
		clipWarning = !clipWarning;
	}

	public static void resetClipWarning() {
		clipWarning = false;
	}

	/** Reset every photographic / display / output control to its default (RESET ALL). */
	// ------------------------------------------------------------------ Zelda Camera-tab cells

	private static boolean realisticExposure = false;   // Zelda default Off
	private static boolean depthOfField = true;          // Zelda default On
	private static boolean freezeWhenOpened = false;     // Zelda default Off
	private static boolean openingFroze = false;
	/** 0 = AF Point, 1.. = a fixed distance of {@link #FOCUS_M}. */
	private static int focusMode = 0;
	public static final float[] FOCUS_M = {0.3f, 0.5f, 0.7f, 1, 1.5f, 2, 3, 4, 5, 7, 10, 15, 20, 30, 50, 100, Float.POSITIVE_INFINITY};
	private static final int FOCUS_MANUAL_BASE = 7;      // 3 m, the Zelda manual default
	public static final String[] FOCUS_OPTIONS = build(FOCUS_M.length + 1, i -> i == 0 ? "AF Point"
			: Float.isInfinite(FOCUS_M[i - 1]) ? "Infinity"
			: (FOCUS_M[i - 1] == Math.rint(FOCUS_M[i - 1]) ? String.format(Locale.ROOT, "%.0f m", FOCUS_M[i - 1])
					: String.format(Locale.ROOT, "%.1f m", FOCUS_M[i - 1])));

	public static int realisticIndex() { return realisticExposure ? 1 : 0; }
	public static void setRealisticIndex(int i) { realisticExposure = i != 0; }
	public static void stepRealistic(int dir) { realisticExposure = dir > 0; }
	public static void resetRealistic() { realisticExposure = false; }
	public static boolean realisticExposure() { return realisticExposure; }

	public static int dofIndex() { return depthOfField ? 1 : 0; }
	public static void setDofIndex(int i) { depthOfField = i != 0; }
	public static void stepDof(int dir) { depthOfField = dir > 0; }
	public static void resetDof() { depthOfField = true; }
	public static boolean depthOfField() { return depthOfField; }

	public static int freezeOpenIndex() { return freezeWhenOpened ? 1 : 0; }
	public static void setFreezeOpenIndex(int i) { freezeWhenOpened = i != 0; }
	public static void stepFreezeOpen(int dir) { freezeWhenOpened = dir > 0; }
	public static void resetFreezeOpen() { freezeWhenOpened = false; }

	// Focus Follows (spec 3.3 #11): Point (+) = autofocus at the + mark; the player = focus stays on your character
	// (the Zelda build's "Link"); Target = what the + mark is on when it is chosen (a Studio character or item,
	// else that spot in the world), followed from then on (spec 7b.6).
	private static int focusFollows = 0;
	private static Object targetActor;
	private static double[] targetSpot;
	private static String targetName;
	public static String[] focusFollowsOptions() {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		return new String[] {"Point (+)", p == null ? "Player" : p.getName().getString(), "Target (what the + is on)"};
	}
	public static String focusFollowsLabel() {
		return focusFollows == 2 && targetName != null ? "Target: " + targetName : focusFollowsOptions()[focusFollows];
	}
	public static int focusFollowsIndex() { return focusFollows; }
	public static void setFocusFollowsIndex(int i) {
		int before = focusFollows;
		Timeline.releaseFocus();
		focusFollows = Mc.clamp(i, 0, 2);
		if (focusFollows == 2) {
			if (!pickTarget()) {
				focusFollows = before;
				Toast.error("Aim the + at something first");
			}
		} else if (focusFollows == 0) {
			Toast.show("Focus follows the + mark");
		}
	}

	/** Target mode: what is under the + mark now. Also run again when the focus point is moved. */
	private static boolean pickTarget() {
		// spec 7b.6: a Studio character under the mark, else the world spot at the measured distance there
		View.update();
		if (!View.ok) {
			Toast.error("Camera unavailable for focus lock");
			return false;
		}
		Object actor = Focusable.atMark();
		double[] spot = null;
		if (actor == null) {
			spot = Studio.focusHit();
			if (spot == null) {
				Toast.error("Aim at a surface (or press F to pick a spot) first");
				return false;
			}
		}
		targetActor = actor;
		targetSpot = spot;
		targetName = actor != null ? Focusable.nameOf(actor) : "the spot";
		float d = followDistance();
		Toast.show(d > 0 ? String.format(Locale.ROOT, "Focus follows %s (%.2f m)", targetName, d) : "Focus follows " + targetName);
		return true;
	}

	/** Distance to focus at when focus follows the player (the head of your character as it stands in the
	 *  picture), or -1. */
	private static float followDistance() {
		var p = net.minecraft.client.Minecraft.getInstance().player;
		if (focusFollows == 2) {
			double[] c = targetActor != null ? Focusable.placeOf(targetActor) : targetSpot;
			if (c == null) {
				return -1.0f;   // lost: back to the + mark's autofocus
			}
			float d = FreeCam.depthOf(c[0], c[1], c[2]);
			return d > 0.05f ? d : -1.0f;
		}
		if (focusFollows != 1 || p == null) {
			return -1.0f;
		}
		double[] at = Focusable.ownHead();
		float d = FreeCam.depthOf(at[0], at[1], at[2]);
		return d > 0.05f ? d : -1.0f;
	}

	// Display: FPS Counter (spec 3.7); Advanced: Blur Quality, Show Depth (spec 3.8)
	public static boolean fpsCounter = true;
	public static final String[] BLUR_QUALITY = {"16 samples", "32 samples", "64 samples", "128 samples"};
	public static int blurQuality = 1;
	public static final String[] SHOW_DEPTH = {"Off", "Depth", "Focus"};
	public static int showDepth = 0;

	/** The live view shows the depth (or focus) picture now: not a photograph, so nothing is graded or metered. */
	static boolean depthShown() {
		return showDepth != 0 && !PhotoCapture.wantsBigFrame();
	}

	// Advanced Settings (spec 3.8)
	private static boolean gameHudShown = false;
	private static boolean liveBlur = true;
	public static boolean gameHudShown() { return gameHudShown; }
	public static void setGameHudShown(boolean on) { gameHudShown = on; }
	public static boolean liveBlur() { return liveBlur; }
	public static void setLiveBlur(boolean on) { liveBlur = on; }

	public static int focusModeIndex() { return focusMode; }
	public static void setFocusModeIndex(int i) { Timeline.releaseFocus(); focusMode = Mc.clamp(i, 0, FOCUS_M.length); }
	public static void stepFocusMode(int dir) { setFocusModeIndex(focusMode == 0 && dir > 0 ? FOCUS_MANUAL_BASE : focusMode + dir); }
	public static void resetFocusMode() { Timeline.releaseFocus(); focusMode = 0; }
	public static boolean focusManual() { return focusMode > 0; }
	/** Manual focus distance in blocks (one block = one metre); infinity is sent as 100 km. */
	public static float focusManualDistance() {
		float m = FOCUS_M[Math.max(0, focusMode - 1)];
		return Float.isInfinite(m) ? 100000.0f : m;
	}

	public static void resetAll() {
		resetShootMode();
		resetMetering();
		resetMeter();
		resetAperture();
		resetShutter();
		resetZoom();
		resetRealistic();
		resetDof();
		resetFocusMode();
		Lens.reset();
		resetFreezeOpen();
		FreeCam.resetScales();
		FreeCam.resetRange();
		resetIso();
		resetExposure();
		resetWhiteBalance();
		resetFilterNd();
		resetRecipe();
		resetRecipeStrength();
		Editor.resetAll();
		showDepth = 0;
		blurQuality = 1;
		resetPolarizer();
		resetMist();
		resetGrid();
		resetHistogram();
		resetHudAnchor();
		resetHudOpacity();
		resetPeaking();
		resetClipWarning();
		Framing.resetOutput();
		Lights.clear();
	}

	// ------------------------------------------------------------------ auto exposure (P/A/S + Auto ISO)

	/** Auto exposure holds (it crossed the target); the way its last step went (1 darker, -1 brighter, 0 none). */
	private static boolean exposureSettled;
	private static int exposureDir;

	/**
	 * Walk the camera-controlled dials toward a neutral meter reading (offset by the
	 * exposure-comp dial). Shutter/aperture are driven in P/A/S; ISO is driven when
	 * {@link #autoIso}. Whatever the primary dial can't absorb rolls onto Auto ISO.
	 * Runs from the client tick while the filter is active; paused during a capture.
	 */
	public static void driveAutoExposure() {
		boolean anyAuto = shootMode != SHOOT_M || autoIso;
		if (!active || !anyAuto || PhotoCapture.wantsBigFrame() || depthShown() || !Histogram.meterReady()) {
			return;
		}
		float reading = Histogram.meterStops();
		if (!realisticExposure) {
			// The dials don't change the brightness here, so the plain reading would never answer them and they ran to
			// an end (a photo with a 30 s shutter): read what Realistic Exposure would show with these settings.
			reading += (float) ExposureParams.realisticStops(getAperture(), getShutterSeconds(), getIso(),
					getExposureComp(), ndStops()) - getExposureComp();
		}
		float delta = reading - getExposureComp();                  // + = the shot is too bright
		int dir = delta > 0 ? 1 : -1;
		if (exposureSettled && Math.abs(delta) < 0.2f) {
			return;
		}
		exposureSettled = false;
		int steps = Math.round(delta * 3.0f * 0.7f);               // 1/3-stop steps, eased in
		if (Math.abs(delta) < 0.34f) {
			// Near the target: one step at a time until the reading crosses it, then hold. The tone curve flattens
			// bright pictures (a step moves the reading by 0.05 to 0.2 stops, measured), so holding anywhere within a
			// third of a stop left the same view up to 2 stops apart, by whether it was reached from bright or dark.
			if (Math.abs(delta) < 0.03f || exposureDir != 0 && dir != exposureDir) {
				exposureSettled = true;
				exposureDir = 0;
				return;
			}
			steps = dir;
		} else if (steps == 0) {
			steps = dir;
		}
		exposureDir = dir;
		int shFloor = autoIso ? AUTO_SHUTTER_FLOOR : SHUTTER_S.length - 1;
		int absorbed = 0;

		if (autoShutter() && autoAperture()) {                     // P — split, favouring shutter
			int shWant = Math.round(steps * 0.6f);
			int sh0 = shutterIndex;
			shutterIndex = Mc.clamp(sh0 - shWant, 0, shFloor);
			absorbed += sh0 - shutterIndex;                        // darken = lower index
			int ap0 = apertureIndex;
			apertureIndex = Mc.clamp(ap0 + (steps - shWant), AP_PROGRAM_LO, AP_PROGRAM_HI);
			absorbed += apertureIndex - ap0;                       // darken = higher index
		} else if (autoShutter()) {                                // A
			int sh0 = shutterIndex;
			shutterIndex = Mc.clamp(sh0 - steps, 0, shFloor);
			absorbed = sh0 - shutterIndex;
		} else if (autoAperture()) {                               // S
			int ap0 = apertureIndex;
			apertureIndex = Mc.clamp(apertureIndex + steps, 0, F_STOPS.length - 1);
			absorbed = apertureIndex - ap0;
		}

		int leftover = steps - absorbed;                           // primary dial clamped this off
		if (autoIso && leftover != 0) {
			isoIndex = Mc.clamp(isoIndex - leftover, ISO_BASE, ISO_AUTO_CEIL);
		}
		Histogram.stepped();
	}

	// ------------------------------------------------------------------ render-facing getters

	public static float getAperture() {
		return F_STOPS[apertureIndex];
	}

	public static double getShutterSeconds() {
		return SHUTTER_S[shutterIndex];
	}

	public static String getShutterLabel() {
		return shutterLabelAt(shutterIndex);
	}

	/** The lens's focal length in mm (a stop of {@link #FOCAL_STOPS}). */
	public static int focalLengthMm() {
		return Math.round(currentFocalMm());
	}

	public static int getIso() {
		return ISO_VALUES[isoIndex];
	}

	/** ISO for the readout — prefixed {@code A} when the driver is choosing it. */
	public static String isoDisplay() {
		return (autoIso ? "A" : "") + ISO_VALUES[isoIndex];
	}

	/** Readout line: "AUTO 400" or "400" (spec 4). */
	public static String isoReadout() {
		return (autoIso ? "AUTO " : "") + ISO_VALUES[isoIndex];
	}

	public static String isoNumber() {
		return String.valueOf(ISO_VALUES[isoIndex]);
	}

	public static float getExposureComp() {
		return round3(-5.0f + exposureIndex / 3.0f);
	}

	/** White balance as a -1..+1 scalar for the shader (negative = cooler, positive = warmer). */
	public static float getWhiteBalance() {
		return (WB_KELVIN[wbIndex] - 5500) / 4500.0f;
	}

	public static int getWhiteBalanceKelvin() {
		return WB_KELVIN[wbIndex];
	}

	/** Stops of light the ND filter subtracts (0 when Off). */
	public static float ndStops() {
		return FILTER_ND_STOPS[ndIndex];
	}

	public static int getRecipeIndex() {
		return recipeIndex;
	}

	public static String getRecipeName() {
		return FilmParams.recipeName(recipeIndex);
	}

	public static float getRecipeStrength() {
		return strengthIndex * 0.1f;
	}

	public static float getPolarizer() {
		return polarizerIndex * 0.1f;
	}

	public static float getMist() {
		return mistIndex * 0.1f;
	}

	public static int getGridIndex() {
		return gridIndex;
	}

	public static int histogramMode() {
		return histogramIndex;
	}

	public static boolean histogramOn() {
		return histogramIndex != 0;
	}

	public static int hudAnchor() {
		return hudAnchorIndex;
	}

	public static float hudAlpha() {
		return HUD_ALPHA[hudOpacityIndex];
	}

	public static boolean isPeaking() {
		return peaking;
	}

	public static boolean isClipWarning() {
		return clipWarning;
	}

	// ------------------------------------------------------------------ post-chain feed

	/** Push every live setting into a loaded effect chain's uniform blocks. Both the
	 *  vanilla and shader-pack render paths call this once per frame. */
	public static void pushParams(PostChain chain) {
		float keyed = Timeline.focusDistance();   // the timeline's focus keys
		float follow = keyed > 0 ? keyed : focusManual() ? -1.0f : followDistance();
		AutoFocus.update();
		float af = focusManual() || follow > 0 ? 0.0f : AutoFocus.held();
		DofParams.apply(chain, getAperture(), getFocusU(), getFocusV(),
				follow > 0 ? follow : af > 0 ? af : focusManualDistance(), focusManual() || follow > 0 || af > 0);
		ExposureParams.apply(chain, getAperture(), getShutterSeconds(), getIso(),
				getExposureComp(), getWhiteBalance(), ndStops());
		FilmParams.apply(chain, getRecipeIndex(), getRecipeStrength(), getPolarizer(), getMist());
		AidParams.apply(chain);
		Editor.apply(chain);
		LightParams.apply(chain);
	}

	// ------------------------------------------------------------------ shader-pack scene-depth substitution

	private static GpuTextureView depthViewOverride;

	public static void setDepthViewOverride(GpuTextureView view) {
		depthViewOverride = view;
	}

	public static GpuTextureView depthViewOverride() {
		return depthViewOverride;
	}

	/** Set briefly while a long exposure's stacked image stands in for the live
	 *  {@code minecraft:main} colour input, so the DoF / grade / grain chain still runs
	 *  once, on the developed result. */
	private static GpuTextureView colorViewOverride;

	public static void setColorViewOverride(GpuTextureView view) {
		colorViewOverride = view;
	}

	public static GpuTextureView colorViewOverride() {
		return colorViewOverride;
	}

	// --- one-shot diagnostic log gates ---
	public static boolean afterLevelLogged = false;
	public static boolean shaderPathLogged = false;
	public static boolean depthSwapLogged = false;

	// ------------------------------------------------------------------ helpers

	private interface IntToStr {
		String get(int i);
	}

	private static String[] build(int n, IntToStr fn) {
		String[] out = new String[n];
		for (int i = 0; i < n; i++) {
			out[i] = fn.get(i);
		}
		return out;
	}

	private static String fmtF(float f) {
		return f == Math.rint(f) ? Integer.toString((int) f) : Float.toString(f);
	}

	private static String shutterLabelAt(int i) {
		double s = SHUTTER_S[i];
		if (s >= 1.0) {
			return (s == Math.rint(s) ? Integer.toString((int) s) : String.valueOf(s)) + "\"";
		}
		if (s >= 0.35) {
			return s + "\"";   // 0.4", 0.5", 0.6", 0.8" like a camera, as Zelda's ShutterLabel (they all read 1/2 or 1/1)
		}
		return "1/" + Math.round(1.0 / s);
	}

	private static String exposureLabelAt(int i) {
		float ev = -5.0f + i / 3.0f;
		return Math.abs(ev) < 0.05f ? "0.0 EV" : String.format(Locale.ROOT, "%+.1f EV", ev);
	}

	private static float round3(float v) {
		return Math.round(v * 1000.0f) / 1000.0f;
	}

	/**
	 * What a post pass reads instead of its own input (never for an output): Lights' character mask for the "Mask"
	 * sampler, the shader pack's scene depth for a depth input, the long exposure's stack for the main picture. Null =
	 * the pass's own input.
	 */
	public static com.mojang.blaze3d.textures.GpuTextureView inputOverride(String samplerName, boolean depthBuffer,
			net.minecraft.resources.Identifier targetId) {
		if ("Mask".equals(samplerName)) {
			// Lights > LIGHTS: the characters' depth (CharMask); else the picture's own (the shader is told it has none)
			com.mojang.blaze3d.textures.GpuTextureView mask = CharMask.view();
			if (mask != null) {
				return mask;
			}
		}
		if (depthBuffer) {
			com.mojang.blaze3d.textures.GpuTextureView depth = depthViewOverride();
			if (depth != null && !depthSwapLogged) {
				depthSwapLogged = true;
				Photomode.LOGGER.info("[Photomode] depth input -> shader-pack texture");
			}
			return depth;
		}
		com.mojang.blaze3d.textures.GpuTextureView color = colorViewOverride();
		return color != null && PostChain.MAIN_TARGET_ID.equals(targetId) ? color : null;
	}
}
