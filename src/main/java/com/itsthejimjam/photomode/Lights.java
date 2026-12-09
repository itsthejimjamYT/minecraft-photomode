package com.itsthejimjam.photomode;

import java.util.Locale;

import net.minecraft.client.Camera;
import net.minecraft.client.Minecraft;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3f;
import org.joml.Vector3fc;

/**
 * The photo lights: up to {@link #COUNT} point / spot lights that exist only in the
 * picture (a post pass, see {@code lights.glsl}); nothing is placed in the world and no
 * server ever hears of them. Positions are world coordinates, so a light stays where it
 * was put while the camera moves. Session only: not saved.
 *
 * <p>Same cell model as {@link FilterSession}: option lists plus index / select / step /
 * reset, all acting on the light chosen in the panel's "Light" cell.
 */
public final class Lights {
	private Lights() {
	}

	public static final int COUNT = 4;

	/** One light's settings. */
	public static final class Light {
		boolean on;
		boolean placed;
		double x;
		double y;
		double z;
		/** Aim (world), used by a spot: the camera's view direction when it was placed. */
		final Vector3f aim = new Vector3f(0.0f, 0.0f, 1.0f);
		int brightness = BRIGHTNESS_BASE;
		int range = RANGE_BASE;
		int hue;
		int saturation;
		boolean spot;
		int cone = CONE_BASE;
		boolean shadows = true;
		int lastMove;

		public boolean on() {
			return on && placed;
		}

		public double x() {
			return x;
		}

		public double y() {
			return y;
		}

		public double z() {
			return z;
		}

		public Vector3fc aim() {
			return aim;
		}

		public boolean spot() {
			return spot;
		}

		public boolean shadows() {
			return shadows;
		}

		public float rangeBlocks() {
			return RANGE_BLOCKS[range];
		}

		/** Full cone angle of a spot, degrees. */
		public float coneDegrees() {
			return CONE_DEG[cone];
		}

		/** Linear RGB times power, as the shader adds it. */
		public float[] linearColor() {
			float[] rgb = hsvToRgb(hue * HUE_STEP, saturation / 10.0f);
			float power = BRIGHTNESS[brightness] * FULL_POWER;
			return new float[] {srgbToLinear(rgb[0]) * power, srgbToLinear(rgb[1]) * power,
					srgbToLinear(rgb[2]) * power};
		}
	}

	// ------------------------------------------------------------------ value tables
	// Design values of this mod (how strong "100 %" is, which steps are offered); they are
	// not taken from the game or from a measurement.

	/** What "100 %" adds right at the light, relative to the surface's own colour; the
	 *  shader divides by (distance^2 + 1), so 2.0 at one block and 0.4 at three. */
	private static final float FULL_POWER = 4.0f;
	private static final float[] BRIGHTNESS = {
			0.05f, 0.10f, 0.25f, 0.50f, 0.75f, 1.0f, 1.5f, 2.0f, 3.0f, 4.0f, 6.0f, 8.0f, 12.0f, 16.0f};
	private static final int BRIGHTNESS_BASE = 5;
	private static final float[] RANGE_BLOCKS = {2, 3, 4, 6, 8, 12, 16, 24, 32, 48, 64};
	private static final int RANGE_BASE = 5;
	private static final int HUE_STEP = 15;
	private static final float[] CONE_DEG = {10, 20, 30, 40, 50, 60, 70, 80, 90, 100, 110, 120};
	private static final int CONE_BASE = 3;
	/** One scroll step of the three Move cells, in blocks. */
	private static final double NUDGE = 0.25;
	private static final double AHEAD_BLOCKS = 3.0;
	private static final double LOOK_REACH = 64.0;

