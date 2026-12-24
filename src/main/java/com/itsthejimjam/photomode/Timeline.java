package com.itsthejimjam.photomode;

import java.io.File;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.text.SimpleDateFormat;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Date;
import java.util.List;
import java.util.Locale;

import net.minecraft.client.Minecraft;

/**
 * The Replay tab's timeline (docs/zelda-ui-spec.md 7b.1, Zelda's Photomode.cpp:3013-3906): camera, zoom and focus
 * tracks of keys, played over the live world or a gameplay take ({@link Takes}). Cameras cut: the camera shown at t is the enabled camera with the latest
 * key at or before t. Camera moves are Catmull-Rom through the shown camera's keys; zoom is eased in log space; focus
 * keys stay on a point, the player ("Link") or a character, and focus is pulled from one to the next over the key's rack
 * time. SPEED (or a play length) runs the keys and the game together, slower or faster (James 2026-12-16).
 */
public final class Timeline {
	private Timeline() {
	}

	public static final int CAM = 0, ZOOM = 1, FOCUS = 2;
	public static final String[] EASES = {"Smooth", "Linear", "Hold (jump)", "Ease In", "Ease Out", "Slow Smooth"};
	public static final String[] END_MODES = {"Stop", "Loop", "Ping-pong (live world only)"};
	public static final int[] WAITS = {0, 1, 2, 3, 5};
	/** Quick choices only: any other speed or length can be typed (James 2026-12-16: no limits). */
	public static final double[] SPEEDS = {0.1, 0.25, 0.5, 1, 2, 4, 10, 20, 60};
	public static final double[] RACKS = {0, 0.25, 0.5, 1, 2, 3, -1};
	/** ESTIMATE: a quick, clearly visible pull. */
	static final double RACK_DEFAULT = 0.5;
	/** Not chosen: a point racks over all the time from the point before it; anything else takes RACK_DEFAULT. */
	static final double RACK_AUTO = -2;
	private static Takes.Take take;
	public static final int SPEED = 3, DAY = 4;
	/** Focus key modes, Zelda's numbers: 0 Point (+), 2 Link (here the player), 3 Target. */
	public static final int F_POINT = 0, F_LINK = 2, F_TARGET = 3;

	public static final class Key {
		public double t;
		public int ease;
		// camera
		public double x, y, z;
		public float pitch, yaw, roll, mm;
		// zoom
		public float zoomMm;
		// focus
		public int mode;
		public float u = 0.5f, v = 0.5f;
		public Object actor;
		public double[] spot;
		public String name = "";
		/** Where it was last seen: focus stays there when it is gone. */
		private double[] last;
		/** Seconds focus takes to come over from the key before; 0 = at once, -1 = all the way from that key. */
		public double rack = RACK_AUTO;
		// speed
		public double speed = 1;
		/** Time of day in the game's ticks: 0 = 06:00, 1000 an hour. */
		public int day;

		Key copy() {
			Key k = new Key();
			k.t = t; k.ease = ease; k.x = x; k.y = y; k.z = z; k.pitch = pitch; k.yaw = yaw; k.roll = roll; k.mm = mm;
			k.zoomMm = zoomMm; k.mode = mode; k.u = u; k.v = v; k.actor = actor;
			k.spot = spot == null ? null : spot.clone(); k.name = name; k.rack = rack; k.speed = speed; k.day = day;
			return k;
		}
	}

	public static final class Track {
		public final int kind;
		public boolean on = true;
		public final List<Key> keys = new ArrayList<>();
		/** What a focus row keeps focus on: your character, the focus point or what was selected. */
		public int focusMode = F_POINT;

		Track(int kind) {
			this.kind = kind;
		}

		void sort() {
			keys.sort((a, b) -> Double.compare(a.t, b.t));
		}
	}

	public static final List<Track> tracks = new ArrayList<>();
	static {
		tracks.add(new Track(CAM));
	}

	public static double head;
	public static boolean playing;
	public static double inPt = -1, outPt = -1;
	public static int endMode;
	public static int waitIndex;
	public static boolean hideWhilePlaying;
	private static int dir = 1;
	private static long lastNs;
	private static double waitLeft;
	private static double worldRate = -1;
	private static boolean refreeze;
	private static final boolean[] armed = new boolean[5];
	private static double playFrom;
	private static boolean exporting;
	private static double stopHold = -1;
	private static boolean hidMenus;
	/** Strip length held while a key is dragged. */
	public static double heldLength = -1;

	// ------------------------------------------------------------------ rows

	public static List<Track> of(int kind) {
		List<Track> l = new ArrayList<>();
		for (Track t : tracks) {
			if (t.kind == kind) {
				l.add(t);
			}
		}
		return l;
	}

	public static int indexIn(Track t) {
		return of(t.kind).indexOf(t) + 1;
	}

	public static String rowName(Track t) {
		int n = of(t.kind).size();
		if (t.kind == FOCUS) {
			List<Track> same = of(FOCUS);
			same.removeIf(o -> o.focusMode != t.focusMode);
			return "FOCUS: " + (t.focusMode == F_LINK ? "CHARACTER" : t.focusMode == F_TARGET ? "SELECTED" : "POINT")
					+ (same.size() > 1 ? " " + (same.indexOf(t) + 1) : "");
		}
		String base = t.kind == CAM ? "CAMERA" : t.kind == ZOOM ? "ZOOM" : t.kind == DAY ? "DAYTIME" : "SPEED";
		return t.kind == CAM || n > 1 ? base + " " + indexIn(t) : base;
	}

	public static boolean anyKeys() {
		for (Track t : tracks) {
			if (!t.keys.isEmpty()) {
				return true;
			}
		}
		return false;
	}

	/** Strip length: 10 s minimum, or the last key + 3 s, or the Out point (Photomode.cpp:3020-3035). */
	public static double length() {
		if (heldLength > 0) {
			return heldLength;
		}
		double len = 10.0;
		for (Track t : tracks) {
			for (Key k : t.keys) {
				len = Math.max(len, k.t + 3.0);
			}
		}
		len = take != null ? Math.max(len, take.seconds()) : len;
		return Math.max(len, outPt);
	}

	/** The part of the timeline the strip shows: seconds shown (0 = all of it) and where it starts. Ctrl + wheel or the
	 *  wheel over the ruler zooms: out past the end too (to key 60 s before there is anything), in to one second. */
	private static double viewLen, viewFrom;
	private static final double[] VIEW_STEPS = {1, 2, 5, 10, 20, 30, 60, 120, 300, 600, 1200, 1800, 3600};

	public static double viewSpan() {
		return viewLen > 0 ? viewLen : length();
	}

	public static double viewStart() {
		return Math.max(0, Math.min(viewFrom, length() - viewSpan()));
	}

	public static void viewAll() {
		viewLen = viewFrom = 0;
	}

	public static void scrollView(double to) {
		viewFrom = Math.max(0, Math.min(to, length() - viewSpan()));
	}

	/** The next smaller (-1) or larger (1) step; above an hour each is twice the one before, without end. */
	private static double viewStep(double span, int dir) {
		double best = VIEW_STEPS[0];
		for (int i = 0;; i++) {
			double s = i < VIEW_STEPS.length ? VIEW_STEPS[i] : 3600 * Math.pow(2, i - VIEW_STEPS.length + 1);
			if (dir > 0 && s > span + 1e-6) {
				return s;
			}
			if (dir < 0 && s > span - 1e-6) {
				return best;
			}
			best = s;
		}
	}

