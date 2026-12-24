package com.itsthejimjam.photomode;

import java.util.ArrayList;
import java.util.List;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.util.Mth;

/**
 * The photo lights, as in the Zelda photo mode's Lights tab (docs/zelda-ui-spec.md 6.3 -
 * 6.5): up to six lights that exist only in the picture (a post pass, lights.glsl). Added
 * by the subject at the focus point, moved by dragging them in the picture (free, along
 * the X / Y / Z arrows, the yellow dot aims a spot) or with the LIGHTING window's rows.
 * Session only: not saved. Distances are blocks (= the Zelda menu's metres).
 */
public final class Lights {
	private Lights() {
	}

	public static final int MAX = 6;

	public static final class Light {
		public double x, y, z;
		public float yaw, pitch;          // Minecraft angles of the aim
		public boolean on = true;
		public boolean follow;            // Snap to Camera
		public float power = 2.7f;
		public float radius = 3.0f;       // where it has fallen to half
		public float kelvin = 5600.0f;
		public float hue;
		public float sat;
		public float coneDeg = 20.0f;     // outer half angle
		public float soft = 0.15f;        // cone edge
		public float diffuse = 0.65f;     // SOFTNESS
		public boolean spec = true;       // HIGHLIGHTS
		public boolean shadow = true;
		public int affect;                // LIGHTS: 0 Characters + Scene, 1 Characters Only, 2 Scene Only
		float defRadius = 3.0f, defDist = 3.0f, defYaw, defPitch;

		Light copy() {
			Light c = new Light();
			c.x = x; c.y = y; c.z = z; c.yaw = yaw; c.pitch = pitch; c.on = on; c.follow = follow;
			c.power = power; c.radius = radius; c.kelvin = kelvin; c.hue = hue; c.sat = sat;
			c.coneDeg = coneDeg; c.soft = soft; c.diffuse = diffuse; c.spec = spec; c.shadow = shadow;
			c.affect = affect;
			c.defRadius = defRadius; c.defDist = defDist; c.defYaw = defYaw; c.defPitch = defPitch;
			return c;
		}

		String sig() {
			return x + "," + y + "," + z + "," + yaw + "," + pitch + "," + on + "," + follow + "," + power + "," + radius
					+ "," + kelvin + "," + hue + "," + sat + "," + coneDeg + "," + soft + "," + diffuse + "," + spec + ","
					+ shadow + "," + affect;
		}

		public float[] dir() {
			double yr = Math.toRadians(yaw);
			double pr = Math.toRadians(pitch);
			return new float[] {(float) (-Math.sin(yr) * Math.cos(pr)), (float) -Math.sin(pr),
					(float) (Math.cos(yr) * Math.cos(pr))};
		}

		public void aimAt(double tx, double ty, double tz) {
			double dx = tx - x, dy = ty - y, dz = tz - z;
			double h = Math.sqrt(dx * dx + dz * dz);
			if (h < 1e-6 && Math.abs(dy) < 1e-6) {
				return;
			}
			yaw = (float) Math.toDegrees(Math.atan2(-dx, dz));
			pitch = (float) -Math.toDegrees(Math.atan2(dy, h));
		}

		/** Linear RGB with luminance 1 (spec 6.3): black-body colour of the temperature
		 *  (Tanner Helland's fit), mixed towards the hue by the saturation. */
		public float[] color() {
			float t = Mc.clamp(kelvin, 1500.0f, 12000.0f) / 100.0f;
			double r = t <= 66 ? 255 : 329.698727446 * Math.pow(t - 60, -0.1332047592);
			double g = t <= 66 ? 99.4708025861 * Math.log(t) - 161.1195681661
					: 288.1221695283 * Math.pow(t - 60, -0.0755148492);
			double b = t >= 66 ? 255 : (t <= 19 ? 0 : 138.5177312231 * Math.log(t - 10) - 305.0447927307);
			float[] c = {lin(r), lin(g), lin(b)};
			int h = SideWindow.hsv(hue, 1.0f);
			float[] hc = {lin((h >> 16) & 0xFF), lin((h >> 8) & 0xFF), lin(h & 0xFF)};
			for (int i = 0; i < 3; i++) {
				c[i] = c[i] * (1.0f - sat) + hc[i] * sat;
			}
			float lum = 0.2126f * c[0] + 0.7152f * c[1] + 0.0722f * c[2];
			for (int i = 0; i < 3; i++) {
				c[i] /= Math.max(lum, 1e-4f);
			}
			return c;
		}

		private static float lin(double v255) {
			return (float) Math.pow(Mc.clamp(v255, 0.0, 255.0) / 255.0, 2.2);
		}
	}

	private static final List<Light> LIST = new ArrayList<>();
	private static int selected = -1;
	private static float ambient = 1.0f;   // Scene Darken: 1 = untouched

	public static int count() {
		return LIST.size();
	}

	public static Light get(int i) {
		return LIST.get(i);
	}

	public static int selectedIndex() {
		return selected;
	}

	public static Light sel() {
		return selected >= 0 && selected < LIST.size() ? LIST.get(selected) : null;
	}

