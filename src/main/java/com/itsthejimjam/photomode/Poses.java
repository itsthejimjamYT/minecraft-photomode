package com.itsthejimjam.photomode;

import java.io.IOException;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

/**
 * Studio poses (docs/zelda-ui-spec.md 6.10, 6.11). The shared poses carry the Zelda build's labels; their joint
 * angles are written here for Minecraft's ten joints (the Zelda build's angles are for its own 27-joint rigs and
 * are not copied): this mod's own, checked by eye in the background test's pictures. Custom poses are kept in
 * {@code photomode/states/poses.txt}, in the Zelda build's record form ({@code pose <name>} / {@code joint ...}).
 */
public final class Poses {
	private Poses() {
	}

	private static final Map<String, Map<String, float[]>> SHARED = new LinkedHashMap<>();

	/** One pose being written. All angles in degrees, in plain words; the signs are turned into the game's here. */
	private static final class B {
		final Map<String, float[]> j = new LinkedHashMap<>();

		private float[] at(String n) {
			return j.computeIfAbsent(n, k -> new float[6]);
		}

		/** Head: nod down, turn to its right, tilt to its right. */
		B head(float down, float right, float tilt) {
			float[] v = at("head");
			v[0] = down;
			v[1] = right;
			v[2] = tilt;
			return this;
		}

		/** Torso: lean forward, turn to its right, lean to its right. */
		B torso(float fwd, float right, float lean) {
			float[] v = at("torso");
			v[0] = fwd;
			v[1] = right;
			v[2] = lean;
			return this;
		}

		/** An arm ('L' / 'R'): raised forward, raised out to the side, turned inward about its length, elbow bend. */
		B arm(char side, float fwd, float out, float inward, float elbow) {
			float s = side == 'R' ? 1.0f : -1.0f;
			float[] v = at(side == 'R' ? "right_arm" : "left_arm");
			v[0] = -fwd;
			v[1] = -s * inward;
			v[2] = s * out;
			if (elbow != 0) {
				at(side == 'R' ? "right_arm_lower" : "left_arm_lower")[0] = -elbow;
			}
			return this;
		}

		/** A leg: raised forward, out to the side, knee bend. */
		B leg(char side, float fwd, float out, float knee) {
			float s = side == 'R' ? 1.0f : -1.0f;
			float[] v = at(side == 'R' ? "right_leg" : "left_leg");
			v[0] = -fwd;
			v[2] = s * out;
			if (knee != 0) {
				at(side == 'R' ? "right_leg_lower" : "left_leg_lower")[0] = knee;
			}
			return this;
		}

		/** The whole character: tipped back, rolled to its right, lifted (blocks). */
		B whole(float back, float roll, float up) {
			float[] v = at("root");
			v[0] = back;
			v[2] = roll;
			v[4] = -up;
			return this;
		}
	}

	private static B pose(String label) {
		B b = new B();
		SHARED.put(label, b.j);
		return b;
	}

	private static B hip(B b, char side) {
		return b.arm(side, -10, 38, 90, 105);
	}

	private static B behindHead(B b, char side) {
		return b.arm(side, 0, 150, 90, 125);
	}