	public static final String[] SLOT_OPTIONS = {"1", "2", "3", "4"};
	public static final String[] BRIGHTNESS_OPTIONS = build(BRIGHTNESS.length,
			i -> Math.round(BRIGHTNESS[i] * 100.0f) + "%");
	public static final String[] RANGE_OPTIONS = build(RANGE_BLOCKS.length,
			i -> Math.round(RANGE_BLOCKS[i]) + " blocks");
	public static final String[] HUE_OPTIONS = build(360 / HUE_STEP, Lights::hueLabel);
	public static final String[] SATURATION_OPTIONS = build(11, i -> (i * 10) + "%");
	public static final String[] TYPE_OPTIONS = {"Point", "Spot"};
	public static final String[] CONE_OPTIONS = build(CONE_DEG.length, i -> Math.round(CONE_DEG[i]) + "°");
	public static final String[] MOVE_TO_OPTIONS = {"At camera", "3 blocks ahead", "Where I look"};
	/** The Move cells have no list: scrolling nudges. Two entries keep the panel from
	 *  offering a pick-a-value list for them. */
	public static final String[] NUDGE_OPTIONS = {"-", "+"};

	private static final Light[] LIGHTS = {new Light(), new Light(), new Light(), new Light()};
	private static int selected = 0;

	public static Light get(int i) {
		return LIGHTS[i];
	}

	private static Light cur() {
		return LIGHTS[selected];
	}

	public static boolean anyOn() {
		for (Light l : LIGHTS) {
			if (l.on()) {
				return true;
			}
		}
		return false;
	}

	/** All lights off and back to defaults (RESET ALL, and when the world changes). */
	public static void clear() {
		for (int i = 0; i < COUNT; i++) {
			LIGHTS[i] = new Light();
		}
		selected = 0;
	}

	// ------------------------------------------------------------------ which light

	public static int selectedIndex() {
		return selected;
	}

	public static void setSelectedIndex(int i) {
		selected = Mth.clamp(i, 0, COUNT - 1);
	}

	public static void stepSelected(int dir) {
		selected = Math.floorMod(selected + dir, COUNT);
	}

	public static void resetSelected() {
		selected = 0;
	}

	// ------------------------------------------------------------------ on / off

	public static int onIndex() {
		return cur().on ? 1 : 0;
	}

	/** Switching a light on for the first time puts it at the camera. */
	public static void setOnIndex(int i) {
		Light l = cur();
		l.on = i != 0;
		if (l.on && !l.placed) {
			moveTo(0);
		}
	}

	public static void stepOn(int dir) {
		setOnIndex(cur().on ? 0 : 1);
	}

	public static void resetOn() {
		LIGHTS[selected] = new Light();
	}

	// ------------------------------------------------------------------ placing and moving

	public static int moveToIndex() {
		return cur().lastMove;
	}

	/** 0 at the camera, 1 a few blocks ahead, 2 just in front of what the view centre hits.
	 *  A spot is aimed the way the camera looks at that moment. Also switches the light on. */
	public static void moveTo(int option) {
		Minecraft mc = Minecraft.getInstance();
		Camera cam = mc.gameRenderer.mainCamera();
		if (cam == null || !cam.isInitialized()) {
			return;
		}
		Light l = cur();
		Vec3 p = cam.position();
		Vector3fc f = cam.forwardVector();
		int opt = Mth.clamp(option, 0, MOVE_TO_OPTIONS.length - 1);
		double ahead = 0.0;
		if (opt == 1) {
			ahead = AHEAD_BLOCKS;
		} else if (opt == 2) {
			ahead = AHEAD_BLOCKS;
			if (mc.player != null) {
				HitResult hit = mc.player.pick(LOOK_REACH, 1.0f, false);
				if (hit != null && hit.getType() != HitResult.Type.MISS) {
					// one block short of the surface, so the light is in front of it
					ahead = Math.max(0.0, hit.getLocation().distanceTo(p) - 1.0);
				}
			}
		}
		l.x = p.x + f.x() * ahead;
		l.y = p.y + f.y() * ahead;
		l.z = p.z + f.z() * ahead;
		l.aim.set(f);
		l.lastMove = opt;
		l.placed = true;
		l.on = true;
	}