	/** One step closer (-1) or further (1); the moment {@code at} stays where it is on the strip. */
	public static void zoomView(int dir, double at) {
		double span = viewSpan(), all = length(), to = viewStep(span, dir);
		if (span < all - 1e-6 && to > all) {
			to = all;
		}
		if (Math.abs(to - span) < 1e-6) {
			return;
		}
		double from = at - (at - viewStart()) / span * to;
		viewLen = Math.abs(to - all) < 1e-6 ? 0 : to;
		scrollView(from);
		Toast.show("Timeline shows " + clock(to));
	}

	/** "12.3 s", "2:05", "1:00:00". */
	public static String clock(double s) {
		long tenths = Math.round(s * 10);
		if (tenths < 600) {
			return String.format(Locale.ROOT, "%.1f s", s);
		}
		long h = tenths / 36000, m = tenths / 600 % 60, sec = tenths / 10 % 60, f = tenths % 10;
		return (h > 0 ? String.format(Locale.ROOT, "%d:%02d:%02d", h, m, sec) : String.format(Locale.ROOT, "%d:%02d", m, sec))
				+ (f > 0 ? "." + f : "");
	}

	/** Seconds from "90", "20:00" or "1:00:00"; -1 = not a time. */
	static double seconds(String s) {
		double all = 0;
		try {
			for (String p : s.split(":", -1)) {
				all = all * 60 + Double.parseDouble(p);
			}
		} catch (NumberFormatException e) {
			return -1;
		}
		return all > 0 ? all : -1;
	}

	public static double rangeStart() {
		return inPt >= 0 ? inPt : 0.0;
	}

	public static double rangeEnd() {
		if (outPt >= 0) {
			return outPt;
		}
		double last = take != null ? take.seconds() : -1;
		boolean oneDay = merged(DAY).size() == 1;   // it holds the time of day: no end of anything
		for (Track t : tracks) {
			if (t.on && !(t.kind == DAY && oneDay)) {
				for (Key k : t.keys) {
					last = Math.max(last, k.t);
				}
			}
		}
		List<Key> sp = merged(SPEED);
		if (take == null && !sp.isEmpty() && sp.get(sp.size() - 1).speed != 1 && sp.get(sp.size() - 1).t >= last) {
			return length();   // the live world goes on at that speed: not over where it starts
		}
		return last > 0 ? last : length();
	}

	// ------------------------------------------------------------------ speed and the gameplay take

	/** Game seconds to one real second. A take's timeline runs as fast (its seconds are the recording's); over the live
	 *  world the timeline's seconds are the video's: a 10x stretch of 20 s is 20 s of video of a world 10 times as fast. */
	public static double rate() {
		return speedAt(head);
	}

	/** All keys of the enabled rows of a kind by time; at the same time the lower row's comes last (and wins). */
	static List<Key> merged(int kind) {
		List<Key> l = new ArrayList<>();
		for (Track t : tracks) {
			if (t.kind == kind && t.on) {
				l.addAll(t.keys);
			}
		}
		l.sort((a, b) -> Double.compare(a.t, b.t));
		return l;
	}

	/** The speed at t: 1x before the first speed key, then each key's until the next one. */
	public static double speedAt(double t) {
		return speedAt(merged(SPEED), t);
	}

	private static double speedAt(List<Key> ks, double t) {
		int i = segment(ks, t);
		if (i < 0) {
			return 1.0;
		}
		Key a = ks.get(i);
		if (a.ease == 2 || i == ks.size() - 1) {
			return a.speed;
		}
		Key b = ks.get(i + 1);
		double f = ease(a.ease, (t - a.t) / Math.max(1e-6, b.t - a.t), true, true);
		return Math.exp(Math.log(a.speed) + (Math.log(b.speed) - Math.log(a.speed)) * f);
	}

	/** Where the playhead is {@code dt} real seconds on from t: speed keys on the way are not jumped over. */
	static double advance(double t, double dt, int dir) {
		if (take == null) {
			return t + dir * dt;
		}
		List<Key> ks = merged(SPEED);
		for (int n = 0; n < 1000 && dt > 1e-9; n++) {
			double at = t + dir * 1e-7, next = dir > 0 ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
			for (Key k : ks) {
				if (dir > 0 ? k.t > at && k.t < next : k.t < at && k.t > next) {
					next = k.t;
				}
			}
			int i = segment(ks, at);
			boolean ramp = i >= 0 && i < ks.size() - 1 && ks.get(i).ease != 2;
			double r = speedAt(ks, at), step = ramp ? Math.min(dt, 0.002) : dt;
			if (r * step >= Math.abs(next - t)) {
				dt -= Math.abs(next - t) / r;
				t = next;
			} else {
				t += dir * r * step;
				dt -= step;
			}
		}
		return t;
	}

	/** How long a and b lie apart when played. */
	static double playSeconds(double a, double b) {
		return take == null ? Math.max(0, b - a) : sum(a, b, s -> 1 / s);
	}

	/** Game time that went by in the stretches faster than 1x before t, in ticks: the sun moves on there. */
	private static long timelapseTicks(double t) {
		return Math.round(20 * sum(0, t, s -> s <= 1 ? 0 : take == null ? s : 1));
	}

	private static double sum(double a, double b, java.util.function.DoubleUnaryOperator ofSpeed) {
		List<Key> ks = merged(SPEED);
		double all = 0;
		while (b - a > 1e-9) {
			int i = segment(ks, a + 1e-9);
			double end = i + 1 < ks.size() ? Math.min(b, ks.get(i + 1).t) : b;
			boolean ramp = i >= 0 && i < ks.size() - 1 && ks.get(i).ease != 2;
			int n = ramp ? 200 : 1;
			for (int j = 0; j < n; j++) {
				all += (end - a) / n * ofSpeed.applyAsDouble(speedAt(ks, a + (end - a) * (j + 0.5) / n));
			}
			a = end;
		}
		return all;
	}

	/** How long the range takes to play. */
	public static double playSeconds() {
		return playSeconds(rangeStart(), rangeEnd());
	}

	/** The timeline has the picture: HOLD DAYTIME then holds the time of day except in timelapse stretches. */
	private static boolean dayKeyed;
	private static long dayTicks;
	private static long dayNow = -1;

	/** The time of day the daytime keys say at t (ticks, above 24000 = the days after the first key's); -1 = no keys.
	 *  One key holds it for the whole timeline; from key to key time goes forward, past midnight if need be. */
	public static long dayAt(double t) {
		List<Key> ks = merged(DAY);
		if (ks.isEmpty()) {
			return -1;
		}
		int i = segment(ks, t);
		long at = ks.get(0).day;
		for (int n = 1; n <= i; n++) {
			at += Math.floorMod(ks.get(n).day - ks.get(n - 1).day, 24000);
		}
		if (i < 0 || i >= ks.size() - 1) {
			return at;
		}
		Key a = ks.get(i), b = ks.get(i + 1);
		double f = ease(a.ease, (t - a.t) / Math.max(1e-6, b.t - a.t), i == 0, i + 1 == ks.size() - 1);
		return at + Math.round(Math.floorMod(b.day - a.day, 24000) * f);
	}

