package com.itsthejimjam.photomode;

import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.gui.GuiGraphicsExtractor;

import org.lwjgl.glfw.GLFW;

import com.itsthejimjam.photomode.Timeline.Key;
import com.itsthejimjam.photomode.Timeline.Track;

/**
 * The Replay tab's timeline strip, drawn above the lowered bottom menu (docs/zelda-ui-spec.md 7b.1: DrawTimeline
 * CameraUi.cpp:4624-5162, TimelineMouse 5164-5281). Sizes are in the menu's units (Zelda's x g).
 */
public final class TimelineUi {
	private TimelineUi() {
	}

	private static final int BG = 0xD8000000, POPUP_BG = 0xF2000000, BORDER = 0x33FFFFFF, DIVIDER = 0x22FFFFFF;
	private static final int LABEL = 0xFF9A9A9A, VALUE = 0xFFFFFFFF, ACCENT = 0xFFFFE24D, HOVER = 0x26FFFFFF;
	private static final int SELECT = 0x1AFFE24D, HINT = 0xFF808080, ERROR = 0xFFF25C5C, BAR = 0xFF101010;
	private static final int RANGE = 0xFF66CCFF;
	private static final float BTN_H = 17, RULER_H = 13, ROW_H = 17, LABEL_W = 128;

	// layout of the last frame
	private static float x0, x1, y0, y1, tx0, tx1, rulerY, rowsY;
	private static final List<Object> rows = new ArrayList<>();   // Integer kind = group header, Track = a row
	private static final String GAMEPLAY = "GAMEPLAY";
	private static int scroll, visibleRows;
	private static final boolean[] folded = new boolean[5];
	private static final List<float[]> btns = new ArrayList<>();
	private static final List<String> btnIds = new ArrayList<>();

	private static Track selRow;
	private static Track selTrack;
	private static Key selKey;
	private static boolean dragHead, dragKey, keyMoved, dragBar;
	private static float barGrab;
	private static double lastHead = -1;
	/** A speed (1) or a length (2) being typed in a speed key's menu. */
	private static int typing;
	private static String typed = "";
	private static float pressX;
	private static long lastKeyClick;
	private static Key lastClickKey;

	// ------------------------------------------------------------------ popup

	private record Item(String text, int kind, Runnable run, Runnable del) {
		// kind: 0 normal, 1 header, 2 current, 3 asking (red), 4 option (keeps the menu open)
	}

	private static List<Item> popup;
	private static float[] opener;   // what was clicked to open the menu: a second click on it closes the menu
	private static float popX, popY, popW;
	private static int popRows, popOff;   // a long list shows as many rows as fit; the wheel scrolls it
	private static String askKey;
	private static long askAt;
	private static int delAsk = -1;
	private static long delAt;

	/** Test: the centre of a strip button ("play", "start" ...) in GUI pixels, or null. */
	public static double[] testButton(String id) {
		for (int i = 0; i < btns.size(); i++) {
			if (btnIds.get(i).equals(id)) {
				float[] b = btns.get(i);
				return new double[] {Ui.toGui((b[0] + b[2]) / 2.0f), Ui.toGui((b[1] + b[3]) / 2.0f)};
			}
		}
		return null;
	}

	/** Test: the middle of the open menu's row that starts so, in GUI pixels. */
	public static double[] testItem(String start) {
		for (int i = 0; popup != null && i < popup.size(); i++) {
			if (popup.get(i).text().startsWith(start)) {
				popOff = Math.max(0, Math.min(i, popup.size() - popRows));
				return new double[] {Ui.toGui(popX + popW / 2), Ui.toGui(popY + (i - popOff) * 15 + 7)};
			}
		}
		return null;
	}

	/** Test hook: the middle of the time ruler, in GUI units. */
	public static double[] testRuler() {
		return new double[] {Ui.toGui((tx0 + tx1) / 2.0f), Ui.toGui(rulerY + RULER_H / 2.0f)};
	}

	/** Test hooks: the "+" of a row, and a place on its lane, in GUI units (the row is scrolled into sight). */
	public static double[] testPlus(Track t) {
		return new double[] {Ui.toGui(tx0 - 24), Ui.toGui(rowY(t))};
	}

	public static double[] testLane(Track t, double at) {
		return new double[] {Ui.toGui(tx(at)), Ui.toGui(rowY(t))};
	}

	private static float rowY(Track t) {
		buildRows();
		int i = rows.indexOf(t);
		scroll = Math.max(i - visibleRows + 1, Math.min(scroll, i));
		return rowsY + (i - scroll) * ROW_H + ROW_H / 2;
	}

	/** Test hook: the menu of the focus row's key i. */
	public static void testFocusMenu(int i) {
		Track t = Timeline.of(Timeline.FOCUS).get(Timeline.of(Timeline.FOCUS).size() - 1);
		keyMenu(t, t.keys.get(i), tx(t.keys.get(i).t), rowsY);
	}

	public static boolean popupOpen() {
		return popup != null;
	}

	private static void openPopup(List<Item> items, float x, float yBottom) {
		popup = items;
		float w = 0;
		for (Item it : items) {
			w = Math.max(w, Ui.textW(it.text(), Ui.FONT * 1.1f) + (it.del() != null ? 40 : 0));
		}
		popW = w + 22;
		popX = Math.max(2, Math.min(x, Ui.w() - popW - 2));
		popRows = Math.max(3, Math.min(items.size(), (int) ((yBottom - 2) / 15)));
		popOff = 0;
		popY = Math.max(2, yBottom - popRows * 15);
		delAsk = -1;
	}

	private static Item hdr(String s) {
		return new Item(s, 1, null, null);
	}

	private static Item it(String s, Runnable r) {
		return new Item(s, 0, r, null);
	}

	private static Item opt(String s, boolean current, Runnable r) {
		return new Item(s, current ? 2 : 4, r, null);
	}

	/** A row that needs a second click within 3 s (Zelda's "Click again to ..."). */
	private static Item ask(String id, String first, String again, Runnable r) {
		boolean asking = id.equals(askKey) && System.currentTimeMillis() - askAt < 3000;
		return new Item(asking ? again : first, asking ? 3 : 0, () -> {
			if (id.equals(askKey) && System.currentTimeMillis() - askAt < 3000) {
				askKey = null;
				r.run();
			} else {
				askKey = id;
				askAt = System.currentTimeMillis();
				reopen = true;
			}
		}, null);
	}

	private static boolean reopen;
	private static Runnable rebuild;

	// ------------------------------------------------------------------ drawing

	private static float tx(double t) {
		return tx0 + (float) ((t - Timeline.viewStart()) / Timeline.viewSpan() * (tx1 - tx0));
	}

	private static double tAt(float x) {
		return Math.max(0, Timeline.viewStart() + (x - tx0) / (tx1 - tx0) * Timeline.viewSpan());
	}

	private static boolean inView(float x) {
		return x >= tx0 - 0.5f && x <= tx1 + 0.5f;
	}