	public static float ambient() {
		return ambient;
	}

	public static void setAmbient(float a) {
		ambient = Mc.clamp(a, 0.05f, 1.0f);
	}

	public static boolean anyOn() {
		for (Light l : LIST) {
			if (l.on) {
				return true;
			}
		}
		return false;
	}

	// ------------------------------------------------------------------ undo

	/** One undo step: the lights and Scene Darken. */
	private record Step(List<Light> lights, float ambient) {
	}

	private static final List<Step> UNDO = new ArrayList<>();
	private static final List<Step> REDO = new ArrayList<>();
	private static Step committed = new Step(new ArrayList<>(), 1.0f);
	private static String committedSig = "1.0";

	private static Step snap() {
		List<Light> s = new ArrayList<>();
		for (Light l : LIST) {
			s.add(l.copy());
		}
		return new Step(s, ambient);
	}

	private static String sig() {
		StringBuilder b = new StringBuilder().append(ambient);
		for (Light l : LIST) {
			b.append('|').append(l.sig());
		}
		return b.toString();
	}

	/** One undo step for whatever changed since the last call (a finished drag, a click). */
	public static void commit() {
		String s = sig();
		if (s.equals(committedSig)) {
			return;
		}
		UNDO.add(committed);
		if (UNDO.size() > 50) {
			UNDO.remove(0);
		}
		REDO.clear();
		committed = snap();
		committedSig = s;
	}

	public static void undo(boolean redo) {
		commit();
		List<Step> from = redo ? REDO : UNDO;
		if (from.isEmpty()) {
			Toast.show(redo ? "Nothing to redo" : "Nothing to undo");
			return;
		}
		(redo ? UNDO : REDO).add(snap());
		Step s = from.remove(from.size() - 1);
		LIST.clear();
		LIST.addAll(s.lights());
		ambient = s.ambient();
		selected = Math.min(selected, LIST.size() - 1);
		committed = snap();
		committedSig = sig();
		Toast.show(redo ? "Redo" : "Undo");
	}

	// ------------------------------------------------------------------ saved scenes (SaveStates)

	static void write(List<String> out) {
		out.add(String.format(java.util.Locale.ROOT, "lights %.4f", ambient));
		for (Light l : LIST) {
			out.add(String.format(java.util.Locale.ROOT,
					"light %.4f %.4f %.4f %.3f %.3f %d %d %.4f %.4f %.1f %.2f %.4f %.3f %.4f %.4f %d %d %.4f %.4f %.3f %.3f %d",
					l.x, l.y, l.z, l.yaw, l.pitch, l.on ? 1 : 0, l.follow ? 1 : 0, l.power, l.radius, l.kelvin, l.hue, l.sat,
					l.coneDeg, l.soft, l.diffuse, l.spec ? 1 : 0, l.shadow ? 1 : 0, l.defRadius, l.defDist, l.defYaw,
					l.defPitch, l.affect));
		}
	}

	/** The lights of a saved scene take the place of the ones there. */
	static void read(List<String> lines) {
		LIST.clear();
		ambient = 1.0f;
		for (String line : lines) {
			String[] f = line.split(" +");
			try {
				if (f[0].equals("lights")) {
					ambient = Float.parseFloat(f[1]);
				} else if (f[0].equals("light") && LIST.size() < MAX) {
					Light l = new Light();
					l.x = Double.parseDouble(f[1]);
					l.y = Double.parseDouble(f[2]);
					l.z = Double.parseDouble(f[3]);
					l.yaw = Float.parseFloat(f[4]);
					l.pitch = Float.parseFloat(f[5]);
					l.on = f[6].equals("1");
					l.follow = f[7].equals("1");
					l.power = Float.parseFloat(f[8]);
					l.radius = Float.parseFloat(f[9]);
					l.kelvin = Float.parseFloat(f[10]);
					l.hue = Float.parseFloat(f[11]);
					l.sat = Float.parseFloat(f[12]);
					l.coneDeg = Float.parseFloat(f[13]);
					l.soft = Float.parseFloat(f[14]);
					l.diffuse = Float.parseFloat(f[15]);
					l.spec = f[16].equals("1");
					l.shadow = f[17].equals("1");
					l.defRadius = Float.parseFloat(f[18]);
					l.defDist = Float.parseFloat(f[19]);
					l.defYaw = Float.parseFloat(f[20]);
					l.defPitch = Float.parseFloat(f[21]);
					l.affect = f.length > 22 ? Math.floorMod(Integer.parseInt(f[22]), 3) : 0;
					LIST.add(l);
				}
			} catch (RuntimeException e) {
				Photomode.LOGGER.warn("[Photomode] saved scene: light not read: {}", line);
			}
		}
		selected = Math.min(selected, LIST.size() - 1);
		commit();
	}

	// ------------------------------------------------------------------ add / remove