	/** What the daytime keys show now; -1 = they don't. */
	static long dayNow() {
		return dayNow;
	}

	/** The time of day was set by hand: shown until the timeline plays or the playhead moves. */
	static void releaseDay() {
		if (dayNow >= 0) {
			dayKeyed = false;
			dayNow = -1;
			dayTicks = 0;
		}
	}

	static long dayTicks() {
		return dayTicks;
	}

	/** A speed key's stretch made {@code seconds} long when played: a take's stretch is played faster or slower, over the
	 *  live world it ends there (the next speed key moves, or the world is back at 1x). */
	static void setStretch(Track t, Key k, double seconds) {
		if (take != null) {
			k.speed = (speedEnd(k.t) - k.t) / seconds;
			return;
		}
		double end = k.t + seconds;
		for (Track o : tracks) {
			for (Key n : o.keys) {
				if (o.kind == SPEED && o.on && n.t > k.t + SAME && Math.abs(n.t - speedEnd(k.t)) < 1e-6) {
					n.t = end;
					o.sort();
					return;
				}
			}
		}
		Key n = new Key();
		n.ease = 2;
		n.t = end;
		t.keys.add(n);
		t.sort();
	}

	/** A speed key at {@code at} whose stretch plays in so many seconds; over the live world at 10x. */
	static void addStretch(Track t, double at, double seconds) {
		head = at;
		addSpeed(t, 10);
		for (Key k : t.keys) {
			if (Math.abs(k.t - at) < SAME) {
				setStretch(t, k, seconds);
				Toast.show(num(k.speed) + "x for " + clock(seconds));
				return;
			}
		}
	}

	/** Where a speed key's stretch ends: the next speed key, else the end of the range. */
	static double speedEnd(double t) {
		for (Key o : merged(SPEED)) {
			if (o.t > t + SAME) {
				return o.t;
			}
		}
		return rangeEnd();
	}

	/** Test hook: one speed for everything, or (length above 0) the range played in that many seconds. */
	public static void testSpeed(double speed, double length) {
		tracks.removeIf(t -> t.kind == SPEED);
		Track t = new Track(SPEED);
		Key k = new Key();
		k.ease = 2;
		k.speed = length > 0 ? (rangeEnd() - rangeStart()) / length : speed;
		t.keys.add(k);
		tracks.add(t);
	}

	public static String num2(double v) {
		return num(v);
	}

	static String num(double v) {
		return v == Math.rint(v) ? String.valueOf((long) v) : String.valueOf(Math.round(v * 100) / 100.0);
	}

	public static Takes.Take take() {
		return take;
	}

	/** Chooses the take under the timeline; null = the live world. */
	public static void useTake(Takes.Take t) {
		if (t != take) {
			if (playing) {
				stop(false);
			}
			Takes.hide();
			take = t;
			viewAll();
		}
	}

	/** Photo mode closes: nothing plays on, and the live world comes back. */
	static void leave() {
		dayKeyed = false;
		dayTicks = 0;
		dayNow = -1;
		releaseFocus();
		exportSettle = -1;
		if (hidMenus) {
			hidMenus = false;
			Photomode.endCleanView();   // not the menu back: it would stay open over the game
		}
		if (playing) {
			stop(false);
		}
		FilterSession.setFocalOverride(-1);
		Takes.hide();
	}

	// ------------------------------------------------------------------ undo (whole timeline per edit, 50 steps)

	private static final ArrayDeque<String> undo = new ArrayDeque<>(), redo = new ArrayDeque<>();

	public static void snapshot() {
		undo.push(serialize());
		while (undo.size() > 50) {
			undo.removeLast();
		}
		redo.clear();
	}

	public static void undo() {
		if (undo.isEmpty()) {
			Toast.show("Nothing to undo");
			return;
		}
		redo.push(serialize());
		parse(undo.pop());
		TimelineUi.forgetKeys();
		Toast.show("Undone");
	}

	public static void redo() {
		if (redo.isEmpty()) {
			Toast.show("Nothing to redo");
			return;
		}
		undo.push(serialize());
		parse(redo.pop());
		TimelineUi.forgetKeys();
		Toast.show("Redone");
	}

	// ------------------------------------------------------------------ editing

	private static final double SAME = 0.05;

	/** "+": a key at the playhead from the camera / zoom / focus as they are now (Photomode.cpp:3374-3425). */
	public static void addKey(Track t) {
		if (t.kind == CAM && !FreeCam.floating()) {
			FreeCam.start();
		}
		Key k = keyNow(t);
		if (k != null) {
			addKey(t, k);
		}
	}

	/** A speed key at the playhead. */
	public static void addSpeed(Track t, double speed) {
		Key k = new Key();
		k.ease = 2;   // holds until the next key
		k.speed = speed;
		addKey(t, k);
	}

	/** A daytime key at the playhead. */
	public static void addDay(Track t, int day) {
		Key k = keyNow(t);
		k.day = day;
		addKey(t, k);
	}

	private static void addKey(Track t, Key k) {
		if (t.kind == DAY) {
			dayKeyed = true;   // seen at once
		}
		snapshot();
		k.t = head;
		Key old = null;
		for (Key e : t.keys) {
			if (Math.abs(e.t - head) < SAME) {
				old = e;
			}
		}
		if (old != null) {
			k.ease = old.ease;
			k.t = old.t;
			k.rack = old.rack;
			t.keys.set(t.keys.indexOf(old), k);
		} else {
			t.keys.add(k);
			t.sort();
		}
		String at = clock(k.t);
		if (t.kind == CAM) {
			Toast.show("Camera " + indexIn(t) + " key at " + at + (old != null ? " replaced" : ""));
		} else if (t.kind == ZOOM) {
			Toast.show(old != null ? "Zoom key at " + at + " replaced"
					: String.format(Locale.ROOT, "Zoom key %.0f mm at %s", k.zoomMm, at));
		} else if (t.kind == SPEED) {
			Toast.show("Speed " + num(k.speed) + "x from " + at);
		} else if (t.kind == DAY) {
			Toast.show("Daytime " + TimeWeather.hhmm(k.day) + " at " + at);
		} else {
			double[] p = placeOf(k);
			Toast.show("Focus " + (k.mode == F_POINT ? p == null ? "point" : AutoFocus.label(depth(p)) : focusLabel(k)) + " at " + at);
		}
	}

