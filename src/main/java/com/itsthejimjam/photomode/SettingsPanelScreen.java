package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.function.BooleanSupplier;
import java.util.function.DoubleConsumer;
import java.util.function.DoubleSupplier;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
//? if >=1.21.9 {
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//?}
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;

/**
 * Photo mode's menu, laid out and drawn as the Zelda photo mode's (docs/zelda-ui-spec.md
 * sections 3 - 5): a strip along the bottom (tab bar, a row of cells, the shutter button in
 * the middle), and for the Lights tab (and a Custom recipe) a side window at the right.
 * Everything is in {@link Ui} units and its font, not Minecraft's GUI scale or font.
 */
public final class SettingsPanelScreen extends Screen {

	/** One cell of the strip, backed by a list of options. */
	private interface Cell {
		String label();

		String value();

		String[] options();

		int index();

		void select(int i);

		void step(int dir);

		void reset();

		/** Left out of the menu (a row this game can't use is not shown). */
		default boolean hidden() {
			return false;
		}

		/** A button: click runs it, no list, no wheel. */
		default boolean button() {
			return false;
		}

		default void press() {
		}

		/** Shown but not usable right now (grey value). */
		default boolean locked() {
			return false;
		}
	}

	private record Tab(String name, Cell[] cells) {
	}

	private static final float TABBAR_H = 16.0f;
	private static final float ROW_H = 46.0f;
	private static final float PANEL_H = TABBAR_H + ROW_H;
	/** The Replay tab is in front: the bottom menu is only the tab bar (spec 7b.1: TABBAR_H + 2). */
	private static boolean replayFront;

	public static boolean replayShowing() {
		return replayFront && Mc.screen() instanceof SettingsPanelScreen;
	}

	/** A search bar or a name on the menu is being typed in. */
	static boolean typingText() {
		return Mc.screen() instanceof SettingsPanelScreen s && s.openCell == null && !Keys.isOpen()
				&& (SideWindow.typingInList() || s.sideWindow() == STUDIO_WIN && Studio.naming());
	}

	private static float panelH() {
		return replayFront ? TABBAR_H + 2.0f : PANEL_H;
	}
	private static final float POPUP_ITEM_H = 14.0f;
	private static final int POPUP_MAX_ROWS = 10;
	private static final float POPUP_MIN_W = 84.0f;
	private static final int PER_PAGE = 8;
	private static final float PAGE_BLOCK_W = 28.0f;
	private static final float SHUTTER_GAP = 30.0f;

	private static final int BG = 0xD8000000;
	private static final int POPUP_BG = 0xF2000000;
	private static final int BORDER = 0x33FFFFFF;
	private static final int DIVIDER = 0x22FFFFFF;
	private static final int LABEL_COLOR = 0xFF9A9A9A;
	private static final int VALUE_COLOR = 0xFFFFFFFF;
	private static final int ACCENT = 0xFFFFE24D;
	private static final int TAB_DIM = 0xFF808080;
	private static final int HOVER_FILL = 0x26FFFFFF;
	private static final int SELECT_FILL = 0x1AFFE24D;
	private static final int HINT_COLOR = 0xFF808080;
	private static final int SUMMARY_COLOR = 0xFF6E6E6E;

	private static final String[] BAR_BUTTONS = {"RESET ALL", "RESET PAGE", "KEYS", "HIDE PHOTOMODE"};

	/** Remembered across opens. */
	private static int activeTab = 0;
	private static int page = 0;
	private static final SideWindow LIGHT_WIN = new SideWindow("lights", 270.0f, 112.0f);
	private static final SideWindow STUDIO_WIN = new SideWindow("studio", 270.0f, 150.0f);
	static {
	}
	private static final SideWindow TIME_WIN = new SideWindow("time", 270.0f, 112.0f);
	private static final SideWindow EDITOR_WIN = new SideWindow("editor", 310.0f, 140.0f);
	private static final SideWindow CUSTOM_WIN = new SideWindow("custom", 310.0f, 140.0f);
	private static final String[] VIGNETTE_OPTIONS = vignetteOptions();

	private static String[] vignetteOptions() {
		String[] o = new String[41];
		for (int i = 0; i < o.length; i++) {
			int v = i * 5 - 100;
			o[i] = v == 0 ? "0" : String.format(Locale.ROOT, "%+d", v);
		}
		return o;
	}

	private static final String[] TWEAK_OPTIONS = {"-5", "-4", "-3", "-2", "-1", "+0", "+1", "+2", "+3", "+4", "+5"};

	private static Cell tweakCell(String label, int which) {
		return stepCell(label, TWEAK_OPTIONS, () -> Editor.tweak(which) + 5, i -> Editor.setTweak(which, i - 5), 5);
	}

	/** A cell over a list of steps: index in, index out, clamped at both ends. */
	private static Cell stepCell(String label, String[] options, IntSupplier index, IntConsumer select, int def) {
		return listCell(label, options, index, select,
				d -> select.accept(Mc.clamp(index.getAsInt() + d, 0, options.length - 1)), () -> select.accept(def));
	}

	private final Tab[] tabs = buildTabs();
	private final float[] tabX = new float[tabs.length * 2];
	private final float[] barBtnX = new float[BAR_BUTTONS.length * 2];
	private Cell hoveredCell;
	private int kbSel = -1;              // keyboard-selected cell of the page, -1 = none
	private Cell openCell;
	private int openHover;
	private int openScroll;
	private final float[] popupBounds = new float[4];
	private float lastMx = -1.0f;
	private float lastMy = -1.0f;
	private boolean shift;
	private boolean shiftKey;          // Shift as seen by this screen's own key events
	private boolean ctrl;
	private boolean leftHeldOnPicture;

	private boolean pointerPlaced;

	@Override
	protected void init() {
		super.init();
		if (!pointerPlaced) {
			// spec 4 (Photomode.cpp 4194-4199): on open, the pointer goes to 50 % across, 55 % down
			pointerPlaced = true;
			Minecraft mc = Minecraft.getInstance();
			double x = mc.getWindow().getScreenWidth() * 0.5;
			double y = mc.getWindow().getScreenHeight() * 0.55;
			//? if >=26.3 {
			/*com.mojang.blaze3d.platform.InputConstants.releaseMouse(mc.getWindow(), x, y);
			*///?} else if >=1.21.9 {
			com.mojang.blaze3d.platform.InputConstants.grabOrReleaseMouse(mc.getWindow(), 212993, x, y);
			//?} else
			/*com.mojang.blaze3d.platform.InputConstants.grabOrReleaseMouse(Input.window(), 212993, x, y);*/
			((com.itsthejimjam.photomode.mixin.MouseHandlerAccessor) mc.mouseHandler).photomode$setXpos(x);
			((com.itsthejimjam.photomode.mixin.MouseHandlerAccessor) mc.mouseHandler).photomode$setYpos(y);
		}
	}

	public SettingsPanelScreen() {
		super(Component.literal("Photomode"));
		activeTab = Math.min(activeTab, tabs.length - 1);
	}

	// ------------------------------------------------------------------ tabs and cells