	/** Spec 6.5: by the subject at the focus point, alternating sides, aimed at it. */
	public static boolean add() {
		if (LIST.size() >= MAX) {
			Toast.show("6 lights is the most");
			return false;
		}
		View.update();
		if (!View.ok) {
			Toast.show("Lights need the camera's place in the world");
			return false;
		}
		Ui.measure();
		float sx = FilterSession.getFocusU() * Ui.w();
		float sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double[] hit = View.hit(sx, sy, 60.0);
		double z = hit != null && hit[3] >= 0.3 ? hit[3] : 3.0;
		double[] d = View.ray(sx, sy);
		double dl = Math.sqrt(d[0] * d[0] + d[1] * d[1] + d[2] * d[2]);
		double subX = View.px + d[0] / dl * z, subY = View.py + d[1] / dl * z, subZ = View.pz + d[2] / dl * z;
		double dist = Mc.clamp(z * 0.5, 0.8, 2.5);
		double side = LIST.size() % 2 == 0 ? -1.0 : 1.0;   // even count: the camera's left
		double rhx = View.rx, rhz = View.rz;
		double rl = Math.max(1e-6, Math.sqrt(rhx * rhx + rhz * rhz));
		double tcx = View.px - subX, tcz = View.pz - subZ;
		double tl = Math.max(1e-6, Math.sqrt(tcx * tcx + tcz * tcz));
		Light l = new Light();
		l.x = subX + (side * rhx / rl * 0.8 + tcx / tl * 0.8) * dist;
		l.z = subZ + (side * rhz / rl * 0.8 + tcz / tl * 0.8) * dist;
		l.y = subY + 0.6 * dist;
		l.aimAt(subX, subY, subZ);
		l.radius = (float) Math.max(2.0, dist * 2.0);
		l.defRadius = l.radius;
		l.defYaw = l.yaw;
		l.defPitch = l.pitch;
		l.defDist = (float) camDist(l);
		LIST.add(l);
		selected = LIST.size() - 1;
		commit();
		Toast.show("Spot " + LIST.size() + " added: drag fixture or arrows to move it");
		return true;
	}

	/** For the background test: a light at an exact place, aimed along yaw / pitch. */
	public static Light addAt(double x, double y, double z, float yaw, float pitch) {
		Light l = new Light();
		l.x = x;
		l.y = y;
		l.z = z;
		l.yaw = yaw;
		l.pitch = pitch;
		l.defYaw = yaw;
		l.defPitch = pitch;
		LIST.add(l);
		selected = LIST.size() - 1;
		commit();
		return l;
	}

	public static void deleteSelected() {
		if (sel() == null) {
			return;
		}
		LIST.remove(selected);
		selected = Math.min(selected, LIST.size() - 1);
		commit();
	}

	public static void clear() {
		LIST.clear();
		selected = -1;
		commit();
	}

	/** A new world: lights and their history go. */
	public static void forget() {
		LIST.clear();
		selected = -1;
		ambient = 1.0f;
		UNDO.clear();
		REDO.clear();
		committed = new Step(new ArrayList<>(), 1.0f);
		committedSig = sig();
	}

	public static void select(int i) {
		selected = i < 0 || i >= LIST.size() ? -1 : i;
	}

	public static void stepSelected(int dir) {
		if (!LIST.isEmpty()) {
			selected = Math.floorMod((selected < 0 ? (dir > 0 ? -1 : 0) : selected) + dir, LIST.size());
		}
	}

	public static void snapToCamera() {
		if (LIST.isEmpty() && !add()) {
			return;
		}
		Light l = sel() != null ? sel() : LIST.get(LIST.size() - 1);
		l.follow = !l.follow;
		int n = LIST.indexOf(l) + 1;
		Toast.show(l.follow ? "Light " + n + " snapped to the camera" : "Light " + n + " left where it is");
		commit();
	}

	private static double camDist(Light l) {
		double dx = l.x - View.px, dy = l.y - View.py, dz = l.z - View.pz;
		return Math.sqrt(dx * dx + dy * dy + dz * dz);
	}

	/** Each frame, before the lights go to the shader: lights that ride the camera. */
	public static void frame() {
		if (!View.ok) {
			return;
		}
		for (Light l : LIST) {
			if (l.follow) {
				l.x = View.px + View.ux * 0.12;
				l.y = View.py + View.uy * 0.12;
				l.z = View.pz + View.uz * 0.12;
				l.aimAt(l.x + View.fx, l.y + View.fy, l.z + View.fz);
			}
		}
	}

	/** Move the selected light in camera space (strip cells: 10 cm a step, Shift 2 cm). */
	public static void nudge(int axis, int dir, boolean fine) {
		Light l = sel();
		if (l == null || l.follow) {
			return;
		}
		View.update();
		double s = (fine ? 0.02 : 0.10) * dir;
		double fhx = View.fx, fhz = View.fz;
		double fl = Math.max(1e-6, Math.sqrt(fhx * fhx + fhz * fhz));
		double rhx = View.rx, rhz = View.rz;
		double rl = Math.max(1e-6, Math.sqrt(rhx * rhx + rhz * rhz));
		if (axis == 0) {
			l.x += rhx / rl * s;
			l.z += rhz / rl * s;
		} else if (axis == 1) {
			l.y += s;
		} else {
			l.x += fhx / fl * s;
			l.z += fhz / fl * s;
		}
	}

