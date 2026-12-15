package com.itsthejimjam.photomode;

import java.util.Locale;

import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElement;

import net.minecraft.client.DeltaTracker;
import net.minecraft.client.gui.GuiGraphicsExtractor;

/**
 * The viewfinder: framing bars, grid, focus mark, histogram, light meter, the readout and
 * hint lines and the notice line. Drawn as the Zelda photo mode draws it
 * (docs/zelda-ui-spec.md 4.5, 3.13), in {@link Ui} units and its font.
 */
public final class SettingsOverlay implements HudElement {

	private static final int BAR_COLOR = 0xFF000000;
	private static final int GRID_COLOR = 0x40FFFFFF;
	private static final int TEXT_COLOR = 0xFFFFFFFF;
	private static final int HINT_COLOR = 0xFFB0B0B0;
	private static final int ACCENT = 0xFFFFE24D;
	private static final int FOCUS_COLOR = 0x99FFFFFF;
	private static final int PICK_COLOR = 0xFFFFE24D;
	private static final int METER_TRACK = 0x88FFFFFF;
	private static final int METER_OK = 0xFF6BE06B;
	private static final int METER_WARN = 0xFFF2C14E;
	private static final int METER_CLIP = 0xFFF25C5C;

	@Override
	public void extractRenderState(GuiGraphicsExtractor graphics, DeltaTracker deltaTracker) {
		if (!FilterSession.isActive()) {
			return;
		}
		graphics.nextStratum();
		Ui.begin(graphics);
		try {
			if (PhotoCapture.wantsBigFrame()) {
				if (PhotoCapture.showProgressThisFrame()) {
					String text = String.format(Locale.ROOT, "EXPOSING…  %.1fs / %.1fs",
							PhotoCapture.exposureElapsedSeconds(), PhotoCapture.exposureTotalSeconds());
					Ui.textCentered(graphics, text, Ui.w() / 2.0f, Ui.h() - 22.0f, Ui.TEXT, ACCENT, true);
				}
				return;
			}
			draw(graphics);
		} finally {
			Ui.end(graphics);
		}
	}

	private static void draw(GuiGraphicsExtractor gr) {
		float w = Ui.w();
		float h = Ui.h();
		float px = Ui.px();
		int[] box = Framing.cropRect(Math.round(w * 16.0f), Math.round(h * 16.0f));
		float fx0 = box[0] / 16.0f;
		float fy0 = box[1] / 16.0f;
		float fx1 = (box[0] + box[2]) / 16.0f;
		float fy1 = (box[1] + box[3]) / 16.0f;
		if (fx0 > 0.01f) {
			Ui.fill(gr, 0, 0, fx0, h, BAR_COLOR);
			Ui.fill(gr, fx1, 0, w, h, BAR_COLOR);
		}
		if (fy0 > 0.01f) {
			Ui.fill(gr, 0, 0, w, fy0, BAR_COLOR);
			Ui.fill(gr, 0, fy1, w, h, BAR_COLOR);
		}
		if (Photomode.cleanView()) {
			return;   // Clean View: only the framing bars stay
		}
		boolean menu = SettingsPanelScreen.isOpen();

		drawGrid(gr, FilterSession.getGridIndex(), fx0, fy0, fx1, fy1, px);

		float focusX = FilterSession.getFocusU() * w;
		float focusY = (1.0f - FilterSession.getFocusV()) * h;
		plus(gr, focusX, focusY, 4.0f, px, FOCUS_COLOR);

		if (FilterSession.isFocusPicking()) {
			float cx = FilterSession.getCursorU() * w;
			float cy = (1.0f - FilterSession.getCursorV()) * h;
			plus(gr, cx, cy, 8.0f, px, PICK_COLOR);
			Ui.frame(gr, cx - 9.0f, cy - 9.0f, cx + 9.0f, cy + 9.0f, Math.max(px, 0.5f), PICK_COLOR);
		}

		if (FilterSession.histogramOn()) {
			int hw = Histogram.compactWidth();
			int hh = Histogram.compactHeight();
			int anchor = FilterSession.hudAnchor();   // 0 TR, 1 TL, 2 BR, 3 BL
			boolean right = (anchor == 0 || anchor == 2) && !SettingsPanelScreen.sideWindowShowing();   // never under a side window
			boolean bottom = anchor == 2 || anchor == 3;
			float hx = right ? fx1 - 8.0f - hw : fx0 + 8.0f;
			float hy = bottom ? Math.min(fy1, menu ? h - 62.0f - 16.0f : h - 34.0f) - 8.0f - hh : fy0 + 8.0f;
			gr.pose().pushMatrix();
			gr.pose().translate(hx, hy);
			Histogram.drawCompact(gr, 0, 0);
			gr.pose().popMatrix();
		}

		if (FilterSession.fpsCounter) {
			// spec 4: "{fps} FPS", top-left of the frame, 8 in; green from 55, amber from 35, else red
			int fps = net.minecraft.client.Minecraft.getInstance().getFps();
			String t = fps + " FPS";
			boolean histHere = FilterSession.histogramOn() && (FilterSession.hudAnchor() == 1
					|| (FilterSession.hudAnchor() == 0 && SettingsPanelScreen.sideWindowShowing()));
			float bx = fx0 + 8.0f, by = fy0 + 8.0f + (histHere ? Histogram.compactHeight() + 4.0f : 0.0f);
			float bw = Ui.textW(t) + 12.0f;
			Ui.fill(gr, bx, by, bx + bw, by + 18.0f, 0x90000000);
			Ui.frame(gr, bx, by, bx + bw, by + 18.0f, Math.max(px, 0.5f), 0x55FFFFFF);
			Ui.text(gr, t, bx + 6.0f, by + 5.5f, fps >= 55 ? METER_OK : fps >= 35 ? METER_WARN : METER_CLIP, false);
		}

		if (FilterSession.meterOn()) {
			float mcx = (fx0 + fx1) / 2.0f;
			drawMeter(gr, mcx, fy0 + 16.0f, Histogram.meterStops(), px);
			String mode = FilterSession.shootModeIndex() == 3 ? "" : FilterSession.shootModeLabel() + " · ";
			String ml = mode + FilterSession.METERING_OPTIONS[FilterSession.meteringIndex()].toUpperCase(Locale.ROOT);
			Ui.textCentered(gr, ml, mcx, fy0 + 24.0f, Ui.FONT * 1.05f, HINT_COLOR, true);
		}

		String toast = Toast.current();
		if (toast != null) {
			int a = Math.round(255 * Toast.alpha());
			Ui.textFit(gr, toast, w / 2.0f, h - (menu ? 62.0f + 30.0f : 44.0f), Ui.TEXT, w - 12.0f,
					(a << 24) | (Toast.isError() ? 0xF25C5C : 0xFFFFFF), true);
		}

		if (menu) {
			return;
		}
		String readout = readoutLine();
		String hint = hintLine();
		float longest = Math.max(Ui.textW(readout), Ui.textW(hint));
		float s = longest > w - 12.0f ? (w - 12.0f) / longest : 1.0f;
		Ui.textCentered(gr, readout, w / 2.0f, h - 4.0f - 26.0f * s, Ui.TEXT * s, TEXT_COLOR, true);
		Ui.textCentered(gr, hint, w / 2.0f, h - 4.0f - 13.0f * s, Ui.TEXT * s,
				FilterSession.isFocusPicking() ? PICK_COLOR : HINT_COLOR, true);
	}

