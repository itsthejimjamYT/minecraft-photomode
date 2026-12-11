package com.itsthejimjam.photomode;

import java.util.Locale;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.Font;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The filter's on-screen overlay: aspect-ratio framing bars, a composition grid, a live
 * histogram, an exposure meter, and a settings readout along the bottom. Suppressed
 * entirely while a capture is in flight so none of it bakes into the saved photo. Same
 * layout as Realistic Digital Camera's photo overlay.
 */
public final class SettingsOverlay implements HudElement {

	private static final int BAR_COLOR = 0xFF000000;
	private static final int GRID_COLOR = 0x40FFFFFF;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int HINT_COLOR = 0xFFB0B0B0;
	private static final int ACCENT = 0xFFFFE24D;
	private static final int FOCUS_COLOR = 0x99FFFFFF;
	private static final int PICK_COLOR = 0xFFFFE24D;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		if (!FilterSession.isActive()) {
			return;
		}
		if (PhotoCapture.wantsBigFrame()) {
			if (PhotoCapture.showProgressThisFrame()) {
				drawExposureProgress(graphics);
			}
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		Font font = mc.font;
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		graphics.nextStratum();

		// --- letterbox / pillarbox to the capture aspect ---
		int[] box = Framing.cropRect(w, h);
		int fx0 = box[0];
		int fy0 = box[1];
		int fx1 = box[0] + box[2];
		int fy1 = box[1] + box[3];
		if (fx0 > 0) {
			graphics.fill(0, 0, fx0, h, BAR_COLOR);
			graphics.fill(fx1, 0, w, h, BAR_COLOR);
		}
		if (fy0 > 0) {
			graphics.fill(0, 0, w, fy0, BAR_COLOR);
			graphics.fill(0, fy1, w, h, BAR_COLOR);
		}

		if (Photomode.cleanView()) {
			return;   // Clean View: only the framing bars stay
		}
		String toast = Toast.current();
		if (toast != null) {
			graphics.text(font, toast, (w - font.width(toast)) / 2, h - (SettingsPanelScreen.isOpen() ? 92 : 44), 0xFFFFFFFF, true);
		}
		drawGrid(graphics, FilterSession.getGridIndex(), fx0, fy0, fx1, fy1);

		// A small always-on indicator so it's obvious photo mode is active.

		// Focus point marker. The UV indexes the whole framebuffer (that's what the DoF
		// shader samples), so map it across the full screen, not the framed crop.
		int focusX = Math.round(FilterSession.getFocusU() * w);
		int focusY = Math.round((1.0f - FilterSession.getFocusV()) * h);
		marker(graphics, focusX, focusY, 4, FOCUS_COLOR);

		if (FilterSession.isFocusPicking()) {
			int cx = Math.round(FilterSession.getCursorU() * w);
			int cy = Math.round((1.0f - FilterSession.getCursorV()) * h);
			marker(graphics, cx, cy, 8, PICK_COLOR);
			graphics.fill(cx - 9, cy - 9, cx + 9, cy - 8, PICK_COLOR);
			graphics.fill(cx - 9, cy + 8, cx + 9, cy + 9, PICK_COLOR);
			graphics.fill(cx - 9, cy - 9, cx - 8, cy + 9, PICK_COLOR);
			graphics.fill(cx + 8, cy - 9, cx + 9, cy + 9, PICK_COLOR);
		}

		// Live histogram, pinned to the chosen corner of the frame with the chosen opacity.
		if (FilterSession.histogramOn()) {
			int hw = Histogram.compactWidth();
			int hh = Histogram.compactHeight();
			int pad = 8;
			int anchor = FilterSession.hudAnchor();   // 0 TR, 1 TL, 2 BR, 3 BL
			boolean right = anchor == 0 || anchor == 2;
			boolean bottom = anchor == 2 || anchor == 3;
			int hx = right ? fx1 - pad - hw : fx0 + pad;
			int hy = bottom ? fy1 - pad - hh : fy0 + pad + 12;   // clear the status tag up top
			Histogram.drawCompact(graphics, hx, hy);
		}

		// Exposure meter, top-centre of the frame.
		if (FilterSession.meterOn()) {
			int mcx = (fx0 + fx1) / 2;
			drawMeter(graphics, mcx, fy0 + 16, Histogram.meterStops());
			String mode = FilterSession.shootModeIndex() == 3 ? "" : FilterSession.shootModeLabel() + " · ";
			String ml = mode + FilterSession.METERING_OPTIONS[FilterSession.meteringIndex()]
					.toUpperCase(Locale.ROOT);
			graphics.text(font, ml, mcx - font.width(ml) / 2, fy0 + 24, HINT_COLOR, true);
		}

		// Settings readout, centred on the screen bottom. The panel owns that strip while
		// it's open. Scaled down to fit on tight windows / large GUI scales.
		if (SettingsPanelScreen.isOpen()) {
			return;
		}
		String readout = readoutLine();
		String hint = hintLine();
		int longest = Math.max(font.width(readout), font.width(hint));
		int avail = w - 12;
		float s = longest > avail ? (float) avail / longest : 1.0f;
		var pose = graphics.pose();
		pose.pushMatrix();
		pose.translate(w / 2.0f, h - 4.0f);
		pose.scale(s, s);
		graphics.centeredText(font, readout, 0, -20, TEXT_COLOR);
		graphics.centeredText(font, hint, 0, -9,
				FilterSession.isFocusPicking() ? PICK_COLOR : HINT_COLOR);
		pose.popMatrix();
	}