	static {
		pose("Model: Relaxed Stand").head(0, 0, 4).torso(0, 5, 2).arm('L', 0, 6, 0, 8).arm('R', 0, 8, 0, 12)
				.leg('L', 0, 3, 0).leg('R', 6, 4, 8);
		hip(pose("Model: Left Hand on Hip"), 'L').arm('R', 0, 5, 0, 6).torso(0, 0, -3);
		hip(pose("Model: Right Hand on Hip"), 'R').arm('L', 0, 5, 0, 6).torso(0, 0, 3);
		hip(hip(pose("Model: Hands on Hips"), 'L'), 'R');
		hip(pose("Model: Hip Lean"), 'L').torso(0, 0, 8).head(0, 0, -6).leg('L', 0, 7, 0).leg('R', 0, 2, 0)
				.arm('R', 0, 4, 0, 5);
		behindHead(pose("Model: Hand Behind Head"), 'R').head(0, 0, -5).arm('L', 0, 5, 0, 6);
		behindHead(behindHead(pose("Model: Hands in Hair"), 'L'), 'R').head(-6, 0, 0);
		hip(behindHead(pose("Model: Head and Hip"), 'R'), 'L').torso(0, 0, 4);
		pose("Model: Hand to Shoulder").arm('R', 35, 0, 70, 140).arm('L', 0, 5, 0, 6).head(0, -10, 0);
		pose("Model: Thinker").arm('R', 45, 0, 25, 130).arm('L', 25, 0, 85, 90).head(12, 0, 0).torso(4, 0, 0);
		pose("Model: Hand on Chin").arm('R', 50, 0, 20, 135).arm('L', 0, 5, 0, 6).head(5, 0, 0);
		hip(pose("Model: Over the Shoulder, Hand on Hip"), 'L').torso(0, 35, 0).head(0, -55, 0);
		pose("Action: Victory").arm('L', 0, 150, 0, 10).arm('R', 0, 150, 0, 10).head(-15, 0, 0);
		pose("Action: Cheer").arm('R', 170, 10, 0, 0).arm('L', 0, 20, 0, 40).head(-10, 0, 0).torso(0, 0, -4);
		pose("Action: Fighting Guard").arm('L', 55, 0, 20, 110).arm('R', 45, 0, 20, 115).torso(0, 20, 0)
				.leg('L', 20, 4, 15).leg('R', -15, 4, 20).head(0, -20, 0);
		pose("Action: Point Ahead").arm('R', 90, 0, 0, 0).arm('L', 0, 8, 0, 0);
		pose("Action: Flex").arm('L', 0, 90, -90, 100).arm('R', 0, 90, -90, 100);
		pose("Action: Wave").arm('R', 0, 140, -90, 40).arm('L', 0, 5, 0, 6).head(0, 0, 5);
		pose("Model: Sitting").leg('L', 90, 4, 90).leg('R', 90, 4, 90).arm('L', 25, 0, 0, 30).arm('R', 25, 0, 0, 30)
				.whole(0, 0, -0.75f);
		pose("Model: Sitting Relaxed").leg('L', 80, 12, 70).leg('R', 80, 12, 70).torso(-15, 0, 0)
				.arm('L', -25, 15, 0, 0).arm('R', -25, 15, 0, 0).whole(0, 0, -0.75f);
		pose("Model: Laying Down (Back)").whole(90, 0, 0.13f).arm('L', 0, 12, 0, 0).arm('R', 0, 12, 0, 0);
		pose("Model: Laying Down (Side)").whole(0, 90, 0.25f).arm('R', 60, 0, 0, 60).leg('L', 25, 0, 35).head(0, 0, -10);
		pose("T-Pose").arm('L', 0, 90, 0, 0).arm('R', 0, 90, 0, 0);
		pose("A-Pose").arm('L', 0, 35, 0, 0).arm('R', 0, 35, 0, 0).leg('L', 0, 8, 0).leg('R', 0, 8, 0);
		pose("Respectful Bow").torso(35, 0, 0).head(20, 0, 0);
		pose("Over the Shoulder").torso(0, 30, 0).head(0, -60, 0);
		pose("Look Left").head(0, -40, 0);
		pose("Look Right").head(0, 40, 0);
		pose("Head Tilt").head(0, 0, 15);
		pose("Chin Up").head(-15, 0, 0);
		pose("Chin Down").head(15, 0, 0);
		pose("Angle Torso").torso(0, 25, 0);
		pose("Left Elbow Out").arm('L', 0, 40, 90, 60);
		pose("Right Elbow Out").arm('R', 0, 40, 90, 60);
		pose("Shoulders Out").arm('L', 0, 40, 90, 60).arm('R', 0, 40, 90, 60);
		pose("Turn Torso Left").torso(0, -30, 0);
		pose("Turn Torso Right").torso(0, 30, 0);
		pose("Lean Forward").torso(20, 0, 0);
		pose("Lean Back").torso(-15, 0, 0);
	}

