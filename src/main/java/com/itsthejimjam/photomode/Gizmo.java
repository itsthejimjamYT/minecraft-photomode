package com.itsthejimjam.photomode;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * Studio: the handles in the picture for the backdrop and the effects (docs/zelda-ui-spec.md 6.7). Backdrop (its
 * section open): dark disc + yellow ring, X / Y / Z arrows 0.6 m. Effects (their section open): an orange disc on
 * each, the one being edited also gets the ring and 0.5 m arrows. Drag the ring: along the floor; Shift: turn the
 * wall (1 deg a unit) or size the effect (x e^(0.006 a unit)); Ctrl: height. Drag an arrow (within 9 units of its
 * line): along that world axis. Wheel while holding: 0.25 m towards / away (0.35 .. 120 m); Shift: up / down.
 */
final class Gizmo {
	private Gizmo() {
	}

	private static final int COL_X = 0xFFF04646, COL_Y = 0xFF6EDC50, COL_Z = 0xFF4682FF;
	private static final int BD_RING = 0xEBFFE24D, BD_DRAG = 0xEB78DCFF;
	private static final int FX_DISC = 0xC8FF6E1E, FX_RING = 0xF5FF9137;

	/** What is held: 0 none, 1 backdrop, 2 effect. Part: 0 ring, 1..3 arrows. */
	private static int held, part, fx = -1;
	/** What was clicked last, for Delete: 0 nothing, 1 backdrop, 2 an effect. */
	static int lastClicked;
	private static double sx, sy, sz;
	private static float smx, smy, lmx, lmy;
	private static boolean moved;

	static boolean holding() {
		return held != 0;
	}

	private static boolean backdropShown() {
		return Backdrop.on() && Studio.section() == 4 && !Studio.pageOpen();
	}

	private static boolean effectsShown() {
		return Studio.section() == 3 && !Studio.pageOpen() && Effects.count() > 0;
	}

	private static double[] pos(int what, int i) {
		if (what == 1) {
			return new double[] {Backdrop.x, Backdrop.y, Backdrop.z};
		}
		Effects.Fx f = Effects.get(i);
		return new double[] {f.x, f.y, f.z};
	}

	private static void set(int what, int i, double x, double y, double z) {
		if (what == 1) {
			Backdrop.x = x;
			Backdrop.y = y;
			Backdrop.z = z;
		} else {
			Effects.Fx f = Effects.get(i);
			f.x = x;
			f.y = y;
			f.z = z;
		}
	}

	private static float[] tip(double[] p, int axis, float len) {
		return View.project(p[0] + (axis == 1 ? len : 0), p[1] + (axis == 2 ? len : 0), p[2] + (axis == 3 ? len : 0));
	}