	// ------------------------------------------------------------------ the LIGHTING window's rows (spec 6.4)

	public static List<SideWindow.Row> rows() {
		List<SideWindow.Row> r = new ArrayList<>();
		Light l = sel();
		boolean has = l != null;
		boolean any = !LIST.isEmpty();
		boolean free = has && !l.follow;
		SideWindow.Row pick = SideWindow.choice("LIGHT",
				!any ? "none" : (!has ? "Select a light" : (selected + 1) + "  of  " + LIST.size()),
				Lights::stepSelected);
		pick.enabled = any;
		if (LIST.size() >= 3) {
			String[] names = new String[LIST.size()];
			for (int i = 0; i < names.length; i++) {
				names[i] = "Light " + (i + 1);
			}
			pick.options(names, Math.max(0, selected), Lights::select);
		}
		if (any) {
			pick.reset(() -> select(0));
		}
		r.add(pick);
		r.add(SideWindow.button("ADD LIGHT", "+ Add Light", Lights::add));
		r.add(SideWindow.button("DELETE LIGHT", "Delete", Lights::deleteSelected).enabled(has));
		r.add(SideWindow.choice("ALL LIGHTS", !any ? "-" : (anyOn() ? "On" : "All Off"), dir -> {
			boolean on = !anyOn();
			for (Light x : LIST) {
				x.on = on;
			}
		}).reset(() -> {
			for (Light x : LIST) {
				x.on = true;
			}
		}).enabled(any));
		r.add(SideWindow.choice("STATE", has ? (l.on ? "On" : "Off") : "-", dir -> l.on = !l.on).reset(() -> l.on = true).enabled(has));
		r.add(SideWindow.choice("SHADOW", has ? (l.shadow ? "On" : "Off") : "-", dir -> l.shadow = !l.shadow)
				.reset(() -> l.shadow = true).enabled(has));
		if (CharMask.available()) {
			SideWindow.Row aff = SideWindow.choice("LIGHTS", has ? CharMask.OPTIONS[l.affect] : "-",
					dir -> l.affect = Math.floorMod(l.affect + dir, 3));
			aff.enabled = has;
			if (has) {
				aff.options(CharMask.OPTIONS, l.affect, i -> l.affect = i).reset(() -> l.affect = 0);
			}
			r.add(aff);
		}
		r.add(SideWindow.check("SNAP TO CAMERA", has && l.follow, "Follows the camera", Lights::snapToCamera)
				.reset(() -> {
					if (l.follow && sel() == l) {
						snapToCamera();
					}
				}).enabled(has));
		float bt = has ? (float) Math.sqrt(l.power / 24.0f) : 0.0f;
		r.add(SideWindow.slider(SideWindow.SLIDER, "BRIGHTNESS", SideWindow.fmt("%.0f", bt * 100.0f), bt,
				(float) Math.sqrt(2.7f / 24.0f), t -> l.power = 24.0f * t * t).enabled(has));
		r.add(SideWindow.slider(SideWindow.SLIDER, "RANGE", has ? SideWindow.fmt("%.1f m", l.radius) : "-",
				has ? (float) Math.sqrt(Math.max(0.0f, l.radius - 0.5f) / 19.5f) : 0.0f,
				has ? (float) Math.sqrt(Math.max(0.0f, l.defRadius - 0.5f) / 19.5f) : 0.0f,
				t -> l.radius = 0.5f + 19.5f * t * t).enabled(has));
		r.add(SideWindow.slider(SideWindow.SLIDER, "SOFTNESS", has ? SideWindow.fmt("%.0f%%", l.diffuse * 100.0f) : "-",
				has ? l.diffuse : 0.0f, 0.65f, t -> l.diffuse = t).enabled(has));
		double dist = has ? camDist(l) : 0.0;
		r.add(SideWindow.slider(SideWindow.SLIDER, "DISTANCE", SideWindow.fmt("%.1f m", dist),
				(float) Math.sqrt(Math.max(0.0, dist - 0.25) / 119.75),
				has ? (float) Math.sqrt(Math.max(0.0, l.defDist - 0.25) / 119.75) : 0.0f, t -> {
					double want = 0.25 + 119.75 * t * t;
					double cur = Math.max(1e-4, camDist(l));
					l.x = View.px + (l.x - View.px) / cur * want;
					l.y = View.py + (l.y - View.py) / cur * want;
					l.z = View.pz + (l.z - View.pz) / cur * want;
				}).enabled(free));
		r.add(SideWindow.slider(SideWindow.HUE, "HUE", has ? SideWindow.fmt("%.0f", l.hue) : "-",
				has ? l.hue / 360.0f : 0.0f, 0.0f, t -> l.hue = t * 360.0f).enabled(has));
		SideWindow.Row satRow = SideWindow.slider(SideWindow.SAT, "SATURATION",
				has ? SideWindow.fmt("%.0f", l.sat * 100.0f) : "-", has ? l.sat : 0.0f, 0.0f, t -> l.sat = t)
				.enabled(has);
		satRow.hue = has ? l.hue : 0.0f;
		r.add(satRow);
		r.add(SideWindow.slider(SideWindow.TEMP, "TEMPERATURE",
				has ? SideWindow.fmt("%.0f K", Math.round(l.kelvin / 50.0f) * 50.0f) : "-",
				has ? (l.kelvin - 1500.0f) / 8500.0f : 0.0f, (5600.0f - 1500.0f) / 8500.0f,
				t -> l.kelvin = 1500.0f + 8500.0f * t).enabled(has));
		r.add(SideWindow.slider(SideWindow.SLIDER, "INNER ANGLE",
				has ? SideWindow.fmt("%.0f", l.coneDeg * (1.0f - l.soft)) : "-", has ? 1.0f - l.soft : 0.0f, 0.5f,
				t -> l.soft = 1.0f - t).enabled(has));
		r.add(SideWindow.slider(SideWindow.SLIDER, "OUTER ANGLE", has ? SideWindow.fmt("%.0f", l.coneDeg) : "-",
				has ? (l.coneDeg - 3.0f) / 77.0f : 0.0f, (25.0f - 3.0f) / 77.0f, t -> l.coneDeg = 3.0f + 77.0f * t)
				.enabled(has));
		r.add(SideWindow.slider(SideWindow.SLIDER, "TURN", has ? SideWindow.fmt("%.0f", Mth.wrapDegrees(l.yaw)) : "-",
				has ? (Mth.wrapDegrees(l.yaw) + 180.0f) / 360.0f : 0.0f,
				has ? (Mth.wrapDegrees(l.defYaw) + 180.0f) / 360.0f : 0.5f, t -> l.yaw = t * 360.0f - 180.0f)
				.enabled(free));
		r.add(SideWindow.slider(SideWindow.SLIDER, "TILT", has ? SideWindow.fmt("%.0f", -l.pitch) : "-",
				has ? (-l.pitch + 90.0f) / 180.0f : 0.0f, has ? (-l.defPitch + 90.0f) / 180.0f : 0.5f,
				t -> l.pitch = -(t * 180.0f - 90.0f)).enabled(free));
		r.add(SideWindow.choice("HIGHLIGHTS", has ? (l.spec ? "On" : "Off") : "-", dir -> l.spec = !l.spec)
				.reset(() -> l.spec = true).enabled(has));
		r.add(SideWindow.button("MOVE TO CAMERA", "Here", Lights::moveToCamera).enabled(free));
		r.add(SideWindow.button("AIM AT FOCUS", "Aim", Lights::aimAtFocus).enabled(free));
		r.add(SideWindow.slider(SideWindow.SLIDER, "SCENE DARKEN", SideWindow.fmt("%.0f%%", (1.0f - ambient) * 100.0f),
				(1.0f - ambient) / 0.95f, 0.0f, t -> ambient = 1.0f - 0.95f * t));
		r.add(SideWindow.button("CLEAR ALL LIGHTS", "Clear", Lights::clear).enabled(any));
		return r;
	}