	/** A bar on the lanes, cut off where the view ends. */
	private static void span(GuiGraphicsExtractor gr, float a, float ya, float b, float yb, int col) {
		float l = Math.max(a, tx0), r = Math.min(b, tx1);
		if (r > l) {
			Ui.fill(gr, l, ya, r, yb, col);
		}
	}

	/** The playhead moved (playing, keys, buttons, a drag past the edge): the view goes with it. */
	private static void followHead() {
		double h = Timeline.head, from = Timeline.viewStart(), len = Timeline.viewSpan();
		if (h != lastHead && (h < from || h > from + len)) {
			Timeline.scrollView(dragHead && h > from + len ? h - len : h);
		}
		lastHead = h;
	}

	private static boolean zoomedIn() {
		return Timeline.viewSpan() < Timeline.length() - 1e-6;
	}

	private static boolean onBar(float mx, float my) {
		return zoomedIn() && mx >= tx0 && mx <= tx1 && my >= y1 - 5 && my < y1;
	}

	/** The scroll bar's thumb: never thinner than can be grabbed. */
	private static float[] bar() {
		double all = Timeline.length(), len = Timeline.viewSpan();
		float w = Math.max(14, (float) (len / all * (tx1 - tx0)));
		float a = tx0 + (float) (Timeline.viewStart() / (all - len)) * (tx1 - tx0 - w);
		return new float[] {a, a + w};
	}

	private static void dragBarTo(float mx) {
		float[] b = bar();
		float room = tx1 - tx0 - (b[1] - b[0]);
		Timeline.scrollView((mx - barGrab - tx0) / Math.max(1, room) * (Timeline.length() - Timeline.viewSpan()));
	}

	private static void buildRows() {
		rows.clear();
		rows.add(GAMEPLAY);
		for (int kind = 0; kind < 5; kind++) {
			List<Track> l = Timeline.of(kind);
			if (l.size() >= 2) {
				rows.add(kind);
				if (folded[kind]) {
					continue;
				}
			}
			rows.addAll(l);
		}
	}

	/** The strip's upper edge as last drawn (it grows with its rows), or {@code none} before it was. */
	static float top(float none) {
		return y1 > 0 ? Math.min(y0, none) : none;
	}