	private static Tab[] buildTabs() {
		return new Tab[] {
				new Tab("Camera", new Cell[] {
						listCell("Shooting Mode", FilterSession.SHOOT_MODE_OPTIONS,
								FilterSession::shootModeIndex, FilterSession::setShootModeIndex,
								FilterSession::stepShootMode, FilterSession::resetShootMode),
						listCell("Focal Length", FilterSession.FOCAL_OPTIONS,
								FilterSession::focalIndex, FilterSession::setFocalIndex,
								FilterSession::stepFocal, FilterSession::resetFocal),
						lockedWhen(FilterSession::autoAperture, listCell("Aperture", FilterSession.APERTURE_OPTIONS,
								FilterSession::apertureIndex, FilterSession::setApertureIndex,
								FilterSession::stepAperture, FilterSession::resetAperture)),
						lockedWhen(FilterSession::autoShutter, listCell("Shutter Speed", FilterSession.SHUTTER_OPTIONS,
								FilterSession::shutterCellIndex, FilterSession::setShutterIndex,
								FilterSession::stepShutter, FilterSession::resetShutter)),
						listCell("ISO", FilterSession.ISO_MODE_OPTIONS,
								FilterSession::isoModeIndex, FilterSession::setIsoModeIndex,
								FilterSession::stepIsoMode, FilterSession::resetIso),
						listCell("Exposure Comp.", FilterSession.EXPOSURE_OPTIONS,
								FilterSession::exposureIndex, FilterSession::setExposureIndex,
								FilterSession::stepExposure, FilterSession::resetExposure),
						listCell("White Balance", FilterSession.WB_OPTIONS,
								FilterSession::whiteBalanceIndex, FilterSession::setWhiteBalanceIndex,
								FilterSession::stepWhiteBalance, FilterSession::resetWhiteBalance),
						listCell("Realistic Exposure", FilterSession.TOGGLE,
								FilterSession::realisticIndex, FilterSession::setRealisticIndex,
								FilterSession::stepRealistic, FilterSession::resetRealistic),
						listCell("ND Filter", FilterSession.FILTER_ND_OPTIONS,
								FilterSession::filterNdIndex, FilterSession::setFilterNdIndex,
								FilterSession::stepFilterNd, FilterSession::resetFilterNd),
						listCell("Focus", FilterSession.FOCUS_OPTIONS,
								FilterSession::focusModeIndex, FilterSession::setFocusModeIndex,
								FilterSession::stepFocusMode, FilterSession::resetFocusMode),
						cell("Focus Follows", FilterSession::focusFollowsLabel,
								FilterSession.focusFollowsOptions(), FilterSession::focusFollowsIndex,
								FilterSession::setFocusFollowsIndex,
								d -> FilterSession.setFocusFollowsIndex(FilterSession.focusFollowsIndex() + d),
								() -> FilterSession.setFocusFollowsIndex(0)),
						// tilt-shift lens (Lens): tilt moves the sharp plane, so it goes with the blur; shift doesn't.
						// Greyed, not left out: the cells after it (Depth of Field) must not move under the mouse
						lockedWhen(() -> !FilterSession.depthOfField(), stepCell("Tilt", Lens.TILT_OPTIONS, Lens::tiltIndex,
								Lens::setTiltIndex, 24)),
						hiddenUnless(Lens::tilted, lockedWhen(() -> !FilterSession.depthOfField(), stepCell("Tilt Direction",
								Lens.DIR_OPTIONS, Lens::dirIndex, Lens::setDirIndex, 0))),
						stepCell("Shift X", Lens.SHIFT_OPTIONS, Lens::shiftXIndex, Lens::setShiftXIndex, 24),
						stepCell("Shift Y", Lens.SHIFT_OPTIONS, Lens::shiftYIndex, Lens::setShiftYIndex, 24),
						listCell("Depth of Field", FilterSession.TOGGLE,
								FilterSession::dofIndex, FilterSession::setDofIndex,
								FilterSession::stepDof, FilterSession::resetDof),
						listCell("Camera Range", FreeCam.RANGE_OPTIONS,
								FreeCam::rangeIndex, FreeCam::setRangeIndex,
								FreeCam::stepRange, FreeCam::resetRange),
						listCell("Camera Collision", FilterSession.TOGGLE, FreeCam::collisionIndex,
								FreeCam::setCollisionIndex, d -> FreeCam.setCollisionIndex(d > 0 ? 1 : 0),
								() -> FreeCam.setCollisionIndex(1)),
						hiddenUnless(FreeCam::canFreeze, listCell("Freeze When Opened", FilterSession.TOGGLE,
								FilterSession::freezeOpenIndex, FilterSession::setFreezeOpenIndex,
								FilterSession::stepFreezeOpen, FilterSession::resetFreezeOpen)),
				}),
				new Tab("Recipes", new Cell[] {   // spec 3.4
						listCell("Recipe", FilmParams.RECIPE_NAMES,
								FilterSession::getRecipeIndex, FilterSession::setRecipeIndex,
								FilterSession::stepRecipe, FilterSession::resetRecipe),
						listCell("Strength", FilterSession.STRENGTH_OPTIONS,
								FilterSession::strengthIndex, FilterSession::setStrengthIndex,
								FilterSession::stepRecipeStrength, FilterSession::resetRecipeStrength),
						tweakCell("Highlights", 0), tweakCell("Shadows", 1), tweakCell("Saturation", 2),
						tweakCell("Warmth", 3), tweakCell("Clarity", 4),
						stepCell("Grain", steps(0, 100, 5, "%"), () -> Editor.full(Editor.GRAIN) / 5,
								i -> Editor.setFull(Editor.GRAIN, i * 5), 0),
						stepCell("Grain Size", Editor.GRAIN_SIZES, () -> Editor.full(Editor.GRAIN_SIZE),
								i -> Editor.setFull(Editor.GRAIN_SIZE, i), 0),
						stepCell("Grain Roughness", steps(0, 100, 5, "%"), () -> Editor.full(Editor.GRAIN_ROUGH) / 5,
								i -> Editor.setFull(Editor.GRAIN_ROUGH, i * 5), 10),
						stepCell("Vignette", VIGNETTE_OPTIONS, () -> (Editor.vignette() + 100) / 5,
								i -> Editor.setVignette(i * 5 - 100), 20),
						stepCell("Bloom", FilterSession.TOGGLE, () -> Editor.bloom() ? 1 : 0, i -> Editor.setBloom(i != 0), 0),
						stepCell("Bloom Strength", steps(0, 100, 5, "%"), () -> Editor.effect(0) / 5,
								i -> Editor.setEffect(0, i * 5), 6),
						stepCell("Bloom Size", steps(0, 100, 5, "%"), () -> Editor.effect(1) / 5,
								i -> Editor.setEffect(1, i * 5), 10),
						stepCell("Bloom Threshold", steps(0, 100, 5, "%"), () -> Editor.effect(2) / 5,
								i -> Editor.setEffect(2, i * 5), 12),
						stepCell("Chromatic Aberration", FilterSession.TOGGLE, () -> Editor.ca() ? 1 : 0,
								i -> Editor.setCa(i != 0), 0),
						stepCell("CA Strength", steps(0, 100, 5, "%"), () -> Editor.effect(3) / 5,
								i -> Editor.setEffect(3, i * 5), 6),
						action("Save / Export Recipe", () -> "Save", Editor::exportDialog, () -> false),
						action("Import Recipe", () -> "Open", Editor::importDialog, () -> false),
				}),
				new Tab("Shot", new Cell[] {   // spec 3.5
						sizeCell(),
						listCell("Aspect", Framing.ASPECT_OPTIONS,
								Framing::getAspectIndex, Framing::setAspectIndex,
								Framing::stepAspect, Framing::resetAspect),
						hiddenUnless(Mc::has16Bit, listCell("File Type", Photo16.OPTIONS, Photo16::index, Photo16::set,
								d -> Photo16.set(Math.floorMod(Photo16.index() + d, 2)), () -> Photo16.set(1))),
						action("Double Exposure", PhotoCapture::doubleLabel, PhotoCapture::toggleDouble,
								PhotoCapture::doubleOff, () -> false),
						hiddenUnless(PhotoCapture::doubleOn, listCell("Exposure Blend", PhotoCapture.BLEND_OPTIONS,
								() -> PhotoCapture.doubleBlend, i -> PhotoCapture.doubleBlend = i,
								d -> PhotoCapture.doubleBlend = Math.floorMod(PhotoCapture.doubleBlend + d, 4),
								() -> PhotoCapture.doubleBlend = 0)),
						hiddenUnless(PhotoCapture::doubleOn, listCell("Second Shot", steps(10, 100, 10, "%"),
								() -> PhotoCapture.doubleBalance, i -> PhotoCapture.doubleBalance = i,
								d -> PhotoCapture.doubleBalance = Mc.clamp(PhotoCapture.doubleBalance + d, 0, 9),
								() -> PhotoCapture.doubleBalance = 4)),
						action("Save To", SettingsPanelScreen::saveToLabel, SettingsPanelScreen::pickSaveDir,
								() -> PhotoCapture.setSaveDir(null), () -> false),
				}),
				new Tab("Studio", new Cell[0]),   // spec 3.1: side-window tabs have no strip cells
				new Tab("Time / Weather", new Cell[0]),
				new Tab("Lights", new Cell[0]),
				new Tab("Editor", new Cell[0]),
				new Tab("Save Scene", new Cell[] {   // spec 3.6, as two kinds (James 2026-12-13)
						action("Save Scene", () -> "Save (" + SaveStates.sceneCount() + " saved)", SaveStates::saveScene,
								() -> false),
						dynCell("Scene", SaveStates::sceneNames, SaveStates::scenePicked, SaveStates::pickScene,
								() -> SaveStates.sceneCount() == 0),
						action("Load Scene", () -> SaveStates.sceneCount() == 0 ? "-" : "Load", SaveStates::loadScene,
								() -> SaveStates.sceneCount() == 0),
						action("Delete Scene", () -> SaveStates.sceneCount() == 0 ? "-" : "Delete", SaveStates::deleteScene,
								() -> SaveStates.sceneCount() == 0),
						action("Save Camera Placement", () -> "Save (" + SaveStates.cameraCount() + " saved)",
								SaveStates::saveCamera, () -> false),
						dynCell("Camera Placement", SaveStates::cameraNames, SaveStates::cameraPicked, SaveStates::pickCamera,
								() -> SaveStates.cameraCount() == 0),
						action("Load Camera Placement", () -> SaveStates.cameraCount() == 0 ? "-" : "Load",
								SaveStates::loadCamera, () -> SaveStates.cameraCount() == 0),
						action("Delete Camera Placement", () -> SaveStates.cameraCount() == 0 ? "-" : "Delete",
								SaveStates::deleteCamera, () -> SaveStates.cameraCount() == 0),
				}),
				new Tab("Replay", new Cell[0]),   // spec 7b.1: the timeline strip (TimelineUi), no strip cells
				new Tab("Display", new Cell[] {
						listCell("Grid", FilterSession.GRID_TYPES,
								FilterSession::gridIndex, FilterSession::setGridIndex,
								FilterSession::stepGrid, FilterSession::resetGrid),
						listCell("Histogram", FilterSession.HISTOGRAM_MODES,
								FilterSession::histogramIndex, FilterSession::setHistogramIndex,
								FilterSession::stepHistogram, FilterSession::resetHistogram),
						listCell("Meter", FilterSession.TOGGLE,
								FilterSession::meterIndex, FilterSession::setMeterIndex,
								FilterSession::stepMeter, FilterSession::resetMeter),
						stepCell("FPS Counter", FilterSession.TOGGLE, () -> FilterSession.fpsCounter ? 1 : 0,
								i -> FilterSession.fpsCounter = i != 0, 1),
						listCell("Metering", FilterSession.METERING_OPTIONS,
								FilterSession::meteringIndex, FilterSession::setMeteringIndex,
								FilterSession::stepMetering, FilterSession::resetMetering),
						listCell("Overlay", FilterSession.HUD_ANCHORS,
								FilterSession::hudAnchorIndex, FilterSession::setHudAnchorIndex,
								FilterSession::stepHudAnchor, FilterSession::resetHudAnchor),
						listCell("Opacity", FilterSession.HUD_OPACITY,
								FilterSession::hudOpacityIndex, FilterSession::setHudOpacityIndex,
								FilterSession::stepHudOpacity, FilterSession::resetHudOpacity),
						listCell("UI Size", Ui.UI_SIZE_OPTIONS, Ui::uiSizeIndex, Ui::setUiSizeIndex,
								d -> Ui.setUiSizeIndex(Ui.uiSizeIndex() + d), () -> Ui.setUiSizeIndex(1)),
				}),
				new Tab("Advanced Settings", new Cell[] {   // spec 3.8, the cells this game can use
						listCell("Game HUD", new String[] {"Shown", "Hidden"},
								() -> FilterSession.gameHudShown() ? 0 : 1, i -> FilterSession.setGameHudShown(i == 0),
								d -> FilterSession.setGameHudShown(d < 0), () -> FilterSession.setGameHudShown(false)),
						stepCell("Blur Quality", FilterSession.BLUR_QUALITY, () -> FilterSession.blurQuality,
								i -> FilterSession.blurQuality = i, 1),
						listCell("Settle Frames", steps(0, 8, 1, " fr"),
								() -> PhotoCapture.settleFrames, i -> PhotoCapture.settleFrames = i,
								d -> PhotoCapture.settleFrames = Mc.clamp(PhotoCapture.settleFrames + d, 0, 8),
								() -> PhotoCapture.settleFrames = 2),
						listCell("Live Blur", FilterSession.TOGGLE,
								() -> FilterSession.liveBlur() ? 1 : 0, i -> FilterSession.setLiveBlur(i != 0),
								d -> FilterSession.setLiveBlur(d > 0), () -> FilterSession.setLiveBlur(true)),
						stepCell("Show Depth", FilterSession.SHOW_DEPTH, () -> FilterSession.showDepth,
								i -> FilterSession.showDepth = i, 0),
				}),
		};
	}