	public static void moveToCamera() {
		Light l = sel();
		if (l == null) {
			return;
		}
		View.update();
		l.x = View.px;
		l.y = View.py;
		l.z = View.pz;
		l.aimAt(l.x + View.fx, l.y + View.fy, l.z + View.fz);
	}

	public static void aimAtFocus() {
		Light l = sel();
		if (l == null) {
			return;
		}
		View.update();
		Ui.measure();
		float sx = FilterSession.getFocusU() * Ui.w();
		float sy = (1.0f - FilterSession.getFocusV()) * Ui.h();
		double[] hit = View.hit(sx, sy, 60.0);
		if (hit != null) {
			l.aimAt(hit[0], hit[1], hit[2]);
		}
	}

	public static String footer() {
		if (!View.ok) {
			return "Lights need the game's camera";
		}
		return LIST.isEmpty() ? "ADD LIGHT puts one by the focus point"
				: "drag lights  ·  double-click slider to reset  ·  Shift: fine";
	}

	// ------------------------------------------------------------------ in the picture (spec 6.5)

	private static final int COL_X = 0xFFF04646, COL_Y = 0xFF6EDC50, COL_Z = 0xFF4682FF;
	private static final float FIXTURE = 0.45f;   // real size of the fixture icon, blocks

	/** 0 fixture (free move), 1-3 the X / Y / Z arrows, 4 the aim handle. */
	private static int dragPart = -1;
	private static int dragLight = -1;
	private static double startX, startY, startZ;
	private static float startMx, startMy;
	private static double grabOx, grabOy, grabOz;
	private static int hoverPart = -1;
	private static int hoverLight = -1;

	public static boolean dragging() {
		return dragPart >= 0;
	}

	private static float arm(Light l) {
		// about constant on screen; tanX is tan(half the horizontal view)
		return (float) Math.max(0.05, camDist(l) * 0.12 * View.tanX);
	}

	private static float[] axisTip(Light l, int axis, float k) {
		float a = arm(l) * k;
		return View.project(l.x + (axis == 1 ? a : 0), l.y + (axis == 2 ? a : 0), l.z + (axis == 3 ? a : 0));
	}