	private static String hintLine() {
		return FilterSession.isFocusPicking()
				? "move mouse to aim  ·  L-click: set focus  ·  " + Photomode.keyName("focus") + ": cancel"
				: String.format("%s settings  ·  scroll zoom  ·  %s focus  ·  %s photo  ·  %s exit",
						Photomode.keyName("settings"), Photomode.keyName("focus"), Photomode.keyName("shoot"),
						Photomode.keyName("camera"));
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
		String recStr = FilterSession.getRecipeIndex() == 0 ? "" : "   ·   " + FilterSession.getRecipeName();
		String state = (FreeCam.floating() ? "   ·   FLOAT" : "") + (FreeCam.worldFrozen() ? "   ·   FROZEN" : "");
		return String.format(Locale.ROOT, "%s%s · %s · ISO %s%s%s%s%s   ·   %s · %dmm%s",
				mode, ap, sh, FilterSession.isoDisplay(), evStr, wbStr, ndStr, recStr,
				Framing.label(), FilterSession.focalLengthMm(), state);
	}

	private static void plus(GuiGraphicsExtractor g, float x, float y, float r, float px, int col) {
		float t = Math.max(px, 0.5f) * 0.5f;
		Ui.fill(g, x - r, y - t, x + r, y + t, col);
		Ui.fill(g, x - t, y - r, x + t, y + r, col);
	}

	/** A +-3 stop scale with a pointer at the metered error (34 units a stop). */
	private static void drawMeter(GuiGraphicsExtractor g, float cx, float y, float stops, float px) {
		final float per = 34.0f;
		final float half = per * 3.0f;
		float t = Math.max(px, 0.5f);
		Ui.fill(g, cx - half, y, cx + half, y + t, METER_TRACK);
		for (int s = -3; s <= 3; s++) {
			float tx = cx + s * per;
			float th = s == 0 ? 6.0f : 3.0f;
			Ui.fill(g, tx, y - th, tx + t, y + th, METER_TRACK);
		}
		float c = Math.max(-3.15f, Math.min(3.15f, stops));
		float pxx = cx + c * per;
		int col = Math.abs(stops) <= 0.33f ? METER_OK : Math.abs(stops) <= 1.0f ? METER_WARN : METER_CLIP;
		Ui.tri(g, pxx - 4.5f, y - 9.0f, pxx + 4.5f, y - 9.0f, pxx, y - 4.0f, col);
	}

	private static void drawGrid(GuiGraphicsExtractor g, int type, float x0, float y0, float x1, float y1, float px) {
		float t = Math.max(px, 0.5f);
		float[] fr = switch (type) {
			case 1 -> new float[] {1f / 3f, 2f / 3f};
			case 2 -> new float[] {0.382f, 0.618f};
			case 3 -> new float[] {0.5f};
			case 5 -> new float[] {0.25f, 0.5f, 0.75f};
			default -> new float[0];
		};
		for (float f : fr) {
			float x = x0 + (x1 - x0) * f;
			float y = y0 + (y1 - y0) * f;
			Ui.fill(g, x, y0, x + t, y1, GRID_COLOR);
			Ui.fill(g, x0, y, x1, y + t, GRID_COLOR);
		}
		if (type == 4) {
			Ui.line(g, x0, y0, x1, y1, t, GRID_COLOR);
			Ui.line(g, x0, y1, x1, y0, t, GRID_COLOR);
		}
	}
}