	private static float segDist(float px, float py, float ax, float ay, float bx, float by) {
		float dx = bx - ax, dy = by - ay;
		float t = Mth.clamp(((px - ax) * dx + (py - ay) * dy) / Math.max(1e-6f, dx * dx + dy * dy), 0.0f, 1.0f);
		float cx = ax + dx * t, cy = ay + dy * t;
		return (float) Math.sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy));
	}

	/** {what, index, part} under the pointer, or null. */
	private static int[] hit(float mx, float my) {
		if (backdropShown()) {
			int[] h = hitOne(1, 0, 0.6f, mx, my);
			if (h != null) {
				return h;
			}
		}
		if (effectsShown()) {
			int e = Effects.editing();
			if (e >= 0) {
				int[] h = hitOne(2, e, 0.5f, mx, my);
				if (h != null) {
					return h;
				}
			}
			for (int i = 0; i < Effects.count(); i++) {
				double[] p = pos(2, i);
				float[] c = View.project(p[0], p[1], p[2]);
				if (c != null && Math.hypot(mx - c[0], my - c[1]) <= 11.0) {
					return new int[] {2, i, 0};
				}
			}
		}
		return null;
	}

	private static int[] hitOne(int what, int i, float len, float mx, float my) {
		double[] p = pos(what, i);
		float[] c = View.project(p[0], p[1], p[2]);
		if (c == null) {
			return null;
		}
		for (int a = 1; a <= 3; a++) {
			float[] t = tip(p, a, len);
			if (t != null && segDist(mx, my, c[0], c[1], t[0], t[1]) <= 9.0f
					&& Math.hypot(mx - c[0], my - c[1]) > 10.0) {
				return new int[] {what, i, a};
			}
		}
		return Math.hypot(mx - c[0], my - c[1]) <= 11.0 ? new int[] {what, i, 0} : null;
	}

	/** Left press on the picture (Studio tab): true when a handle took it. */
	static boolean press(float mx, float my) {
		int[] h = hit(mx, my);
		if (h == null) {
			return false;
		}
		held = h[0];
		fx = h[1];
		part = h[2];
		lastClicked = held;
		if (held == 2) {
			Effects.edit(fx);
		}
		double[] p = pos(held, fx);
		sx = p[0];
		sy = p[1];
		sz = p[2];
		smx = lmx = mx;
		smy = lmy = my;
		moved = false;
		return true;
	}

	static void drag(float mx, float my, boolean shift, boolean ctrl) {
		if (held == 0 || (held == 2 && fx >= Effects.count())) {
			return;
		}
		if (!moved && Math.hypot(mx - smx, my - smy) < 3.0) {
			return;
		}
		moved = true;
		float dx = mx - lmx, dy = my - lmy;
		float ox = lmx, oy = lmy;
		lmx = mx;
		lmy = my;
		double[] p = pos(held, fx);
		double dist = Math.max(0.5, Math.sqrt((p[0] - View.px) * (p[0] - View.px) + (p[1] - View.py) * (p[1] - View.py)
				+ (p[2] - View.pz) * (p[2] - View.pz)));
		double k = dist * 2.0 * View.tanX / Ui.w();   // blocks per menu unit at its distance
		if (part >= 1) {
			float len = held == 1 ? 0.6f : 0.5f;
			double[] s = {sx, sy, sz};
			float[] c = View.project(sx, sy, sz);
			float[] t = tip(s, part, len);
			if (c == null || t == null) {
				return;
			}
			float ax = t[0] - c[0], ay = t[1] - c[1];
			float along = ((mx - smx) * ax + (my - smy) * ay) / Math.max(1e-3f, ax * ax + ay * ay) * len;
			set(held, fx, sx + (part == 1 ? along : 0), sy + (part == 2 ? along : 0), sz + (part == 3 ? along : 0));
			return;
		}
		if (shift) {
			if (held == 1) {
				Backdrop.turn = Mth.wrapDegrees(Backdrop.turn + dx);
			} else {
				Effects.Fx f = Effects.get(fx);
				f.size = (float) Mth.clamp(f.size * Math.exp(0.006 * dx), 0.05, 30.0);
			}
		} else if (ctrl) {
			set(held, fx, p[0], p[1] - dy * k, p[2]);
		} else {
			double[] g0 = ground(ox, oy, p[1]), g1 = ground(mx, my, p[1]);
			if (g0 != null && g1 != null) {
				double mxv = g1[0] - g0[0], mzv = g1[2] - g0[2];
				double step = Math.sqrt(mxv * mxv + mzv * mzv), most = Math.max(0.25, 0.05 * dist);
				if (step > most) {
					mxv *= most / step;
					mzv *= most / step;
				}
				set(held, fx, p[0] + mxv, p[1], p[2] + mzv);
			}
		}
	}

	private static double[] ground(float mx, float my, double planeY) {
		double[] r = View.ray(mx, my);
		if (Math.abs(r[1]) < 1e-4) {
			return null;
		}
		double t = (planeY - View.py) / r[1];
		if (t <= 0.0 || t * Math.sqrt(r[0] * r[0] + r[1] * r[1] + r[2] * r[2]) > 64.0) {
			return null;
		}
		return new double[] {View.px + r[0] * t, planeY, View.pz + r[2] * t};
	}

	/** Wheel while a handle is held: 0.25 m towards / away (0.35 .. 120 m); Shift: up / down. */
	static boolean wheel(int dir, boolean shift) {
		if (held == 0 || (held == 2 && fx >= Effects.count())) {
			return false;
		}
		double[] p = pos(held, fx);
		if (shift) {
			set(held, fx, p[0], p[1] + 0.25 * dir, p[2]);
			sy += 0.25 * dir;
		} else {
			double dx = p[0] - View.px, dy = p[1] - View.py, dz = p[2] - View.pz;
			double d = Math.max(1e-4, Math.sqrt(dx * dx + dy * dy + dz * dz));
			double k = Mth.clamp(d + 0.25 * dir, 0.35, 120.0) / d;
			double nx = View.px + dx * k, ny = View.py + dy * k, nz = View.pz + dz * k;
			sx += nx - p[0];
			sy += ny - p[1];
			sz += nz - p[2];
			set(held, fx, nx, ny, nz);
		}
		return true;
	}

	static boolean release() {
		boolean was = held != 0;
		held = 0;
		return was;
	}

	/** Esc during a drag: put it back where it was. */
	static boolean cancel() {
		if (held == 0) {
			return false;
		}
		set(held, fx, sx, sy, sz);
		held = 0;
		return true;
	}

	/** Delete / Backspace: the effect last clicked, else the backdrop last clicked; false = neither. */
	static boolean delete() {
		if (lastClicked == 2 && Effects.editing() >= 0) {
			Effects.removeEditing();
			lastClicked = 0;
			Toast.show("Effect removed");
			return true;
		}
		if (lastClicked == 1 && Backdrop.on()) {
			Backdrop.remove();
			lastClicked = 0;
			Toast.show("Backdrop removed");
			return true;
		}
		return false;
	}

	static void draw(GuiGraphicsExtractor gr) {
		if (backdropShown()) {
			double[] p = pos(1, 0);
			float[] c = View.project(p[0], p[1], p[2]);
			if (c != null) {
				Ui.disc(gr, c[0], c[1], 7.0f, 0xC8101010);
				Ui.ring(gr, c[0], c[1], 9.0f, 1.8f, held == 1 ? BD_DRAG : BD_RING);
				arrows(gr, p, c, 0.6f, held == 1 ? part : -1);
				Ui.text(gr, "Backdrop (drag / Shift: turn / Ctrl: height)", c[0] + 13.0f, c[1] - 3.0f, Ui.TEXT,
						held == 1 ? BD_DRAG : BD_RING, true);
			}
		}
		if (effectsShown()) {
			int e = Effects.editing();
			for (int i = 0; i < Effects.count(); i++) {
				double[] p = pos(2, i);
				float[] c = View.project(p[0], p[1], p[2]);
				if (c == null) {
					continue;
				}
				Ui.disc(gr, c[0], c[1], 7.0f, FX_DISC);
				if (i == e) {
					Ui.ring(gr, c[0], c[1], 10.0f, 1.8f, FX_RING);
					arrows(gr, p, c, 0.5f, held == 2 ? part : -1);
					Ui.text(gr, Effects.kindName(i) + " (drag / Shift: size / Ctrl: height)", c[0] + 14.0f, c[1] - 3.0f,
							Ui.TEXT, FX_RING, true);
				}
			}
		}
	}

	private static void arrows(GuiGraphicsExtractor gr, double[] p, float[] c, float len, int active) {
		int[] cols = {COL_X, COL_Y, COL_Z};
		String[] names = {"X", "Y", "Z"};
		for (int a = 1; a <= 3; a++) {
			float[] t = tip(p, a, len);
			if (t == null) {
				continue;
			}
			boolean act = active == a;
			Ui.line(gr, c[0], c[1], t[0], t[1], act ? 3.5f : 2.0f, cols[a - 1]);
			float dx = t[0] - c[0], dy = t[1] - c[1];
			float ln = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy));
			float hx = dx / ln, hy = dy / ln, hs = act ? 9.0f : 7.0f;
			Ui.tri(gr, t[0] + hx * hs, t[1] + hy * hs, t[0] - hy * hs * 0.5f, t[1] + hx * hs * 0.5f,
					t[0] + hy * hs * 0.5f, t[1] - hx * hs * 0.5f, cols[a - 1]);
			Ui.text(gr, names[a - 1], t[0] + hx * (hs + 5.0f) - 3.0f, t[1] + hy * (hs + 5.0f) - 6.0f, Ui.TEXT,
					cols[a - 1], true);
		}
	}

	/** Test: press, drag to, release at menu units. */
	static String testDrag(float x0, float y0, float x1, float y1, boolean shift, boolean ctrl) {
		View.update();
		if (!press(x0, y0)) {
			return "nothing at " + x0 + "," + y0;
		}
		String what = held + "/" + part;
		for (int s = 1; s <= 10; s++) {
			drag(x0 + (x1 - x0) * s / 10.0f, y0 + (y1 - y0) * s / 10.0f, shift, ctrl);
		}
		release();
		return what;
	}

	/** Test: screen point of the held thing's centre or an arrow's tip. */
	static float[] testPoint(int what, int i, int axis) {
		View.update();
		double[] p = pos(what, i);
		return axis == 0 ? View.project(p[0], p[1], p[2]) : tip(p, axis, what == 1 ? 0.6f : 0.5f);
	}
}