	private static String hintLine() {
		return FilterSession.isFocusPicking()
				? "move mouse to aim  ·  L-click: set focus  ·  F: cancel"
				: String.format("%s settings  ·  scroll zoom  ·  %s focus  ·  %s photo  ·  %s exit",
						Photomode.keyName("settings"), Photomode.keyName("focus"), Photomode.keyName("shoot"),
						Photomode.keyName("camera"));
	}

	/** The only thing drawn during a long exposure's real-time wait — and only on frames
	 *  that won't themselves be grabbed as a sample, so this never bakes into the photo. */
	private static void drawExposureProgress(GuiGraphicsExtractor graphics) {
		Font font = Minecraft.getInstance().font;
		int w = graphics.guiWidth();
		int h = graphics.guiHeight();
		graphics.nextStratum();
		String text = String.format(Locale.ROOT, "EXPOSING…  %.1fs / %.1fs",
				PhotoCapture.exposureElapsedSeconds(), PhotoCapture.exposureTotalSeconds());
		graphics.centeredText(font, text, w / 2, h - 16, ACCENT);
	}

	private static void marker(GuiGraphicsExtractor g, int x, int y, int r, int col) {
		g.horizontalLine(x - r, x + r, y, col);
		g.verticalLine(x, y - r, y + r, col);
	}

	private static String readoutLine() {
		String mode = FilterSession.shootModeIndex() == 3 ? "" : FilterSession.shootModeLabel() + "   ·   ";
		String ap = FilterSession.APERTURE_OPTIONS[FilterSession.apertureIndex()];
		String sh = FilterSession.getShutterLabel();
		float ev = FilterSession.getExposureComp();
		String evStr = Math.abs(ev) < 0.05f ? "" : String.format(Locale.ROOT, "   ·   %+.1f EV", ev);
		int wbK = FilterSession.getWhiteBalanceKelvin();
		String wbStr = wbK == 5500 ? "" : "   ·   " + wbK + "K";
		String ndStr = FilterSession.filterNdIndex() == 0
				? "" : "   ·   " + FilterSession.FILTER_ND_OPTIONS[FilterSession.filterNdIndex()];
		String recStr = FilterSession.getRecipeIndex() == 0
				? "" : "   ·   " + FilterSession.getRecipeName();
		return String.format(Locale.ROOT, "%s%s · %s · ISO %s%s%s%s%s   ·   %s · ~%dmm",
				mode, ap, sh, FilterSession.isoDisplay(), evStr, wbStr, ndStr, recStr,
				Framing.label(), FilterSession.focalLengthMm());
	}

	// --- exposure meter: a ±3-stop scale with a pointer at the metered error ---

	private static final int METER_TRACK = 0x88FFFFFF;
	private static final int METER_OK = 0xFF6BE06B;
	private static final int METER_WARN = 0xFFF2C14E;
	private static final int METER_CLIP = 0xFFF25C5C;

	private static void drawMeter(GuiGraphicsExtractor g, int cx, int y, float stops) {
		final int per = 34;                 // px per stop
		final int half = per * 3;           // ±3 stops
		g.horizontalLine(cx - half, cx + half, y, METER_TRACK);
		for (int s = -3; s <= 3; s++) {
			int tx = cx + s * per;
			int th = s == 0 ? 6 : 3;
			g.verticalLine(tx, y - th, y + th, METER_TRACK);
		}
		float c = Math.max(-3.15f, Math.min(3.15f, stops));
		int px = cx + Math.round(c * per);
		int col = Math.abs(stops) <= 0.33f ? METER_OK
				: Math.abs(stops) <= 1.0f ? METER_WARN : METER_CLIP;
		for (int i = 0; i <= 4; i++) {
			int wRow = 4 - i;
			g.fill(px - wRow, y - 9 + i, px + wRow + 1, y - 8 + i, col);
		}
	}

	/** Composition overlay inside the framed crop. Index matches
	 *  {@link FilterSession#GRID_TYPES}: 0 Off, 1 Thirds, 2 Phi, 3 Center, 4 Diagonal, 5 Grid 4x4. */
	private static void drawGrid(GuiGraphicsExtractor g, int type, int x0, int y0, int x1, int y1) {
		int w = x1 - x0;
		int h = y1 - y0;
		switch (type) {
			case 1 -> lines(g, x0, y0, x1, y1, w, h, new float[] {1f / 3f, 2f / 3f});
			case 2 -> lines(g, x0, y0, x1, y1, w, h, new float[] {0.382f, 0.618f});
			case 3 -> lines(g, x0, y0, x1, y1, w, h, new float[] {0.5f});
			case 4 -> {
				diagonal(g, x0, y0, x1, y1);
				diagonal(g, x0, y1, x1, y0);
			}
			case 5 -> lines(g, x0, y0, x1, y1, w, h, new float[] {0.25f, 0.5f, 0.75f});
			default -> {
				// Off
			}
		}
	}

	private static void lines(GuiGraphicsExtractor g, int x0, int y0, int x1, int y1,
			int w, int h, float[] fracs) {
		for (float f : fracs) {
			g.verticalLine(x0 + Math.round(w * f), y0, y1, GRID_COLOR);
			g.horizontalLine(x0, x1, y0 + Math.round(h * f), GRID_COLOR);
		}
	}

	/** No arbitrary-line primitive on the HUD graphics, so step a thin dotted trail. */
	private static void diagonal(GuiGraphicsExtractor g, int ax, int ay, int bx, int by) {
		int steps = Math.max(Math.abs(bx - ax), Math.abs(by - ay)) / 4;
		if (steps <= 0) {
			return;
		}
		for (int i = 0; i <= steps; i++) {
			int x = ax + (bx - ax) * i / steps;
			int y = ay + (by - ay) * i / steps;
			g.fill(x, y, x + 2, y + 2, GRID_COLOR);
		}
	}
}