	public static List<String> sharedNames() {
		return new ArrayList<>(SHARED.keySet());
	}

	static Map<String, float[]> shared(String label) {
		return copy(SHARED.get(label));
	}

	static Map<String, float[]> copy(Map<String, float[]> m) {
		Map<String, float[]> o = new LinkedHashMap<>();
		if (m != null) {
			m.forEach((k, v) -> o.put(k, v.clone()));
		}
		return o;
	}

	// ------------------------------------------------------------------ custom poses (a file)

	private static final Map<String, Map<String, float[]>> CUSTOM = new LinkedHashMap<>();
	private static boolean loaded;

	static Path dir() {
		return net.minecraft.client.Minecraft.getInstance().gameDirectory.toPath().resolve("photomode").resolve("states");
	}

	private static Path file() {
		return dir().resolve("poses.txt");
	}

	static void writeJoints(List<String> out, Map<String, float[]> joints) {
		joints.forEach((k, v) -> out.add(String.format(Locale.ROOT, "joint %s %.3f %.3f %.3f %.4f %.4f %.4f", k, v[0], v[1],
				v[2], v[3], v[4], v[5])));
	}

	/** A {@code joint} line into the map; values clamped as the Zelda build reads them (+-180 degrees, +-2 m). */
	static void readJoint(String[] f, Map<String, float[]> joints) {
		if (f.length < 8) {
			return;
		}
		float[] v = new float[6];
		for (int i = 0; i < 6; i++) {
			float x = Float.parseFloat(f[2 + i]);
			v[i] = i < 3 ? Math.max(-180.0f, Math.min(180.0f, x)) : Math.max(-2.0f, Math.min(2.0f, x));
		}
		joints.put(f[1], v);
	}

	private static void load() {
		if (loaded) {
			return;
		}
		loaded = true;
		try {
			if (!Files.exists(file())) {
				return;
			}
			Map<String, float[]> cur = null;
			for (String line : Files.readAllLines(file(), StandardCharsets.UTF_8)) {
				String t = line.trim();
				if (t.startsWith("pose ")) {
					cur = new LinkedHashMap<>();
					CUSTOM.put(t.substring(5).trim(), cur);
				} else if (t.startsWith("joint ") && cur != null) {
					readJoint(t.split("\\s+"), cur);
				}
			}
		} catch (IOException | RuntimeException e) {
			Photomode.LOGGER.warn("[Photomode] custom poses not read: {}", e.toString());
		}
	}

	private static void save() {
		List<String> out = new ArrayList<>();
		CUSTOM.forEach((name, joints) -> {
			out.add("pose " + name);
			writeJoints(out, joints);
		});
		try {
			Files.createDirectories(dir());
			Files.write(file(), out, StandardCharsets.UTF_8);
		} catch (IOException e) {
			Photomode.LOGGER.warn("[Photomode] custom poses not saved: {}", e.toString());
		}
	}

	public static List<String> customNames() {
		load();
		return new ArrayList<>(CUSTOM.keySet());
	}

	static Map<String, float[]> custom(String name) {
		load();
		return copy(CUSTOM.get(name));
	}

	/** Saves under the next free "Custom Pose n"; returns the name. */
	static String saveCustom(Map<String, float[]> joints) {
		load();
		int n = 1;
		while (CUSTOM.containsKey("Custom Pose " + n)) {
			n++;
		}
		String name = "Custom Pose " + n;
		CUSTOM.put(name, copy(joints));
		save();
		return name;
	}

	static void deleteCustom(String name) {
		load();
		if (CUSTOM.remove(name) != null) {
			save();
		}
	}
}