	private static String[] hours() {
		String[] o = new String[24];
		for (int i = 0; i < 24; i++) {
			o[i] = String.format(Locale.ROOT, "%02d:00", i);
		}
		return o;
	}

	private static String[] steps(int from, int to, int step, String unit) {
		String[] o = new String[(to - from) / step + 1];
		for (int i = 0; i < o.length; i++) {
			o[i] = (from + i * step) + unit;
		}
		return o;
	}

	private static double[] range(int from, int to, int step) {
		double[] o = new double[(to - from) / step + 1];
		for (int i = 0; i < o.length; i++) {
			o[i] = from + i * step;
		}
		return o;
	}

	/** A cell whose options stand for numbers; shows the option nearest the current value. */
	private static Cell near(String label, String[] options, double[] values, DoubleSupplier get, DoubleConsumer set,
			double def, BooleanSupplier locked) {
		IntSupplier idx = () -> {
			if (locked.getAsBoolean()) {
				return 0;
			}
			double v = get.getAsDouble();
			int best = 0;
			for (int i = 1; i < values.length; i++) {
				if (Math.abs(values[i] - v) < Math.abs(values[best] - v)) {
					best = i;
				}
			}
			return best;
		};
		Cell c = cell(label, () -> locked.getAsBoolean() ? "-" : options[idx.getAsInt()], options, idx,
				i -> set.accept(values[Mc.clamp(i, 0, values.length - 1)]),
				dir -> set.accept(values[Mc.clamp(idx.getAsInt() + dir, 0, values.length - 1)]),
				() -> set.accept(def));
		return lockedWhen(locked, c);
	}

	private static Cell lightColor(BooleanSupplier locked) {
		String[] names = {"Candle", "2700K", "3200K", "4300K", "5600K", "6500K", "Red", "Orange", "Yellow", "Green",
				"Cyan", "Blue", "Magenta"};
		float[] kelvin = {1900, 2700, 3200, 4300, 5600, 6500};
		float[] hues = {0, 30, 60, 120, 180, 235, 300};
		IntSupplier idx = () -> {
			Lights.Light l = Lights.sel();
			if (l == null) {
				return 4;
			}
			int best = 0;
			if (l.sat > 0.5f) {
				for (int i = 1; i < hues.length; i++) {
					if (Math.abs(hues[i] - l.hue) < Math.abs(hues[best] - l.hue)) {
						best = i;
					}
				}
				return 6 + best;
			}
			for (int i = 1; i < kelvin.length; i++) {
				if (Math.abs(kelvin[i] - l.kelvin) < Math.abs(kelvin[best] - l.kelvin)) {
					best = i;
				}
			}
			return best;
		};
		IntConsumer set = i -> {
			Lights.Light l = Lights.sel();
			int k = Mc.clamp(i, 0, names.length - 1);
			if (k < 6) {
				l.kelvin = kelvin[k];
				l.sat = 0.0f;
			} else {
				l.kelvin = 6500.0f;
				l.hue = hues[k - 6];
				l.sat = 1.0f;
			}
		};
		return lockedWhen(locked, cell("Light Color", () -> locked.getAsBoolean() ? "-" : names[idx.getAsInt()], names,
				idx, set, dir -> set.accept(idx.getAsInt() + dir), () -> set.accept(4)));
	}

	private static Cell nudge(String label, int axis, BooleanSupplier locked) {
		return lockedWhen(locked, cell(label, () -> locked.getAsBoolean() ? "-" : "< scroll >", new String[] {"-", "+"},
				() -> 0, i -> { }, dir -> Lights.nudge(axis, dir, shiftHeld), () -> { }));
	}

	private static boolean shiftHeld;

	static boolean shiftHeld() {
		return shiftHeld;
	}

	/** Spec 3.5: the folder path, shortened to "..." + the last 12 characters when longer than 15. */
	private static String saveToLabel() {
		String p = PhotoCapture.saveDir().getAbsolutePath();
		return p.length() > 15 ? "..." + p.substring(p.length() - 12) : p;
	}

