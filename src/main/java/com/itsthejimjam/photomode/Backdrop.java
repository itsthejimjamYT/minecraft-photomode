package com.itsthejimjam.photomode;

import java.util.List;
import java.util.Locale;

import net.minecraft.util.Mth;

/**
 * Studio > Backdrop (docs/zelda-ui-spec.md 6.6): a coloured wall standing in the world, drawn by the light
 * pass in front of everything farther away than it. Rows, ranges, presets and defaults are the spec's; how
 * the wall is shaded (the look of Sweep, how wide a soft edge is) is this mod's own: ESTIMATES.
 */
public final class Backdrop {
	private Backdrop() {
	}

	private static final String[] COLOURS = {"Black", "White", "Grey", "Blue", "Green", "Warm", "Teal", "Custom"};
	/** Spec 6.6: hue (degrees), saturation, value of each preset. */
	private static final float[][] HSV = {{240, 0.14f, 0.08f}, {55, 0.02f, 0.90f}, {0, 0, 0.46f}, {220, 0.72f, 0.58f},
			{125, 0.78f, 0.70f}, {24, 0.58f, 0.68f}, {183, 0.78f, 0.55f}};
	private static final String[] STYLES = {"Flat", "Sweep"};
	private static final String[] BEHIND = {"+0.3 m", "+0.5 m", "+1 m", "+2 m", "+3 m", "+5 m", "+10 m"};
	private static final float[] BEHIND_M = {0.3f, 0.5f, 1, 2, 3, 5, 10};
	private static final String[] EDGES = {"Hard", "Soft", "Softer", "Softest"};
	/** ESTIMATE: how many blocks the edge fades over. */
	private static final float[] EDGE_M = {0.0f, 0.15f, 0.4f, 1.0f};

	static boolean on;
	static int colour = 2, style = 1, behind = 2, edge = 1;
	static double x, y, z, ox, oy, oz;
	static float baseYaw, turn;
	// The Zelda build starts Endless (20 / 15); here that hid the whole world (James, 2026-12-13: "covers too
	// much"), so a wall starts 10 m wide, 5 m high with 5 m of floor: this mod's own sizes (ESTIMATE).
	static final float START_W = 10.0f, START_H = 5.0f, START_FLOOR = 5.0f;
	static float width = START_W, height = START_H, floor = START_FLOOR;
	static float hue, sat, light = 18.0f;

	public static boolean on() {
		return on;
	}

	static void remove() {
		on = false;
	}

	static void add() {
		on = true;
		colour = 2;
		style = 1;
		behind = 2;
		edge = 1;
		turn = 0;
		width = START_W;
		height = START_H;
		floor = START_FLOOR;
		hue = 0;
		sat = 0;
		light = 18.0f;
		place();
	}

	/** Behind the selected character (else the focus point), facing the camera. */
	static void place() {
		View.update();
		if (!View.ok) {
			return;
		}
		double[] s = Studio.subject();
		double dx = s[0] - View.px, dz = s[2] - View.pz;
		double l = Math.max(1e-6, Math.sqrt(dx * dx + dz * dz));
		double d = BEHIND_M[behind];
		// on the ground under the subject, and never behind the blocks behind it, where nobody would see it
		double floor = Studio.groundBelow(s[0] - dx / l * 0.3, s[1] + 0.6, s[2] - dz / l * 0.3, s[1] - 8.0);
		double base = Double.isNaN(floor) ? s[1] : floor;
		var mc = net.minecraft.client.Minecraft.getInstance();
		var from = new net.minecraft.world.phys.Vec3(s[0] - dx / l * 0.3, base + 1.0, s[2] - dz / l * 0.3);
		var wall = mc.level.clip(new net.minecraft.world.level.ClipContext(from, from.add(dx / l * (d + 0.4), 0, dz / l * (d + 0.4)),
				net.minecraft.world.level.ClipContext.Block.COLLIDER, net.minecraft.world.level.ClipContext.Fluid.NONE, mc.player));
		if (wall.getType() == net.minecraft.world.phys.HitResult.Type.BLOCK) {
			d = Math.min(d, from.distanceTo(wall.getLocation()) - 0.3 - 0.05);
		}
		x = ox = s[0] + dx / l * d;
		z = oz = s[2] + dz / l * d;
		y = oy = base;
		baseYaw = (float) Math.toDegrees(Math.atan2(dx, -dz));   // the wall's face looks back at the camera
		turn = 0;
	}

	/** Linear RGB of the wall. */
	static float[] rgb() {
		float h, s, v;
		if (colour < 7) {
			h = HSV[colour][0];
			s = HSV[colour][1];
			v = HSV[colour][2];
		} else {
			h = hue;
			s = sat / 100.0f;
			v = light / 100.0f;
		}
		int c = Mth.hsvToRgb(Mth.positiveModulo(h, 360.0f) / 360.0f, Mc.clamp(s, 0, 1), Mc.clamp(v, 0, 1));
		return new float[] {lin((c >> 16) & 0xFF), lin((c >> 8) & 0xFF), lin(c & 0xFF)};
	}

	private static float lin(int v) {
		return (float) Math.pow(v / 255.0, 2.2);
	}

	/** The wall's facing direction in the world (unit, level). */
	static double[] normal() {
		double a = Math.toRadians(baseYaw + turn);
		return new double[] {-Math.sin(a), 0.0, Math.cos(a)};
	}

	static float halfWidth() {
		return width >= 19.99f ? 1.0e6f : width * 0.5f;
	}

	/** 0 = a flat wall (no floor); else how far the floor reaches in front of the wall, blocks. */
	static float floorReach() {
		return !sweep() ? 0.0f : floor >= 19.99f ? 1.0e6f : floor;
	}