	/** A key holding what is in the picture now (camera pose, focal length, focus); null = there is nothing to keep
	 *  (said to the user). */
	static Key keyNow(Track t) {
		Key k = new Key();
		if (t.kind == CAM) {
			if (!FreeCam.floating()) {
				var cam = Mc.camera();
				if (cam == null) {
					Toast.show("The camera's place is not known");
					return null;
				}
				var p = McWorld.camPos(cam);
				k.x = p.x; k.y = p.y; k.z = p.z;
				k.yaw = McWorld.camYaw(cam);
				k.pitch = McWorld.camPitch(cam);
			} else {
				k.x = FreeCam.x(); k.y = FreeCam.y(); k.z = FreeCam.z();
				k.yaw = FreeCam.yaw(); k.pitch = FreeCam.pitch(); k.roll = FreeCam.roll();
			}
			k.mm = FilterSession.currentFocalMm();
		} else if (t.kind == ZOOM) {
			k.zoomMm = FilterSession.currentFocalMm();
		} else if (t.kind == DAY) {
			k.ease = 1;   // the sun moves evenly
			k.day = (int) TimeWeather.dayTicks();
		} else {
			k.mode = t.focusMode;
			k.u = FilterSession.getFocusU();
			k.v = FilterSession.getFocusV();
			if (k.mode == F_TARGET) {
				k.actor = Focusable.atMark();
				k.spot = Studio.focusHit();
				if (k.actor == null && k.spot == null) {
					Toast.error("Aim the + at something first");
					return null;
				}
				k.name = k.actor != null ? Focusable.nameOf(k.actor) : "Spot";
			} else if (k.mode == F_POINT) {
				k.spot = pointNow();
				if (k.spot == null) {
					Toast.show("The camera's place is not known");
					return null;
				}
			} else if (k.mode == F_LINK) {
				var p = Minecraft.getInstance().player;
				k.name = p == null ? "Player" : p.getName().getString();
			}
		}
		return k;
	}

	/** Where the + mark is in the world: at the measured distance (else the first thing on the way), the sky far off. */
	private static double[] pointNow() {
		View.update();
		Ui.measure();
		if (!View.ok) {
			return null;
		}
		float sx = FilterSession.getFocusU() * Ui.w(), sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double z = focusM > 0 ? focusM : FilterSession.focusManual() ? FilterSession.focusManualDistance() : AutoFocus.held();
		if (z <= 0) {
			double[] h = View.hit(sx, sy, 250.0);
			z = h == null ? SKY : FreeCam.depthOf(h[0], h[1], h[2]);
		}
		z = Math.min(z, SKY);
		double[] d = View.ray(sx, sy);
		return new double[] {View.px + d[0] * z, View.py + d[1] * z, View.pz + d[2] * z};
	}

	/** Blocks: so far off it is infinity for any lens here. */
	private static final double SKY = 5000;

	/** "Set to the camera / zoom / focus as it is now" on a key. */
	public static void setToNow(Track t, Key k) {
		int at = t.keys.indexOf(k);
		Key n = at < 0 ? null : keyNow(t);
		if (n == null) {
			return;
		}
		snapshot();
		n.t = k.t;
		n.ease = k.ease;
		n.rack = k.rack;
		t.keys.set(at, n);
	}

	public static void deleteKey(Track t, Key k) {
		snapshot();
		t.keys.remove(k);
		Toast.show("Key deleted");
	}

	public static Track addTrack(int kind) {
		return addTrack(kind, F_POINT);
	}

	/** A new row, as many of a kind as wanted; {@code focusMode} = what a focus row keeps focus on. */
	public static Track addTrack(int kind, int focusMode) {
		snapshot();
		Track t = new Track(kind);
		t.focusMode = focusMode;
		int at = 0;
		for (int i = 0; i < tracks.size(); i++) {
			if (tracks.get(i).kind <= kind) {
				at = i + 1;
			}
		}
		tracks.add(at, t);
		if (kind == CAM) {
			Key k = keyNow(t);
			if (k != null) {
				k.t = head;
				t.keys.add(k);
				Toast.show(String.format(Locale.ROOT, "Camera %d key at %.1f s", indexIn(t), head));
			}
		}
		if (kind == FOCUS && focusMode == F_LINK) {   // nothing to aim: on your character from here
			Key k = keyNow(t);
			k.t = head;
			t.keys.add(k);
			Toast.show("Focus " + focusLabel(k) + " at " + clock(head));
		}
		return t;
	}

	public static void removeTrack(Track t) {
		if (t.kind == CAM && of(CAM).size() <= 1) {
			return;
		}
		snapshot();
		int n = indexIn(t);
		tracks.remove(t);
		if (t.kind == CAM) {
			Toast.show("Camera " + n + " deleted");
		}
	}

	public static void clearKeys(Track t) {
		snapshot();
		t.keys.clear();
	}

	public static void clearAll() {
		snapshot();
		tracks.clear();
		tracks.add(new Track(CAM));
		inPt = outPt = -1;
		releaseFocus();
		useTake(null);
		head = 0;
		Toast.show("Timeline cleared (Ctrl+Z brings it back)");
	}

	public static void setIn() {
		inPt = head;
		if (outPt >= 0 && outPt < inPt + 0.05) {
			outPt = -1;
		}
		Toast.show(String.format(Locale.ROOT, "In point at %.1f s", head));
	}

	public static void setOut() {
		outPt = head;
		if (inPt >= 0 && outPt < inPt + 0.05) {
			inPt = -1;
		}
		Toast.show(String.format(Locale.ROOT, "Out point at %.1f s", head));
	}

	public static String focusLabel(Key k) {
		return k.mode == F_LINK ? FilterSession.focusFollowsOptions()[1] : k.mode == F_TARGET ? k.name : "point";
	}

	/** Test hooks: a focus key at the playhead on "point", "you" or the first character of that name, each on the
	 *  first row of its kind; a camera key. */
	public static void testFocus(String on) {
		int mode = on.equals("point") ? F_POINT : on.equals("you") ? F_LINK : F_TARGET;
		Track t = null;
		for (Track o : of(FOCUS)) {
			t = t == null && o.focusMode == mode ? o : t;
		}
		if (t == null) {
			t = addTrack(FOCUS, mode);
		}
		if (mode != F_TARGET) {
			addKey(t);
			return;
		}
		Key k = new Key();
		k.mode = mode;
		k.actor = Focusable.testNamed(on);
		k.name = on;
		if (k.actor == null) {
			Photomode.LOGGER.warn("[Photomode] test: nothing called {} to focus on", on);
			return;
		}
		k.spot = Focusable.placeOf(k.actor);
		addKey(t, k);
	}

	public static void testSpeedKey(double at, double speed) {
		Track t = new Track(SPEED);
		tracks.add(t);
		tracks.sort((a, b) -> Integer.compare(a.kind, b.kind));
		double h = head;
		head = at;
		addSpeed(t, speed);
		head = h;
	}

	public static void testCameraKey() {
		addKey(of(CAM).get(0));
	}

	// ------------------------------------------------------------------ evaluation

	/** Ease of the segment from key i (Photomode.cpp:3176-3191). */
	static double ease(int e, double f, boolean first, boolean last) {
		switch (e) {
			case 1:
				return f;
			case 2:
				return 0.0;
			case 3:
				return f * f;
			case 4:
				return 1.0 - (1.0 - f) * (1.0 - f);
			case 5:
				return f * f * f * (f * (f * 6.0 - 15.0) + 10.0);
			default:
				if (first && last) {
					return f * f * (3.0 - 2.0 * f);
				}
				if (first) {
					return f * f * (2.0 - f);
				}
				if (last) {
					return 1.0 - (1.0 - f) * (1.0 - f) * (1.0 + f);
				}
				return f;
		}
	}

	/** Segment index i with keys[i].t <= t < keys[i+1].t; -1 before the first, n-1 at / after the last. */
	static int segment(List<Key> keys, double t) {
		int i = -1;
		for (int k = 0; k < keys.size(); k++) {
			if (keys.get(k).t <= t) {
				i = k;
			}
		}
		return i;
	}