	private static void pickSaveDir() {
		try {
			Dialogs.folder("Photomode: save photos and clips to", PhotoCapture.saveDir(), PhotoCapture::setSaveDir);
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] folder picker failed: {}", t.toString());
		}
	}

	private static Cell action(String label, Supplier<String> value, Runnable run, BooleanSupplier locked) {
		return action(label, value, run, () -> { }, locked);
	}

	private static Cell action(String label, Supplier<String> value, Runnable run, Runnable reset,
			BooleanSupplier locked) {
		return new Cell() {
			@Override public String label() { return label; }
			@Override public String value() { return value.get(); }
			@Override public String[] options() { return new String[] {""}; }
			@Override public int index() { return 0; }
			@Override public void select(int i) { }
			@Override public void step(int dir) { }
			@Override public void reset() { reset.run(); }
			@Override public boolean button() { return true; }
			@Override public void press() { run.run(); }
			@Override public boolean locked() { return locked.getAsBoolean(); }
		};
	}

	private static Cell wrap(Cell c, BooleanSupplier hidden, BooleanSupplier locked) {
		return new Cell() {
			@Override public String label() { return c.label(); }
			@Override public String value() { return c.value(); }
			@Override public String[] options() { return c.options(); }
			@Override public int index() { return c.index(); }
			@Override public void select(int i) { c.select(i); }
			@Override public void step(int dir) { c.step(dir); }
			@Override public void reset() { c.reset(); }
			@Override public boolean button() { return c.button(); }
			@Override public void press() { c.press(); }
			@Override public boolean hidden() { return hidden.getAsBoolean() || c.hidden(); }
			@Override public boolean locked() { return locked.getAsBoolean() || c.locked(); }
		};
	}

	private static Cell hiddenUnless(BooleanSupplier shown, Cell c) {
		return wrap(c, () -> !shown.getAsBoolean(), () -> false);
	}

	private static Cell lockedWhen(BooleanSupplier locked, Cell c) {
		return wrap(c, () -> false, locked);
	}

	private static Cell listCell(String label, String[] options, IntSupplier index,
			IntConsumer select, IntConsumer step, Runnable reset) {
		return cell(label, () -> options[Mc.clamp(index.getAsInt(), 0, options.length - 1)],
				options, index, select, step, reset);
	}

	private static Cell knobCell(String label, JbsConfig.Knob k) {
		return listCell(label, k.options, k::index, k::select, k::step, k::reset);
	}

	private static Cell paramCell(String label, CustomRecipes.Param p) {
		return listCell(label, p.options(),
				() -> CustomRecipes.paramIndex(p),
				i -> CustomRecipes.setParamIndex(p, i),
				dir -> CustomRecipes.stepParam(p, dir),
				() -> CustomRecipes.resetParam(p));
	}

	/** A cell over a list that changes while the menu is open (saved scenes ...). */
	private static Cell dynCell(String label, Supplier<String[]> options, IntSupplier index, IntConsumer select,
			BooleanSupplier locked) {
		return new Cell() {
			@Override public String label() { return label; }
			@Override public String value() { return options.get()[index()]; }
			@Override public String[] options() { return options.get(); }
			@Override public int index() { return Mc.clamp(index.getAsInt(), 0, options.get().length - 1); }
			@Override public void select(int i) { select.accept(i); }
			@Override public void step(int dir) { select.accept(index() + dir); }
			@Override public void reset() { }
			@Override public boolean locked() { return locked.getAsBoolean(); }
		};
	}

	/** Photo Size: the real resolutions only, up to the biggest the photo can be (James 2026-12-16). */
	private static Cell sizeCell() {
		return new Cell() {
			@Override public String label() { return "Photo Size"; }
			@Override public String value() { return Framing.sizeLabel(); }
			@Override public String[] options() { return Framing.sizeOptions(); }
			@Override public int index() { return Mc.clamp(Framing.getSizeIndex(), 0, options().length - 1); }
			@Override public void select(int i) { Framing.setSizeIndex(i); }
			@Override public void step(int dir) { Framing.stepSize(dir); }
			@Override public void reset() { Framing.resetSize(); }
		};
	}

	private static Cell cell(String label, Supplier<String> value, String[] options,
			IntSupplier index, IntConsumer select, IntConsumer step, Runnable reset) {
		return new Cell() {
			@Override public String label() { return label; }
			@Override public String value() { return value.get(); }
			@Override public String[] options() { return options; }
			@Override public int index() { return Mc.clamp(index.getAsInt(), 0, options.length - 1); }
			@Override public void select(int i) { select.accept(i); }
			@Override public void step(int dir) { step.accept(dir); }
			@Override public void reset() { reset.run(); }
		};
	}

	/** The old mod's Custom recipe controls: rows of the EDITOR side window while a Custom slot is chosen. */
	private final Cell[] editorCells = {
			listCell("Copy From", CustomRecipes.copyOptions(),
					() -> 0, CustomRecipes::applyCopyFrom, dir -> { }, CustomRecipes::resetActiveSlot),
			listCell("Film Base", FilmParams.FilmBase.LABELS,
					CustomRecipes::baseIndex, CustomRecipes::setBaseIndex,
					CustomRecipes::stepBase, CustomRecipes::resetBase),
			listCell("Dynamic Range", FilmParams.DR.LABELS,
					CustomRecipes::drIndex, CustomRecipes::setDrIndex,
					CustomRecipes::stepDr, CustomRecipes::resetDr),
			paramCell("Highlight", CustomRecipes.Param.HIGHLIGHT),
			paramCell("Shadow", CustomRecipes.Param.SHADOW),
			paramCell("Color", CustomRecipes.Param.COLOR),
			paramCell("Clarity", CustomRecipes.Param.CLARITY),
			listCell("Color Chrome", FilmParams.Tri.LABELS,
					CustomRecipes::chromeIndex, CustomRecipes::setChromeIndex,
					CustomRecipes::stepChrome, CustomRecipes::resetChrome),
			listCell("FX Blue", FilmParams.Tri.LABELS,
					CustomRecipes::fxBlueIndex, CustomRecipes::setFxBlueIndex,
					CustomRecipes::stepFxBlue, CustomRecipes::resetFxBlue),
			listCell("Split Tone", FilmParams.SplitTone.LABELS,
					CustomRecipes::splitIndex, CustomRecipes::setSplitIndex,
					CustomRecipes::stepSplit, CustomRecipes::resetSplit),
			listCell("Split Amount", FilmParams.Tri.LABELS,
					CustomRecipes::splitAmtIndex, CustomRecipes::setSplitAmtIndex,
					CustomRecipes::stepSplitAmt, CustomRecipes::resetSplitAmt),
			paramCell("WB Shift R", CustomRecipes.Param.WB_R),
			paramCell("WB Shift B", CustomRecipes.Param.WB_B),
			listCell("Grain", CustomRecipes.GRAIN_OPTIONS,
					CustomRecipes::grainIndex, CustomRecipes::setGrainIndex,
					CustomRecipes::stepGrain, CustomRecipes::resetGrain),
			paramCell("B&W Tone", CustomRecipes.Param.MONO_TONE),
			paramCell("Fade", CustomRecipes.Param.FADE),
	};

	private List<SideWindow.Row> editorRows() {
		List<SideWindow.Row> rows = new ArrayList<>();
		for (Cell c : editorCells) {
			rows.add(SideWindow.choice(c.label().toUpperCase(Locale.ROOT), c.value(), c::step)
					.options(c.options(), c.index(), c::select).reset(c::reset));
		}
		rows.add(SideWindow.button("RESET RECIPE", "Reset", () -> {
			CustomRecipes.resetActiveSlot();
			Toast.show(CustomRecipes.slotName(CustomRecipes.editingSlot(FilterSession.getRecipeIndex())) + " reset");
		}));
		return rows;
	}

	// ------------------------------------------------------------------ which page, which window

	/** Tests: open the menu on a tab by name. */
	/** Test hook: a side window by its key (lights, studio, time, editor, custom). */
	public static SideWindow testWin(String key) {
		return switch (key) {
			case "lights" -> LIGHT_WIN;
			case "studio" -> STUDIO_WIN;
			case "editor" -> EDITOR_WIN;
			case "custom" -> CUSTOM_WIN;
			default -> TIME_WIN;
		};
	}

	public static void testOpenTab(String name) {
		SettingsPanelScreen sc = new SettingsPanelScreen();
		for (int i = 0; i < sc.tabs.length; i++) {
			if (sc.tabs[i].name().equals(name)) {
				activeTab = i;
			}
		}
		McWorld.setScreen(sc);
	}

	/** Test: the Studio window's drop-down {@code label} open with {@code q} typed in its search bar. */
	public static void testOpenStudioList(String label, String q) {
		STUDIO_WIN.testOpenList(label, q);
	}

	/** Test: the menu closes whatever is open on it. */
	public static void testClose() {
		McWorld.setScreen(null);
	}

	public static int testStudioListCount() {
		return STUDIO_WIN.testListCount();
	}

	public static void testStudioListKey(boolean esc, boolean backspace, boolean enter) {
		STUDIO_WIN.testListKey(esc, backspace, enter);
	}

	private boolean isTab(String name) {
		return activeTab < tabs.length && tabs[activeTab].name().equals(name);
	}

	private boolean recipeEditor() {
		return isTab("Recipes") && CustomRecipes.editingSlot(FilterSession.getRecipeIndex()) >= 0;
	}

	/** The side window showing now, or null. */
	/** The focus key with the menu open (spec 7b.6): only when the pointer is over the picture, not over the strip,
	 *  a side window or the Replay timeline. Units as Ui. */
	public static boolean pointerOverPicture(double mx, double my) {
		if (!(Mc.screen() instanceof SettingsPanelScreen p)) {
			return true;
		}
		Ui.measure();
		if (my >= Ui.h() - panelH() || mx < 0 || my < 0 || mx > Ui.w()) {
			return false;
		}
		SideWindow w = p.sideWindow();
		if (w != null && w.contains((float) mx, (float) my)) {
			return false;
		}
		return !(replayFront && TimelineUi.contains((float) mx, (float) my));
	}

	private SideWindow sideWindow() {
		return isTab("Lights") ? LIGHT_WIN : isTab("Studio") ? STUDIO_WIN : isTab("Time / Weather") ? TIME_WIN
				: isTab("Editor") ? EDITOR_WIN : (recipeEditor() ? CUSTOM_WIN : null);
	}

	private Cell[] shownCells() {
		return java.util.Arrays.stream(tabs[activeTab].cells()).filter(c -> !c.hidden()).toArray(Cell[]::new);
	}

	private boolean paged() {
		return shownCells().length > PER_PAGE + 1;
	}

	private int pageCount() {
		return Math.max(1, (shownCells().length + PER_PAGE - 1) / PER_PAGE);
	}

	private Cell[] pageCells() {
		Cell[] all = shownCells();
		if (!paged()) {
			return all;
		}
		int start = Math.min(page, pageCount() - 1) * PER_PAGE;
		return java.util.Arrays.copyOfRange(all, start, Math.min(all.length, start + PER_PAGE));
	}

	private float rowLeft() {
		return paged() ? PAGE_BLOCK_W : 0.0f;
	}

	private float rowRight() {
		return paged() ? Ui.w() - PAGE_BLOCK_W : Ui.w();
	}

	/** Cell i of n: the first ceil(n / 2) share the space left of the shutter, the rest the right. */
	private float[] span(int i, int n) {
		int half = (n + 1) / 2;
		float l0 = rowLeft(), l1 = Ui.w() / 2.0f - SHUTTER_GAP;
		float r0 = Ui.w() / 2.0f + SHUTTER_GAP, r1 = rowRight();
		if (i < half) {
			return new float[] {Math.round(l0 + i * (l1 - l0) / half), Math.round(l0 + (i + 1) * (l1 - l0) / half)};
		}
		int rn = Math.max(1, n - half), j = i - half;
		return new float[] {Math.round(r0 + j * (r1 - r0) / rn), Math.round(r0 + (j + 1) * (r1 - r0) / rn)};
	}

	private boolean overShutter(float mx, float my) {
		if (replayFront) {
			return false;
		}
		float cx = Ui.w() / 2.0f, cy = Ui.h() - ROW_H / 2.0f;
		return (mx - cx) * (mx - cx) + (my - cy) * (my - cy) <= 17.0f * 17.0f;
	}

	private Cell cellAt(float mx, float my) {
		float rowTop = Ui.h() - panelH() + TABBAR_H;
		if (my < rowTop || my > Ui.h() || mx < rowLeft() || mx >= rowRight()) {
			return null;
		}
		Cell[] cs = pageCells();
		for (int i = 0; i < cs.length; i++) {
			float[] sp = span(i, cs.length);
			if (mx >= sp[0] && mx < sp[1]) {
				return cs[i];
			}
		}
		return null;
	}

	private void setTab(int i) {
		if (activeTab != i) {
			page = 0;
			kbSel = -1;
		}
		activeTab = i;
		closePopup();
	}

	private void openPopup(Cell c) {
		openCell = c;
		openHover = Mc.clamp(c.index(), 0, c.options().length - 1);
		int rows = Math.min(c.options().length, POPUP_MAX_ROWS);
		openScroll = Mc.clamp(openHover - rows / 2, 0, Math.max(0, c.options().length - rows));
	}

	private void closePopup() {
		openCell = null;
	}

	private boolean inPopup(float x, float y) {
		return openCell != null && x >= popupBounds[0] && x < popupBounds[2] && y >= popupBounds[1] && y < popupBounds[3];
	}

	// ------------------------------------------------------------------ for other classes and the background test

	public static boolean lightsTabShowing() {
		return Mc.screen() instanceof SettingsPanelScreen s && s.isTab("Lights");
	}

	/** Left and right edge of the framed picture that no side window covers, in menu units. */
	static float[] freePicture() {
		var w = Minecraft.getInstance().getWindow();
		int[] c = Framing.cropRect(Math.max(1, w.getWidth()), Math.max(1, w.getHeight()));
		float k = Ui.w() / Math.max(1, w.getWidth());
		float a = c[0] * k, b = (c[0] + c[2]) * k;
		SideWindow win = Mc.screen() instanceof SettingsPanelScreen s ? s.sideWindow() : null;
		if (win != null) {
			float[] f = win.freeBeside(Ui.h());
			a = Math.max(a, f[0]);
			b = Math.min(b, f[1]);
		}
		return new float[] {a, b};
	}

	public static boolean sideWindowShowing() {
		return Mc.screen() instanceof SettingsPanelScreen s && s.sideWindow() != null;
	}

	public static boolean isOpen() {
		return Mc.screen() instanceof SettingsPanelScreen;
	}

	public static String testTabName() {
		return Mc.screen() instanceof SettingsPanelScreen sc ? sc.tabs[activeTab].name() : "";
	}

	/**
	 * Minecraft GUI coordinates of a tab title, "@shutter", a cell of the page showing, or a
	 * side-window row ("#LABEL": {centre x, centre y, value column left, right}).
	 */
	public static double[] testPoint(String name) {
		if (!(Mc.screen() instanceof SettingsPanelScreen sc)) {
			return null;
		}
		Ui.measure();
		float top = Ui.h() - panelH();
		float[] p = null;
		if (name.equals("@shutter")) {
			p = new float[] {Ui.w() / 2.0f, Ui.h() - ROW_H / 2.0f};
		} else if (name.startsWith("@bar:")) {
			for (int i = 0; i < BAR_BUTTONS.length; i++) {
				if (BAR_BUTTONS[i].equals(name.substring(5))) {
					p = new float[] {(sc.barBtnX[i * 2] + sc.barBtnX[i * 2 + 1]) / 2.0f, top + 8.0f};
				}
			}
		} else if (name.startsWith("#")) {
			SideWindow w = sc.sideWindow();
			p = w == null ? null : w.rowCentre(name.substring(1));
		} else {
			for (int i = 0; i < sc.tabs.length; i++) {
				if (sc.tabs[i].name().equalsIgnoreCase(name)) {
					p = new float[] {(sc.tabX[i * 2] + sc.tabX[i * 2 + 1]) / 2.0f, top + 8.0f};
				}
			}
			Cell[] cs = sc.pageCells();
			for (int i = 0; i < cs.length && p == null; i++) {
				if (cs[i].label().equalsIgnoreCase(name)) {
					float[] sp = sc.span(i, cs.length);
					p = new float[] {(sp[0] + sp[1]) / 2.0f, Ui.h() - 20.0f};
				}
			}
		}
		if (p == null) {
			return null;
		}
		double[] out = new double[p.length];
		for (int i = 0; i < p.length; i++) {
			out[i] = Ui.toGui(p[i]);
		}
		return out;
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		CustomRecipes.save();
		JbsConfig.saveIfDirty();
		Lights.release();
		Studio.release();
		Editor.release();
		Keys.setOpen(false);
		FreeCam.menuLeftHeld = false;
		super.onClose();
	}

	@Override
	//? if >=26.4 {
	/*public void extractBackground(GuiGraphicsExtractor graphics) {
	*///?} else if >=26.1 {
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
	//?} else if >=1.20.2 {
	/*public void renderBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
	*///?} else if >=1.20 {
	/*public void renderBackground(GuiGraphicsExtractor graphics) {
	*///?} else {
	/*public void renderBackground(com.mojang.blaze3d.vertex.PoseStack pose) {
	*///?}
		// Deliberately empty: the picture is never dimmed.
	}

	// ------------------------------------------------------------------ drawing

	@Override
	//? if >=26.4 {
	/*public void extractRenderState(GuiGraphicsExtractor gr) {
		var pointer = Minecraft.getInstance();
		int mouseX = (int) pointer.mouseHandler.getScaledXPos(pointer.getWindow()), mouseY = (int) pointer.mouseHandler.getScaledYPos(pointer.getWindow());
	*///?} else if >=26.1 {
	public void extractRenderState(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
	//?} else if >=1.20 {
	/*public void render(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
	*///?} else {
	/*public void render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float a) {
		GuiGraphicsExtractor gr = new GuiGraphicsExtractor(pose);
	*///?}
		if (PhotoCapture.wantsBigFrame() || Photomode.cleanView()) {
			return;   // never in a photo; hidden in Clean View
		}
		Ui.begin(gr);
		try {
			draw(gr, Ui.fromGui(mouseX), Ui.fromGui(mouseY));
		} finally {
			Ui.end(gr);
		}
	}

	private void draw(GuiGraphicsExtractor gr, float mx, float my) {
		if (mx != lastMx || my != lastMy) {
			kbSel = -1;   // the keyboard selection goes as soon as the mouse moves
		}
		lastMx = mx;
		lastMy = my;
		float w = Ui.w();
		float h = Ui.h();
		replayFront = isTab("Replay");
		float top = h - panelH();
		float rowTop = top + TABBAR_H;
		float px = Ui.px();
		SideWindow win = sideWindow();

		if (isTab("Lights")) {
			boolean free = my < top && (win == null || !win.contains(mx, my)) && openCell == null;
			Lights.draw(gr, mx, my, free, LIGHT_WIN);
		}
		if (isTab("Studio")) {
			Studio.draw(gr, mx, my);
		}
		if (isTab("Editor")) {
			Editor.drawMasks(gr, EDITOR_WIN);
		}

		Ui.fill(gr, 0, top, w, h, BG);
		Ui.fill(gr, 0, top, w, top + px, BORDER);
		Ui.fill(gr, 0, rowTop, w, rowTop + px, DIVIDER);

		// tab bar: shrunk as a whole (not below half) until the tabs and buttons fit
		String[] btn = new String[BAR_BUTTONS.length];
		float need = 10.0f;
		for (Tab t : tabs) {
			need += Ui.textW(t.name().toUpperCase(Locale.ROOT)) + 18.0f;
		}
		for (int i = 0; i < btn.length; i++) {
			btn[i] = i == 3 ? BAR_BUTTONS[i] + "  " + Photomode.cleanKeyName().toUpperCase(Locale.ROOT)
					: i == 2 ? BAR_BUTTONS[i] + "  " + Photomode.helpKeyName() : BAR_BUTTONS[i];
			need += Ui.textW(btn[i]) + 14.0f;
		}
		float bk = need > w ? Math.max(0.5f, w / need) : 1.0f;
		float fs = Ui.TEXT * bk;
		float ty = top + 1.0f + (Ui.TEXT - fs) * 0.5f;
		float tx = 10.0f * bk;
		boolean inBar = my >= top && my < rowTop;
		for (int i = 0; i < tabs.length; i++) {
			String name = tabs[i].name().toUpperCase(Locale.ROOT);
			float tw = Ui.textW(name, fs);
			boolean hot = i == activeTab;
			boolean hov = inBar && mx >= tx - 4.0f && mx < tx + tw + 4.0f;
			Ui.text(gr, name, tx, ty, fs, hot ? ACCENT : (hov ? VALUE_COLOR : TAB_DIM), false);
			if (hot) {
				Ui.fill(gr, tx, top + 14.0f, tx + tw, top + 15.0f, ACCENT);
			}
			tabX[i * 2] = tx - 4.0f;
			tabX[i * 2 + 1] = tx + tw + 4.0f;
			tx += tw + 18.0f * bk;
		}
		float bx = w - 10.0f * bk;
		for (int i = 0; i < btn.length; i++) {
			float bw = Ui.textW(btn[i], fs);
			float x0 = bx - bw;
			boolean hot = inBar && mx >= x0 - 4.0f && mx < bx + 4.0f;
			Ui.text(gr, btn[i], x0, ty, fs, hot ? ACCENT : TAB_DIM, false);
			barBtnX[i * 2] = x0 - 4.0f;
			barBtnX[i * 2 + 1] = bx + 4.0f;
			bx = x0 - 14.0f * bk;
		}

		if (!replayFront) {
			String summary = summaryLine();
			Ui.textFit(gr, summary, w / 2.0f, top - 14.0f, Ui.TEXT, w - 12.0f, SUMMARY_COLOR, true);
		}

		boolean overWin = win != null && win.contains(mx, my);
		hoveredCell = overWin || openCell != null && inPopup(mx, my) ? null : cellAt(mx, my);
		Cell[] cs = pageCells();
		int n = cs.length;
		for (int i = 0; i < n; i++) {
			float[] sp = span(i, n);
			float x0 = sp[0];
			float x1 = sp[1];
			float cx = (x0 + x1) / 2.0f;
			Cell c = cs[i];
			boolean hov = c == hoveredCell || i == kbSel;
			boolean isOpen = c == openCell;
			if (hov || isOpen) {
				Ui.fill(gr, x0, rowTop + 1.0f, x1, h, HOVER_FILL);
			}
			if (i > 0 && i != (n + 1) / 2) {
				Ui.fill(gr, x0, rowTop + 6.0f, x0 + px, h - 6.0f, DIVIDER);
			}
			boolean locked = c.locked();
			boolean active = (hov || isOpen) && !locked;
			// spec: a value set by the auto mode is grey with " · A" on the Camera tab
			String shown = locked && isTab("Camera") ? c.value() + " · A" : c.value();
			String value = active && !c.button() ? "< " + shown + " >" : shown;
			Ui.textFit(gr, c.label().toUpperCase(Locale.ROOT), cx, rowTop + 6.0f, Ui.TEXT, x1 - x0 - 8.0f, LABEL_COLOR,
					false);
			Ui.textFit(gr, value, cx, rowTop + 19.0f, Ui.TEXT, x1 - x0 - 8.0f,
					locked ? HINT_COLOR : (active ? ACCENT : VALUE_COLOR), true);
		}

		if (paged()) {
			for (int side = 0; side < 2; side++) {
				float bx0 = side == 0 ? 0.0f : rowRight();
				float bx1 = side == 0 ? PAGE_BLOCK_W : w;
				boolean hot = mx >= bx0 && mx < bx1 && my >= rowTop;
				Ui.fill(gr, bx0, rowTop + 1.0f, bx1, h, hot ? HOVER_FILL : SELECT_FILL);
				float edge = side == 0 ? bx1 - px : bx0;
				Ui.fill(gr, edge, rowTop + 6.0f, edge + px, h - 6.0f, DIVIDER);
				float acx = (bx0 + bx1) / 2.0f;
				Ui.textCentered(gr, side == 0 ? "<" : ">", acx, rowTop + 9.0f, Ui.TEXT, hot ? ACCENT : VALUE_COLOR, false);
				String pg = (Math.min(page, pageCount() - 1) + 1) + "/" + pageCount();
				Ui.textCentered(gr, pg, acx, rowTop + 23.0f, Ui.TEXT, LABEL_COLOR, false);
			}
		}

		// shutter button: dark disc, white ring, white inner disc (not on the Replay tab)
		if (!replayFront) {
			float scx = w / 2.0f, scy = h - ROW_H / 2.0f;
			boolean hot = overShutter(mx, my) && my >= rowTop;
			Ui.disc(gr, scx, scy, 17.0f, 0xE6141414);
			Ui.ring(gr, scx, scy, 16.25f, 1.5f, hot ? ACCENT : 0xFFFFFFFF);
			Ui.disc(gr, scx, scy, hot ? 13.5f : 12.5f, hot ? ACCENT : 0xFFFFFFFF);
		}

		if (win == LIGHT_WIN) {
			win.draw(gr, "LIGHTING", true, Lights.rows(), Lights.footer(),
					View.ok ? SideWindow.DIM : 0xFFF25C5C, mx, my, top);
		} else if (win == STUDIO_WIN) {
			win.draw(gr, Studio.title(), false, Studio.rows(), Studio.footer(), SideWindow.DIM, mx, my, top);
		} else if (win == TIME_WIN) {
			win.draw(gr, "TIME / WEATHER", false, TimeWeather.rows(), "Changes the picture only, not the world",
					SideWindow.DIM, mx, my, top);
		} else if (win == EDITOR_WIN) {
			win.plus = true;
			win.plusEnabled = Editor.maskCount() < Editor.MAX_MASKS;
			win.draw(gr, Editor.title(), false, Editor.rows(), Editor.footer(), SideWindow.DIM, mx, my, top);
			Editor.drawMenu(gr, mx, my);
		} else if (win == CUSTOM_WIN) {
			String title = CustomRecipes.slotName(CustomRecipes.editingSlot(FilterSession.getRecipeIndex()))
					.toUpperCase(Locale.ROOT);
			win.draw(gr, title, false, editorRows(), "Scroll for more  /  Double-click a slider to reset",
					SideWindow.DIM, mx, my, top);
		}

		if (replayFront) {
			TimelineUi.draw(gr, mx, my, top);
		}
		if (openCell != null) {
			drawPopup(gr, top, mx, my);
		}
		Keys.draw(gr, mx, my);
		if (!Keys.isOpen()) {
			TakeNames.draw(gr);
		}
	}

	private void drawPopup(GuiGraphicsExtractor gr, float panelTop, float mx, float my) {
		Cell[] cs = pageCells();
		int idx = -1;
		for (int i = 0; i < cs.length; i++) {
			if (cs[i] == openCell) {
				idx = i;
			}
		}
		if (idx < 0) {
			closePopup();
			return;
		}
		String[] opts = openCell.options();
		int rows = Math.min(opts.length, POPUP_MAX_ROWS);
		openScroll = Mc.clamp(openScroll, 0, Math.max(0, opts.length - rows));
		float ph = rows * POPUP_ITEM_H + 2.0f;
		float[] sp = span(idx, cs.length);
		float pw = Math.max(sp[1] - sp[0], POPUP_MIN_W);
		for (String o : opts) {
			pw = Math.max(pw, Ui.textW(o) + 14.0f);
		}
		float x = Math.max(0.0f, Math.min(sp[0], Ui.w() - pw));
		float y1 = panelTop - 2.0f;
		float y0 = y1 - ph;
		float px = Ui.px();
		Ui.fill(gr, x, y0, x + pw, y1, POPUP_BG);
		Ui.fill(gr, x, y0, x + pw, y0 + px, BORDER);
		Ui.fill(gr, x, y1 - px, x + pw, y1, BORDER);
		for (int r = 0; r < rows; r++) {
			int oi = openScroll + r;
			float iy = y0 + 1.0f + r * POPUP_ITEM_H;
			boolean cur = oi == openCell.index();
			boolean hov = (mx >= x && mx < x + pw && my >= iy && my < iy + POPUP_ITEM_H) || oi == openHover;
			if (hov) {
				Ui.fill(gr, x, iy, x + pw, iy + POPUP_ITEM_H, HOVER_FILL);
			} else if (cur) {
				Ui.fill(gr, x, iy, x + pw, iy + POPUP_ITEM_H, SELECT_FILL);
			}
			Ui.text(gr, opts[oi], x + 6.0f, iy - 0.5f, Ui.TEXT, cur ? ACCENT : VALUE_COLOR, false);
		}
		if (openScroll > 0) {
			Ui.fill(gr, x + pw - 4.0f, y0 + 2.0f, x + pw - 2.0f, y0 + 4.0f, VALUE_COLOR);
		}
		if (openScroll + rows < opts.length) {
			Ui.fill(gr, x + pw - 4.0f, y1 - 4.0f, x + pw - 2.0f, y1 - 2.0f, VALUE_COLOR);
		}
		popupBounds[0] = x;
		popupBounds[1] = y0;
		popupBounds[2] = x + pw;
		popupBounds[3] = y1;
	}

	/** Spec 4 (CameraUi.cpp 3871-3884): mode, f, shutter, ISO, K, aspect, photo size (the real size). */
	public static String summaryLine() {
		String mode = FilterSession.shootModeIndex() == 3 ? "" : FilterSession.shootModeLabel() + "  ·  ";
		int wbK = FilterSession.getWhiteBalanceKelvin();
		int[] real = PhotoCapture.realSize();
		return mode + FilterSession.APERTURE_OPTIONS[FilterSession.apertureIndex()] + " · " + FilterSession.getShutterLabel()
				+ " · ISO " + FilterSession.isoNumber() + (wbK == 5500 ? "" : " · " + wbK + "K") + "  ·  "
				+ Framing.aspect().label() + " · " + real[0] + "x" + real[1];
	}

	private static void commitEdits() {
		Lights.commit();
		Studio.commit();
	}

	// ------------------------------------------------------------------ mouse

	//? if >=1.21.9 {
	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
	//?} else {
	/*@Override
	public boolean mouseClicked(double mouseX, double mouseY, int button) {
		boolean[] dc = new boolean[1];
		MouseButtonEvent event = Input.press(this, mouseX, mouseY, button, dc);
		boolean doubleClick = dc[0];
	*///?}
		Ui.measure();
		float mx = Ui.fromGui(event.x());
		float my = Ui.fromGui(event.y());
		shift = shiftKey || event.hasShiftDown();
		shiftHeld = shift;
		float top = Ui.h() - panelH();
		boolean left = Input.button(event) == 0;
		boolean mid = Input.button(event) == 2;
		FreeCam.menuLeftHeld |= left;
		Studio.stopNaming();
		SideWindow win = sideWindow();

		if (Keys.isOpen()) {
			Keys.click(mx, my, Input.button(event));
			return true;
		}
		if (TakeNames.open() && Input.button(event) != 1) {   // the right button still looks around
			return true;
		}
		if (replayFront && TimelineUi.mouseClicked(mx, my, Input.button(event), doubleClick)) {
			FreeCam.menuLeftHeld = false;
			return true;
		}
		if (win == EDITOR_WIN && Editor.menuOpen()) {
			if (Editor.menuClick(mx, my)) {
				EDITOR_WIN.toTop();   // a new mask's own settings are the first rows
				return true;
			}
			if (left) {
				return true;
			}
		}
		if (Input.button(event) == 1) {
			Editor.release();
			closePopup();          // right click closes a list; held, it looks around (mouseDragged)
			if (win != null) {
				win.closeLists();
			}
			return true;
		}
		Cell wasOpen = openCell;
		if (openCell != null) {
			if (inPopup(mx, my)) {
				if (left) {
					int oi = openScroll + (int) ((my - popupBounds[1] - 1.0f) / POPUP_ITEM_H);
					if (oi >= 0 && oi < openCell.options().length) {
						openCell.select(oi);
						commitEdits();
					}
				}
				closePopup();
				return true;
			}
			closePopup();
		}

		if (win != null) {
			int res = win.click(mx, my, Input.button(event), shift);
			if (res == 2) {
				setTab(0);
				return true;
			}
			if (res == 3) {
				float[] at = win.plusBox();
				Editor.openMenu(at[0], at[1]);
				return true;
			}
			if (res == 1) {
				if (!win.busy()) {
					commitEdits();
				}
				return true;
			}
		}

		if (mid) {
			Cell hit = cellAt(mx, my);
			if (hit != null) {
				hit.reset();
				commitEdits();
				PanelSounds.resetClick();
			}
			return true;
		}

		if (my >= top && my < top + TABBAR_H) {
			if (left) {
				for (int i = 0; i < BAR_BUTTONS.length; i++) {
					if (mx >= barBtnX[i * 2] && mx < barBtnX[i * 2 + 1]) {
						barButton(i);
						return true;
					}
				}
				for (int i = 0; i < tabs.length; i++) {
					if (mx >= tabX[i * 2] && mx < tabX[i * 2 + 1]) {
						setTab(i);
						break;
					}
				}
			}
			return true;
		}

		if (left && paged() && my >= top + TABBAR_H && (mx >= rowRight() || mx < rowLeft())) {
			int d = mx < rowLeft() ? -1 : 1;
			page = (Math.min(page, pageCount() - 1) + d + pageCount()) % pageCount();
			kbSel = -1;
			return true;
		}

		if (left && my >= top + TABBAR_H && overShutter(mx, my)) {
			PhotoCapture.request();
			return true;
		}
		Cell hit = cellAt(mx, my);
		if (hit != null) {
			if (left && !hit.locked()) {
				pressCell(hit, wasOpen);
			}
			return true;
		}

		if (left && my < top) {
			if (isTab("Lights")) {
				Lights.press(mx, my);   // pick / drag a light; empty space deselects (never the focus)
				leftHeldOnPicture = true;
			} else if (isTab("Studio")) {
				Studio.press(mx, my);   // pick / drag a character or a joint
			} else if (isTab("Editor")) {
				Editor.press(mx, my);   // every click on the picture is the Editor's (it never sets the focus)
			} else {
				FilterSession.setFocus(mx / Ui.w(), 1.0f - my / Ui.h());
			}
			return true;
		}
		//? if >=1.21.9 {
		return super.mouseClicked(event, doubleClick);
		//?} else
		/*return super.mouseClicked(event.x(), event.y(), event.button());*/
	}

	private void pressCell(Cell hit, Cell wasOpen) {
		if (hit.button()) {
			hit.press();
			PanelSounds.dialTick(0.5f);
		} else if (hit.options().length == 2) {
			hit.step(hit.index() == 0 ? 1 : -1);   // a 2-option cell flips
			PanelSounds.dialTick(0.5f);
		} else if (hit != wasOpen && hit.options().length > 2) {
			openPopup(hit);
		}
		commitEdits();
	}

	//? if >=1.21.9 {
	@Override
	public boolean mouseReleased(MouseButtonEvent event) {
	//?} else {
	/*@Override
	public boolean mouseReleased(double mouseX, double mouseY, int button) {
		MouseButtonEvent event = Input.button(mouseX, mouseY, button);
	*///?}
		if (replayFront && TimelineUi.mouseReleased()) {
			FreeCam.menuLeftHeld = false;
			return true;
		}
		if (Input.button(event) == 0) {
			SideWindow win = sideWindow();
			if (win != null && win.release()) {
				commitEdits();
			}
			LIGHT_WIN.release();
			EDITOR_WIN.release();
			CUSTOM_WIN.release();
			Editor.release();
			FreeCam.menuLeftHeld = false;
			STUDIO_WIN.release();
			TIME_WIN.release();
			Lights.release();
			Studio.release();
			leftHeldOnPicture = false;
		}
		//? if >=1.21.9 {
		return super.mouseReleased(event);
		//?} else
		/*return super.mouseReleased(event.x(), event.y(), event.button());*/
	}

	//? if >=1.21.9 {
	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
	//?} else {
	/*@Override
	public boolean mouseDragged(double mouseX, double mouseY, int button, double dx, double dy) {
		MouseButtonEvent event = Input.button(mouseX, mouseY, button);
	*///?}
		shift = shiftKey || event.hasShiftDown();
		shiftHeld = shift;
		if (Input.button(event) == 1 && FreeCam.floating()) {
			// Holding the right button looks around with the menu open.
			double scale = Minecraft.getInstance().getWindow().getGuiScale();
			double f = Mc.sensitivity() * 0.6 + 0.2;
			double k = f * f * f * 8.0;       // the game's own mouse-to-turn factor
			FreeCam.look(dx * scale * k, dy * scale * k);
			return true;
		}
		if (Input.button(event) == 0) {
			Ui.measure();
			float mx = Ui.fromGui(event.x());
			float my = Ui.fromGui(event.y());
			if (replayFront && TimelineUi.mouseDragged(mx, my)) {
				return true;
			}
			SideWindow win = sideWindow();
			if (win != null && win.busy()) {
				win.drag(mx, my, shift);
				return true;
			}
			if (Lights.dragging()) {
				Lights.drag(mx, my, shift);
				return true;
			}
			if (Studio.dragging()) {
				Studio.drag(mx, my, shift, ctrl || event.hasControlDown());
				return true;
			}
			if (Editor.dragging()) {
				Editor.drag(mx, my);
				return true;
			}
		}
		//? if >=1.21.9 {
		return super.mouseDragged(event, dx, dy);
		//?} else
		/*return super.mouseDragged(event.x(), event.y(), event.button(), dx, dy);*/
	}

	@Override
	//? if >=1.20.2 {
	public boolean mouseScrolled(double gx, double gy, double sx, double sy) {
	//?} else {
	/*public boolean mouseScrolled(double gx, double gy, double sy) {
		double sx = 0;
	*///?}
		if (sy == 0) {
			return false;
		}
		Ui.measure();
		float mx = Ui.fromGui(gx);
		float my = Ui.fromGui(gy);
		int dir = sy > 0 ? 1 : -1;
		if (Keys.isOpen()) {
			return true;
		}
		if (FreeCam.modifierWheel(sy, false)) {
			return true;   // Alt + wheel: flight speed, also with the menu open
		}
		if (replayFront && TimelineUi.mouseScrolled(mx, my, sy)) {
			return true;
		}
		if (openCell != null && inPopup(mx, my)) {
			openScroll -= dir;
			return true;
		}
		if (leftHeldOnPicture && Lights.wheelWhileHeld(dir, shift)) {
			return true;
		}
		if (Gizmo.wheel(dir, shift)) {
			return true;
		}
		SideWindow win = sideWindow();
		if (win != null && win.wheel(mx, my, dir, shift)) {
			commitEdits();
			return true;
		}
		Cell c = cellAt(mx, my);
		if (c == null) {
			if (my < Ui.h() - panelH() && !FreeCam.modifierWheel(sy)) {
				FilterSession.adjustZoom(sy);
			}
			return true;
		}
		if (c.button() || c.locked()) {
			return true;
		}
		c.step(dir);
		commitEdits();
		PanelSounds.dialTick(dir > 0 ? 0.72f : 0.28f);
		return true;
	}

	private void barButton(int i) {
		PanelSounds.resetClick();
		switch (i) {
			case 0 -> {
				FilterSession.resetAll();
				Toast.show("All settings reset");
			}
			case 1 -> {
				if (isTab("Editor")) {   // these two have their rows in the side window, not in cells
					Editor.resetAll();
				} else if (isTab("Time / Weather")) {
					TimeWeather.resetPage();
				}
				for (Cell c : pageCells()) {
					if (!c.button()) {
						c.reset();
					}
				}
				commitEdits();
				Toast.show(tabs[activeTab].name() + " reset");
			}
			case 2 -> Keys.setOpen(true);
			default -> Photomode.setCleanView(true);
		}
	}

	// ------------------------------------------------------------------ keys

	//? if >=1.21.9 {
	@Override
	public boolean keyReleased(KeyEvent event) {
	//?} else {
	/*@Override
	public boolean keyReleased(int keyCode, int scanCode, int modifiers) {
		KeyEvent event = new KeyEvent(keyCode, scanCode, modifiers);
	*///?}
		if (Input.key(event) == GLFW.GLFW_KEY_LEFT_SHIFT || Input.key(event) == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			shift = false;
			shiftKey = false;
			shiftHeld = false;
		}
		if (Input.key(event) == GLFW.GLFW_KEY_LEFT_CONTROL || Input.key(event) == GLFW.GLFW_KEY_RIGHT_CONTROL) {
			ctrl = false;
		}
		//? if >=1.21.9 {
		return super.keyReleased(event);
		//?} else
		/*return super.keyReleased(event.key(), event.scancode(), event.modifiers());*/
	}

	//? if >=1.21.9 {
	@Override
	public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
	//?} else {
	/*@Override
	public boolean charTyped(char chr, int modifiers) {
		CharacterEvent event = new CharacterEvent(chr);
	*///?}
		if (TakeNames.open() && !Keys.isOpen()) {
			TakeNames.type(event.codepoint());
			return true;
		}
		if (openCell == null && !Keys.isOpen() && SideWindow.typingInList()) {
			SideWindow.typingWindow().listChar(event.codepoint());
			return true;
		}
		if (sideWindow() == STUDIO_WIN && openCell == null && !Keys.isOpen() && Studio.naming()) {
			Studio.nameChar(event.codepoint());
			return true;
		}
		//? if >=1.21.9 {
		return super.charTyped(event);
		//?} else
		/*return super.charTyped((char) event.codepoint(), 0);*/
	}

	//? if >=1.21.9 {
	@Override
	public boolean keyPressed(KeyEvent event) {
	//?} else {
	/*@Override
	public boolean keyPressed(int keyCode, int scanCode, int modifiers) {
		KeyEvent event = new KeyEvent(keyCode, scanCode, modifiers);
	*///?}
		int key = Input.key(event);
		if (key == GLFW.GLFW_KEY_LEFT_SHIFT || key == GLFW.GLFW_KEY_RIGHT_SHIFT) {
			shift = true;
			shiftKey = true;
			shiftHeld = true;
		}
		if (key == GLFW.GLFW_KEY_LEFT_CONTROL || key == GLFW.GLFW_KEY_RIGHT_CONTROL) {
			ctrl = true;
		}
		SideWindow win = sideWindow();
		if (Keys.isOpen()) {
			Keys.key(event);
			return true;
		}
		if (TakeNames.open()) {
			TakeNames.key(event);
			return true;
		}
		if (openCell == null && SideWindow.typingInList()) {
			SideWindow.typingWindow().listKey(event.isEscape(), key == GLFW.GLFW_KEY_BACKSPACE,
					key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER);
			return true;
		}
		if (win == STUDIO_WIN && openCell == null && Studio.naming()) {
			Studio.nameKey(event);
			return true;
		}
		if (replayFront && openCell == null && TimelineUi.keyPressed(key, ctrl || event.hasControlDown())) {
			return true;
		}
		if (win == TIME_WIN && openCell == null) {
			var mc = Minecraft.getInstance();
			Ui.measure();
			float pmx = Ui.fromGui(Mc.mouseX() * mc.getWindow().getGuiScaledWidth() / Math.max(1, mc.getWindow().getScreenWidth()));
			float pmy = Ui.fromGui(Mc.mouseY() * mc.getWindow().getGuiScaledHeight() / Math.max(1, mc.getWindow().getScreenHeight()));
			if (TimeWeather.typeKey(key, shift || event.hasShiftDown(), "DAY TIME".equals(TIME_WIN.rowUnder(pmx, pmy)))) {
				return true;
			}
		}
		if (openCell != null) {
			if (event.isEscape()) {
				closePopup();
				return true;
			}
			int n = openCell.options().length;
			if (event.isUp() || event.isDown()) {
				openHover = Mc.clamp(openHover + (event.isUp() ? -1 : 1), 0, n - 1);
				int rows = Math.min(n, POPUP_MAX_ROWS);
				openScroll = Mc.clamp(openScroll, openHover - rows + 1, openHover);
				return true;
			}
			if (event.isConfirmation()) {
				openCell.select(openHover);
				commitEdits();
				closePopup();
				return true;
			}
			return true; // swallow everything else while the list is up
		}
		if (event.isEscape() && (Gizmo.cancel() || Studio.cancelDrag())) {
			return true;
		}
		if (event.isEscape() && win != null && win.listOpen()) {
			win.closeLists();
			return true;
		}
		KeyMapping open = Photomode.panelKey();
		if (open != null && Input.matches(open, event)) {
			this.onClose();
			return true;
		}
		if (Photomode.zoomKey(event)) {
			return true;
		}
		if (key == GLFW.GLFW_KEY_PAGE_UP || key == GLFW.GLFW_KEY_PAGE_DOWN) {
			setTab((activeTab + (key == GLFW.GLFW_KEY_PAGE_UP ? -1 : 1) + tabs.length) % tabs.length);
			return true;
		}
		boolean arrow = event.isUp() || event.isDown() || event.isLeft() || event.isRight() || event.isConfirmation();
		if (arrow && win != null) {
			win.key(event.isUp() ? 0 : event.isDown() ? 1 : event.isLeft() ? 2 : event.isRight() ? 3 : 4);
			commitEdits();
			return true;
		}
		if (arrow) {
			stripKey(event);
			return true;
		}
		if (isTab("Lights")) {
			if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
				Lights.deleteSelected();
				return true;
			}
			if ((ctrl || event.hasControlDown()) && (key == GLFW.GLFW_KEY_Z || key == GLFW.GLFW_KEY_Y)) {
				Lights.undo(key == GLFW.GLFW_KEY_Y);
				return true;
			}
		}
		if (isTab("Studio")) {
			if (key == GLFW.GLFW_KEY_DELETE || key == GLFW.GLFW_KEY_BACKSPACE) {
				Studio.deleteKey();
				return true;
			}
			if ((ctrl || event.hasControlDown()) && (key == GLFW.GLFW_KEY_Z || key == GLFW.GLFW_KEY_Y)) {
				Studio.undo(key == GLFW.GLFW_KEY_Y);
				return true;
			}
			if (!ctrl && (key == GLFW.GLFW_KEY_G || key == GLFW.GLFW_KEY_R || key == GLFW.GLFW_KEY_H)
					&& Studio.key((char) ('A' + key - GLFW.GLFW_KEY_A))) {
				return true;
			}
		}
		if (Photomode.menuKey(event)) {
			return true;
		}
		//? if >=1.21.9 {
		return super.keyPressed(event);
		//?} else
		/*return super.keyPressed(event.key(), event.scancode(), event.modifiers());*/
	}

	/** Shift belongs to the menu here (turn a character, raise a light, fine steps in a side window): pressed a moment
	 *  before the mouse button it made the camera sink. */
	boolean shiftIsModifier() {
		if (isTab("Studio") || isTab("Lights")) {
			return true;
		}
		SideWindow win = sideWindow();
		if (win == null) {
			return false;
		}
		var w = Minecraft.getInstance().getWindow();
		return win.contains(Ui.fromGui(Mc.mouseX() * w.getGuiScaledWidth() / Math.max(1, w.getScreenWidth())),
				Ui.fromGui(Mc.mouseY() * w.getGuiScaledHeight() / Math.max(1, w.getScreenHeight())));
	}

	/** Left / Right pick a cell (past the end: next page), Up / Down step it, Enter presses / flips / opens. */
	private void stripKey(KeyEvent event) {
		Cell[] cs = pageCells();
		if (cs.length == 0) {
			return;
		}
		if (kbSel < 0) {
			kbSel = 0;
			for (int i = 0; i < cs.length; i++) {
				if (cs[i] == hoveredCell) {
					kbSel = i;
				}
			}
			if (event.isLeft() || event.isRight()) {
				return;
			}
		}
		if (event.isLeft() || event.isRight()) {
			int d = event.isRight() ? 1 : -1;
			int k = kbSel + d;
			if (k < 0 || k >= cs.length) {
				if (paged()) {
					page = (Math.min(page, pageCount() - 1) + d + pageCount()) % pageCount();
				}
				k = d > 0 ? 0 : pageCells().length - 1;
			}
			kbSel = k;
			return;
		}
		Cell c = cs[Math.min(kbSel, cs.length - 1)];
		if (c.locked()) {
			return;
		}
		if (event.isConfirmation()) {
			pressCell(c, null);
		} else if (!c.button()) {
			c.step(event.isUp() ? 1 : -1);
			commitEdits();
			PanelSounds.dialTick(event.isUp() ? 0.72f : 0.28f);
		}
	}
}