	static float tall() {
		return height >= 14.99f ? 1.0e6f : height;
	}

	static float edgeBlocks() {
		return EDGE_M[edge];
	}

	static boolean sweep() {
		return style == 1;
	}

	private static SideWindow.Row pick(String label, String[] o, int idx, java.util.function.IntConsumer set) {
		return SideWindow.choice(label, o[idx], d -> set.accept(Mc.clamp(idx + d, 0, o.length - 1))).options(o, idx, set);
	}

	private static SideWindow.Row lin(String label, String value, float v, float lo, float hi, float def,
			java.util.function.DoubleConsumer set) {
		return SideWindow.slider(SideWindow.SLIDER, label, value, (v - lo) / (hi - lo), (def - lo) / (hi - lo),
				t -> set.accept(lo + (hi - lo) * t));
	}

	static void rows(List<SideWindow.Row> r) {
		if (!on) {
			r.add(SideWindow.button("Add Backdrop", "+ Add", Backdrop::add));
			return;
		}
		r.add(pick("COLOUR", COLOURS, colour, i -> colour = i).reset(() -> colour = 2));
		r.add(SideWindow.choice("STYLE", STYLES[style], d -> style = 1 - style).reset(() -> style = 1));
		r.add(pick("BEHIND SUBJ", BEHIND, behind, i -> {
			behind = i;
			place();
		}).reset(() -> {
			behind = 2;
			place();
		}));
		r.add(pick("EDGE", EDGES, edge, i -> edge = i).reset(() -> edge = 1));
		r.add(SideWindow.button("Place Wall", "Behind Subj", Backdrop::place));
		r.add(lin("WALL WIDTH", width >= 19.99f ? "Endless" : SideWindow.fmt("%.1f m", width), width, 0.5f, 20.0f, START_W,
				v -> width = (float) v));
		r.add(lin("WALL HEIGHT", height >= 14.99f ? "Endless" : SideWindow.fmt("%.1f m", height), height, 0.5f, 15.0f,
				START_H, v -> height = (float) v));
		if (sweep()) {
			// not in the Zelda build (its floor is endless): how far the sweep's floor reaches in front of the wall
			r.add(lin("FLOOR DEPTH", floor >= 19.99f ? "Endless" : SideWindow.fmt("%.1f m", floor), floor, 0.5f, 20.0f,
					START_FLOOR, v -> floor = (float) v));
		}
		r.add(lin("WALL TURN", SideWindow.fmt("%.1f°", turn), turn, -180.0f, 180.0f, 0.0f, v -> turn = (float) v));
		r.add(lin("WALL X", SideWindow.fmt("%.1f m", x), (float) (x - ox), -10.0f, 10.0f, 0.0f, v -> x = ox + v));
		r.add(lin("WALL Y", SideWindow.fmt("%.1f m", z), (float) (z - oz), -10.0f, 10.0f, 0.0f, v -> z = oz + v));
		r.add(lin("WALL HEIGHT Z", SideWindow.fmt("%.1f m", y), (float) (y - oy), -10.0f, 10.0f, 0.0f, v -> y = oy + v));
		float[] cur = colour < 7 ? new float[] {HSV[colour][0], HSV[colour][1] * 100.0f, HSV[colour][2] * 100.0f}
				: new float[] {hue, sat, light};
		r.add(SideWindow.slider(SideWindow.HUE, "WALL HUE", SideWindow.fmt("%.1f°", cur[0]), cur[0] / 360.0f, 0.0f,
				t -> custom(t * 360.0f, cur[1], cur[2])));
		r.add(lin("WALL SAT", SideWindow.fmt("%.1f%%", cur[1]), cur[1], 0.0f, 100.0f, 0.0f, v -> custom(cur[0], (float) v, cur[2])));
		r.add(lin("WALL LIGHT", SideWindow.fmt("%.1f%%", cur[2]), cur[2], 0.0f, 100.0f, 18.0f,
				v -> custom(cur[0], cur[1], (float) v)));
		r.add(SideWindow.button("Remove Backdrop", "Remove", Backdrop::remove));
	}

	private static void custom(float h, float s, float l) {
		colour = 7;
		hue = h;
		sat = s;
		light = l;
	}

	// ------------------------------------------------------------------ saved scenes

	static String write() {
		return String.format(Locale.ROOT, "backdrop %d %d %d %d %.4f %.4f %.4f %.3f %.3f %.3f %.3f %.3f %.3f %.3f %.3f", colour,
				style, behind, edge, x, y, z, baseYaw, turn, width, height, hue, sat, light, floor);
	}

	static void read(String[] f) {
		colour = Mc.clamp(Integer.parseInt(f[1]), 0, 7);
		style = Mc.clamp(Integer.parseInt(f[2]), 0, 1);
		behind = Mc.clamp(Integer.parseInt(f[3]), 0, BEHIND.length - 1);
		edge = Mc.clamp(Integer.parseInt(f[4]), 0, EDGES.length - 1);
		x = ox = Double.parseDouble(f[5]);
		y = oy = Double.parseDouble(f[6]);
		z = oz = Double.parseDouble(f[7]);
		baseYaw = Float.parseFloat(f[8]);
		turn = Float.parseFloat(f[9]);
		width = Float.parseFloat(f[10]);
		height = Float.parseFloat(f[11]);
		hue = Float.parseFloat(f[12]);
		sat = Float.parseFloat(f[13]);
		light = Float.parseFloat(f[14]);
		floor = f.length > 15 ? Float.parseFloat(f[15]) : 20.0f;
		on = true;
	}

	static String sig() {
		return on ? write() : "";
	}
}