	/** Put the chosen light at exact world coordinates (and switch it on); the aim is kept. */
	public static void setPosition(double x, double y, double z) {
		Light l = cur();
		l.x = x;
		l.y = y;
		l.z = z;
		l.placed = true;
		l.on = true;
	}

	public static void stepMoveTo(int dir) {
		moveTo(Math.floorMod(cur().lastMove + (cur().placed ? dir : 0), MOVE_TO_OPTIONS.length));
	}

	public static void resetMoveTo() {
		moveTo(0);
	}

	/** How far the light is from the camera, for the Move To cell. */
	public static String moveToValue() {
		Light l = cur();
		Camera cam = Minecraft.getInstance().gameRenderer.mainCamera();
		if (!l.placed || cam == null) {
			return "Not placed";
		}
		Vec3 p = cam.position();
		double d = Math.sqrt((l.x - p.x) * (l.x - p.x) + (l.y - p.y) * (l.y - p.y) + (l.z - p.z) * (l.z - p.z));
		return String.format(Locale.ROOT, "%.1f blocks away", d);
	}

	/** Axis 0 = sideways (camera right), 1 = up (world), 2 = away (camera forward, level). */
	public static void nudge(int axis, int dir) {
		Light l = cur();
		if (!l.placed) {
			moveTo(0);
		}
		double[] a = axisVector(axis);
		l.x += a[0] * NUDGE * dir;
		l.y += a[1] * NUDGE * dir;
		l.z += a[2] * NUDGE * dir;
	}

	/** The light's offset from the camera along one of the Move axes, in blocks. */
	public static String nudgeValue(int axis) {
		Light l = cur();
		Camera cam = Minecraft.getInstance().gameRenderer.mainCamera();
		if (!l.placed || cam == null) {
			return "-";
		}
		Vec3 p = cam.position();
		double[] a = axisVector(axis);
		double v = (l.x - p.x) * a[0] + (l.y - p.y) * a[1] + (l.z - p.z) * a[2];
		return String.format(Locale.ROOT, "%+.2f", v);
	}

	private static double[] axisVector(int axis) {
		Camera cam = Minecraft.getInstance().gameRenderer.mainCamera();
		if (axis == 1 || cam == null) {
			return new double[] {0.0, 1.0, 0.0};
		}
		if (axis == 0) {
			Vector3fc left = cam.leftVector();
			return new double[] {-left.x(), -left.y(), -left.z()};
		}
		Vector3fc f = cam.forwardVector();
		double len = Math.sqrt(f.x() * f.x() + f.z() * f.z());
		if (len < 1e-4) {
			// looking straight up or down: "away" follows the top of the view instead
			Vector3fc up = cam.upVector();
			len = Math.max(1e-4, Math.sqrt(up.x() * up.x() + up.z() * up.z()));
			double s = f.y() > 0 ? -1.0 : 1.0;
			return new double[] {s * up.x() / len, 0.0, s * up.z() / len};
		}
		return new double[] {f.x() / len, 0.0, f.z() / len};
	}

	// ------------------------------------------------------------------ look of the light

	public static int brightnessIndex() {
		return cur().brightness;
	}

	public static void setBrightnessIndex(int i) {
		cur().brightness = Mth.clamp(i, 0, BRIGHTNESS.length - 1);
	}

	public static void stepBrightness(int dir) {
		setBrightnessIndex(cur().brightness + dir);
	}

	public static void resetBrightness() {
		cur().brightness = BRIGHTNESS_BASE;
	}

	public static int rangeIndex() {
		return cur().range;
	}

	public static void setRangeIndex(int i) {
		cur().range = Mth.clamp(i, 0, RANGE_BLOCKS.length - 1);
	}

	public static void stepRange(int dir) {
		setRangeIndex(cur().range + dir);
	}