	/** The camera shown at t (cuts), or null. */
	public static Track shownCamera(double t) {
		Track best = null;
		double bestT = Double.NEGATIVE_INFINITY;
		boolean bestLater = false;
		Track first = null;
		double firstT = Double.POSITIVE_INFINITY;
		for (Track tr : tracks) {
			if (tr.kind != CAM || !tr.on || tr.keys.isEmpty()) {
				continue;
			}
			if (tr.keys.get(0).t < firstT) {
				firstT = tr.keys.get(0).t;
				first = tr;
			}
			int i = segment(tr.keys, t);
			if (i < 0) {
				continue;
			}
			double kt = tr.keys.get(i).t;
			boolean later = i < tr.keys.size() - 1;
			if (kt > bestT + 1e-9 || Math.abs(kt - bestT) <= 1e-9 && later && !bestLater) {
				best = tr;
				bestT = kt;
				bestLater = later;
			}
		}
		return best != null ? best : first;
	}

	/** Camera pose {x, y, z, pitch, yaw, roll} at t, from the shown camera; null without keys. */
	public static double[] cameraAt(double t) {
		Track tr = shownCamera(t);
		if (tr == null) {
			return null;
		}
		List<Key> ks = tr.keys;
		int n = ks.size();
		// yaw / roll unwrapped the short way from key to key
		double[][] p = new double[n][6];
		for (int i = 0; i < n; i++) {
			Key k = ks.get(i);
			p[i][0] = k.x; p[i][1] = k.y; p[i][2] = k.z; p[i][3] = k.pitch; p[i][4] = k.yaw; p[i][5] = k.roll;
			if (i > 0) {
				for (int a = 4; a <= 5; a++) {
					double d = p[i][a] - p[i - 1][a];
					d -= 360.0 * Math.round(d / 360.0);
					p[i][a] = p[i - 1][a] + d;
				}
			}
		}
		int i = segment(ks, t);
		if (i < 0) {
			return p[0];
		}
		if (i >= n - 1) {
			return p[n - 1];
		}
		Key a = ks.get(i), b = ks.get(i + 1);
		double f = (t - a.t) / Math.max(1e-6, b.t - a.t);
		f = ease(a.ease, f, i == 0, i + 1 == n - 1);
		double[] out = new double[6];
		double[] p0 = p[Math.max(0, i - 1)], p1 = p[i], p2 = p[i + 1], p3 = p[Math.min(n - 1, i + 2)];
		for (int c = 0; c < 6; c++) {
			out[c] = a.ease == 1 ? p1[c] + (p2[c] - p1[c]) * f : catmull(p0[c], p1[c], p2[c], p3[c], f);
		}
		out[3] = Math.max(-89.9, Math.min(89.9, out[3]));
		return out;
	}

	static double catmull(double p0, double p1, double p2, double p3, double f) {
		double f2 = f * f, f3 = f2 * f;
		return 0.5 * (2 * p1 + (-p0 + p2) * f + (2 * p0 - 5 * p1 + 4 * p2 - p3) * f2 + (-p0 + 3 * p1 - 3 * p2 + p3) * f3);
	}

	/** The enabled row of a kind with the latest key at or before t (several Zoom / Focus rows). */
	static Track activeRow(int kind, double t) {
		Track best = null;
		double bestT = Double.NEGATIVE_INFINITY;
		Track first = null;
		double firstT = Double.POSITIVE_INFINITY;
		for (Track tr : tracks) {
			if (tr.kind != kind || !tr.on || tr.keys.isEmpty()) {
				continue;
			}
			if (tr.keys.get(0).t < firstT) {
				firstT = tr.keys.get(0).t;
				first = tr;
			}
			int i = segment(tr.keys, t);
			if (i >= 0 && tr.keys.get(i).t > bestT) {
				bestT = tr.keys.get(i).t;
				best = tr;
			}
		}
		return best != null ? best : first;
	}

	/** Focal length in mm at t (log-space easing), or -1. */
	public static float zoomAt(double t) {
		Track tr = activeRow(ZOOM, t);
		if (tr == null) {
			return -1;
		}
		List<Key> ks = tr.keys;
		int i = segment(ks, t);
		if (i < 0) {
			return ks.get(0).zoomMm;
		}
		if (i >= ks.size() - 1) {
			return ks.get(ks.size() - 1).zoomMm;
		}
		Key a = ks.get(i), b = ks.get(i + 1);
		double f = ease(a.ease, (t - a.t) / Math.max(1e-6, b.t - a.t), i == 0, i + 1 == ks.size() - 1);
		return (float) Math.exp(Math.log(a.zoomMm) + (Math.log(b.zoomMm) - Math.log(a.zoomMm)) * f);
	}

	/** Where a key's focus is in the world now; null = not known (an older file's point, see {@link #depthNow}). */
	private static double[] placeOf(Key k) {
		double[] p = k.mode == F_LINK ? Focusable.ownHead() : k.mode == F_TARGET && k.actor != null ? Focusable.placeOf(k.actor) : null;
		if (p != null) {
			k.last = p;
		}
		return p != null ? p : k.last != null ? k.last : k.spot;
	}

	/** Distance to focus at for a place; one behind the camera counts by how far off it is. */
	private static double depth(double[] p) {
		double d = FreeCam.depthOf(p[0], p[1], p[2]);
		if (d < 0.15) {
			double dx = p[0] - FreeCam.x(), dy = p[1] - FreeCam.y(), dz = p[2] - FreeCam.z();
			d = Math.max(0.15, Math.sqrt(dx * dx + dy * dy + dz * dz));
		}
		return d;
	}

	private static double depthNow(Key k) {
		double[] p = placeOf(k);
		if (p == null) {   // an older file: the place in the picture
			View.update();
			Ui.measure();
			p = View.ok ? View.hit(k.u * Ui.w(), (1.0f - k.v) * Ui.h(), 250.0) : null;
			if (p == null) {
				return SKY;
			}
		}
		return depth(p);
	}

	/** Focus pulled from one distance to another: even in 1 / distance, as a lens ring moves; f 0..1. */
	private static double rack(double a, double b, double f) {
		f = Math.max(0, Math.min(1, f));
		f = f * f * (3.0 - 2.0 * f);
		return 1.0 / ((1.0 - f) / a + f / b);
	}

	/** Seconds the pull to key k takes, ending on it (from the focus key before it, on any row); -1 = all the way from that key. */
	static double rackOf(Key k) {
		if (k.rack != RACK_AUTO) {
			return k.rack;
		}
		List<Key> ks = merged(FOCUS);
		int i = ks.indexOf(k);
		return i > 0 && k.mode == F_POINT && ks.get(i - 1).mode == F_POINT ? -1 : RACK_DEFAULT;
	}

	/** Seconds the pull from a key to the next one really takes: never from before that key. */
	private static double rackSeconds(Key a, Key b) {
		double r = rackOf(b), gap = b.t - a.t;
		return r < 0 ? gap : Math.min(r, gap);
	}

	/** When the pull to key k starts; its own time = none. */
	static double rackStart(Key k) {
		List<Key> ks = merged(FOCUS);
		int i = ks.indexOf(k);
		return i <= 0 ? k.t : k.t - rackSeconds(ks.get(i - 1), k);
	}