	public static void draw(GuiGraphicsExtractor gr, float mx, float my, float panelTop) {
		float w = Ui.w(), h = Ui.h(), px = Ui.px();
		buildRows();
		visibleRows = Math.min(rows.size(), maxRows());
		scroll = Math.max(0, Math.min(scroll, rows.size() - visibleRows));
		x0 = 8;
		x1 = w - 8;
		y1 = panelTop - 6;
		y0 = y1 - (20 + 6 + RULER_H + ROW_H * visibleRows + 5);
		tx0 = x0 + LABEL_W;
		tx1 = x1 - 10;
		rulerY = y0 + 26;
		rowsY = rulerY + RULER_H;
		followHead();
		Ui.fill(gr, x0, y0, x1, y1, BG);
		Ui.fill(gr, x0, y0, x1, y0 + px, BORDER);

		// buttons
		btns.clear();
		btnIds.clear();
		float bx = x0 + 6, fb = Ui.FONT * 1.1f;
		bx = button(gr, Takes.recording() ? "STOP" : "RECORD", "record", bx, mx, my, !Timeline.exporting(), Takes.recording()) + 3;
		boolean play = Timeline.busy();
		Takes.Take on = Timeline.take();
		String shown = on == null ? "LIVE WORLD" : on.name.length() > 24 ? on.name.substring(0, 23) + "..." : on.name;
		bx = button(gr, shown + "  v", "takes", bx, mx, my, !play && !Takes.recording(), on != null) + 3;
		String[][] defs = {{"|<", "start"}, {"<<", "prev"}, {play ? "PAUSE" : "PLAY", "play"}, {">>", "next"}};
		for (String[] d : defs) {
			bx = button(gr, d[0], d[1], bx, mx, my, !play || d[1].equals("play"), d[1].equals("play") && play) + 3;
		}
		Track cam = Timeline.shownCamera(Timeline.head);
		String read = Timeline.clock(Timeline.head)
				+ (cam != null ? "   CAMERA " + Timeline.indexIn(cam) : "")
				+ (Timeline.rate() != 1 ? "   " + Timeline.num2(Timeline.rate()) + "x" : "");
		Ui.text(gr, read, bx + 4, y0 + 4 + (BTN_H - fb) / 2 - 1, fb, VALUE, false);
		bx += Ui.textW(read, fb) + 14;
		bx = button(gr, "+ TRACK", "track", bx, mx, my, !play, false) + 3;
		bx = button(gr, "EXPORT VIDEO", "export", bx, mx, my, !play && VideoGrab.supported(), false) + 3;
		bx = button(gr, "...", "more", bx, mx, my, !play, false) + 3;
		String hint = dragHead && !ctrlDown() ? "hold Ctrl to see the keyed camera, Shift snaps to keys"
				: "WASD: move   right mouse: look   " + Photomode.keyName("play") + ": play   I / O: range   wheel on the time: zoom   wheel on the tracks: scroll   Ctrl+Z: undo";
		float hf = Ui.FONT * 0.9f, hw = Ui.textW(hint, hf);
		while (x1 - 8 - hw <= bx + 6 && hint.contains("   ")) {   // too narrow: the last ones are left out
			hint = hint.substring(0, hint.lastIndexOf("   "));
			hw = Ui.textW(hint, hf);
		}
		if (x1 - 8 - hw > bx + 6) {
			Ui.text(gr, hint, x1 - 8 - hw, y0 + 4 + (BTN_H - hf) / 2 - 1, hf, dragHead ? ACCENT : HINT, false);
		}

		// ruler
		double len = Timeline.viewSpan(), from = Timeline.viewStart();
		Ui.fill(gr, tx0, rulerY, tx1, rulerY + RULER_H, 0x10FFFFFF);
		double step = 0;
		for (double s : new double[] {0.1, 0.2, 0.5, 1, 2, 5, 10, 15, 30, 60, 120, 300, 600, 900, 1800, 3600}) {
			if (s / len * (tx1 - tx0) >= 44) {
				step = s;
				break;
			}
		}
		for (double s = 7200; step == 0; s *= 2) {
			step = s / len * (tx1 - tx0) >= 44 ? s : 0;
		}
		for (long i = (long) Math.ceil(from / step - 1e-6); i * step <= from + len + 1e-6; i++) {
			double t = i * step;
			float x = tx(t);
			Ui.fill(gr, x, rulerY, x + px, rulerY + 4, LABEL);
			Ui.text(gr, t < 60 ? fmtG(t) + "s" : Timeline.clock(t), x + 2, rulerY + 2, hf, LABEL, false);
		}

		// rows
		float lf = Ui.FONT * 0.95f;
		for (int r = 0; r < visibleRows; r++) {
			Object o = rows.get(r + scroll);
			float ry = rowsY + r * ROW_H, cy = ry + ROW_H / 2;
			Ui.fill(gr, x0, ry, x1, ry + px, DIVIDER);
			boolean hovLabel = mx >= x0 && mx < tx0 - 40 && my >= ry && my < ry + ROW_H;
			if (o instanceof Integer kind) {
				Ui.fill(gr, x0, ry + px, x1, ry + ROW_H, 0x12FFFFFF);
				String name = kind == 0 ? "CAMERAS" : kind == 1 ? "ZOOM" : kind == 2 ? "FOCUS" : kind == 3 ? "SPEED" : "DAYTIME";
				Ui.text(gr, (folded[kind] ? "> " : "v ") + name + " (" + Timeline.of(kind).size() + ")", x0 + 6,
						cy - lf / 2 - 1, lf, hovLabel ? ACCENT : LABEL, false);
				if (folded[kind]) {
					for (Track t : Timeline.of(kind)) {
						for (Key k : t.keys) {
							if (inView(tx(k.t))) {
								diamond(gr, tx(k.t), cy, 3, LABEL);
							}
						}
					}
				}
				continue;
			}
			if (o == GAMEPLAY) {
				gameplayRow(gr, ry, cy, lf, hf, mx, my);
				continue;
			}
			Track t = (Track) o;
			if (t == selRow) {
				Ui.fill(gr, x0, ry + px, x1, ry + ROW_H, SELECT);
			}
			String label = Timeline.rowName(t);
			Ui.textFit(gr, label, x0 + 6 + (Ui.textW(label, lf) > 72 ? 0 : 0) + Math.min(Ui.textW(label, lf), 72) / 2, cy - lf / 2 - 1,
					lf, 76, t == selRow ? ACCENT : t.on ? LABEL : HINT, false);
			// icons: eye, +, ...
			float ix = tx0 - 10;
			boolean idle = !Timeline.playing;
			Ui.textCentered(gr, "...", ix, cy - lf / 2 - 2, lf, hot(mx, my, ix, cy, 6) && idle ? ACCENT : idle ? VALUE : HINT, false);
			ix -= 14;
			Ui.textCentered(gr, "+", ix, cy - lf / 2 - 1, lf * 1.2f, hot(mx, my, ix, cy, 6) && idle ? ACCENT : idle ? VALUE : HINT, false);
			ix -= 14;
			Ui.ring(gr, ix, cy, 4, 1, t.on ? VALUE : HINT);
			if (t.on) {
				Ui.disc(gr, ix, cy, 1.8f, VALUE);
			} else {
				Ui.line(gr, ix - 4, cy + 4, ix + 4, cy - 4, 1, HINT);
			}
			// lane
			if (t.kind == Timeline.CAM) {
				for (float x = tx0; x < tx1; x += 2) {
					if (Timeline.shownCamera(tAt(x)) == t) {
						Ui.fill(gr, x, ry + 4, x + 2, ry + ROW_H - 4, 0x30FFE24D);
					}
				}
			}
			for (int i = 0; i + 1 < t.keys.size(); i++) {
				Key a = t.keys.get(i), b = t.keys.get(i + 1);
				span(gr, tx(a.t), cy, tx(b.t), cy + px, a.ease == 2 ? DIVIDER : LABEL);
			}
			if (t.kind == Timeline.SPEED && t.on) {   // the stretches that are not 1x
				for (Key k : t.keys) {
					if (k.speed != 1) {
						span(gr, tx(k.t), ry + 4, tx(Timeline.speedEnd(k.t)), ry + ROW_H - 4, 0x30FFE24D);
					}
				}
			}
			if (t.keys.isEmpty()) {
				String empty = t.kind == Timeline.CAM ? (Timeline.indexIn(t) == 1
						? "click + to keep the camera as it is now, at the playhead" : "(no keys)")
						: t.kind == Timeline.ZOOM ? "(no keys: the zoom stays as you set it)"
						: t.kind == Timeline.SPEED ? "(no keys: normal speed)"
						: t.kind == Timeline.DAY ? "(no keys: one key holds the time, more move the sun)"
						: t.focusMode == Timeline.F_LINK ? "(no keys: + focuses on your character from the playhead)"
						: t.focusMode == Timeline.F_POINT ? "(no keys: click what to focus on, then +)"
						: "(no keys: click a mob, object or spot, then +)";
				Ui.text(gr, empty, tx0 + 4, cy - hf / 2 - 1, hf, HINT, false);
			}
			for (Key k : t.keys) {
				float kx = tx(k.t);
				if (!inView(kx)) {
					continue;
				}
				boolean sel = k == selKey;
				int col = sel ? ACCENT : VALUE;
				if (k.ease == 2) {
					float s = 4.5f * 0.8f;
					Ui.fill(gr, kx - s, cy - s, kx + s, cy + s, col);
				} else {
					diamond(gr, kx, cy, 4.5f, col);
					if (k.ease == 1) {
						Ui.disc(gr, kx, cy, 1.4f, BAR);
					}
				}
				if (t.kind == Timeline.ZOOM) {
					Ui.text(gr, String.format(Locale.ROOT, "%.0fmm", k.zoomMm), kx + 6, cy - hf / 2 - 1, hf, LABEL, false);
				} else if (t.kind == Timeline.FOCUS) {
					String s = k.mode == Timeline.F_POINT ? "Point" : k.mode == Timeline.F_LINK ? playerName() : k.name;
					if (t.on && Timeline.rackStart(k) < k.t) {   // how long focus takes to get there
						span(gr, tx(Timeline.rackStart(k)), cy + 4, kx, cy + 4 + Math.max(px, 1), ACCENT);
					}
					Ui.text(gr, s, kx + 6, cy - hf / 2 - 1, hf, LABEL, false);
				} else if (t.kind == Timeline.DAY) {
					Ui.text(gr, TimeWeather.hhmm(k.day), kx + 6, cy - hf / 2 - 1, hf, LABEL, false);
				} else if (t.kind == Timeline.SPEED) {
					String s = Timeline.num2(k.speed) + "x";
					double end = Timeline.speedEnd(k.t);
					String all = s + "   " + Timeline.clock(Timeline.playSeconds(k.t, Math.max(k.t, end)));
					Ui.text(gr, k.speed != 1 && tx(end) - kx > Ui.textW(all, hf) + 14 ? all : s, kx + 6, cy - hf / 2 - 1, hf, LABEL, false);
				}
			}
		}
		float rowsEnd = rowsY + visibleRows * ROW_H;
		if (rows.size() > visibleRows) {
			Ui.fill(gr, x1 - 4, rowsY, x1 - 1, rowsEnd, 0x20FFFFFF);
			float th = (rowsEnd - rowsY) * visibleRows / rows.size();
			float ty = rowsY + (rowsEnd - rowsY - th) * scroll / Math.max(1, rows.size() - visibleRows);
			Ui.fill(gr, x1 - 4, ty, x1 - 1, ty + th, 0xA0FFFFFF);
		}

		// In / Out
		if (Timeline.inPt >= 0 || Timeline.outPt >= 0) {
			float a = Timeline.inPt >= 0 ? tx(Timeline.inPt) : tx0, b = Timeline.outPt >= 0 ? tx(Timeline.outPt) : tx1;
			span(gr, tx0, rulerY, a, rowsEnd, 0x70000000);
			span(gr, b, rulerY, tx1, rowsEnd, 0x70000000);
			if (Timeline.inPt >= 0 && inView(a)) {
				Ui.fill(gr, a, rulerY, a + px, rowsEnd, RANGE);
				Ui.fill(gr, a, rulerY, a + 5, rulerY + px, RANGE);
				Ui.text(gr, "IN", a + 2, rulerY + 2, hf, RANGE, false);
			}
			if (Timeline.outPt >= 0 && inView(b)) {
				Ui.fill(gr, b, rulerY, b + px, rowsEnd, RANGE);
				Ui.fill(gr, b - 5, rulerY, b, rulerY + px, RANGE);
				Ui.text(gr, "OUT", b - 2 - Ui.textW("OUT", hf), rulerY + 2, hf, RANGE, false);
			}
		}
		// playhead
		float hx = tx(Timeline.head);
		if (inView(hx)) {
			Ui.fill(gr, hx, rulerY, hx + px, y1, ERROR);
			Ui.tri(gr, hx - 4, rulerY, hx + 4, rulerY, hx, rulerY + 5, ERROR);
		}
		// zoomed in: which part of the whole is shown
		if (zoomedIn()) {
			float[] b = bar();
			Ui.fill(gr, tx0, y1 - 4, tx1, y1 - 1, 0x20FFFFFF);
			Ui.fill(gr, b[0], y1 - 4, b[1], y1 - 1, dragBar || onBar(mx, my) ? ACCENT : 0xA0FFFFFF);
		}

		if (popup != null) {
			drawPopup(gr, mx, my);
		}
	}