	private static float[] aimHandle(Light l) {
		float[] d = l.dir();
		float a = arm(l) * 1.4f;
		return View.project(l.x + d[0] * a, l.y + d[1] * a, l.z + d[2] * a);
	}

	private static float segDist(float px, float py, float ax, float ay, float bx, float by) {
		float dx = bx - ax, dy = by - ay;
		float t = Mc.clamp(((px - ax) * dx + (py - ay) * dy) / Math.max(1e-6f, dx * dx + dy * dy), 0.0f, 1.0f);
		float cx = ax + dx * t, cy = ay + dy * t;
		return (float) Math.sqrt((px - cx) * (px - cx) + (py - cy) * (py - cy));
	}

	private static void findHover(float mx, float my) {
		hoverPart = -1;
		hoverLight = -1;
		Light s = sel();
		if (s != null && !s.follow) {
			float[] c = View.project(s.x, s.y, s.z);
			float[] h = aimHandle(s);
			if (h != null && Math.hypot(mx - h[0], my - h[1]) <= 9.0) {
				hoverPart = 4;
				hoverLight = selected;
				return;
			}
			if (c != null) {
				for (int a = 1; a <= 3; a++) {
					float[] tip = axisTip(s, a, 1.0f);
					if (tip == null) {
						continue;
					}
					float sx = c[0] + (tip[0] - c[0]) * 0.3f, sy = c[1] + (tip[1] - c[1]) * 0.3f;
					if (segDist(mx, my, sx, sy, tip[0], tip[1]) <= 7.0f) {
						hoverPart = a;
						hoverLight = selected;
						return;
					}
				}
			}
		}
		float best = 14.0f;
		for (int i = 0; i < LIST.size(); i++) {
			Light l = LIST.get(i);
			if (l.follow) {
				continue;
			}
			float[] c = View.project(l.x, l.y, l.z);
			if (c != null) {
				float d = (float) Math.hypot(mx - c[0], my - c[1]);
				if (d <= best) {
					best = d;
					hoverPart = 0;
					hoverLight = i;
				}
			}
		}
	}

	/** Left press on the picture with the Lights tab open. Empty space deselects. */
	public static void press(float mx, float my) {
		View.update();
		findHover(mx, my);
		if (hoverPart < 0) {
			selected = -1;
			return;
		}
		selected = hoverLight;
		Light l = LIST.get(selected);
		dragPart = hoverPart;
		dragLight = selected;
		startX = l.x;
		startY = l.y;
		startZ = l.z;
		startMx = mx;
		startMy = my;
		double[] g = View.onPlane(mx, my, l.x, l.y, l.z);
		grabOx = l.x - g[0];
		grabOy = l.y - g[1];
		grabOz = l.z - g[2];
	}

	public static void drag(float mx, float my, boolean shift) {
		if (dragPart < 0 || dragLight >= LIST.size()) {
			return;
		}
		Light l = LIST.get(dragLight);
		float fine = shift ? 0.25f : 1.0f;
		if (dragPart == 0) {
			double[] g = View.onPlane(startMx + (mx - startMx) * fine, startMy + (my - startMy) * fine, startX, startY,
					startZ);
			l.x = g[0] + grabOx;
			l.y = g[1] + grabOy;
			l.z = g[2] + grabOz;
		} else if (dragPart <= 3) {
			// pointer travel along the arrow's direction on screen, in arm lengths
			l.x = startX;
			l.y = startY;
			l.z = startZ;
			float[] c = View.project(l.x, l.y, l.z);
			float[] tip = axisTip(l, dragPart, 1.0f);
			if (c == null || tip == null) {
				return;
			}
			float ax = tip[0] - c[0], ay = tip[1] - c[1];
			float len2 = Math.max(1e-3f, ax * ax + ay * ay);
			float k = ((mx - startMx) * ax + (my - startMy) * ay) / len2 * fine;
			float a = arm(l) * k;
			l.x = startX + (dragPart == 1 ? a : 0);
			l.y = startY + (dragPart == 2 ? a : 0);
			l.z = startZ + (dragPart == 3 ? a : 0);
		} else {
			float[] d = l.dir();
			float a = arm(l) * 1.4f;
			double[] g = View.onPlane(mx, my, l.x + d[0] * a, l.y + d[1] * a, l.z + d[2] * a);
			l.aimAt(g[0], g[1], g[2]);
		}
	}

	public static void release() {
		if (dragPart >= 0) {
			dragPart = -1;
			commit();
		}
	}

	/** Wheel while the left button holds a light: 0.25 towards / away; Shift: up / down. */
	public static boolean wheelWhileHeld(int dir, boolean shift) {
		if (dragPart < 0 || dragLight >= LIST.size()) {
			return false;
		}
		Light l = LIST.get(dragLight);
		if (shift) {
			l.y += 0.25 * dir;
			startY += 0.25 * dir;
		} else {
			double d = camDist(l);
			double want = Mc.clamp(d + 0.25 * dir, 0.35, 120.0);
			double k = want / Math.max(1e-4, d);
			double nx = View.px + (l.x - View.px) * k;
			double ny = View.py + (l.y - View.py) * k;
			double nz = View.pz + (l.z - View.pz) * k;
			startX += nx - l.x;
			startY += ny - l.y;
			startZ += nz - l.z;
			l.x = nx;
			l.y = ny;
			l.z = nz;
		}
		return true;
	}