	public static void resetRange() {
		cur().range = RANGE_BASE;
	}

	public static int hueIndex() {
		return cur().hue;
	}

	/** Picking a hue on a white light gives it full colour, so the pick is visible. */
	public static void setHueIndex(int i) {
		Light l = cur();
		l.hue = Math.floorMod(i, HUE_OPTIONS.length);
		if (l.saturation == 0) {
			l.saturation = 10;
		}
	}

	public static void stepHue(int dir) {
		setHueIndex(cur().hue + dir);
	}

	public static void resetHue() {
		cur().hue = 0;
		cur().saturation = 0;
	}

	public static int saturationIndex() {
		return cur().saturation;
	}

	public static void setSaturationIndex(int i) {
		cur().saturation = Mth.clamp(i, 0, 10);
	}

	public static void stepSaturation(int dir) {
		setSaturationIndex(cur().saturation + dir);
	}

	public static void resetSaturation() {
		cur().saturation = 0;
	}

	public static int typeIndex() {
		return cur().spot ? 1 : 0;
	}

	public static void setTypeIndex(int i) {
		cur().spot = i != 0;
	}

	public static void stepType(int dir) {
		cur().spot = !cur().spot;
	}

	public static void resetType() {
		cur().spot = false;
	}

	public static boolean selectedIsSpot() {
		return cur().spot;
	}

	public static int coneIndex() {
		return cur().cone;
	}

	public static void setConeIndex(int i) {
		cur().cone = Mth.clamp(i, 0, CONE_DEG.length - 1);
	}

	public static void stepCone(int dir) {
		setConeIndex(cur().cone + dir);
	}

	public static void resetCone() {
		cur().cone = CONE_BASE;
	}

	public static int shadowsIndex() {
		return cur().shadows ? 1 : 0;
	}

	public static void setShadowsIndex(int i) {
		cur().shadows = i != 0;
	}

	public static void stepShadows(int dir) {
		cur().shadows = !cur().shadows;
	}

	public static void resetShadows() {
		cur().shadows = true;
	}

	// ------------------------------------------------------------------ helpers

	private static String hueLabel(int i) {
		int deg = i * HUE_STEP;
		String name = switch (deg) {
			case 0 -> "Red";
			case 30 -> "Orange";
			case 60 -> "Yellow";
			case 120 -> "Green";
			case 180 -> "Cyan";
			case 240 -> "Blue";
			case 270 -> "Purple";
			case 300 -> "Magenta";
			default -> null;
		};
		return name == null ? deg + "°" : name + " " + deg + "°";
	}

	/** Standard HSV to RGB at full value. */
	private static float[] hsvToRgb(float hueDeg, float sat) {
		float h = (hueDeg % 360.0f) / 60.0f;
		float x = 1.0f - Math.abs(h % 2.0f - 1.0f);
		float r;
		float g;
		float b;
		switch ((int) h) {
			case 0 -> { r = 1; g = x; b = 0; }
			case 1 -> { r = x; g = 1; b = 0; }
			case 2 -> { r = 0; g = 1; b = x; }
			case 3 -> { r = 0; g = x; b = 1; }
			case 4 -> { r = x; g = 0; b = 1; }
			default -> { r = 1; g = 0; b = x; }
		}
		return new float[] {1.0f + (r - 1.0f) * sat, 1.0f + (g - 1.0f) * sat, 1.0f + (b - 1.0f) * sat};
	}

	private static float srgbToLinear(float c) {
		return c <= 0.04045f ? c / 12.92f : (float) Math.pow((c + 0.055f) / 1.055f, 2.4);
	}

	private interface IntToStr {
		String get(int i);
	}

	private static String[] build(int n, IntToStr fn) {
		String[] out = new String[n];
		for (int i = 0; i < n; i++) {
			out[i] = fn.get(i);
		}
		return out;
	}
}