	private static void gameplayRow(GuiGraphicsExtractor gr, float ry, float cy, float lf, float hf, float mx, float my) {
		Takes.Take t = Timeline.take();
		boolean idle = !Timeline.playing;
		Ui.text(gr, Takes.recording() ? "GAMEPLAY (REC)" : GAMEPLAY, x0 + 6, cy - lf / 2 - 1, lf, Takes.recording() ? ERROR : LABEL, false);
		float ix = tx0 - 10;
		Ui.textCentered(gr, "...", ix, cy - lf / 2 - 2, lf, hot(mx, my, ix, cy, 6) && idle ? ACCENT : idle ? VALUE : HINT, false);
		if (t != null) {
			span(gr, tx(0), ry + 3, tx(t.seconds()), ry + ROW_H - 3, 0x6038A060);
			Ui.text(gr, t.name + "  " + Timeline.clock(t.seconds()), tx0 + 4, cy - hf / 2 - 1, hf, VALUE, false);
		} else {
			Ui.text(gr, "live world (" + Photomode.keyName("record") + " records gameplay)", tx0 + 4, cy - hf / 2 - 1, hf, HINT, false);
		}
	}

	private static void gameplayMenu(float x, float y) {
		rebuild = null;
		List<Item> l = new ArrayList<>();
		l.add(hdr("Play:"));
		Takes.Take now = Timeline.take();
		l.add(new Item("Live world", now == null ? 2 : 0, () -> pickTake(null), null));
		for (TakeFile.Saved s : TakeFile.saved()) {
			l.add(new Item(s.name() + "  " + Timeline.clock(s.seconds()), now != null && now.name.equals(s.name()) ? 2 : 0,
					() -> pickTake(s.name()), () -> {
						if (Timeline.take() != null && Timeline.take().name.equals(s.name())) {
							pickTake(null);
						}
						TakeFile.delete(s.name());
					}));
		}
		l.add(it((Takes.recording() ? "Stop recording (" : "Record gameplay (") + Photomode.keyName("record") + ")", Takes::toggleRecording));
		openPopup(l, x, y - 8);
	}

	private static void pickTake(String name) {
		Takes.Take t = name == null ? null : TakeFile.load(name);
		if (name != null && t == null) {
			Toast.error("That take could not be read");
			return;
		}
		Timeline.snapshot();
		Timeline.useTake(t);
	}

