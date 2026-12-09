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

	private static final String RESET_LABEL = "RESET ALL SETTINGS";

	/** Remembered across opens. */
	private static int activeTab = 0;
	/** No persistent "current control" — settings change only by hovering + scrolling.
	 *  Kept only so the draw code has a never-matching index (-1). */
	private static final int selected = -1;

	private final Tab[] tabs = buildTabs();

	private static final int MOD_PER_PAGE = 7;
	/** Which page of the (long) Mod Settings tab is showing. Remembered across opens. */
	private static int modPage = 0;

	private static Tab[] buildTabs() {
		return new Tab[] {
				new Tab("Exposure", new Cell[] {
						listCell("Mode", FilterSession.SHOOT_MODE_OPTIONS,
								FilterSession::shootModeIndex, FilterSession::setShootModeIndex,
								FilterSession::stepShootMode, FilterSession::resetShootMode),
						listCell("Aperture", FilterSession.APERTURE_OPTIONS,
								FilterSession::apertureIndex, FilterSession::setApertureIndex,
								FilterSession::stepAperture, FilterSession::resetAperture),
						listCell("Shutter", FilterSession.SHUTTER_OPTIONS,
								FilterSession::shutterCellIndex, FilterSession::setShutterIndex,
								FilterSession::stepShutter, FilterSession::resetShutter),
						listCell("ISO", FilterSession.ISO_MODE_OPTIONS,
								FilterSession::isoModeIndex, FilterSession::setIsoModeIndex,
								FilterSession::stepIsoMode, FilterSession::resetIso),
						listCell("Exposure", FilterSession.EXPOSURE_OPTIONS,
								FilterSession::exposureIndex, FilterSession::setExposureIndex,
								FilterSession::stepExposure, FilterSession::resetExposure),
						listCell("White Bal", FilterSession.WB_OPTIONS,
								FilterSession::whiteBalanceIndex, FilterSession::setWhiteBalanceIndex,
								FilterSession::stepWhiteBalance, FilterSession::resetWhiteBalance),
				}),
				new Tab("Recipes", new Cell[] {
						listCell("Recipe", FilmParams.RECIPE_NAMES,
								FilterSession::getRecipeIndex, FilterSession::setRecipeIndex,
								FilterSession::stepRecipe, FilterSession::resetRecipe),
						listCell("Strength", FilterSession.STRENGTH_OPTIONS,
								FilterSession::strengthIndex, FilterSession::setStrengthIndex,
								FilterSession::stepRecipeStrength, FilterSession::resetRecipeStrength),
				}),
				new Tab("Filters", new Cell[] {
						listCell("ND Filter", FilterSession.FILTER_ND_OPTIONS,
								FilterSession::filterNdIndex, FilterSession::setFilterNdIndex,
								FilterSession::stepFilterNd, FilterSession::resetFilterNd),
						listCell("Polarizer", FilterSession.PERCENT_OPTIONS,
								FilterSession::polarizerIndex, FilterSession::setPolarizerIndex,
								FilterSession::stepPolarizer, FilterSession::resetPolarizer),
						listCell("Mist", FilterSession.PERCENT_OPTIONS,
								FilterSession::mistIndex, FilterSession::setMistIndex,
								FilterSession::stepMist, FilterSession::resetMist),
				}),
				new Tab("Frame", new Cell[] {
						listCell("Aspect", Framing.ASPECT_OPTIONS,
								Framing::getAspectIndex, Framing::setAspectIndex,
								Framing::stepAspect, Framing::resetAspect),
						cell("Resolution", Framing::tierLabel, Framing.TIER_OPTIONS,
								Framing::getTierIndex, Framing::setTierIndex,
								Framing::stepTier, Framing::resetTier),
						listCell("Supersample", Framing.SS_OPTIONS,
								Framing::getSsIndex, Framing::setSsIndex,
								Framing::stepSupersample, Framing::resetSupersample),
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
						listCell("Clip Warning", FilterSession.TOGGLE,
								FilterSession::clipWarningIndex, FilterSession::setClipWarningIndex,
								FilterSession::stepClipWarning, FilterSession::resetClipWarning),
						listCell("Focus Peaking", FilterSession.TOGGLE,
								FilterSession::peakingIndex, FilterSession::setPeakingIndex,
								FilterSession::stepPeaking, FilterSession::resetPeaking),
						listCell("Overlay", FilterSession.HUD_ANCHORS,
								FilterSession::hudAnchorIndex, FilterSession::setHudAnchorIndex,
								FilterSession::stepHudAnchor, FilterSession::resetHudAnchor),
						listCell("Opacity", FilterSession.HUD_OPACITY,
								FilterSession::hudOpacityIndex, FilterSession::setHudOpacityIndex,
								FilterSession::stepHudOpacity, FilterSession::resetHudOpacity),
				}),
				new Tab("Mod Settings", new Cell[] {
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
		Cell[] all = allCells();
		if (isModSettings()) {
			int start = Math.min(modPage, modPageCount() - 1) * MOD_PER_PAGE;
			return java.util.Arrays.copyOfRange(all, start, Math.min(all.length, start + MOD_PER_PAGE));
		}
		return all;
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
		return isTab("Mod Settings") || isTab("Lights");
	}

	private int modPageCount() {
		int n = allCells().length;
		return Math.max(1, (n + MOD_PER_PAGE - 1) / MOD_PER_PAGE);
	}

	/** Right edge of the control row — Mod Settings reserves a strip for the page arrow. */
	private int rowRightEdge() {
		return isModSettings() ? this.width - 28 : this.width;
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
			return super.mouseScrolled(mx, my, sx, sy);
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
			if (left && mx >= resetBtnX0 && mx < resetBtnX1) {
				FilterSession.resetAll();
				PanelSounds.resetClick();
				announce("All settings reset");
				return true;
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
		if (left && isModSettings() && my >= top + TABBAR_H && mx >= rowRightEdge()) {
			modPage = (modPage + 1) % modPageCount();
			closePopup();
			return true;
		}

		Cell hit = cellAt(mx, my);
		if (hit != null) {
			// Scroll changes a value; a left click just opens the full list for a long
			// option set (still picked by click or scroll inside it).
			if (left && hit != wasOpen && hit.options().length > 2 && !cellLocked(hit)) {
				openPopup(hit);
			}
			return true;
		}

		if (left && my < top) {
			// Click the live scene above the panel to set the focus point directly.
			FilterSession.setFocus((float) (mx / this.width), 1.0f - (float) (my / this.height));
			return true;
		}
		return super.mouseClicked(event, doubleClick);
	}

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, int mouseX, int mouseY, float a) {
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

		// On a narrow screen the tabs reach the reset button: shorten it, or leave it out.
		String resetLabel = RESET_LABEL;
		if (this.width - font.width(resetLabel) - 10 < tx) {
			resetLabel = "RESET ALL";
		}
		int rlw = font.width(resetLabel);
		int rlx = this.width - rlw - 10;
		if (rlx < tx) {
			resetBtnX0 = 0;
			resetBtnX1 = -1;
		} else {
			boolean resetHot = mouseX >= rlx - 4 && mouseX < this.width - 6
					&& mouseY >= top && mouseY < top + TABBAR_H;
			graphics.text(font, resetLabel, rlx, top + 5, resetHot ? ACCENT : TAB_DIM, false);
			resetBtnX0 = rlx - 4;
			resetBtnX1 = this.width - 6;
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
			int x0 = Math.round(i * rowRight / (float) rowN);
			int x1 = Math.round((i + 1) * rowRight / (float) rowN);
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
			if (i > 0) {
				graphics.fill(x0, rowTop + 6, x0 + 1, this.height - 6, DIVIDER);
			}

			String label = c.label().toUpperCase(Locale.ROOT);
			boolean locked = cellLocked(c);
			boolean active = (hov || isSel || isOpen) && !locked;
			String value = locked ? c.value() + " · A" : (active ? "‹ " + c.value() + " ›" : c.value());
			graphics.text(font, label, cx - font.width(label) / 2, rowTop + 9, LABEL_COLOR, false);
			graphics.text(font, value, cx - font.width(value) / 2, rowTop + 22,
					locked ? HINT_COLOR : (active ? ACCENT : VALUE_COLOR), true);
		}

		// --- Mod Settings: page arrow on the right ---
		if (isModSettings()) {
			boolean aHot = mouseX >= rowRight && mouseY >= rowTop;
			graphics.fill(rowRight, rowTop + 1, this.width, this.height, aHot ? HOVER_FILL : SELECT_FILL);
			graphics.fill(rowRight, rowTop + 6, rowRight + 1, this.height - 6, DIVIDER);
			int acx = (rowRight + this.width) / 2;
			String arrow = modPage == 0 ? "›" : "‹";      // flips so it reads "go back"
			graphics.text(font, arrow, acx - font.width(arrow) / 2, rowTop + 12,
					aHot ? ACCENT : VALUE_COLOR, false);
			String pg = (modPage + 1) + "/" + modPageCount();
			graphics.text(font, pg, acx - font.width(pg) / 2, rowTop + 26, LABEL_COLOR, false);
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
		if (this.minecraft != null && this.minecraft.player != null) {
			this.minecraft.player.sendOverlayMessage(Component.literal(text));
		}
	}

	/** Aperture / Shutter are metering-driven in P/A/S — shown but not adjustable. */
	private boolean cellLocked(Cell c) {
		if (c == null) {
			return false;
		}
		return ("APERTURE".equalsIgnoreCase(c.label()) && FilterSession.autoAperture())
				|| ("SHUTTER".equalsIgnoreCase(c.label()) && FilterSession.autoShutter());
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
		if (my < rowTop || my > this.height || mx < 0 || mx >= rowRight) {
			return null;                       // beyond rowRight is the page-arrow strip
		}
		Cell[] cs = currentCells();
		int rn = rowCellCount();
		int i = (int) (mx / (rowRight / (double) rn));
		return cs[Math.min(Math.max(i, 0), rn - 1)];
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