	/** The focus keys have the focus: while playing, and paused where they put it until the camera is moved or a focus
	 *  point is set by hand. Focus Follows and the fixed distance stay as they were set. */
	private static float focusM = -1;
	private static double focusAt;
	private static double[] focusPose;

	/** Where the timeline has the focus, in blocks; -1 = it hasn't. */
	static float focusDistance() {
		return focusM;
	}

	static void releaseFocus() {
		focusM = -1;
	}

	private static double[] poseNow() {
		return new double[] {FreeCam.x(), FreeCam.y(), FreeCam.z(), FreeCam.yaw(), FreeCam.pitch()};
	}

	/** Not playing: focus stays with what it is on, also when that moves. */
	private static void keepFocus() {
		if (focusM > 0) {
			if (Arrays.equals(focusPose, poseNow())) {
				applyFocus(focusAt);
			} else {
				releaseFocus();
			}
		}
	}

	/** The focus at t, from the keys of all focus rows: the newest key has it, until the next one takes over. */
	static void applyFocus(double t) {
		List<Key> ks = merged(FOCUS);
		if (ks.isEmpty()) {
			releaseFocus();
			return;
		}
		int i = Math.max(0, segment(ks, t));
		Key a = ks.get(i), next = i < ks.size() - 1 ? ks.get(i + 1) : null;
		double m = depthNow(a);
		Key mark = a;
		if (next != null && t > a.t) {   // the pull ends on the key: there it is in focus
			double len = rackSeconds(a, next), f = len <= 0 ? 0 : (t - (next.t - len)) / len;
			if (f > 0) {
				m = rack(m, depthNow(next), f);
				mark = f < 0.5 ? a : next;
			}
		}
		focusM = (float) m;
		focusAt = t;
		focusPose = poseNow();
		// the + mark goes where the focus is
		View.update();
		Ui.measure();
		double[] p = placeOf(mark);
		float[] s = p == null ? null : View.project(p[0], p[1], p[2]);
		if (s != null && s[0] >= 0 && s[1] >= 0 && s[0] <= Ui.w() && s[1] <= Ui.h()) {
			FilterSession.setFocusQuiet(s[0] / Ui.w(), 1.0f - s[1] / Ui.h());
		}
	}

	// ------------------------------------------------------------------ playing

	public static void togglePlay() {
		if (playing) {
			stop(false);
		} else {
			play(false);
		}
	}

	private static boolean nothing() {
		if (!anyKeys() && take == null) {
			Toast.show("Add a key or record gameplay first");
			return true;
		}
		return false;
	}

	public static boolean play(boolean export) {
		if (nothing() || take != null && !Takes.show(take)) {
			return false;
		}
		double s = rangeStart(), e = rangeEnd();
		if (export || head < s - 1e-6 || head > e - 1e-6) {   // at the end: play again from the start
			head = s;
		}
		playFrom = head;
		Arrays.fill(armed, false);
		dir = 1;
		waitLeft = export ? 0 : WAITS[waitIndex];
		lastNs = System.nanoTime();
		stopHold = -1;
		exporting = export;
		playing = true;
		worldRate = -1;
		dayKeyed = true;
		if (take == null && FreeCam.worldFrozen() && !merged(SPEED).isEmpty()) {   // speed keys need time to run
			FreeCam.setWorldFrozen(false);
			refreeze = true;
		}
		if (!FreeCam.floating()) {
			FreeCam.start();
		}
		if ((hideWhilePlaying || export) && !Photomode.cleanView()) {
			hidMenus = true;
			Photomode.setCleanView(true);
		}
		return true;
	}

	public static void stop(boolean reachedEnd) {
		boolean wasExport = exporting;
		playing = false;
		exporting = false;
		TimeWeather.setReplayRate(0);
		if (refreeze) {
			refreeze = false;
			FreeCam.setWorldFrozen(true);
		}
		if (!FilterSession.isActive()) {
			FilterSession.setFocalOverride(-1);
		}
		// paused: the zoom stays where the timeline had it at the playhead, as the camera does (James 2026-12-16:
		// pausing at 1.9 s on the 24 mm stretch showed the 100 mm set by hand)
		if (wasExport) {
			VideoGrab.stop();
		}
		if (hidMenus) {
			hidMenus = false;
			Photomode.setCleanView(false);
		}
		if (reachedEnd && !wasExport) {
			Toast.show("Timeline played to its end");
		}
	}

	/** May this client tick faster than 20 a second? In single player, or while a take stands in for the world. */
	public static boolean mayRush() {
		return Takes.shown() || Minecraft.getInstance().getSingleplayerServer() != null;
	}

	public static boolean exporting() {
		return exporting;
	}

	/** A video is being made: its first moment is awaited or it records. */
	public static boolean exportRunning() {
		return exporting || exportSettle >= 0;
	}

	/** EXPORT VIDEO: the range played once with recording on, menus hidden in the file, End forced to Stop. */
	public static void export(int fps) {
		if (PhotoCapture.wantsBigFrame()) {
			Toast.error("A photo is being taken: export when it is saved");
			return;
		}
		if (nothing() || take != null && !Takes.show(take)) {
			return;
		}
		if (!FreeCam.floating()) {
			FreeCam.start();
		}
		// the camera waits on the first frame for a second before recording starts: shader packs adjust their exposure
		// after a jump, and that would wash out the start of the file (Minecraft only; Zelda records at once)
		head = rangeStart();
		place(head, true);
		exportFps = fps;
		exportSettle = EXPORT_SETTLE_S;
		lastNs = System.nanoTime();
		if (!Photomode.cleanView()) {
			hidMenus = true;
			Photomode.setCleanView(true);
		}
		Toast.show("Exporting: starts in a moment");
	}

	private static final double EXPORT_SETTLE_S = 1.0;
	private static int exportFps;
	private static double exportSettle = -1;

	private static void exportTick() {
		long now = System.nanoTime();
		exportSettle -= Math.min((now - lastNs) * 1e-9, 0.25);
		lastNs = now;
		place(head, true);
		if (exportSettle > 0) {
			return;
		}
		exportSettle = -1;
		String err = VideoGrab.start(exportFps, "replay");
		if (err != null) {
			if (hidMenus) {
				hidMenus = false;
				Photomode.setCleanView(false);
			}
			Toast.show(err);
			return;
		}
		play(true);
	}

	/** An export is waiting for the picture to settle or recording. */
	public static boolean busy() {
		return playing || exportSettle >= 0;
	}

	/** Once a frame (FreeCam.frame): moves the playhead and puts camera, zoom and focus where the keys say. */
	public static void frame() {
		move();
		dayNow = dayKeyed ? dayAt(head) : -1;
		dayTicks = dayKeyed && dayNow < 0 ? timelapseTicks(head) : 0;
	}