	private static boolean ctrlDown() {
		long win = Input.window();
		return GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_CONTROL) == GLFW.GLFW_PRESS
				|| GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_CONTROL) == GLFW.GLFW_PRESS;
	}

	private static boolean shiftDown() {
		if (SettingsPanelScreen.shiftHeld()) {
			return true;
		}
		long win = Input.window();
		return GLFW.glfwGetKey(win, GLFW.GLFW_KEY_LEFT_SHIFT) == GLFW.GLFW_PRESS
				|| GLFW.glfwGetKey(win, GLFW.GLFW_KEY_RIGHT_SHIFT) == GLFW.GLFW_PRESS;
	}

	private static String fmtG(double t) {
		return t == Math.rint(t) ? String.valueOf((long) t) : String.format(Locale.ROOT, "%.1f", t);
	}

	private static boolean hot(float mx, float my, float cx, float cy, float r) {
		return Math.abs(mx - cx) <= r && Math.abs(my - cy) <= r;
	}

	private static void diamond(GuiGraphicsExtractor gr, float x, float y, float s, int col) {
		Ui.tri(gr, x - s, y, x, y - s, x + s, y, col);
		Ui.tri(gr, x - s, y, x + s, y, x, y + s, col);
	}

	private static float button(GuiGraphicsExtractor gr, String text, String id, float x, float mx, float my, boolean enabled,
			boolean lit) {
		float fb = Ui.FONT * 1.1f, bw = Ui.textW(text, fb) + 12, by = y0 + 4;
		boolean hov = enabled && mx >= x && mx < x + bw && my >= by && my < by + BTN_H;
		Ui.fill(gr, x, by, x + bw, by + BTN_H, hov ? HOVER : lit ? SELECT : 0x14FFFFFF);
		Ui.text(gr, text, x + 6, by + (BTN_H - fb) / 2 - 1, fb, !enabled ? HINT : lit || hov ? ACCENT : VALUE, false);
		btns.add(new float[] {x, by, x + bw, by + BTN_H, enabled ? 1 : 0});
		btnIds.add(id);
		return x + bw;
	}

	private static void drawPopup(GuiGraphicsExtractor gr, float mx, float my) {
		float f = Ui.FONT * 1.1f;
		popOff = Math.max(0, Math.min(popOff, popup.size() - popRows));
		Ui.fill(gr, popX, popY, popX + popW, popY + popRows * 15, POPUP_BG);
		Ui.frame(gr, popX, popY, popX + popW, popY + popRows * 15, Ui.px(), BORDER);
		if (popRows < popup.size()) {
			float all = popRows * 15, size = Math.max(8, all * popRows / popup.size());
			float at = popY + (all - size) * popOff / (popup.size() - popRows);
			Ui.fill(gr, popX + popW - 3, at, popX + popW - 1, at + size, LABEL);
		}
		for (int i = popOff; i < popOff + popRows; i++) {
			Item itm = popup.get(i);
			float ry = popY + (i - popOff) * 15;
			boolean hov = itm.kind() != 1 && mx >= popX && mx < popX + popW && my >= ry && my < ry + 15;
			if (hov) {
				Ui.fill(gr, popX, ry, popX + popW, ry + 15, HOVER);
			}
			int col = itm.kind() == 1 ? LABEL : itm.kind() == 3 ? ERROR : itm.kind() == 2 || hov ? ACCENT : VALUE;
			String s = (itm.kind() == 2 ? "> " : "") + itm.text();
			Ui.text(gr, s, popX + (itm.kind() == 1 ? 6 : 10), ry + (15 - f) / 2 - 1, f, col, false);
			if (itm.del() != null) {
				boolean asking = delAsk == i && System.currentTimeMillis() - delAt < 3000;
				String d = asking ? "delete?" : "x";
				Ui.text(gr, d, popX + popW - 8 - Ui.textW(d, f), ry + (15 - f) / 2 - 1, f, asking ? ERROR : HINT, false);
			}
		}
	}

	// ------------------------------------------------------------------ mouse

	public static boolean contains(float mx, float my) {
		return mx >= x0 && mx < x1 && my >= y0 && my < y1 || popup != null && inPopup(mx, my);
	}

	private static boolean inPopup(float mx, float my) {
		return mx >= popX && mx < popX + popW && my >= popY && my < popY + popRows * 15;
	}

	/** Mouse press; true = used. button 0 left, 1 right, 2 middle. */
	public static boolean mouseClicked(float mx, float my, int button, boolean dbl) {
		List<Item> was = popup;
		if (was != null && !inPopup(mx, my) && opener != null && mx >= opener[0] && mx < opener[2] && my >= opener[1] && my < opener[3]) {
			popup = null;
			typing = 0;
			return true;
		}
		boolean inside = was != null && inPopup(mx, my), used = clicked(mx, my, button);
		if (popup != null && popup != was && !inside) {
			opener = new float[] {mx - 6, my - 6, mx + 6, my + 6};
			for (float[] b : btns) {
				if (mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) {
					opener = b;
				}
			}
		}
		return used;
	}

	private static boolean clicked(float mx, float my, int button) {
		if (popup != null) {
			if (inPopup(mx, my)) {
				int i = Math.min(popup.size() - 1, popOff + (int) ((my - popY) / 15));
				Item itm = popup.get(i);
				if (itm.kind() == 1) {
					return true;
				}
				if (itm.del() != null && mx > popX + popW - 50) {
					if (delAsk == i && System.currentTimeMillis() - delAt < 3000) {
						itm.del().run();
						popup = null;
						typing = 0;
					} else {
						delAsk = i;
						delAt = System.currentTimeMillis();
					}
					return true;
				}
				List<Item> was = popup;
				reopen = false;
				itm.run().run();
				if (reopen || itm.kind() == 4 || itm.kind() == 2) {
					if (rebuild != null && popup == was) {
						int off = popOff;
						rebuild.run();
						popOff = off;
					}
				} else if (popup == was) {
					popup = null;
				}
				if (popup == null) {
					typing = 0;   // a half-typed speed or length ends with its menu
				}
				return true;
			}
			popup = null;
			typing = 0;
			if (!contains(mx, my)) {
				return false;   // closes, the event passes on
			}
		}
		if (!(mx >= x0 && mx < x1 && my >= y0 && my < y1)) {
			return false;
		}
		// buttons
		for (int i = 0; i < btns.size(); i++) {
			float[] b = btns.get(i);
			if (mx >= b[0] && mx < b[2] && my >= b[1] && my < b[3]) {
				if (Timeline.playing && button == 0 && !btnIds.get(i).equals("play")) {
					Timeline.stop(false);
				}
				if (b[4] > 0 && button != 2) {
					pressButton(btnIds.get(i), b);
				}
				return true;
			}
		}
		if (Timeline.playing && button == 0) {
			Timeline.stop(false);   // a click anywhere else on the strip pauses (the PLAY button toggles by itself)
		}
		if (my >= rulerY && my < rulerY + RULER_H && mx >= tx0) {
			if (button == 0) {
				dragHead = true;
				Timeline.scrub(tAt(mx), ctrlDown());
			}
			return true;
		}
		if (onBar(mx, my)) {
			if (button == 0) {
				float[] b = bar();
				barGrab = mx >= b[0] && mx < b[1] ? mx - b[0] : (b[1] - b[0]) / 2;
				dragBar = true;
				dragBarTo(mx);
			}
			return true;
		}
		int r = (int) ((my - rowsY) / ROW_H);
		if (my < rowsY || r >= visibleRows) {
			return true;
		}
		Object o = rows.get(r + scroll);
		float cy = rowsY + r * ROW_H + ROW_H / 2;
		if (o instanceof Integer kind) {
			if (button == 0 && mx < tx0) {
				folded[kind] = !folded[kind];
			}
			return true;
		}
		if (o == GAMEPLAY) {
			if (button == 1 || button == 0 && hot(mx, my, tx0 - 10, cy, 6)) {
				gameplayMenu(mx, cy);
			} else if (button == 0 && mx >= tx0) {
				dragHead = true;
				Timeline.scrub(tAt(mx), ctrlDown());
			}
			return true;
		}
		Track t = (Track) o;
		if (mx < tx0) {
			if (Timeline.playing) {
				return true;
			}
			float ix = tx0 - 10;
			if (hot(mx, my, ix, cy, 6)) {
				rowMenu(t, ix, cy);
			} else if (hot(mx, my, ix - 14, cy, 6) && button == 0) {
				addKey(t, ix - 14, cy);
			} else if (hot(mx, my, ix - 28, cy, 6) && button == 0) {
				t.on = !t.on;
				Toast.show(t.on ? "Track on" : "Track off: left out when playing");
			} else if (button == 0) {
				selRow = t;
			} else if (button == 1) {
				rowMenu(t, mx, cy);
			}
			return true;
		}
		// a key?
		Key hit = null;
		for (Key k : t.keys) {
			if (Math.abs(tx(k.t) - mx) <= 6) {
				hit = k;
			}
		}
		if (hit != null) {
			Key k = hit;
			if (button == 1) {
				keyMenu(t, k, mx, cy);
			} else if (button == 2) {
				if (t.kind != Timeline.FOCUS) {
					Timeline.snapshot();
					k.ease = (k.ease + 1) % 6;
					Toast.show("Key: " + Timeline.EASES[k.ease]);
				}
			} else {
				selTrack = t;
				selKey = k;
				selRow = t;
				long now = System.currentTimeMillis();
				if (lastClickKey == k && now - lastKeyClick < 400) {
					Timeline.goToKey(t, k);
					lastClickKey = null;
				} else {
					lastClickKey = k;
					lastKeyClick = now;
					dragKey = true;
					keyMoved = false;
					pressX = mx;
				}
			}
			return true;
		}
		if (button == 1) {
			spotMenu(t, tAt(mx), mx, cy);
		} else if (button == 0) {
			dragHead = true;
			Timeline.scrub(tAt(mx), ctrlDown());
		}
		return true;
	}

	public static boolean mouseDragged(float mx, float my) {
		if (dragBar) {
			dragBarTo(mx);
			return true;
		}
		if (dragHead) {
			double t = Math.min(tAt(mx), Math.max(Timeline.length(), Timeline.viewStart() + Timeline.viewSpan()));
			if (shiftDown()) {
				double best = t, bd = 8;
				for (Track tr : Timeline.tracks) {
					for (Key k : tr.keys) {
						float d = Math.abs(tx(k.t) - mx);
						if (d < bd) {
							bd = d;
							best = k.t;
						}
					}
				}
				t = best;
			}
			Timeline.scrub(t, ctrlDown());
			return true;
		}
		if (dragKey && selKey != null) {
			if (!keyMoved && Math.abs(mx - pressX) < 3) {
				return true;
			}
			if (!keyMoved) {
				keyMoved = true;
				Timeline.snapshot();
				Timeline.heldLength = Timeline.length();
			}
			double t = tAt(mx);
			if (shiftDown() && Math.abs(tx(Timeline.head) - mx) <= 8) {
				t = Timeline.head;
			}
			selKey.t = Math.max(0, t);
			return true;
		}
		return false;
	}

	public static boolean mouseReleased() {
		boolean was = dragHead || dragKey || dragBar;
		dragBar = false;
		dragHead = false;
		if (dragKey && keyMoved && selTrack != null) {
			selTrack.keys.sort((a, b) -> Double.compare(a.t, b.t));
		}
		dragKey = false;
		Timeline.heldLength = -1;
		return was;
	}

	public static boolean mouseScrolled(float mx, float my, double dy) {
		if (popup != null && inPopup(mx, my)) {
			popOff = Math.max(0, Math.min(popOff + (dy > 0 ? -1 : 1), popup.size() - popRows));
			delAsk = -1;
			return true;
		}
		if (mx >= tx0 && mx < x1 && my >= rulerY && my < rulerY + RULER_H) {
			Timeline.zoomView(dy > 0 ? -1 : 1, tAt(mx));   // wheel up = closer, down = more seconds
			return true;
		}
		// over the tracks: along in time (all of it shown: through the rows, as over their names)
		if (mx >= tx0 && mx < x1 && my >= rowsY && my < y1 && zoomedIn()) {
			Timeline.scrollView(Timeline.viewStart() + (dy > 0 ? -0.15 : 0.15) * Timeline.viewSpan());
			return true;
		}
		if (mx >= x0 && mx < x1 && my >= rowsY && my < y1) {
			scroll += dy > 0 ? -1 : 1;
			return true;
		}
		return mx >= x0 && mx < x1 && my >= y0 && my < y1;
	}

	// ------------------------------------------------------------------ menus

	private static void pressButton(String id, float[] b) {
		switch (id) {
			case "takes" -> gameplayMenu(b[0], b[1] + 8);
			case "start" -> Timeline.head = Timeline.rangeStart();
			case "prev" -> {
				double[] k = Timeline.prevNextKey(false);
				Timeline.head = k == null ? 0 : k[0];
			}
			case "next" -> {
				double[] k = Timeline.prevNextKey(true);
				if (k != null) {
					Timeline.head = k[0];
				}
			}
			case "play" -> Timeline.togglePlay();
			case "record" -> Takes.toggleRecording();
			case "track" -> {
				rebuild = null;
				List<Item> l = new ArrayList<>();
				l.add(hdr("Add a track:"));
				l.add(it("Camera", () -> addTrack(Timeline.CAM, 0)));
				l.add(it("Zoom", () -> addTrack(Timeline.ZOOM, 0)));
				l.add(it("Speed", () -> addTrack(Timeline.SPEED, 0)));
				l.add(it("Daytime", () -> addTrack(Timeline.DAY, 0)));
				l.add(it("Focus: my character", () -> addTrack(Timeline.FOCUS, Timeline.F_LINK)));
				l.add(it("Focus: focus point", () -> addTrack(Timeline.FOCUS, Timeline.F_POINT)));
				l.add(it("Focus: selected mob, object or spot", () -> addTrack(Timeline.FOCUS, Timeline.F_TARGET)));
				openPopup(l, b[0], b[1]);
			}
			case "export" -> {
				rebuild = null;
				List<Item> l = new ArrayList<>();
				boolean range = Timeline.inPt >= 0 || Timeline.outPt >= 0;
				l.add(hdr(String.format(Locale.ROOT, "Records %s to %s as a video %s", Timeline.clock(Timeline.rangeStart()),
						Timeline.clock(Timeline.rangeEnd()), range ? "(your In / Out range)" : "(the whole shot: I / O set a range)")));
				l.add(hdr("Video length: " + Timeline.clock(Timeline.playSeconds())));
				l.add(it("Export at 30 fps", () -> Timeline.export(30)));
				l.add(it("Export at 60 fps", () -> Timeline.export(60)));
				l.add(hdr("Saves to " + PhotoCapture.saveDir().getAbsolutePath()));
				l.add(it("Open the video folder", () -> Mc.openFolder(PhotoCapture.saveDir())));
				openPopup(l, b[0], b[1]);
			}
			case "more" -> {
				rebuild = () -> pressButton("more", b);
				List<Item> l = new ArrayList<>();
				l.add(hdr("When it reaches the end:"));
				for (int i = 0; i < 3; i++) {
					int k = i;
					l.add(opt(Timeline.END_MODES[i], Timeline.endMode == i, () -> Timeline.endMode = k));
				}
				l.add(hdr("Wait before moving:"));
				for (int i = 0; i < Timeline.WAITS.length; i++) {
					int k = i;
					l.add(opt(i == 0 ? "No wait" : Timeline.WAITS[i] + " s", Timeline.waitIndex == i, () -> Timeline.waitIndex = k));
				}
				l.add(hdr("While playing:"));
				l.add(opt("Keep the menus up", !Timeline.hideWhilePlaying, () -> Timeline.hideWhilePlaying = false));
				l.add(opt("Hide the menus", Timeline.hideWhilePlaying, () -> Timeline.hideWhilePlaying = true));
				l.add(hdr("Save for later:"));
				l.add(it("Save this timeline", Timeline::save));
				for (File f : Timeline.saved()) {
					l.add(new Item("Load: " + Timeline.stem(f), 0, () -> Timeline.load(f), () -> Timeline.delete(f)));
				}
				l.add(hdr("Clean up:"));
				if (Timeline.inPt >= 0 || Timeline.outPt >= 0) {
					l.add(it("Clear the In / Out range", () -> {
						Timeline.inPt = Timeline.outPt = -1;
					}));
				}
				l.add(ask("clearall", "Clear the whole timeline", "Click again to clear everything", Timeline::clearAll));
				openPopup(l, b[0], b[1]);
			}
			default -> {
			}
		}
	}

	/** Undo / Redo made every track and key anew: nothing may hold on to the old ones. */
	static void forgetKeys() {
		popup = null;
		typing = 0;
		selTrack = null;
		selKey = null;
		selRow = null;
		lastClickKey = null;
		dragKey = false;
	}

	/** A speed or length is being typed: the keys are its. */
	static boolean typing() {
		return typing > 0 && popup != null;
	}

	private static void startTyping(int what) {
		typing = what;
		typed = "";
	}

	/** Keys while a speed or length is typed: all of them stay here. */
	private static void typeKey(int key) {
		char c = 0;
		if (key >= GLFW.GLFW_KEY_0 && key <= GLFW.GLFW_KEY_9) {
			c = (char) ('0' + key - GLFW.GLFW_KEY_0);
		} else if (key >= GLFW.GLFW_KEY_KP_0 && key <= GLFW.GLFW_KEY_KP_9) {
			c = (char) ('0' + key - GLFW.GLFW_KEY_KP_0);
		} else if (key == GLFW.GLFW_KEY_PERIOD || key == GLFW.GLFW_KEY_KP_DECIMAL) {
			c = '.';
		} else if (key == GLFW.GLFW_KEY_SEMICOLON && typing != 1) {
			c = ':';
		}
		if (c != 0) {
			typed = typed.length() < 12 ? typed + c : typed;
		} else if (key == GLFW.GLFW_KEY_BACKSPACE) {
			typed = typed.isEmpty() ? "" : typed.substring(0, typed.length() - 1);
		} else if (key == GLFW.GLFW_KEY_ESCAPE) {
			typing = 0;
		} else if (key == GLFW.GLFW_KEY_ENTER || key == GLFW.GLFW_KEY_KP_ENTER) {
			if (typing == 3) {
				int day = TimeWeather.ticksOf(typed);
				if (day >= 0) {
					typing = 0;
					popup = null;
					dayPick.accept(day);
				}
				return;
			}
			double v = Timeline.seconds(typed);
			if (v > 0) {
				int what = typing;
				typing = 0;
				popup = null;
				(what == 1 ? speedPick : lengthPick).accept(v);
				return;
			}
			Toast.show(typing == 1 ? "Enter a speed, e.g. 3 or 0.4" : "Enter a length, e.g. 45, 20:00 or 1:00:00");
		}
		if (rebuild != null) {
			rebuild.run();
		}
	}

	/** "+": a speed row asks how fast; the others keep what is in the picture now. */
	private static void addKey(Track t, float x, float y) {
		if (t.kind == Timeline.SPEED) {
			typing = 0;
			addSpeedMenu(t, Timeline.head, x, y);
		} else if (t.kind == Timeline.DAY) {
			typing = 0;
			addDayMenu(t, Timeline.head, x, y);
		} else {
			Timeline.addKey(t);
		}
	}

	private static void addSpeedMenu(Track t, double at, float x, float y) {
		rebuild = () -> addSpeedMenu(t, at, x, y);
		List<Item> l = new ArrayList<>();
		l.add(hdr("Speed from " + Timeline.clock(at) + ":"));
		speeds(l, -1, at, s -> {
			Timeline.head = at;
			Timeline.addSpeed(t, s);
		}, s -> Timeline.addStretch(t, at, s));
		openPopup(l, x, y - 8);
	}

	private static java.util.function.IntConsumer dayPick;

	private static void addDayMenu(Track t, double at, float x, float y) {
		rebuild = () -> addDayMenu(t, at, x, y);
		List<Item> l = new ArrayList<>();
		l.add(hdr("Daytime at " + Timeline.clock(at) + ":"));
		int now = (int) TimeWeather.dayTicks();
		l.add(it("As it is now (" + TimeWeather.hhmm(now) + ")", () -> addDayAt(t, at, now)));
		days(l, -1, d -> addDayAt(t, at, d));
		openPopup(l, x, y - 8);
	}

	private static void addDayAt(Track t, double at, int day) {
		Timeline.head = at;
		Timeline.addDay(t, day);
	}

	private static final String[] DAYS = {"Sunrise", "Noon", "Sunset", "Midnight"};

	/** Quick times and a row to type any other; {@code now} = the key's own (-1: a new key). */
	private static void days(List<Item> l, int now, java.util.function.IntConsumer pick) {
		dayPick = pick;
		boolean own = now >= 0;
		for (int i = 0; i < 4; i++) {
			int d = i * 6000;
			own &= now != d;
			l.add(new Item(DAYS[i] + " (" + TimeWeather.hhmm(d) + ")", now == d ? 2 : 0, () -> pick.accept(d), null));
		}
		l.add(opt(typing == 3 ? "Time (HH:MM): " + typed + "_" : "Type a time" + (own ? " (" + TimeWeather.hhmm(now) + ")" : ""),
				typing == 3 || own, () -> startTyping(3)));
	}

	/** What a typed speed and a typed length go to. */
	private static java.util.function.DoubleConsumer speedPick, lengthPick;

	/** Quick choices and a row to type any other; {@code now} = the key's own (-1: a new key). */
	private static void speeds(List<Item> l, double now, double at, java.util.function.DoubleConsumer pick,
			java.util.function.DoubleConsumer length) {
		speedPick = pick;
		lengthPick = length;
		double end = Timeline.speedEnd(at);
		boolean own = now > 0;
		for (double s : Timeline.SPEEDS) {
			own &= now != s;
			l.add(new Item(Timeline.num(s) + "x", now == s ? 2 : 0, () -> pick.accept(s), null));
		}
		l.add(opt(typing == 1 ? "Speed: " + typed + "_" : "Type a speed" + (own ? " (" + Timeline.num(now) + "x)" : ""), typing == 1 || own,
				() -> startTyping(1)));
		if (end - at > 0.05 || Timeline.take() == null) {
			l.add(opt(typing == 2 ? "Length (m:ss): " + typed + "_" : "Type a length"
					+ (now > 0 && end > at ? " (" + Timeline.clock(Timeline.playSeconds(at, end)) + ")" : ""), typing == 2, () -> startTyping(2)));
		}
	}

	/** A new row, selected and in sight. */
	private static void addTrack(int kind, int focusMode) {
		Track t = Timeline.addTrack(kind, focusMode);
		folded[kind] = false;
		selRow = t;
		buildRows();
		int at = rows.indexOf(t);
		int shown = Math.min(rows.size(), maxRows());
		scroll = Math.max(at - shown + 1, Math.min(scroll, at));
	}

	private static int maxRows() {
		return Math.max(3, (int) ((Ui.h() * 0.45f - 20 - 13 - 11) / 17) - 1);
	}

	private static String rackLabel(double r) {
		return r < 0 ? "From the last key" : r == 0 ? "Jump" : Timeline.num(r) + " s";
	}

	private static String kindName(Track t) {
		return t.kind == Timeline.CAM ? "Camera " + Timeline.indexIn(t) : t.kind == Timeline.ZOOM ? "Zoom" : t.kind == Timeline.SPEED ? "Speed" : t.kind == Timeline.DAY ? "Daytime" : "Focus";
	}

	private static void keyMenu(Track t, Key k, float x, float y) {
		rebuild = () -> keyMenu(t, k, x, y);
		List<Item> l = new ArrayList<>();
		if (t.kind != Timeline.FOCUS) {
			if (t.kind == Timeline.SPEED) {
				l.add(hdr("Speed from " + Timeline.clock(k.t) + ":"));
				speeds(l, k.speed, k.t, s -> {
					Timeline.snapshot();
					k.speed = s;
				}, s -> {
					Timeline.snapshot();
					Timeline.setStretch(t, k, s);
				});
			}
			if (t.kind == Timeline.DAY) {
				l.add(hdr("Daytime at " + Timeline.clock(k.t) + ":"));
				days(l, k.day, d -> {
					Timeline.snapshot();
					k.day = d;
					Timeline.goToKey(t, k);
				});
			}
			l.add(hdr(String.format(Locale.ROOT, "%s key at %s: move to the next key", kindName(t), Timeline.clock(k.t))));
		}
		for (int i = 0; i < 6 && t.kind != Timeline.FOCUS; i++) {
			int e = i;
			l.add(opt(Timeline.EASES[i], k.ease == i, () -> {
				Timeline.snapshot();
				k.ease = e;
			}));
		}
		if (t.kind == Timeline.FOCUS) {
			l.add(hdr(String.format(Locale.ROOT, "Focus on %s at %s", Timeline.focusLabel(k), Timeline.clock(k.t))));
			if (Timeline.merged(Timeline.FOCUS).indexOf(k) > 0) {
				l.add(hdr("Pull focus over:"));
				for (double r : Timeline.RACKS) {
					l.add(opt(rackLabel(r), Timeline.rackOf(k) == r, () -> {
						Timeline.snapshot();
						k.rack = r;
					}));
				}
			}
			l.add(hdr("Key:"));
		}
		l.add(it("Go to this key", () -> Timeline.goToKey(t, k)));
		if (t.kind != Timeline.SPEED && t.focusMode != Timeline.F_LINK) {
			l.add(it(t.kind == Timeline.CAM ? "Set to the camera as it is now" : t.kind == Timeline.ZOOM ? "Set to the zoom as it is now"
					: t.kind == Timeline.DAY ? "Set to the daytime as it is now"
					: "Set to the focus as it is now", () -> Timeline.setToNow(t, k)));
		}
		l.add(it("Delete key", () -> {
			Timeline.deleteKey(t, k);
			if (selKey == k) {
				selKey = null;
			}
		}));
		openPopup(l, x, y - 8);
	}

	private static void spotMenu(Track t, double at, float x, float y) {
		rebuild = null;
		List<Item> l = new ArrayList<>();
		l.add(hdr(String.format(Locale.ROOT, "At %s:", Timeline.clock(at))));
		l.add(it("Add a " + kindName(t) + " key here", () -> {
			if (t.kind == Timeline.SPEED || t.kind == Timeline.DAY) {
				typing = 0;
				if (t.kind == Timeline.SPEED) {
					addSpeedMenu(t, at, x, y);
				} else {
					addDayMenu(t, at, x, y);
				}
				return;
			}
			double h = Timeline.head;
			Timeline.head = at;
			Timeline.addKey(t);
			Timeline.head = h;
		}));
		l.add(it("Move the playhead here", () -> Timeline.head = at));
		l.add(it("Set the In point here", () -> {
			double h = Timeline.head;
			Timeline.head = at;
			Timeline.setIn();
			Timeline.head = h;
		}));
		l.add(it("Set the Out point here", () -> {
			double h = Timeline.head;
			Timeline.head = at;
			Timeline.setOut();
			Timeline.head = h;
		}));
		openPopup(l, x, y - 8);
	}

	private static void rowMenu(Track t, float x, float y) {
		rebuild = () -> rowMenu(t, x, y);
		List<Item> l = new ArrayList<>();
		l.add(hdr(Timeline.rowName(t) + ":"));
		l.add(it("Add a key at the playhead", () -> addKey(t, x, y)));
		l.add(it("Clear its keys", () -> Timeline.clearKeys(t)));
		if (t.kind == Timeline.CAM && Timeline.of(Timeline.CAM).size() > 1) {
			l.add(ask("delcam" + System.identityHashCode(t), "Delete this camera", "Click again to delete this camera",
					() -> Timeline.removeTrack(t)));
		} else if (t.kind != Timeline.CAM) {
			l.add(it("Remove this track", () -> Timeline.removeTrack(t)));
		}
		openPopup(l, x, y - 8);
	}

	// ------------------------------------------------------------------ keys

	/** Keys while the Replay tab is shown (Photomode.cpp:1809-1840, 3652-3678); true = used. */
	public static boolean keyPressed(int key, boolean ctrl) {
		if (typing > 0 && popup != null) {
			typeKey(key);
			return true;
		}
		if (rightMouseHeld()) {
			return false;   // flying
		}
		switch (key) {
			case GLFW.GLFW_KEY_I -> {
				if (ctrl) {
					Timeline.inPt = -1;
					Toast.show("In point cleared");
				} else if (!Timeline.playing) {
					Timeline.setIn();
				}
			}
			case GLFW.GLFW_KEY_O -> {
				if (ctrl) {
					Timeline.outPt = -1;
					Toast.show("Out point cleared");
				} else if (!Timeline.playing) {
					Timeline.setOut();
				}
			}
			case GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_BACKSPACE -> {
				if (selKey != null && selTrack != null && selTrack.keys.contains(selKey)) {
					Timeline.deleteKey(selTrack, selKey);
					selKey = null;
					popup = null;   // its menu may still be open
					typing = 0;
				} else {
					return false;
				}
			}
			case GLFW.GLFW_KEY_Z -> {
				if (!ctrl) {
					return false;
				}
				Timeline.undo();
			}
			case GLFW.GLFW_KEY_Y -> {
				if (!ctrl) {
					return false;
				}
				Timeline.redo();
			}
			case GLFW.GLFW_KEY_HOME -> {
				Timeline.head = 0;
				if (Timeline.playing) {
					Timeline.stop(false);
					Timeline.play(false);
				}
			}
			case GLFW.GLFW_KEY_END -> Timeline.head = Timeline.rangeEnd();
			case GLFW.GLFW_KEY_ESCAPE -> {
				if (popup != null) {
					popup = null;
				} else if (Timeline.playing) {
					Timeline.stop(false);
				} else {
					return false;
				}
			}
			default -> {
				return false;
			}
		}
		return true;
	}

	private static String playerName() {
		return FilterSession.focusFollowsOptions()[1];
	}

	public static boolean rightMouseHeld() {
		long win = Input.window();
		return GLFW.glfwGetMouseButton(win, GLFW.GLFW_MOUSE_BUTTON_RIGHT) == GLFW.GLFW_PRESS;
	}
}
