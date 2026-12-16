package com.itsthejimjam.photomode.test;

import java.awt.image.BufferedImage;
import java.io.File;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import javax.imageio.ImageIO;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Lens;
import com.itsthejimjam.photomode.Lights;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SaveStates;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Ui;
import com.itsthejimjam.photomode.View;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/**
 * PM_TILT=1: the tilt-shift lens (James 2026-12-16: "lets add a way to do tilt shift"), measured in the saved photos.
 * A flat cobblestone floor and a cobblestone wall on the left run straight away from a level camera 0.5 m above the
 * floor and 0.5 m from the wall. On such a surface the picture's rows (floor) / columns (wall) are linear in 1 / the
 * distance, as the lens's blur is, so the sharp band's middle is where the tilted sharp plane cuts the surface:
 * 1/z = 1/Df - t k with t = -h / z (k = sin T / f): z = Df (1 - h k). The band is found as the middle of the rows where
 * the photo keeps at least half of the detail it has with Depth of Field off.
 */
final class TiltSteps {
	private TiltSteps() {
	}

	private static ClientGameTestContext c;
	private static PhotomodeClientTest t;
	private static final double H = 0.5;        // camera above the floor / beside the wall, metres
	private static final double Y0 = 300.0;     // floor top
	private static int fails;

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest test) {
		c = context;
		t = test;
		TestServerContext server = world.getServer();
		for (String s : new String[] {"gamerule spawn_mobs false", "gamerule advance_time false", "gamerule advance_weather false",
				"kill @e[type=!player]", "time set 6000", "weather clear",
				"fill -30 299 0 1 299 90 minecraft:cobblestone", "fill 1 300 1 1 308 90 minecraft:cobblestone"}) {
			server.runCommand(s);
		}
		c.runOnClient(mc -> mc.options.cloudStatus().set(net.minecraft.client.CloudStatus.OFF));
		//? if >=26.2 {
		world.getConnection().waitForChunksRender();
		//?} else
		/*world.getClientLevel().waitForChunksRender();*/
		c.waitTicks(20);
		t.note("tilt: render distance " + c.computeOnClient(mc -> mc.options.getEffectiveRenderDistance()));

		menu();
		tilt();
		shift(server);
		tiles();
		miniature(server);
		c.runOnClient(mc -> {
			Lens.reset();
			FilterSession.resetAll();
		});
		t.note("tilt: " + (fails == 0 ? "ALL MEASUREMENTS PASS" : fails + " MEASUREMENT(S) FAILED"));
	}

	private static void verdict(String what, boolean ok) {
		if (!ok) {
			fails++;
		}
		t.note("tilt: " + (ok ? "PASS " : "FAIL ") + what);
	}

	// ------------------------------------------------------------------ menu

	private static boolean on(String cell) {
		return c.computeOnClient(mc -> SettingsPanelScreen.testPoint(cell) != null);
	}

	private static void menu() {
		c.runOnClient(mc -> {
			FilterSession.resetAll();
			Framing.setSizeIndex(0);
		});
		c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		c.waitTicks(5);
		if (!c.computeOnClient(mc -> SettingsPanelScreen.isOpen())) {
			verdict("menu opens on Tab", false);
			return;
		}
		t.point(c, "Camera");
		c.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		c.waitTicks(3);
		// the cells are on the CAMERA tab's second page: the Right key walks the cells and turns the page
		for (int i = 0; i < 12 && !on("Tilt"); i++) {
			c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_RIGHT));
			c.waitTicks(2);
		}
		verdict("menu: Tilt, Shift X, Shift Y on the Camera tab; Tilt Direction hidden at tilt 0",
				on("Tilt") && on("Shift X") && on("Shift Y") && !on("Tilt Direction"));
		t.shot(c, "tilt_menu0");
		if (t.point(c, "Tilt")) {
			c.getInput().scroll(1.0);
			c.waitTicks(2);
			c.getInput().scroll(1.0);
			c.waitTicks(2);
		}
		float tl = c.computeOnClient(mc -> Lens.tiltDeg());
		verdict("menu: two wheel steps up on Tilt = " + tl + " deg (want 1.0), Tilt Direction shown: " + on("Tilt Direction"),
				tl == 1.0f && on("Tilt Direction"));
		if (t.point(c, "Tilt Direction")) {
			c.getInput().scroll(1.0);
			c.waitTicks(2);
		}
		if (t.point(c, "Shift Y")) {
			c.getInput().scroll(-1.0);
			c.waitTicks(2);
		}
		t.shot(c, "tilt_menu1");
		String vals = c.computeOnClient(mc -> Lens.tiltDeg() + " " + Lens.dirDeg() + " " + Lens.shiftXMm() + " " + Lens.shiftYMm());
		verdict("menu: Tilt Direction one step = 5 deg, Shift Y one step down = -0.5 mm: " + vals, vals.equals("1.0 5.0 0.0 -0.5"));
		// a camera placement keeps the lens
		c.runOnClient(mc -> {
			SaveStates.saveCamera();
			Lens.reset();
			SaveStates.pickCamera(SaveStates.cameraCount() - 1);
			SaveStates.loadCamera();
		});
		vals = c.computeOnClient(mc -> Lens.tiltDeg() + " " + Lens.dirDeg() + " " + Lens.shiftXMm() + " " + Lens.shiftYMm());
		verdict("camera placement saved and loaded with the lens: " + vals, vals.equals("1.0 5.0 0.0 -0.5"));
		// middle click = 0
		if (t.point(c, "Tilt")) {
			c.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_MIDDLE));
			c.waitTicks(2);
		}
		verdict("menu: middle click on Tilt = 0, Tilt Direction hidden again",
				c.computeOnClient(mc -> Lens.tiltDeg()) == 0.0f && !on("Tilt Direction"));
		// Depth of Field off hides Tilt (it only moves the blur), not Shift
		c.runOnClient(mc -> {
			Lens.setTiltIndex(30);
			FilterSession.setDofIndex(0);
		});
		c.waitTicks(2);
		verdict("menu: Depth of Field off hides Tilt and Tilt Direction, keeps Shift X / Y",
				!on("Tilt") && !on("Tilt Direction") && on("Shift X") && on("Shift Y"));
		c.runOnClient(mc -> FilterSession.setDofIndex(1));
		c.waitTicks(2);
		// RESET PAGE (this page holds them) and RESET ALL
		if (on("Tilt") && t.point(c, "@bar:RESET PAGE")) {
			c.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			c.waitTicks(3);
		}
		vals = c.computeOnClient(mc -> Lens.tiltDeg() + " " + Lens.dirDeg() + " " + Lens.shiftXMm() + " " + Lens.shiftYMm());
		verdict("RESET PAGE sets the lens straight: " + vals, vals.equals("0.0 0.0 0.0 0.0"));
		c.runOnClient(mc -> {
			Lens.set(3.0f, 90.0f, 2.0f, -2.0f);
			FilterSession.resetAll();
		});
		vals = c.computeOnClient(mc -> Lens.tiltDeg() + " " + Lens.dirDeg() + " " + Lens.shiftXMm() + " " + Lens.shiftYMm());
		verdict("RESET ALL sets the lens straight: " + vals, vals.equals("0.0 0.0 0.0 0.0"));
		c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		c.waitTicks(4);
	}

	// ------------------------------------------------------------------ tilt

	/** The lens for the measurements: f/1.4, focus fixed at the picture's centre, the given focal length (stop index). */
	private static void lens(int focalIndex, int focusMode) {
		c.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setShootModeIndex(1);
			FilterSession.setApertureIndex(0);
			FilterSession.setFocalIndex(focalIndex);
			FilterSession.setFocusModeIndex(focusMode);
			FilterSession.setFocus(0.5f, 0.5f);
			Framing.setSizeIndex(0);
			Framing.setAspect("16:9");
			FreeCam.goTo(0.5, Y0 + H, 0.5, 0.0f, 0.0f, 0.0f);
		});
		c.waitTicks(30);
	}

	private static String photo(String name) {
		c.waitTicks(6);
		t.photo(c, name);
		return name;
	}

	private static File file(String name) {
		return t.outDir.resolve(name + ".png").toFile();
	}

	private static void tilt() {
		// {focal stop, focus mode (FOCUS_M index + 1), focus metres, tilts...}
		run(8, 11, 10.0, 0, new float[] {0.0f, 2.0f, 3.0f, -2.0f, -4.0f});    // 50 mm, floor
		run(12, 12, 15.0, 0, new float[] {0.0f, 4.0f, -4.0f});               // 100 mm, floor
		run(8, 11, 10.0, 90, new float[] {0.0f, 2.0f, -2.0f});               // 50 mm, wall (swing)
		// autofocus on a floor point: the plane turns about it, so that point stays sharp at any tilt
		lens(8, 0);
		c.runOnClient(mc -> {
			FilterSession.setFocus(0.75f, 0.30f);
			FilterSession.setDofIndex(0);
		});
		c.waitTicks(40);
		String ref = photo("tilt_af_ref");
		c.runOnClient(mc -> FilterSession.setDofIndex(1));
		for (float tl : new float[] {0.0f, 3.0f, -3.0f}) {
			c.runOnClient(mc -> Lens.set(tl, 0.0f, 0.0f, 0.0f));
			String n = photo(String.format(Locale.ROOT, "tilt_af_%+.0f", tl));
			BufferedImage a = load(n), r = load(ref);
			if (a == null || r == null) {
				verdict("af " + n + ": picture not read", false);
				continue;
			}
			double want = (1.0 - 0.30) * a.getHeight() - 0.5;
			double got = band(a, r, true, 0.60, 0.92);
			verdict(String.format(Locale.ROOT, "AF point on the floor (0.75, 0.30), tilt %+.1f: sharp row %.1f, the AF point's row %.1f",
					tl, got, want), Math.abs(got - want) <= 4.0);
		}
		c.runOnClient(mc -> Lens.reset());
	}

	/** One focal length and direction: a Depth of Field off reference, then the tilts. */
	private static void run(int focal, int focusMode, double df, int dir, float[] tilts) {
		lens(focal, focusMode);
		c.runOnClient(mc -> FilterSession.setDofIndex(0));
		String tag = (dir == 0 ? "floor" : "wall") + "_" + c.computeOnClient(mc -> FilterSession.focalLengthMm()) + "mm";
		String ref = photo("tilt_" + tag + "_ref");
		c.runOnClient(mc -> FilterSession.setDofIndex(1));
		double tanY = c.computeOnClient(mc -> {
			View.update();
			return (double) View.tanY;
		});
		double f = c.computeOnClient(mc -> FilterSession.currentFocalMm()) / 1000.0;
		for (float tl : tilts) {
			c.runOnClient(mc -> Lens.set(tl, dir, 0.0f, 0.0f));
			String n = photo(String.format(Locale.ROOT, "tilt_%s_%+.0f", tag, tl));
			BufferedImage a = load(n), r = load(ref);
			if (a == null || r == null) {
				verdict(n + ": picture not read", false);
				continue;
			}
			double k = Math.sin(Math.toRadians(tl)) / f;
			double z = df * (1.0 - H * k);   // where the tilted plane cuts the floor / wall
			double want;
			double got;
			if (dir == 0) {
				double ty = -H / z;
				want = (0.5 - ty / (2.0 * tanY)) * a.getHeight() - 0.5;
				got = band(a, r, true, 0.55, 0.95);
			} else {
				double tanX = tanY * a.getWidth() / a.getHeight();
				double tx = -H / z;
				want = (0.5 + tx / (2.0 * tanX)) * a.getWidth() - 0.5;
				got = band(a, r, false, 0.515, 0.60);
			}
			verdict(String.format(Locale.ROOT, "%s tilt %+.1f: plane meets the %s at %.2f m (hinge %.2f m below / beside): "
					+ "sharp %s at %.1f px, predicted %.1f px", tag, tl, dir == 0 ? "floor" : "wall", z,
					tl == 0 ? Double.POSITIVE_INFINITY : f / Math.sin(Math.toRadians(Math.abs(tl))), dir == 0 ? "row" : "column", got, want),
					Math.abs(got - want) <= 4.0);
		}
		c.runOnClient(mc -> Lens.reset());
	}

	// ------------------------------------------------------------------ pictures

	private static BufferedImage load(String name) {
		try {
			return ImageIO.read(file(name));
		} catch (Exception e) {
			t.note("tilt: " + name + " not read: " + e);
			return null;
		}
	}

	private static float[][] luma(BufferedImage im) {
		float[][] l = new float[im.getHeight()][im.getWidth()];
		for (int y = 0; y < im.getHeight(); y++) {
			for (int x = 0; x < im.getWidth(); x++) {
				int p = im.getRGB(x, y);
				l[y][x] = 0.2126f * (p >> 16 & 255) + 0.7152f * (p >> 8 & 255) + 0.0722f * (p & 255);
			}
		}
		return l;
	}

	private static float lap(float[][] l, int x, int y) {
		return Math.abs(4.0f * l[y][x] - l[y][x - 1] - l[y][x + 1] - l[y - 1][x] - l[y + 1][x]);
	}

	/**
	 * Middle of the sharp band: per row (rows = true; across columns from / to, as shares of the width) or per column
	 * (across rows from / to as shares of the height, counted from the BOTTOM), the photo's detail over the
	 * reference's; the band is where it is above half its peak; returns its middle in pixels (rows from the top).
	 */
	private static double band(BufferedImage a, BufferedImage r, boolean rows, double from, double to) {
		float[][] la = luma(a), lr = luma(r);
		int w = a.getWidth(), h = a.getHeight();
		int n = rows ? h : w;
		double[] ratio = new double[n];
		for (int i = 1; i < n - 1; i++) {
			double sa = 0.0, sr = 0.0;
			if (rows) {
				for (int x = Math.max(1, (int) (from * w)); x < Math.min(w - 1, (int) (to * w)); x++) {
					sa += lap(la, x, i);
					sr += lap(lr, x, i);
				}
			} else {
				int y0 = (int) ((1.0 - to) * h), y1 = (int) ((1.0 - from) * h);
				for (int y = Math.max(1, y0); y < Math.min(h - 1, y1); y++) {
					sa += lap(la, i, y);
					sr += lap(lr, i, y);
				}
			}
			ratio[i] = sr > 1.0 ? sa / sr : 0.0;
		}
		// rows near the horizon (floor) / the picture's middle column (wall) see the surface so far off that the
		// reference has no detail to compare with: only the side away from it counts
		int lo = 2, hi = n - 3;
		if (rows) {
			lo = (int) (0.53 * h);
		} else {
			hi = (int) (0.47 * w);
		}
		double[] s = new double[n];
		for (int i = lo; i <= hi; i++) {
			double sum = 0.0;
			int k = 0;
			for (int j = i - 3; j <= i + 3; j++) {
				if (j >= lo && j <= hi) {
					sum += ratio[j];
					k++;
				}
			}
			s[i] = sum / k;
		}
		int p = lo;
		for (int i = lo; i <= hi; i++) {
			if (s[i] > s[p]) {
				p = i;
			}
		}
		double half = 0.5 * (s[p] + base(s, lo, hi));
		int l = p, rr = p;
		while (l > lo && s[l - 1] > half) {
			l--;
		}
		while (rr < hi && s[rr + 1] > half) {
			rr++;
		}
		// sub-pixel edges
		double le = l > lo ? l - (s[l] - half) / Math.max(1e-6, s[l] - s[l - 1]) : l;
		double re = rr < hi ? rr + (s[rr] - half) / Math.max(1e-6, s[rr] - s[rr + 1]) : rr;
		t.note(String.format(Locale.ROOT, "tilt:   band %s %.1f..%.1f, peak %.2f at %d, floor of the profile %.2f", rows ? "rows" : "columns",
				le, re, s[p], p, base(s, lo, hi)));
		return 0.5 * (le + re);
	}

	/** The profile's low level: its 10th percentile. */
	private static double base(double[] s, int lo, int hi) {
		List<Double> v = new ArrayList<>();
		for (int i = lo; i <= hi; i++) {
			v.add(s[i]);
		}
		v.sort(Double::compare);
		return v.get(v.size() / 10);
	}

	/** Mean absolute difference (0..255) over the part of b that a moved by (dx, dy) covers: b(x, y) ~ a(x + dx, y + dy). */
	private static double mad(float[][] a, float[][] b, int dx, int dy, int margin) {
		int h = a.length, w = a[0].length;
		double sum = 0.0;
		long n = 0;
		for (int y = margin; y < h - margin; y += 2) {
			int ya = y + dy;
			if (ya < margin || ya >= h - margin) {
				continue;
			}
			for (int x = margin; x < w - margin; x += 2) {
				int xa = x + dx;
				if (xa < margin || xa >= w - margin) {
					continue;
				}
				sum += Math.abs(b[y][x] - a[ya][xa]);
				n++;
			}
		}
		return n < 1000 ? 1e9 : sum / n;
	}

	/** The move that lines b up with a: {dx, dy, mean difference there}. */
	private static double[] align(BufferedImage ia, BufferedImage ib, int range) {
		float[][] a = luma(ia), b = luma(ib);
		double best = 1e18;
		int bx = 0, by = 0;
		for (int dy = -range; dy <= range; dy += 2) {
			for (int dx = -range; dx <= range; dx += 2) {
				double m = mad(a, b, dx, dy, 8);
				if (m < best) {
					best = m;
					bx = dx;
					by = dy;
				}
			}
		}
		int cx = bx, cy = by;
		for (int dy = cy - 2; dy <= cy + 2; dy++) {
			for (int dx = cx - 2; dx <= cx + 2; dx++) {
				double m = mad(a, b, dx, dy, 8);
				if (m < best) {
					best = m;
					bx = dx;
					by = dy;
				}
			}
		}
		return new double[] {bx, by, best};
	}

	// ------------------------------------------------------------------ shift

	private static boolean gold(int p) {
		int r = p >> 16 & 255, g = p >> 8 & 255, b = p & 255;
		return r > 150 && g > 110 && b < 100 && r - b > 90;
	}

	/** First gold pixel from the left in a row, -1 = none. */
	private static int goldEdge(BufferedImage im, int y) {
		for (int x = 0; x < im.getWidth(); x++) {
			if (gold(im.getRGB(x, y))) {
				return x;
			}
		}
		return -1;
	}

	private static void shift(TestServerContext server) {
		// 1. the picture slides by the predicted number of pixels (Depth of Field off: only the projection differs)
		lens(8, 11);
		c.runOnClient(mc -> {
			FilterSession.setDofIndex(0);
			FreeCam.goTo(0.5, Y0 + 2.5, 0.5, -20.0f, 8.0f, 0.0f);
		});
		c.waitTicks(10);
		String a0 = photo("shift_0");
		double tanY = c.computeOnClient(mc -> {
			View.update();
			return (double) View.tanY;
		});
		for (float[] s : new float[][] {{3.0f, 0.0f}, {0.0f, 3.0f}, {-2.5f, -1.5f}}) {
			c.runOnClient(mc -> Lens.set(0.0f, 0.0f, s[0], s[1]));
			String n = photo(String.format(Locale.ROOT, "shift_x%+.1f_y%+.1f", s[0], s[1]));
			BufferedImage ia = load(a0), ib = load(n);
			if (ia == null || ib == null) {
				verdict(n + ": not read", false);
				continue;
			}
			double tanX = tanY * ia.getWidth() / ia.getHeight();
			double px = s[0] / 50.0 / tanX * ia.getWidth() / 2.0;
			double py = -s[1] / 50.0 / tanY * ia.getHeight() / 2.0;
			double[] m = align(ia, ib, 120);
			verdict(String.format(Locale.ROOT, "shift X %+.1f Y %+.1f mm at 50 mm: picture moved %.0f, %.0f px (predicted %.1f, %.1f), "
					+ "mean difference where they overlap %.2f of 255", s[0], s[1], m[0], m[1], px, py, m[2]),
					Math.abs(m[0] - px) <= 1.5 && Math.abs(m[1] - py) <= 1.5 && m[2] < 6.0);
		}
		c.runOnClient(mc -> Lens.reset());

		// 2. upright edges stay upright: a gold tower, rising front against the camera turned up as far
		server.runCommand("fill -6 300 15 -5 319 16 minecraft:gold_block");
		c.runOnClient(mc -> {
			FilterSession.setFocalIndex(4);   // 24 mm
			FreeCam.goTo(0.5, Y0 + H, 0.5, 0.0f, 0.0f, 0.0f);
			Lens.set(0.0f, 0.0f, 0.0f, 10.0f);
		});
		c.waitTicks(20);
		String up = photo("shift_rise");
		float pitch = (float) Math.toDegrees(Math.atan(10.0 / 24.0));
		c.runOnClient(mc -> {
			Lens.reset();
			FreeCam.goTo(0.5, Y0 + H, 0.5, 0.0f, -pitch, 0.0f);
		});
		c.waitTicks(20);
		String turned = photo("shift_turned_up");
		BufferedImage iu = load(up), it = load(turned);
		if (iu != null && it != null) {
			int yt = iu.getHeight() / 10, yb = iu.getHeight() * 9 / 10;
			int ut = goldEdge(iu, yt), ub = goldEdge(iu, yb), tt = goldEdge(it, yt), tb = goldEdge(it, yb);
			verdict(String.format(Locale.ROOT, "upright edge with Shift Y +10 mm at 24 mm: x %d at the top, %d at the bottom "
					+ "(camera turned up instead: %d / %d)", ut, ub, tt, tb), ut >= 0 && Math.abs(ut - ub) <= 1 && Math.abs(tt - tb) > 5);
		}
		server.runCommand("fill -6 300 15 -5 319 16 minecraft:air");

		// 3. a light stays on its place: the lit patch moves with the picture
		c.runOnClient(mc -> {
			FilterSession.setFocalIndex(4);
			FreeCam.goTo(0.5, Y0 + 2.5, 0.5, 0.0f, 20.0f, 0.0f);
			Lights.clear();
			Lights.Light l = Lights.addAt(-2.5, Y0 + 1.5, 7.5, 0.0f, 90.0f);
			l.coneDeg = 50.0f;
			l.power = 6.0f;
			l.radius = 3.0f;
			l.on = false;
		});
		c.waitTicks(10);
		double[][] cen = new double[2][];
		double[][] want = new double[2][];
		for (int i = 0; i < 2; i++) {
			float sx = i == 0 ? 0.0f : 4.0f;
			float sy = i == 0 ? 0.0f : -2.0f;
			c.runOnClient(mc -> {
				Lens.set(0.0f, 0.0f, sx, sy);
				Lights.get(0).on = false;
			});
			String off = photo("light_off_" + i);
			c.runOnClient(mc -> Lights.get(0).on = true);
			String lit = photo("light_on_" + i);
			BufferedImage io = load(off), il = load(lit);
			if (io == null || il == null) {
				continue;
			}
			cen[i] = litCentre(io, il);
			// where the point under the light is in the picture, from View (the camera's projection, shift included)
			want[i] = c.computeOnClient(mc -> {
				View.update();
				float[] p = View.project(-2.5, Y0, 7.5);
				return p == null ? null : new double[] {p[0] / Ui.w() * io.getWidth() - 0.5, p[1] / Ui.h() * io.getHeight() - 0.5};
			});
		}
		c.runOnClient(mc -> {
			Lights.clear();
			Lens.reset();
		});
		if (cen[0] != null && cen[1] != null && want[0] != null && want[1] != null) {
			verdict(String.format(Locale.ROOT, "light under (-2.5, %.0f, 7.5): lit patch centre %.1f, %.1f straight, %.1f, %.1f with shift "
					+ "X +4 Y -2 mm; the point's place from the camera %.1f, %.1f / %.1f, %.1f", Y0, cen[0][0], cen[0][1], cen[1][0], cen[1][1],
					want[0][0], want[0][1], want[1][0], want[1][1]),
					Math.abs((cen[1][0] - cen[0][0]) - (want[1][0] - want[0][0])) <= 2.0
							&& Math.abs((cen[1][1] - cen[0][1]) - (want[1][1] - want[0][1])) <= 2.0
							&& Math.hypot(cen[1][0] - want[1][0], cen[1][1] - want[1][1]) <= 12.0);
		}

		// 4. culling: things only the shifted view shows are drawn. 14 mm (the game culls with at least its own 70 deg,
		// as wide as this lens), Shift X +12 mm: an armor stand 3 m ahead and gold blocks 40 m ahead, both beyond the
		// straight view's edge (the gold in a chunk section wholly outside it)
		server.runCommand("summon minecraft:armor_stand 10.4 209.5 -57.5 {NoGravity:1b,Invisible:0b}");
		server.runCommand("fill -69 208 -20 -66 212 -20 minecraft:gold_block");
		c.runOnClient(mc -> {
			FilterSession.setFocalIndex(0);   // 14 mm
			FilterSession.setDofIndex(0);
			FreeCam.goTo(15.5, 210.0, -60.5, 0.0f, 0.0f, 0.0f);
			Lens.set(0.0f, 0.0f, 12.0f, 0.0f);
		});
		c.waitTicks(40);
		String cullOn = photo("cull_shift");
		c.runOnClient(mc -> Lens.testNoCullShift = true);
		c.waitTicks(10);
		String cullOff = photo("cull_shift_gameculling");
		c.runOnClient(mc -> {
			Lens.testNoCullShift = false;
			Lens.reset();
		});
		BufferedImage con = load(cullOn), coff = load(cullOff);
		if (con != null && coff != null) {
			int w = con.getWidth(), h = con.getHeight();
			int gOn = 0, gOff = 0, standDiff = 0;
			for (int y = 0; y < h; y++) {
				for (int x = (int) (0.9 * w); x < w; x++) {
					gOn += gold(con.getRGB(x, y)) ? 1 : 0;
					gOff += gold(coff.getRGB(x, y)) ? 1 : 0;
				}
			}
			for (int y = (int) (0.2 * h); y < (int) (0.6 * h); y++) {
				for (int x = (int) (0.78 * w); x < (int) (0.88 * w); x++) {
					int p = con.getRGB(x, y), q = coff.getRGB(x, y);
					int d = Math.abs((p >> 16 & 255) - (q >> 16 & 255)) + Math.abs((p >> 8 & 255) - (q >> 8 & 255)) + Math.abs((p & 255) - (q & 255));
					standDiff += d > 60 ? 1 : 0;
				}
			}
			verdict(String.format(Locale.ROOT, "culling follows the shift: gold pixels at the right edge %d (with the game's own culling: %d), "
					+ "armor stand pixels %d", gOn, gOff, standDiff), gOn > 20 && standDiff > 50);
		}
		server.runCommand("kill @e[type=minecraft:armor_stand]");
		server.runCommand("fill -69 208 -20 -66 212 -20 minecraft:air");
	}

	// ------------------------------------------------------------------ tiles

	private static void tiles() {
		boolean pack = c.computeOnClient(mc -> com.itsthejimjam.photomode.ShaderPackCompat.shaderPackActive());
		if (pack) {
			t.note("tilt: tiled photo check skipped: with a shader pack photos are never tiled (one big frame)");
			return;
		}
		double[] mads = new double[2];
		for (int k = 0; k < 2; k++) {
			lens(8, 11);
			boolean withLens = k == 1;
			c.runOnClient(mc -> {
				Framing.setSizeIndex(1);
				if (withLens) {
					Lens.set(3.0f, 0.0f, 0.0f, 2.0f);
				}
			});
			String[] n = new String[2];
			for (int route = 1; route <= 2; route++) {
				int r = route;
				c.runOnClient(mc -> PhotoCapture.testRoute = r);
				n[route - 1] = photo((withLens ? "tiles_lens_" : "tiles_plain_") + (route == 1 ? "one" : "tiled"));
				t.note("tilt: " + n[route - 1] + ": " + c.computeOnClient(mc -> PhotoCapture.lastNote()));
			}
			c.runOnClient(mc -> {
				PhotoCapture.testRoute = 0;
				Lens.reset();
			});
			BufferedImage one = load(n[0]), tl = load(n[1]);
			if (one == null || tl == null || one.getWidth() != tl.getWidth()) {
				verdict("tiles: pictures not comparable", false);
				return;
			}
			float[][] a = luma(one), b = luma(tl);
			mads[k] = mad(a, b, 0, 0, 4);
			if (withLens) {
				double rOne = bandSimple(one), rTl = bandSimple(tl);
				t.note(String.format(Locale.ROOT, "tilt: tiles: sharpest floor row one frame %.1f, tiled %.1f", rOne, rTl));
			}
		}
		verdict(String.format(Locale.ROOT, "tiled photo = one-frame photo: mean difference %.2f of 255 with tilt +3 and Shift Y +2 mm, "
				+ "%.2f with a straight lens", mads[1], mads[0]), mads[1] <= Math.max(1.0, mads[0] * 1.5 + 0.3));
	}

	/** The sharpest floor row (right half), by detail alone (no reference): for comparing two photos of one view. */
	private static double bandSimple(BufferedImage im) {
		float[][] l = luma(im);
		int w = im.getWidth(), h = im.getHeight();
		double best = -1;
		int at = 0;
		for (int y = (int) (0.55 * h); y < h - 4; y++) {
			double s = 0;
			for (int j = -3; j <= 3; j++) {
				for (int x = (int) (0.55 * w); x < (int) (0.95 * w); x++) {
					s += lap(l, x, y + j);
				}
			}
			if (s > best) {
				best = s;
				at = y;
			}
		}
		return at;
	}

	// ------------------------------------------------------------------ light patch

	private static double[] litCentre(BufferedImage off, BufferedImage on) {
		double sx = 0, sy = 0, sw = 0;
		for (int y = 0; y < off.getHeight(); y++) {
			for (int x = 0; x < off.getWidth(); x++) {
				int p = off.getRGB(x, y), q = on.getRGB(x, y);
				double d = (0.2126 * (q >> 16 & 255) + 0.7152 * (q >> 8 & 255) + 0.0722 * (q & 255))
						- (0.2126 * (p >> 16 & 255) + 0.7152 * (p >> 8 & 255) + 0.0722 * (p & 255));
				if (d > 6.0) {
					sx += x * d;
					sy += y * d;
					sw += d;
				}
			}
		}
		return sw <= 0 ? null : new double[] {sx / sw, sy / sw};
	}

	// ------------------------------------------------------------------ miniature

	private static void miniature(TestServerContext server) {
		// a little town on the floor: blocks of houses in rows, streets between
		String[] col = {"red_wool", "white_concrete", "yellow_terracotta", "light_blue_concrete", "orange_terracotta", "lime_concrete",
				"bricks", "oak_planks"};
		int seed = 7;
		for (int bx = -28; bx <= -4; bx += 4) {
			for (int bz = 10; bz <= 80; bz += 5) {
				seed = seed * 1103515245 + 12345;
				int hgt = 1 + ((seed >>> 16) & 3);
				String b = col[(seed >>> 20) & 7];
				server.runCommand(String.format(Locale.ROOT, "fill %d 300 %d %d %d %d minecraft:%s", bx, bz, bx + 2, 299 + hgt, bz + 3, b));
				if (((seed >>> 24) & 3) == 0) {
					server.runCommand(String.format(Locale.ROOT, "fill %d %d %d %d %d %d minecraft:oak_leaves", bx + 1, 300 + hgt, bz + 1,
							bx + 1, 300 + hgt, bz + 2));
				}
			}
		}
		c.waitTicks(20);
		c.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setShootModeIndex(1);
			FilterSession.setApertureIndex(0);
			FilterSession.setFocalIndex(6);   // 35 mm
			Framing.setSizeIndex(0);
			Framing.setAspect("3:2");
			FreeCam.goTo(-14.0, Y0 + 26.0, 8.0, 0.0f, 40.0f, 0.0f);
			FilterSession.setFocus(0.5f, 0.5f);
		});
		c.waitTicks(40);
		photo("mini_straight");
		c.runOnClient(mc -> Lens.set(-8.0f, 0.0f, 0.0f, 0.0f));
		photo("mini_tilt-8");
		c.runOnClient(mc -> Lens.set(8.0f, 0.0f, 0.0f, 0.0f));
		photo("mini_tilt+8");
		c.runOnClient(mc -> Lens.reset());
	}
}