	private static void move() {
		if (exportSettle >= 0) {
			if (!FilterSession.isActive()) {
				exportSettle = -1;
				return;
			}
			exportTick();
			return;
		}
		if (!playing) {
			keepFocus();
			return;
		}
		if (!FilterSession.isActive()) {
			stop(false);
			return;
		}
		long now = System.nanoTime();
		double dt = Math.min((now - lastNs) * 1e-9, 0.25);
		lastNs = now;
		if (waitLeft > 0) {
			waitLeft -= dt;
			return;
		}
		if (stopHold >= 0) {
			stopHold -= dt;
			if (stopHold < 0) {
				stop(true);
			}
			return;
		}
		double s = rangeStart(), e = rangeEnd();
		if (!Takes.shown()) {   // the live world runs at the keyed speed too
			double r = rate();
			if (worldRate < 0 || Math.abs(r - worldRate) > worldRate * 0.02) {
				worldRate = r;
				TimeWeather.setReplayRate(r);
			}
		}
		head = advance(head, dt, dir);
		if (dir > 0 && head >= e || dir < 0 && head <= s) {
			int mode = exporting ? 0 : endMode;
			if (mode == 1) {
				head = s;
				Arrays.fill(armed, true);
			} else if (mode == 2) {
				dir = -dir;
				head = Math.max(s, Math.min(e, head));
			} else {
				head = e;
				place(head, false);
				if (hidMenus) {
					stopHold = 0.25;
				} else {
					stop(true);
				}
				return;
			}
		}
		// a kind of track starts moving once the playhead reaches one of its keys ("armed")
		for (Track tr : tracks) {
			if (!tr.on || armed[tr.kind]) {
				continue;
			}
			for (Key k : tr.keys) {
				if (tr.kind == FOCUS && k.t <= head) {   // started after a focus key: it already counts
					armed[FOCUS] = true;
					break;
				}
				if (k.t >= Math.min(playFrom, head) - 1e-6 && k.t <= Math.max(playFrom, head) + 1e-6) {
					armed[tr.kind] = true;
					break;
				}
			}
		}
		place(head, false);
	}

	/** Puts the picture at t (all kinds when {@code all}, else the armed ones). */
	public static void place(double t, boolean all) {
		if (all || armed[CAM]) {
			double[] p = cameraAt(t);
			if (p != null) {
				FreeCam.setPose(p[0], p[1], p[2], (float) p[4], (float) p[3], (float) p[5]);
			}
		}
		if (all || armed[ZOOM]) {
			float mm = zoomAt(t);
			if (mm > 0) {
				FilterSession.setFocalOverride(mm);
			}
		}
		if (all || armed[FOCUS]) {
			applyFocus(t);
		}
	}

	/** Double-click on a key: playhead, camera / zoom / focus take its value. */
	public static void goToKey(Track t, Key k) {
		head = k.t;
		if (t.kind == CAM) {
			if (!FreeCam.floating()) {
				FreeCam.start();
			}
			FreeCam.setPose(k.x, k.y, k.z, k.yaw, k.pitch, k.roll);
		} else if (t.kind == ZOOM) {
			FilterSession.setFocalOverride(k.zoomMm);
		} else if (t.kind == FOCUS) {
			applyFocus(k.t);
		} else if (t.kind == DAY) {
			dayKeyed = true;
		}
	}

	/** Ctrl while dragging the playhead: the keyed camera is shown. */
	public static void scrub(double t, boolean showKeyed) {
		head = Math.max(0, t);
		if (showKeyed || !merged(DAY).isEmpty()) {
			dayKeyed = true;
		}
		if (showKeyed) {
			place(head, true);
		}
	}

	public static double[] prevNextKey(boolean next) {
		double best = next ? Double.POSITIVE_INFINITY : Double.NEGATIVE_INFINITY;
		for (Track tr : tracks) {
			for (Key k : tr.keys) {
				if (next ? k.t > head + 0.01 && k.t < best : k.t < head - 0.01 && k.t > best) {
					best = k.t;
				}
			}
		}
		return Double.isInfinite(best) ? null : new double[] {best};
	}

	// ------------------------------------------------------------------ save / load (Photomode.cpp:3466-3548, 3812-3837)

	public static File folder() {
		return new File(Minecraft.getInstance().gameDirectory, "photomode/timelines");
	}

	public static String serialize() {
		StringBuilder b = new StringBuilder("photomode_timeline 1\n");
		b.append(String.format(Locale.ROOT, "tl_len %.3f\ntl_range %.3f %.3f\n", length(), inPt, outPt));
		b.append("tl_format 2\n");
		if (take != null) {
			b.append("tl_take ").append(take.name).append('\n');
		}
		for (Track t : tracks) {
			if (t.kind == CAM) {
				b.append(t.on ? "tl_cam\n" : "tl_cam 0\n");
				for (Key k : t.keys) {
					// Zelda's fields: t px py pz pitch yaw roll unitsPerMeter hfov focalMm focusM ease
					b.append(String.format(Locale.ROOT, "tl_key %.4f %.4f %.4f %.4f %.3f %.3f %.3f 1 0 %.2f 0 %d\n", k.t, k.x,
							k.y, k.z, k.pitch, k.yaw, k.roll, k.mm, k.ease));
				}
			} else if (t.kind == ZOOM) {
				b.append("tl_zoomtrack ").append(t.on ? 1 : 0).append('\n');
				for (Key k : t.keys) {
					b.append(String.format(Locale.ROOT, "tl_zoom %.4f %.2f %d\n", k.t, k.zoomMm, k.ease));
				}
			} else if (t.kind == DAY) {
				b.append("tl_daytrack ").append(t.on ? 1 : 0).append('\n');
				for (Key k : t.keys) {
					b.append(String.format(Locale.ROOT, "tl_daykey %.4f %d %d\n", k.t, k.day, k.ease));
				}
			} else if (t.kind == SPEED) {
				b.append("tl_speedtrack ").append(t.on ? 1 : 0).append('\n');
				for (Key k : t.keys) {
					b.append(String.format(Locale.ROOT, "tl_speedkey %.4f %.6f %d\n", k.t, k.speed, k.ease));
				}
			} else {
				b.append("tl_focustrack ").append(t.on ? 1 : 0).append(' ').append(t.focusMode).append('\n');
				for (Key k : t.keys) {
					double[] s = k.spot != null ? k.spot : k.actor != null ? Focusable.placeOf(k.actor) : null;
					s = s == null ? new double[3] : s;
					// t v ease mode u v kind sx sy sz id track ox oy oz name (here: kind 0, id = Studio index or -1,
					// track = a live or a take's character, ox = the rack time)
					b.append(String.format(Locale.ROOT, "tl_focus %.4f 0 %d %d %.4f %.4f 0 %.4f %.4f %.4f %d %s %.3f 0 0 %s\n", k.t,
							k.ease, k.mode, k.u, k.v, s[0], s[1], s[2],
							k.actor instanceof Takes.Track || k.actor instanceof net.minecraft.world.entity.Entity ? -1 : Studio.indexOf(k.actor),
							Focusable.token(k.actor), k.rack, k.name.replace('\n', ' ')));
				}
			}
		}
		return b.toString();
	}