	private static float[] at(Light l, float[] d, float[] u, float[] r, float along, float cu, float su) {
		return View.project(l.x + d[0] * along + r[0] * cu + u[0] * su, l.y + d[1] * along + r[1] * cu + u[1] * su,
				l.z + d[2] * along + r[2] * cu + u[2] * su);
	}

	private static void circle3(GuiGraphicsExtractor gr, Light l, float[] d, float[] u, float[] r, float along,
			float rad, float thick, int col, int seg) {
		float[] prev = null;
		for (int i = 0; i <= seg; i++) {
			double a = 2.0 * Math.PI * i / seg;
			float[] p = at(l, d, u, r, along, (float) Math.cos(a) * rad, (float) Math.sin(a) * rad);
			if (p != null && prev != null) {
				Ui.line(gr, prev[0], prev[1], p[0], p[1], thick, col);
			}
			prev = p;
		}
	}

	/** Fixtures, arrows, aim handle, hover tip and the banner. Never part of a photo. */
	public static void draw(GuiGraphicsExtractor gr, float mx, float my, boolean pointerFree, SideWindow win) {
		View.update();
		if (!View.ok) {
			return;
		}
		if (dragPart < 0) {
			if (pointerFree) {
				findHover(mx, my);
			} else {
				hoverPart = -1;
				hoverLight = -1;
			}
		}
		for (int i = 0; i < LIST.size(); i++) {
			Light l = LIST.get(i);
			if (l.follow) {
				continue;
			}
			float[] c = View.project(l.x, l.y, l.z);
			if (c == null) {
				continue;
			}
			boolean isSel = i == selected;
			boolean hov = i == hoverLight && hoverPart == 0;
			int outline = isSel ? 0xFFFFD24D : (hov ? 0xFF78DCFF : 0xD2D7DEE8);
			float edge = isSel || hov ? 2.0f : 1.3f;
			float[] d = l.dir();
			float[] up = Math.abs(d[1]) > 0.98f ? new float[] {1, 0, 0} : new float[] {0, 1, 0};
			float[] r = norm(cross(d, up));
			float[] u = cross(r, d);
			float sz = FIXTURE;
			float[] lc = l.color();
			float m = Math.max(lc[0], Math.max(lc[1], lc[2]));
			int face = ((l.on ? (isSel ? 230 : 195) : 70) << 24)
					| (Math.round(255 * (float) Math.pow(lc[0] / m, 1 / 2.2)) << 16)
					| (Math.round(255 * (float) Math.pow(lc[1] / m, 1 / 2.2)) << 8)
					| Math.round(255 * (float) Math.pow(lc[2] / m, 1 / 2.2));
			float[] front = at(l, d, u, r, sz * 0.5f, 0.0f, 0.0f);
			if (c[2] < 0.6f || front == null) {
				Ui.ring(gr, c[0], c[1], isSel ? 11.0f : 8.5f, edge, outline);
			} else {
				// the barrel (back ring, front ring, four sides), the lit face, the beam as a wire cone
				circle3(gr, l, d, u, r, 0.0f, 0.18f * sz, edge, outline, 12);
				circle3(gr, l, d, u, r, 0.5f * sz, 0.26f * sz, edge, outline, 12);
				for (int k = 0; k < 4; k++) {
					double a = Math.PI * 0.5 * k + Math.PI * 0.25;
					float cu = (float) Math.cos(a), su = (float) Math.sin(a);
					float[] p0 = at(l, d, u, r, 0.0f, cu * 0.18f * sz, su * 0.18f * sz);
					float[] p1 = at(l, d, u, r, 0.5f * sz, cu * 0.26f * sz, su * 0.26f * sz);
					if (p0 != null && p1 != null) {
						Ui.line(gr, p0[0], p0[1], p1[0], p1[1], edge, outline);
					}
				}
				float unitsPerBlock = Ui.w() * 0.5f / (front[2] * View.tanX);
				Ui.disc(gr, front[0], front[1], Math.max(2.0f, 0.2f * sz * unitsPerBlock), face);
				Ui.disc(gr, front[0], front[1], Math.max(1.0f, 0.08f * sz * unitsPerBlock),
						l.on ? 0xE6FFFFFF : 0x50FFFFFF);
				float len = Mc.clamp(l.radius * 0.38f, 0.9f, 2.4f);
				float cr = (float) Math.tan(Math.toRadians(Mc.clamp(l.coneDeg, 8.0f, 75.0f))) * len;
				int wire = (outline & 0xFFFFFF) | 0x70000000;
				circle3(gr, l, d, u, r, len, cr, 1.0f, wire, 24);
				for (int k = 0; k < 4; k++) {
					double a = Math.PI * 0.5 * k;
					float[] p1 = at(l, d, u, r, len, (float) Math.cos(a) * cr, (float) Math.sin(a) * cr);
					if (p1 != null) {
						Ui.line(gr, c[0], c[1], p1[0], p1[1], 1.0f, wire);
					}
				}
			}
			Ui.text(gr, (i + 1) + " Spot", c[0] + 18.0f, c[1] - 10.0f, Ui.TEXT, outline, true);
			if (isSel) {
				int[] cols = {COL_X, COL_Y, COL_Z};
				String[] names = {"X", "Y", "Z"};
				for (int a = 1; a <= 3; a++) {
					float[] tip = axisTip(l, a, 1.0f);
					if (tip == null) {
						continue;
					}
					boolean act = (hoverLight == i && hoverPart == a) || (dragLight == i && dragPart == a);
					Ui.line(gr, c[0], c[1], tip[0], tip[1], act ? 3.5f : 2.0f, cols[a - 1]);
					float dx = tip[0] - c[0], dy = tip[1] - c[1];
					float ln = Math.max(1e-3f, (float) Math.sqrt(dx * dx + dy * dy));
					float hx = dx / ln, hy = dy / ln, hs = act ? 9.0f : 7.0f;
					Ui.tri(gr, tip[0] + hx * hs, tip[1] + hy * hs, tip[0] - hy * hs * 0.5f, tip[1] + hx * hs * 0.5f,
							tip[0] + hy * hs * 0.5f, tip[1] - hx * hs * 0.5f, cols[a - 1]);
					Ui.text(gr, names[a - 1], tip[0] + hx * (hs + 5.0f) - 3.0f, tip[1] + hy * (hs + 5.0f) - 6.0f, Ui.TEXT,
							cols[a - 1], true);
				}
				float[] h = aimHandle(l);
				if (h != null) {
					boolean act = (hoverLight == i && hoverPart == 4) || (dragLight == i && dragPart == 4);
					Ui.line(gr, c[0], c[1], h[0], h[1], 1.5f, 0xFFFFE68C);
					Ui.disc(gr, h[0], h[1], (act ? 7.0f : 5.0f) + 1.0f, 0xFF000000);
					Ui.disc(gr, h[0], h[1], act ? 7.0f : 5.0f, act ? 0xFF78DCFF : 0xFFFFE68C);
				}
			}
		}
		String tip = switch (dragPart >= 0 ? dragPart + 10 : hoverPart) {
			case 0 -> "click: select  ·  drag: move";
			case 1, 2, 3 -> "drag: move along this axis";
			case 4 -> "drag: point the spot";
			case 10 -> "moving  ·  Shift: fine";
			case 11, 12, 13 -> "moving along the arrow  ·  Shift: fine";
			case 14 -> "pointing the spot";
			default -> null;
		};
		if (tip != null) {
			Ui.text(gr, tip, mx + 16.0f, my + 14.0f, Ui.TEXT, 0xFFFFFFFF, true);
		}
		String banner = LIST.isEmpty()
				? "Add Light puts a light by the subject (focus point)  ·  then drag it here, or use the sliders"
				: "Click a light to select  ·  drag the ring to move  ·  arrows: X / Y / Z  ·  spot: drag the yellow dot to aim  ·  Del deletes";
		float bw = Ui.textW(banner, Ui.TEXT);
		float by = FilterSession.meterOn() ? 44.0f : 34.0f;   // below the light meter's label
		float[] free = win.freeBeside(by + 20.0f);   // the window hid the end of the line
		float room = free[1] - free[0] - 40.0f;
		float bk = bw > room ? Math.max(0.5f, room / bw) : 1.0f;
		float bx = Mc.clamp((Ui.w() - bw * bk) * 0.5f, free[0] + 20.0f, Math.max(free[0] + 20.0f, free[1] - 20.0f - bw * bk));
		Ui.fill(gr, bx - 8.0f, by - 4.0f, bx + bw * bk + 8.0f, by + 4.0f + Ui.TEXT * bk, 0xAA000000);
		Ui.text(gr, banner, bx, by, Ui.TEXT * bk, 0xFFFFFFFF, false);
	}

	/** Menu-unit point of a light's fixture (0), arrow (1-3) or aim handle (4), for the background test. */
	public static float[] screenPoint(int i, int part) {
		View.update();
		Ui.measure();
		Light l = LIST.get(i);
		if (part == 4) {
			return aimHandle(l);
		}
		if (part >= 1) {
			return axisTip(l, part, 0.8f);
		}
		return View.project(l.x, l.y, l.z);
	}

	private static float[] cross(float[] a, float[] b) {
		return new float[] {a[1] * b[2] - a[2] * b[1], a[2] * b[0] - a[0] * b[2], a[0] * b[1] - a[1] * b[0]};
	}

	private static float[] norm(float[] a) {
		float l = Math.max(1e-6f, (float) Math.sqrt(a[0] * a[0] + a[1] * a[1] + a[2] * a[2]));
		return new float[] {a[0] / l, a[1] / l, a[2] / l};
	}
}
