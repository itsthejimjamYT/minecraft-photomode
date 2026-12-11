package com.itsthejimjam.photomode;

import java.util.Locale;
import java.util.function.IntConsumer;
import java.util.function.IntSupplier;
import java.util.function.Supplier;

import net.minecraft.client.KeyMapping;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Mth;

/**
 * The cinematic filter's settings panel. Opened with its keybind while playing; it sits
 * along the bottom of the screen (no dimming — you keep watching the shot) with a row of
 * tabs and, under it, the controls for the active tab.
 *
 * <p>Scroll the control under the pointer to change it; left-click a control with a long
 * option set to pop the full list; middle-click resets that one setting. Click a tab to
 * switch, {@code Esc} or the keybind closes. Same layout and feel as Realistic Digital
 * Camera's photo panel, minus the parts that need a capture pipeline.
 */
public final class SettingsPanelScreen extends Screen {

	/** One adjustable setting, backed by a list of options. */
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
	}

	private record Tab(String name, Cell[] cells) {
	}

	private static final int TABBAR_H = 16;
	private static final int ROW_H = 46;
	private static final int PANEL_H = TABBAR_H + ROW_H;

	private static final int POPUP_ITEM_H = 12;
	private static final int POPUP_MAX_ROWS = 10;
	private static final int POPUP_MIN_W = 84;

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

	private static final int PER_PAGE = 8;          // Zelda: PER_PAGE
	private static final int PAGE_BLOCK_W = 28;
	private static final int SHUTTER_GAP = 30;      // each side of the centre
	private static final String[] BAR_BUTTONS = {"RESET ALL", "RESET PAGE", "HIDE PHOTOMODE"};

	/** Remembered across opens. */
	private static int activeTab = 0;
	/** No persistent "current control" — settings change only by hovering + scrolling.
	 *  Kept only so the draw code has a never-matching index (-1). */
	private static final int selected = -1;

	private final Tab[] tabs = buildTabs();

	private static final int MOD_PER_PAGE = PER_PAGE;
	/** Which page of the (long) Mod Settings tab is showing. Remembered across opens. */
	private static int modPage = 0;

	private static Tab[] buildTabs() {
		return new Tab[] {
				new Tab("Camera", new Cell[] {
						listCell("Shooting Mode", FilterSession.SHOOT_MODE_OPTIONS,
								FilterSession::shootModeIndex, FilterSession::setShootModeIndex,
								FilterSession::stepShootMode, FilterSession::resetShootMode),
						listCell("Focal Length", FilterSession.FOCAL_OPTIONS,
								FilterSession::focalIndex, FilterSession::setFocalIndex,
								FilterSession::stepFocal, FilterSession::resetFocal),
						listCell("Aperture", FilterSession.APERTURE_OPTIONS,
								FilterSession::apertureIndex, FilterSession::setApertureIndex,
								FilterSession::stepAperture, FilterSession::resetAperture),
						listCell("Shutter Speed", FilterSession.SHUTTER_OPTIONS,
								FilterSession::shutterCellIndex, FilterSession::setShutterIndex,
								FilterSession::stepShutter, FilterSession::resetShutter),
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
						listCell("Depth of Field", FilterSession.TOGGLE,
								FilterSession::dofIndex, FilterSession::setDofIndex,
								FilterSession::stepDof, FilterSession::resetDof),
						listCell("Camera Range", FreeCam.RANGE_OPTIONS,
								FreeCam::rangeIndex, FreeCam::setRangeIndex,
								FreeCam::stepRange, FreeCam::resetRange),
						hiddenUnless(FreeCam::canFreeze, listCell("Freeze When Opened", FilterSession.TOGGLE,
								FilterSession::freezeOpenIndex, FilterSession::setFreezeOpenIndex,
								FilterSession::stepFreezeOpen, FilterSession::resetFreezeOpen)),
				}),
				new Tab("Recipes", new Cell[] {
						listCell("Recipe", FilmParams.RECIPE_NAMES,
								FilterSession::getRecipeIndex, FilterSession::setRecipeIndex,
								FilterSession::stepRecipe, FilterSession::resetRecipe),
						listCell("Strength", FilterSession.STRENGTH_OPTIONS,
								FilterSession::strengthIndex, FilterSession::setStrengthIndex,
								FilterSession::stepRecipeStrength, FilterSession::resetRecipeStrength),
				}),
				new Tab("Shot", new Cell[] {
						cell("Photo Size", Framing::tierLabel, Framing.TIER_OPTIONS,
								Framing::getTierIndex, Framing::setTierIndex,
								Framing::stepTier, Framing::resetTier),
						listCell("Supersample", Framing.SS_OPTIONS,
								Framing::getSsIndex, Framing::setSsIndex,
								Framing::stepSupersample, Framing::resetSupersample),
						listCell("Aspect", Framing.ASPECT_OPTIONS,
								Framing::getAspectIndex, Framing::setAspectIndex,
								Framing::stepAspect, Framing::resetAspect),
				}),
				new Tab("Lights", lightCells(true)),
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
						listCell("Metering", FilterSession.METERING_OPTIONS,
								FilterSession::meteringIndex, FilterSession::setMeteringIndex,
								FilterSession::stepMetering, FilterSession::resetMetering),
						listCell("Overlay", FilterSession.HUD_ANCHORS,
								FilterSession::hudAnchorIndex, FilterSession::setHudAnchorIndex,
								FilterSession::stepHudAnchor, FilterSession::resetHudAnchor),
						listCell("Opacity", FilterSession.HUD_OPACITY,
								FilterSession::hudOpacityIndex, FilterSession::setHudOpacityIndex,
								FilterSession::stepHudOpacity, FilterSession::resetHudOpacity),
				}),
				new Tab("Advanced Settings", new Cell[] {
						listCell("Clip Warning", FilterSession.TOGGLE,
								FilterSession::clipWarningIndex, FilterSession::setClipWarningIndex,
								FilterSession::stepClipWarning, FilterSession::resetClipWarning),
						listCell("Focus Peaking", FilterSession.TOGGLE,
								FilterSession::peakingIndex, FilterSession::setPeakingIndex,
								FilterSession::stepPeaking, FilterSession::resetPeaking),
						listCell("Polarizer", FilterSession.PERCENT_OPTIONS,
								FilterSession::polarizerIndex, FilterSession::setPolarizerIndex,
								FilterSession::stepPolarizer, FilterSession::resetPolarizer),
						listCell("Mist", FilterSession.PERCENT_OPTIONS,
								FilterSession::mistIndex, FilterSession::setMistIndex,
								FilterSession::stepMist, FilterSession::resetMist),

						knobCell("Blur", JbsConfig.BLUR_INTENSITY),
						knobCell("Blur Radius", JbsConfig.BLUR_RADIUS),
						knobCell("BG Blur", JbsConfig.BACKGROUND_BLUR),
						knobCell("Focus Soft", JbsConfig.FOCUS_SOFTNESS),
						knobCell("HL Bloom", JbsConfig.HIGHLIGHT_BLOOM),
						knobCell("HL Thresh", JbsConfig.HIGHLIGHT_THRESHOLD),
						knobCell("Blur Onset", JbsConfig.BLUR_ONSET),
						knobCell("Grain", JbsConfig.GRAIN_AMOUNT),
						knobCell("Grain Size", JbsConfig.GRAIN_SIZE),
						listCell("Grain ISO", JbsConfig.GRAIN_ISO_OPTIONS,
								JbsConfig::grainOnsetIsoIndex, JbsConfig::setGrainOnsetIsoIndex,
								JbsConfig::stepGrainOnsetIso, JbsConfig::resetGrainOnsetIso),
						knobCell("Max Zoom", JbsConfig.MAX_ZOOM),
						knobCell("Wide FOV", JbsConfig.WIDEST_FOV),
						knobCell("Base FOV", JbsConfig.BASE_FOV),
					knobCell("Star Trails", JbsConfig.STAR_TRAILS),
				}),
		};
	}

	/** The Lights tab's cells; a point light has no cone, so that cell is left out then. */
	private static final Cell[] LIGHT_CELLS = {
			listCell("Light", Lights.SLOT_OPTIONS,
					Lights::selectedIndex, Lights::setSelectedIndex,
					Lights::stepSelected, Lights::resetSelected),
			listCell("State", FilterSession.TOGGLE,
					Lights::onIndex, Lights::setOnIndex, Lights::stepOn, Lights::resetOn),
			cell("Move To", Lights::moveToValue, Lights.MOVE_TO_OPTIONS,
					Lights::moveToIndex, Lights::moveTo, Lights::stepMoveTo, Lights::resetMoveTo),
			nudgeCell("Sideways", 0),
			nudgeCell("Up / Down", 1),
			nudgeCell("Near / Far", 2),
			listCell("Brightness", Lights.BRIGHTNESS_OPTIONS,
					Lights::brightnessIndex, Lights::setBrightnessIndex,
					Lights::stepBrightness, Lights::resetBrightness),
			listCell("Range", Lights.RANGE_OPTIONS,
					Lights::rangeIndex, Lights::setRangeIndex, Lights::stepRange, Lights::resetRange),
			listCell("Colour", Lights.HUE_OPTIONS,
					Lights::hueIndex, Lights::setHueIndex, Lights::stepHue, Lights::resetHue),
			listCell("Colour Amount", Lights.SATURATION_OPTIONS,
					Lights::saturationIndex, Lights::setSaturationIndex,
					Lights::stepSaturation, Lights::resetSaturation),
			listCell("Type", Lights.TYPE_OPTIONS,
					Lights::typeIndex, Lights::setTypeIndex, Lights::stepType, Lights::resetType),
			listCell("Shadows", FilterSession.TOGGLE,
					Lights::shadowsIndex, Lights::setShadowsIndex,
					Lights::stepShadows, Lights::resetShadows),
			listCell("Cone", Lights.CONE_OPTIONS,
					Lights::coneIndex, Lights::setConeIndex, Lights::stepCone, Lights::resetCone),
	};

	private static Cell[] lightCells(boolean withCone) {
		return withCone ? LIGHT_CELLS : java.util.Arrays.copyOf(LIGHT_CELLS, LIGHT_CELLS.length - 1);
	}

	private static Cell nudgeCell(String label, int axis) {
		return cell(label, () -> Lights.nudgeValue(axis), Lights.NUDGE_OPTIONS,
				() -> 0, i -> { }, dir -> Lights.nudge(axis, dir), Lights::resetMoveTo);
	}

	/** True while the panel is open on the Lights tab: the light markers show then. */
	public static boolean lightsTabShowing() {
		return Minecraft.getInstance().gui.screen() instanceof SettingsPanelScreen s && s.isTab("Lights");
	}

	/**
	 * The Recipes tab when a Custom slot is selected: the first {@link #SIDEBAR_FIRST}
	 * cells stay in the normal bottom row (Recipe, Strength); the rest are the grade
	 * controls, drawn as a right-edge sidebar so choosing a Custom slot doesn't reshuffle
	 * the whole row.
	 */
	private static final int SIDEBAR_FIRST = 2;

	private final Cell[] recipeEditorCells = {
			listCell("Recipe", FilmParams.RECIPE_NAMES,
					FilterSession::getRecipeIndex, FilterSession::setRecipeIndex,
					FilterSession::stepRecipe, FilterSession::resetRecipe),
			listCell("Strength", FilterSession.STRENGTH_OPTIONS,
					FilterSession::strengthIndex, FilterSession::setStrengthIndex,
					FilterSession::stepRecipeStrength, FilterSession::resetRecipeStrength),
			// --- sidebar: film-recipe controls ---
			listCell("Copy From", CustomRecipes.copyOptions(),
					() -> 0, CustomRecipes::applyCopyFrom,
					dir -> { }, CustomRecipes::resetActiveSlot),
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

	private static final int SIDEBAR_W = 156;
	private static final int SIDEBAR_ROW_H = 13;
	private static final int SIDEBAR_HEAD_H = 15;
	private static final int SIDEBAR_PAD = 6;
	private static final String SB_RESET_LABEL = "RESET";

	/** "RESET" button bounds in the sidebar header — set by {@link #drawSidebar}. */
	private int sbResetX0;
	private int sbResetX1 = -1;
	private int sbHeadY0;
	private int sbHeadY1 = -1;

	private Cell hoveredCell = null;
	private final int[] tabX = new int[tabs.length * 2];
	private int resetBtnX0 = 0;
	private int resetBtnX1 = -1;

	/** Open pick-a-value list, or null. */
	private Cell openCell = null;
	private int openHover = 0;
	private int openScroll = 0;
	private final int[] popupBounds = new int[4];
	private int lastMouseX = -1;
	private int lastMouseY = -1;

	public SettingsPanelScreen() {
		super(Component.literal("Cinematic Filter Settings"));
		activeTab = Math.min(activeTab, tabs.length - 1);
	}

	// ------------------------------------------------------------------ for the background test

	/** GUI-pixel centre of a tab title, the shutter button ("@shutter"), or a cell of the page showing. */
	public static double[] testPoint(String name) {
		if (!(Minecraft.getInstance().gui.screen() instanceof SettingsPanelScreen sc)) {
			return null;
		}
		int top = sc.height - PANEL_H;
		if (name.equals("@shutter")) {
			return new double[] {sc.width / 2.0, sc.height - ROW_H / 2.0};
		}
		for (int i = 0; i < sc.tabs.length; i++) {
			if (sc.tabs[i].name().equalsIgnoreCase(name)) {
				return new double[] {(sc.tabX[i * 2] + sc.tabX[i * 2 + 1]) / 2.0, top + 8};
			}
		}
		Cell[] cs = sc.currentCells();
		int rn = sc.rowCellCount();
		for (int i = 0; i < rn; i++) {
			if (cs[i].label().equalsIgnoreCase(name)) {
				int[] sp = sc.span(i, rn);
				return new double[] {(sp[0] + sp[1]) / 2.0, sc.height - 20};
			}
		}
		return null;
	}

	public static String testTabName() {
		return Minecraft.getInstance().gui.screen() instanceof SettingsPanelScreen sc ? sc.tabs[activeTab].name() : "";
	}

	public static boolean isOpen() {
		return Minecraft.getInstance().gui.screen() instanceof SettingsPanelScreen;
	}

	/** {@code {x0, rowsY0, rowCount, bottomY}} for the grade sidebar. */
	private int[] sidebarGeom() {
		int count = currentCells().length - SIDEBAR_FIRST;
		int bottomY = (this.height - PANEL_H) - 4;
		int h = SIDEBAR_HEAD_H + count * SIDEBAR_ROW_H + SIDEBAR_PAD;
		return new int[] {this.width - SIDEBAR_W, bottomY - h + SIDEBAR_HEAD_H, count, bottomY};
	}

	private Cell[] currentCells() {
		if (isRecipeEditor()) {
			return recipeEditorCells;
		}
		Cell[] all = shownCells();
		if (isModSettings()) {
			int start = Math.min(modPage, modPageCount() - 1) * MOD_PER_PAGE;
			return java.util.Arrays.copyOfRange(all, start, Math.min(all.length, start + MOD_PER_PAGE));
		}
		return all;
	}

	/** The active tab's cells minus the hidden ones. */
	private Cell[] shownCells() {
		return java.util.Arrays.stream(allCells()).filter(c -> !c.hidden()).toArray(Cell[]::new);
	}

	/** Every cell of the active tab, before paging. */
	private Cell[] allCells() {
		if (isTab("Lights")) {
			return lightCells(Lights.selectedIsSpot());
		}
		return tabs[activeTab].cells();
	}

	private boolean isTab(String name) {
		return activeTab < tabs.length && tabs[activeTab].name().equals(name);
	}

	/** True when the Recipes tab is showing a Custom slot, so the grade sidebar is up. */
	private boolean isRecipeEditor() {
		return isTab("Recipes")
				&& CustomRecipes.editingSlot(FilterSession.getRecipeIndex()) >= 0;
	}

	/** A long tab shown in pages: Mod Settings and Lights. */
	private boolean isModSettings() {
		return !isRecipeEditor() && shownCells().length > PER_PAGE + 1;
	}

	private int modPageCount() {
		int n = shownCells().length;
		return Math.max(1, (n + MOD_PER_PAGE - 1) / MOD_PER_PAGE);
	}

	/** Right edge of the control row — Mod Settings reserves a strip for the page arrow. */
	private int rowRightEdge() {
		return isModSettings() ? this.width - PAGE_BLOCK_W : this.width;
	}

	private int rowLeftEdge() {
		return isModSettings() ? PAGE_BLOCK_W : 0;
	}

	/** Cell i of n in the row: the first ceil(n / 2) share the space left of the shutter, the
	 *  rest the space right of it (30 px each side of the centre is the shutter's). */
	private int[] span(int i, int n) {
		int half = (n + 1) / 2;
		int l0 = rowLeftEdge(), l1 = this.width / 2 - SHUTTER_GAP;
		int r0 = this.width / 2 + SHUTTER_GAP, r1 = rowRightEdge();
		if (i < half) {
			return new int[] {Math.round(l0 + i * (l1 - l0) / (float) half), Math.round(l0 + (i + 1) * (l1 - l0) / (float) half)};
		}
		int rn = Math.max(1, n - half), j = i - half;
		return new int[] {Math.round(r0 + j * (r1 - r0) / (float) rn), Math.round(r0 + (j + 1) * (r1 - r0) / (float) rn)};
	}

	private boolean overShutter(double mx, double my) {
		double cx = this.width / 2.0, cy = this.height - ROW_H / 2.0;
		return (mx - cx) * (mx - cx) + (my - cy) * (my - cy) <= 17.0 * 17.0;
	}

	/** How many of {@link #currentCells()} sit in the bottom row (the rest are sidebar). */
	private int rowCellCount() {
		return isRecipeEditor() ? SIDEBAR_FIRST : currentCells().length;
	}

	private int visibleRows(Cell c) {
		return Math.min(c.options().length, POPUP_MAX_ROWS);
	}

	private void openPopup(Cell c) {
		openCell = c;
		openHover = Mth.clamp(c.index(), 0, c.options().length - 1);
		int rows = visibleRows(c);
		openScroll = Mth.clamp(openHover - rows / 2, 0, Math.max(0, c.options().length - rows));
	}

	private void closePopup() {
		openCell = null;
	}

	private boolean inPopup(double x, double y) {
		return openCell != null && x >= popupBounds[0] && x < popupBounds[2]
				&& y >= popupBounds[1] && y < popupBounds[3];
	}

	@Override
	public boolean isPauseScreen() {
		return false;
	}

	@Override
	public void onClose() {
		CustomRecipes.save();
		JbsConfig.saveIfDirty();
		super.onClose();
	}

	@Override
	public void extractBackground(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		// Deliberately empty: keep the live scene visible.
	}

	@Override
	public boolean mouseScrolled(double mx, double my, double sx, double sy) {
		if (sy == 0) {
			return false;
		}
		int dir = sy > 0 ? 1 : -1;
		if (openCell != null && inPopup(mx, my)) {
			openScroll -= dir;
			PanelSounds.dialTick(dir > 0 ? 0.72f : 0.28f);
			return true;
		}
		Cell c = cellAt(mx, my);
		if (c == null) {
			if (my < this.height - PANEL_H && !FreeCam.modifierWheel(sy)) {
				FilterSession.adjustZoom(sy);
			}
			return true;
		}
		if (c.button() || cellLocked(c)) {
			return true;
		}
		c.step(dir);
		PanelSounds.dialTick(dir > 0 ? 0.72f : 0.28f); // quiet detent; up ticks higher
		return true;
	}

	@Override
	public boolean keyPressed(KeyEvent event) {
		if (openCell != null) {
			if (event.isEscape()) {
				closePopup();
				return true;
			}
			int n = openCell.options().length;
			if (event.isUp()) {
				openHover = Mth.clamp(openHover - 1, 0, n - 1);
				followHover();
				return true;
			}
			if (event.isDown()) {
				openHover = Mth.clamp(openHover + 1, 0, n - 1);
				followHover();
				return true;
			}
			if (event.isConfirmation()) {
				openCell.select(openHover);
				closePopup();
				return true;
			}
			return true; // swallow everything else while the list is up
		}
		// Pressing the "open panel" key again closes it, like the camera's Tab.
		KeyMapping open = Photomode.panelKey();
		if (open != null && open.matches(event)) {
			this.onClose();
			return true;
		}
		if (event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP || event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_DOWN) {
			int d = event.key() == org.lwjgl.glfw.GLFW.GLFW_KEY_PAGE_UP ? -1 : 1;
			activeTab = (activeTab + d + tabs.length) % tabs.length;
			modPage = 0;
			return true;
		}
		if (Photomode.menuKey(event)) {
			return true;
		}
		return super.keyPressed(event);
	}

	private void followHover() {
		int rows = visibleRows(openCell);
		openScroll = Mth.clamp(openScroll, openHover - rows + 1, openHover);
		openScroll = Mth.clamp(openScroll, 0, Math.max(0, openCell.options().length - rows));
	}

	@Override
	public boolean mouseClicked(MouseButtonEvent event, boolean doubleClick) {
		double mx = event.x();
		double my = event.y();
		int top = this.height - PANEL_H;
		boolean left = event.button() == 0;
		boolean mid = event.button() == 2;

		if (event.button() == 1) {
			closePopup();          // right click closes a list; held, it looks around (mouseDragged)
			return true;
		}
		Cell wasOpen = openCell;
		if (openCell != null) {
			if (inPopup(mx, my)) {
				if (left) {
					int r = (int) ((my - popupBounds[1] - 1) / POPUP_ITEM_H);
					int oi = openScroll + r;
					if (oi >= 0 && oi < openCell.options().length) {
						openCell.select(oi);
					}
				}
				closePopup();
				return true;
			}
			closePopup();
		}

		if (left && isRecipeEditor()
				&& mx >= sbResetX0 && mx < sbResetX1
				&& my >= sbHeadY0 && my < sbHeadY1) {
			CustomRecipes.resetActiveSlot();
			announce(CustomRecipes.slotName(
					CustomRecipes.editingSlot(FilterSession.getRecipeIndex())) + " reset");
			return true;
		}

		if (mid) {
			Cell hit = cellAt(mx, my);
			if (hit != null) {
				hit.reset();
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
			}
			for (int i = 0; i < tabs.length; i++) {
				if (mx >= tabX[i * 2] && mx < tabX[i * 2 + 1]) {
					if (activeTab != i) {
						modPage = 0;
					}
					activeTab = i;
					break;
				}
			}
			return true;
		}

		// Mod Settings page arrow (right strip of the control row).
		if (left && isModSettings() && my >= top + TABBAR_H && (mx >= rowRightEdge() || mx < rowLeftEdge())) {
			int d = mx < rowLeftEdge() ? -1 : 1;
			modPage = (Math.min(modPage, modPageCount() - 1) + d + modPageCount()) % modPageCount();
			closePopup();
			return true;
		}

		if (left && my >= top + TABBAR_H && overShutter(mx, my)) {
			PhotoCapture.request();
			return true;
		}
		Cell hit = cellAt(mx, my);
		if (hit != null && left && !cellLocked(hit)) {
			if (hit.button()) {
				hit.press();
				return true;
			}
			if (hit.options().length == 2) {
				hit.select(1 - hit.index());   // a 2-option cell flips on click
				PanelSounds.dialTick(0.5f);
				return true;
			}
		}
		if (hit != null) {
			// Scroll changes a value; a left click just opens the full list for a long
			// option set (still picked by click or scroll inside it).
			if (left && hit != wasOpen && hit.options().length > 2 && !cellLocked(hit)) {
				openPopup(hit);
			}
			return true;
		}

		if (left && my < top && !isTab("Lights")) {
			// Click the live scene above the panel to set the focus point directly.
			FilterSession.setFocus((float) (mx / this.width), 1.0f - (float) (my / this.height));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	/** Holding the right button looks around with the menu open (Zelda: Photomode.cpp 1598). */
	@Override
	public boolean mouseDragged(MouseButtonEvent event, double dx, double dy) {
		if (event.button() == 1 && FreeCam.floating()) {
			double scale = Minecraft.getInstance().getWindow().getGuiScale();
			double f = Minecraft.getInstance().options.sensitivity().get() * 0.6 + 0.2;
			double k = f * f * f * 8.0;       // the game's own mouse-to-turn factor
			FreeCam.look(dx * scale * k, dy * scale * k);
			return true;
		}
		return super.mouseDragged(event, dx, dy);
	}

	private void barButton(int i) {
		PanelSounds.resetClick();
		switch (i) {
			case 0 -> {
				FilterSession.resetAll();
				Toast.show("All settings reset");
			}
			case 1 -> {
				for (Cell c : currentCells()) {
					c.reset();
				}
				Toast.show(tabs[activeTab].name() + " reset");
			}
			default -> Photomode.setCleanView(true);
		}
	}

	private final int[] barBtnX = new int[BAR_BUTTONS.length * 2];

	private static void disc(GuiGraphicsExtractor graphics, float cx, float cy, float r, int color) {
		for (int y = (int) Math.floor(cy - r); y <= (int) Math.ceil(cy + r); y++) {
			float d = y + 0.5f - cy;
			float h2 = r * r - d * d;
			if (h2 <= 0) {
				continue;
			}
			float hw = (float) Math.sqrt(h2);
			graphics.fill(Math.round(cx - hw), y, Math.round(cx + hw), y + 1, color);
		}
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
		if (PhotoCapture.wantsBigFrame() || Photomode.cleanView()) {
			return;   // never in a photo; hidden in Clean View
		}
		Font font = this.font;
		this.lastMouseX = mouseX;
		this.lastMouseY = mouseY;
		int top = this.height - PANEL_H;
		int rowTop = top + TABBAR_H;

		graphics.fill(0, top, this.width, this.height, BG);
		graphics.fill(0, top, this.width, top + 1, BORDER);
		graphics.fill(0, rowTop, this.width, rowTop + 1, DIVIDER);

		// --- tab bar ---
		int tx = 10;
		for (int i = 0; i < tabs.length; i++) {
			String name = tabs[i].name().toUpperCase(Locale.ROOT);
			int w = font.width(name);
			boolean hot = i == activeTab;
			graphics.text(font, name, tx, top + 5, hot ? ACCENT : TAB_DIM, false);
			if (hot) {
				graphics.fill(tx, top + TABBAR_H - 2, tx + w, top + TABBAR_H - 1, ACCENT);
			}
			tabX[i * 2] = tx - 4;
			tabX[i * 2 + 1] = tx + w + 4;
			tx += w + (this.width < 520 ? 10 : 18);
		}

		// --- bar buttons, right-aligned: RESET ALL, RESET PAGE, HIDE PHOTOMODE <key> (Zelda 4.3) ---
		int bx = this.width - 10;
		for (int i = 0; i < BAR_BUTTONS.length; i++) {
			String bl = i == 2 ? BAR_BUTTONS[i] + "  " + Photomode.cleanKeyName() : BAR_BUTTONS[i];
			int bw = font.width(bl);
			int x0 = bx - bw;
			if (x0 < tx) {            // no room next to the tabs: left out
				barBtnX[i * 2] = 0;
				barBtnX[i * 2 + 1] = -1;
				continue;
			}
			boolean hot = mouseX >= x0 - 4 && mouseX < bx + 4 && mouseY >= top && mouseY < top + TABBAR_H;
			graphics.text(font, bl, x0, top + 5, hot ? ACCENT : TAB_DIM, false);
			barBtnX[i * 2] = x0 - 4;
			barBtnX[i * 2 + 1] = bx + 4;
			bx = x0 - 14;
		}

		// --- at-a-glance settings, on its own line just above the panel ---
		String summary = summaryLine();
		graphics.text(font, summary, (this.width - font.width(summary)) / 2, top - 11, SUMMARY_COLOR, true);

		// --- controls for the active tab ---
		hoveredCell = cellAt(mouseX, mouseY);
		Cell[] cs = currentCells();
		int n = cs.length;
		int sel = Math.min(selected, n - 1);
		int rowN = rowCellCount();
		int rowRight = rowRightEdge();
		for (int i = 0; i < rowN; i++) {
			int[] sp = span(i, rowN);
			int x0 = sp[0];
			int x1 = sp[1];
			int cx = (x0 + x1) / 2;
			Cell c = cs[i];
			boolean hov = c == hoveredCell;
			boolean isSel = i == sel;
			boolean isOpen = c == openCell;

			if (hov || isOpen) {
				graphics.fill(x0, rowTop + 1, x1, this.height, HOVER_FILL);
			} else if (isSel) {
				graphics.fill(x0, rowTop + 1, x1, this.height, SELECT_FILL);
			}
			if (i > 0 && i != (rowN + 1) / 2) {
				graphics.fill(x0, rowTop + 6, x0 + 1, this.height - 6, DIVIDER);
			}

			String label = c.label().toUpperCase(Locale.ROOT);
			boolean locked = cellLocked(c);
			boolean active = (hov || isSel || isOpen) && !locked;
			String value = locked ? c.value() + " · A" : (active && !c.button() ? "‹ " + c.value() + " ›" : c.value());
			fitText(graphics, font, label, cx, rowTop + 9, x1 - x0 - 8, LABEL_COLOR, false);
			fitText(graphics, font, value, cx, rowTop + 22, x1 - x0 - 4,
					locked ? HINT_COLOR : (active ? ACCENT : VALUE_COLOR), true);
		}

		// --- paging: a 28 px block at each end of the row (Zelda 4.3) ---
		if (isModSettings()) {
			for (int side = 0; side < 2; side++) {
				int bx0 = side == 0 ? 0 : rowRight;
				int bx1 = side == 0 ? PAGE_BLOCK_W : this.width;
				boolean aHot = mouseX >= bx0 && mouseX < bx1 && mouseY >= rowTop;
				graphics.fill(bx0, rowTop + 1, bx1, this.height, aHot ? HOVER_FILL : SELECT_FILL);
				int edge = side == 0 ? bx1 - 1 : bx0;
				graphics.fill(edge, rowTop + 6, edge + 1, this.height - 6, DIVIDER);
				int acx = (bx0 + bx1) / 2;
				String arrow = side == 0 ? "<" : ">";
				graphics.text(font, arrow, acx - font.width(arrow) / 2, rowTop + 9, aHot ? ACCENT : VALUE_COLOR, false);
				String pg = (Math.min(modPage, modPageCount() - 1) + 1) + "/" + modPageCount();
				graphics.text(font, pg, acx - font.width(pg) / 2, rowTop + 23, LABEL_COLOR, false);
			}
		}

		// --- shutter button: centre of the control row (Zelda 4.3) ---
		{
			float scx = this.width / 2.0f, scy = this.height - ROW_H / 2.0f;
			boolean sHot = overShutter(mouseX, mouseY);
			disc(graphics, scx, scy, 17.0f, sHot ? ACCENT : 0xFFFFFFFF);
			disc(graphics, scx, scy, 15.5f, 0xE6141414);
			disc(graphics, scx, scy, sHot ? 13.5f : 12.5f, sHot ? ACCENT : 0xFFFFFFFF);
		}

		if (isRecipeEditor()) {
			drawSidebar(graphics, font, cs, sel);
		}

		if (openCell != null) {
			drawPopup(graphics, font, top, mouseX, mouseY);
		}
	}

	private void drawSidebar(GuiGraphicsExtractor graphics, Font font, Cell[] cs, int sel) {
		int[] g = sidebarGeom();
		int x0 = g[0];
		int rowsY0 = g[1];
		int count = g[2];
		int bottomY = g[3];
		int y0 = rowsY0 - SIDEBAR_HEAD_H;

		graphics.fill(x0, y0, this.width, bottomY, POPUP_BG);
		graphics.fill(x0, y0, this.width, y0 + 1, BORDER);
		graphics.fill(x0, bottomY - 1, this.width, bottomY, BORDER);
		graphics.fill(x0, y0, x0 + 1, bottomY, BORDER);

		int slot = CustomRecipes.editingSlot(FilterSession.getRecipeIndex());
		graphics.text(font, CustomRecipes.slotName(slot).toUpperCase(Locale.ROOT),
				x0 + SIDEBAR_PAD, y0 + 5, ACCENT, false);

		int rlw = font.width(SB_RESET_LABEL);
		sbResetX1 = this.width - SIDEBAR_PAD;
		sbResetX0 = sbResetX1 - rlw - 4;
		sbHeadY0 = y0;
		sbHeadY1 = rowsY0;
		boolean resetHot = lastMouseX >= sbResetX0 && lastMouseX < sbResetX1
				&& lastMouseY >= sbHeadY0 && lastMouseY < sbHeadY1;
		graphics.text(font, SB_RESET_LABEL, sbResetX0 + 2, y0 + 5,
				resetHot ? ACCENT : TAB_DIM, false);

		for (int r = 0; r < count; r++) {
			int ci = SIDEBAR_FIRST + r;
			Cell c = cs[ci];
			int ry = rowsY0 + r * SIDEBAR_ROW_H;
			boolean active = c == hoveredCell || ci == sel || c == openCell;
			if (c == hoveredCell || c == openCell) {
				graphics.fill(x0 + 1, ry, this.width, ry + SIDEBAR_ROW_H, HOVER_FILL);
			} else if (ci == sel) {
				graphics.fill(x0 + 1, ry, this.width, ry + SIDEBAR_ROW_H, SELECT_FILL);
			}
			String label = c.label().toUpperCase(Locale.ROOT);
			String value = c.value();
			graphics.text(font, label, x0 + SIDEBAR_PAD, ry + 3, LABEL_COLOR, false);
			graphics.text(font, value, this.width - SIDEBAR_PAD - font.width(value), ry + 3,
					active ? ACCENT : VALUE_COLOR, false);
		}
	}

	/** Sidebar row under the pointer, or null. */
	private Cell sidebarCellAt(double mx, double my) {
		if (!isRecipeEditor()) {
			return null;
		}
		int[] g = sidebarGeom();
		if (mx < g[0] || mx >= this.width || my < g[1] || my >= g[3]) {
			return null;
		}
		int r = (int) Math.floor((my - g[1]) / (double) SIDEBAR_ROW_H);
		if (r < 0 || r >= g[2]) {
			return null;
		}
		return currentCells()[SIDEBAR_FIRST + r];
	}

	private void drawPopup(GuiGraphicsExtractor graphics, Font font, int panelTop, int mouseX, int mouseY) {
		Cell[] cs = currentCells();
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
		openScroll = Mth.clamp(openScroll, 0, Math.max(0, opts.length - rows));
		int ph = rows * POPUP_ITEM_H + 2;

		int pw;
		int px;
		int py0;
		int py1;
		if (isRecipeEditor() && idx >= SIDEBAR_FIRST) {
			// alongside the sidebar row, opening to its left
			int[] g = sidebarGeom();
			int rowY = g[1] + (idx - SIDEBAR_FIRST) * SIDEBAR_ROW_H;
			pw = Math.max(POPUP_MIN_W, SIDEBAR_W - 12);
			px = Math.max(2, this.width - SIDEBAR_W - pw - 2);
			py0 = Mth.clamp(rowY - ph / 2, 2, panelTop - 2 - ph);
			py1 = py0 + ph;
		} else {
			int rn = rowCellCount();
			int rowRight = rowRightEdge();
			int cx0 = Math.round(idx * rowRight / (float) rn);
			int cx1 = Math.round((idx + 1) * rowRight / (float) rn);
			pw = Math.max(cx1 - cx0, POPUP_MIN_W);
			px = Math.min(cx0, this.width - pw);
			py1 = panelTop - 2;
			py0 = py1 - ph;
		}

		graphics.fill(px, py0, px + pw, py1, POPUP_BG);
		graphics.fill(px, py0, px + pw, py0 + 1, BORDER);
		graphics.fill(px, py1 - 1, px + pw, py1, BORDER);

		for (int r = 0; r < rows; r++) {
			int oi = openScroll + r;
			int iy = py0 + 1 + r * POPUP_ITEM_H;
			boolean cur = oi == openCell.index();
			boolean khov = oi == openHover;
			boolean mhov = mouseX >= px && mouseX < px + pw && mouseY >= iy && mouseY < iy + POPUP_ITEM_H;
			if (mhov || khov) {
				graphics.fill(px, iy, px + pw, iy + POPUP_ITEM_H, HOVER_FILL);
			} else if (cur) {
				graphics.fill(px, iy, px + pw, iy + POPUP_ITEM_H, SELECT_FILL);
			}
			graphics.text(font, opts[oi], px + 6, iy + 2, cur ? ACCENT : VALUE_COLOR, false);
		}

		// more-above / more-below ticks
		if (openScroll > 0) {
			graphics.fill(px + pw - 4, py0 + 2, px + pw - 2, py0 + 4, VALUE_COLOR);
		}
		if (openScroll + rows < opts.length) {
			graphics.fill(px + pw - 4, py1 - 4, px + pw - 2, py1 - 2, VALUE_COLOR);
		}

		popupBounds[0] = px;
		popupBounds[1] = py0;
		popupBounds[2] = px + pw;
		popupBounds[3] = py1;
	}

	private void announce(String text) {
		Toast.show(text);
	}

	/** Aperture / Shutter are metering-driven in P/A/S — shown but not adjustable. */
	private boolean cellLocked(Cell c) {
		if (c == null) {
			return false;
		}
		return ("APERTURE".equalsIgnoreCase(c.label()) && FilterSession.autoAperture())
				|| ("SHUTTER SPEED".equalsIgnoreCase(c.label()) && FilterSession.autoShutter());
	}

	private String summaryLine() {
		String mode = FilterSession.shootModeIndex() == 3 ? "" : FilterSession.shootModeLabel() + "  ·  ";
		String ap = FilterSession.APERTURE_OPTIONS[FilterSession.apertureIndex()];
		String sh = FilterSession.getShutterLabel();
		float ev = FilterSession.getExposureComp();
		String evStr = Math.abs(ev) < 0.05f ? "" : String.format(Locale.ROOT, " · %+.1f EV", ev);
		int wbK = FilterSession.getWhiteBalanceKelvin();
		String wbStr = wbK == 5500 ? "" : " · " + wbK + "K";
		String ndStr = FilterSession.filterNdIndex() == 0
				? "" : " · " + FilterSession.FILTER_ND_OPTIONS[FilterSession.filterNdIndex()];
		String recStr = FilterSession.getRecipeIndex() == 0
				? "" : "  ·  " + FilterSession.getRecipeName();
		return String.format(Locale.ROOT, "%s%s · %s · ISO %s · %dmm%s%s%s%s  ·  %s",
				mode, ap, sh, FilterSession.isoDisplay(), FilterSession.focalLengthMm(),
				evStr, wbStr, ndStr, recStr, Framing.tierLabel());
	}

	/** Cell under the given screen coords — grade sidebar first, then the bottom row. */
	private Cell cellAt(double mx, double my) {
		Cell sb = sidebarCellAt(mx, my);
		if (sb != null) {
			return sb;
		}
		int rowTop = this.height - PANEL_H + TABBAR_H;
		int rowRight = rowRightEdge();
		if (my < rowTop || my > this.height || mx < rowLeftEdge() || mx >= rowRight) {
			return null;                       // beyond rowRight is the page-arrow strip
		}
		Cell[] cs = currentCells();
		int rn = rowCellCount();
		for (int i = 0; i < rn; i++) {
			int[] sp = span(i, rn);
			if (mx >= sp[0] && mx < sp[1]) {
				return cs[i];
			}
		}
		return null;                           // the shutter's gap or a page block
	}

	/** Centred text, shrunk to fit its cell (not below 55 %), as the Zelda menu does. */
	private static void fitText(GuiGraphicsExtractor graphics, Font font, String text, int cx, int y,
			int maxW, int color, boolean shadow) {
		int w = font.width(text);
		if (w <= maxW || maxW <= 0) {
			graphics.text(font, text, cx - w / 2, y, color, shadow);
			return;
		}
		float k = Math.max(0.55f, maxW / (float) w);
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(cx, y + font.lineHeight * (1.0f - k) * 0.6f);
		pose.scale(k, k);
		graphics.text(font, text, -w / 2, 0, color, shadow);
		pose.popMatrix();
	}

	private static Cell hiddenUnless(java.util.function.BooleanSupplier shown, Cell c) {
		return new Cell() {
			@Override public String label() { return c.label(); }
			@Override public String value() { return c.value(); }
			@Override public String[] options() { return c.options(); }
			@Override public int index() { return c.index(); }
			@Override public void select(int i) { c.select(i); }
			@Override public void step(int dir) { c.step(dir); }
			@Override public void reset() { c.reset(); }
			@Override public boolean hidden() { return !shown.getAsBoolean(); }
		};
	}

	private static Cell listCell(String label, String[] options, IntSupplier index,
			IntConsumer select, IntConsumer step, Runnable reset) {
		return cell(label, () -> options[Mth.clamp(index.getAsInt(), 0, options.length - 1)],
				options, index, select, step, reset);
	}

	/** A cell backed by a {@link JbsConfig.Knob} (live tuning value). */
	private static Cell knobCell(String label, JbsConfig.Knob k) {
		return listCell(label, k.options, k::index, k::select, k::step, k::reset);
	}

	/** A custom-recipe grade control, backed by a {@link CustomRecipes.Param}. */
	private static Cell paramCell(String label, CustomRecipes.Param p) {
		return listCell(label, p.options(),
				() -> CustomRecipes.paramIndex(p),
				i -> CustomRecipes.setParamIndex(p, i),
				dir -> CustomRecipes.stepParam(p, dir),
				() -> CustomRecipes.resetParam(p));
	}

	private static Cell cell(String label, Supplier<String> value, String[] options,
			IntSupplier index, IntConsumer select, IntConsumer step, Runnable reset) {
		return new Cell() {
			@Override
			public String label() {
				return label;
			}

			@Override
			public String value() {
				return value.get();
			}

			@Override
			public String[] options() {
				return options;
			}

			@Override
			public int index() {
				return Mth.clamp(index.getAsInt(), 0, options.length - 1);
			}

			@Override
			public void select(int i) {
				select.accept(i);
			}

			@Override
			public void step(int dir) {
				step.accept(dir);
			}

			@Override
			public void reset() {
				reset.run();
			}
		};
	}
}