	public static boolean parse(String text) {
		List<Track> out = new ArrayList<>();
		double in = -1, outP = -1, sp = 1.0, pl = 0.0;
		Takes.Take was = take;
		String takeName = null;
		for (String line : text.split("\n")) {
			if (line.startsWith("tl_take ")) {
				takeName = line.substring(8).trim();
			}
		}
		// before the keys: they can name its characters
		Takes.Take tk = takeName == null ? null : was != null && was.name.equals(takeName) ? was : TakeFile.load(takeName);
		if (takeName != null && tk == null) {
			Toast.error("That take could not be read");
		}
		useTake(tk);
		Track cur = null;
		boolean now = text.contains("tl_format 2"), hasRack = now || text.contains("tl_speed ");
		for (String line : text.split("\n")) {
			String[] w = line.trim().split(" ", -1);
			try {
				switch (w[0]) {
					case "tl_range" -> {
						in = Double.parseDouble(w[1]);
						outP = Double.parseDouble(w[2]);
					}
					case "tl_speed" -> {
						sp = Double.parseDouble(w[1]);
						pl = Double.parseDouble(w[2]);
					}
					case "tl_cam" -> {
						cur = new Track(CAM);
						cur.on = w.length < 2 || !w[1].equals("0");
						out.add(cur);
					}
					case "tl_key" -> {
						Key k = new Key();
						k.t = Double.parseDouble(w[1]);
						k.x = Double.parseDouble(w[2]); k.y = Double.parseDouble(w[3]); k.z = Double.parseDouble(w[4]);
						k.pitch = Float.parseFloat(w[5]); k.yaw = Float.parseFloat(w[6]); k.roll = Float.parseFloat(w[7]);
						k.mm = Float.parseFloat(w[10]);
						k.ease = Integer.parseInt(w[12]);
						if (cur != null && cur.kind == CAM) {
							cur.keys.add(k);
						}
					}
					case "tl_zoomtrack" -> {
						cur = new Track(ZOOM);
						cur.on = !w[1].equals("0");
						out.add(cur);
					}
					case "tl_zoom" -> {
						Key k = new Key();
						k.t = Double.parseDouble(w[1]);
						k.zoomMm = Float.parseFloat(w[2]);
						k.ease = Integer.parseInt(w[3]);
						if (cur != null && cur.kind == ZOOM) {
							cur.keys.add(k);
						}
					}
					case "tl_daytrack" -> {
						cur = new Track(DAY);
						cur.on = !w[1].equals("0");
						out.add(cur);
					}
					case "tl_daykey" -> {
						Key k = new Key();
						k.t = Double.parseDouble(w[1]);
						k.day = Math.floorMod(Integer.parseInt(w[2]), 24000);
						k.ease = Integer.parseInt(w[3]);
						if (cur != null && cur.kind == DAY) {
							cur.keys.add(k);
						}
					}
					case "tl_speedtrack" -> {
						cur = new Track(SPEED);
						cur.on = !w[1].equals("0");
						out.add(cur);
					}
					case "tl_speedkey" -> {
						Key k = new Key();
						k.t = Double.parseDouble(w[1]);
						k.speed = Double.parseDouble(w[2]);
						k.ease = Integer.parseInt(w[3]);
						if (cur != null && cur.kind == SPEED && k.speed > 0) {
							cur.keys.add(k);
						}
					}
					case "tl_focustrack" -> {
						cur = new Track(FOCUS);
						cur.on = !w[1].equals("0");
						cur.focusMode = w.length > 2 ? Integer.parseInt(w[2]) : F_POINT;
						out.add(cur);
					}
					case "tl_focus" -> {
						Key k = new Key();
						k.t = Double.parseDouble(w[1]);
						k.ease = Integer.parseInt(w[3]);
						k.mode = Integer.parseInt(w[4]);
						k.u = Float.parseFloat(w[5]);
						k.v = Float.parseFloat(w[6]);
						k.spot = new double[] {Double.parseDouble(w[8]), Double.parseDouble(w[9]), Double.parseDouble(w[10])};
						k.actor = w[12].contains(":") ? Focusable.byToken(w[12]) : Studio.byIndex(Integer.parseInt(w[11]));
						if (k.mode == F_LINK || !now && (k.mode == F_POINT || k.actor != null)) {
							k.spot = null;   // older files: a point is a place in the picture
						}
						k.rack = hasRack ? Double.parseDouble(w[13]) : -1;   // older files: two points slide, as they did
						if (!now && k.mode == F_POINT && k.rack == RACK_DEFAULT) {
							k.rack = RACK_AUTO;
						}
						k.name = String.join(" ", Arrays.copyOfRange(w, 16, w.length));
						if (k.mode < 0) {
							k.mode = F_POINT;   // old fixed-distance keys
						}
						if (cur != null && cur.kind == FOCUS) {
							cur.keys.add(k);
						}
					}
					default -> {
					}
				}
			} catch (RuntimeException e) {
				return false;
			}
		}
		if (out.stream().noneMatch(t -> t.kind == CAM)) {
			out.add(0, new Track(CAM));
		}
		out.sort((a, b) -> Integer.compare(a.kind, b.kind));
		for (Track t : out) {
			t.sort();
		}
		tracks.clear();
		tracks.addAll(out);
		inPt = in;
		outPt = outP;
		if (!now && (sp != 1.0 || pl > 0)) {   // older files: one speed for all of it
			testSpeed(sp, pl);
		}
		return true;
	}

	/** Save Scene lines: the timeline, each line behind "timeline ". */
	public static void write(List<String> out) {
		if (!anyKeys() && take == null) {
			return;
		}
		for (String l : serialize().split("\n")) {
			out.add("timeline " + l);
		}
	}

	public static void read(List<String> lines) {
		StringBuilder b = new StringBuilder();
		for (String l : lines) {
			if (l.startsWith("timeline ")) {
				b.append(l, 9, l.length()).append('\n');
			}
		}
		if (b.length() > 0) {
			String before = serialize();
			if (parse(b.toString())) {
				undo.push(before);
			} else {
				parse(before);
			}
		}
	}

	public static void save() {
		File dir = folder();
		String stem = (take != null ? "Take " : "Live world ") + new SimpleDateFormat("yyyy-MM-dd HH.mm.ss").format(new Date());
		try {
			dir.mkdirs();
			Files.writeString(new File(dir, stem + ".pmtimeline").toPath(), serialize(), StandardCharsets.UTF_8);
			Toast.show("Timeline saved: " + stem);
		} catch (Exception e) {
			Toast.show("Could not save the timeline");
		}
	}

	/** Saved timelines, newest first. */
	public static List<File> saved() {
		File[] fs = folder().listFiles((d, n) -> n.endsWith(".pmtimeline"));
		List<File> l = new ArrayList<>(fs == null ? List.of() : Arrays.asList(fs));
		l.sort((a, b) -> Long.compare(b.lastModified(), a.lastModified()));
		return l;
	}

	public static String stem(File f) {
		String n = f.getName();
		return n.substring(0, n.length() - ".pmtimeline".length());
	}

	public static void load(File f) {
		try {
			String text = Files.readString(f.toPath(), StandardCharsets.UTF_8);
			String before = serialize();
			if (!text.startsWith("photomode_timeline") || !parse(text)) {
				parse(before);
				Toast.show("That timeline could not be read");
				return;
			}
			undo.push(before);
			Toast.show("Timeline loaded: " + stem(f));
		} catch (Exception e) {
			Toast.show("That timeline could not be read");
		}
	}

	public static void delete(File f) {
		Toast.show(f.delete() ? "Timeline deleted" : "That timeline could not be deleted");
	}
}
