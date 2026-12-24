package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.Window;

import net.minecraft.client.Minecraft;
import net.minecraft.server.MinecraftServer;
import net.minecraft.world.phys.Vec3;

import org.lwjgl.glfw.GLFW;

/**
 * The floating camera of the Zelda photo mode, in Minecraft (docs/zelda-ui-spec.md 2).
 * One block = one metre. Constants are that build's (HookshotAdapter.cpp Fly):
 * 4 m/s, Ctrl x4, Alt x0.2, roll 30 deg/s within +-90, easing time constant 0.08 s,
 * flight speed x1.25 steps within 0.05..20, look sensitivity within 0.1..5.
 * Different on purpose: mouse look uses Minecraft's own sensitivity setting (the Zelda
 * build has 0.1 degree per mouse count because that game has no such setting).
 */
public final class FreeCam {
	private static final double BASE_SPEED = 4.0;
	private static final double FAST = 4.0;
	private static final double SLOW = 0.2;
	private static final float ROLL_SPEED = 30.0f;
	private static final float ROLL_LIMIT = 90.0f;
	private static final double EASE_S = 0.08;
	private static final float PITCH_LIMIT = 89.9f;

	private static boolean floating = false;
	private static boolean needsStart = false;
	private static double x, y, z;
	private static double vx, vy, vz;
	private static float yaw, pitch, roll;
	private static double flightScale = 1.0;
	private static double lookScale = 1.0;
	private static long lastNanos = 0L;
	private static boolean frozeWorld = false;

	private FreeCam() {
	}

	/** The menu's left button is down (a drag): Shift is then a drag modifier, not "down". */
	public static boolean menuLeftHeld;

	/** Test (PM_STUTTER): time and camera position of each camera update, while the array is set. */
	public static volatile double[] testStamps;
	public static volatile int testStampN;

	public static void testStamp(double px, double py, double pz) {
		double[] a = testStamps;
		int n = testStampN;
		if (a != null && n + 4 <= a.length) {
			a[n] = System.nanoTime() * 1e-6;
			a[n + 1] = px;
			a[n + 2] = py;
			a[n + 3] = pz;
			testStampN = n + 4;
		}
	}

	public static boolean floating() {
		return floating && FilterSession.isActive();
	}

	/** Start floating from wherever the game's camera is at the next frame. */
	public static void start() {
		floating = true;
		needsStart = true;
		vx = vy = vz = 0.0;
		roll = 0.0f;
	}

	public static void stop() {
		floating = false;
		needsStart = false;
	}

	public static void toggle() {
		if (Timeline.busy()) {   // the timeline moves the floating camera: without it the playhead would stand still
			Toast.error(!Timeline.exportRunning() ? "Pause the timeline first" : "Not while a video is exported");
			return;
		}
		if (floating) {
			stop();
			Toast.show("Camera back on the player");
		} else {
			start();
			Toast.show("Floating camera");
		}
	}

	/** Camera Range cell: 5 / 10 / 15 / 30 m / No limit (Zelda default No limit). */
	public static final String[] RANGE_OPTIONS = {"5 m", "10 m", "15 m", "30 m", "No limit"};
	private static final double[] RANGE_M = {5, 10, 15, 30, 0};
	private static int rangeIndex = 4;
	private static double ox, oy, oz;
	private static boolean rangeToastShown = false;

	public static int rangeIndex() { return rangeIndex; }
	public static void setRangeIndex(int i) { rangeIndex = Mc.clamp(i, 0, RANGE_M.length - 1); rangeToastShown = false; }
	public static void stepRange(int dir) { setRangeIndex(rangeIndex + dir); }
	public static void resetRange() { setRangeIndex(4); }

	public static void resetScales() {
		flightScale = 1.0;
		lookScale = 1.0;
	}

	public static double x() { return x; }
	public static double y() { return y; }
	public static double z() { return z; }
	public static float yaw() { return yaw; }
	public static float pitch() { return pitch; }
	public static float roll() { return roll; }

	public static void setPose(double px, double py, double pz, float yawDeg, float pitchDeg, float rollDeg) {
		x = px; y = py; z = pz;
		yaw = yawDeg;
		pitch = Mc.clamp(pitchDeg, -PITCH_LIMIT, PITCH_LIMIT);
		roll = Mc.clamp(rollDeg, -ROLL_LIMIT, ROLL_LIMIT);
		vx = vy = vz = 0.0;
		needsStart = false;
	}

	/** A saved camera placement: the camera floats there (whether or not it was floating). */
	public static void goTo(double px, double py, double pz, float yawDeg, float pitchDeg, float rollDeg) {
		floating = true;
		setPose(px, py, pz, yawDeg, pitchDeg, rollDeg);
		ox = px;
		oy = py;
		oz = pz;
	}

	/** Mouse movement, in the units {@code Entity.turn} gets (it turns 0.15 degree per unit). */
	public static void look(double dYaw, double dPitch) {
		if (PhotoCapture.wantsBigFrame()) {
			return;
		}
		double k = 0.15 * lookScale * FilterSession.lookZoomFactor();
		yaw += (float) (dYaw * k);
		pitch = Mc.clamp(pitch + (float) (dPitch * k), -PITCH_LIMIT, PITCH_LIMIT);
	}

	/** Alt + wheel: flight speed; Ctrl + wheel: look sensitivity. True when the wheel was used here. */
	public static boolean modifierWheel(double dy) {
		return modifierWheel(dy, true);
	}

	public static boolean modifierWheel(double dy, boolean withCtrl) {
		if (dy == 0.0) {
			return false;
		}
		Window w = Minecraft.getInstance().getWindow();
		boolean alt = down(w, GLFW.GLFW_KEY_LEFT_ALT) || down(w, GLFW.GLFW_KEY_RIGHT_ALT);
		boolean ctrl = down(w, GLFW.GLFW_KEY_LEFT_CONTROL) || down(w, GLFW.GLFW_KEY_RIGHT_CONTROL);
		if (alt) {
			flightScale = Mc.clamp(flightScale * (dy > 0 ? 1.25 : 0.8), 0.05, 20.0);
			if (Math.abs(flightScale - 1.0) < 0.03) {
				flightScale = 1.0;
			}
			Toast.show(String.format("Flight speed x%.2f", flightScale));
			return true;
		}
		if (ctrl && withCtrl) {
			lookScale = Mc.clamp(lookScale * (dy > 0 ? 1.25 : 0.8), 0.1, 5.0);
			if (Math.abs(lookScale - 1.0) < 0.03) {
				lookScale = 1.0;
			}
			Toast.show(String.format("Look sensitivity x%.2f", lookScale));
			return true;
		}
		return false;
	}

	/**
	 * Once a frame, from the camera's own update, with the pose the game just worked out.
	 * Moves the floating camera by the held keys.
	 */
	public static void frame(Vec3 gamePos, float gameYaw, float gamePitch) {
		long now = System.nanoTime();
		double dt = lastNanos == 0L ? 0.0 : Math.min((now - lastNanos) * 1e-9, 0.1);
		lastNanos = now;
		if (needsStart) {
			needsStart = false;
			x = gamePos.x; y = gamePos.y; z = gamePos.z;
			yaw = gameYaw;
			pitch = Mc.clamp(gamePitch, -PITCH_LIMIT, PITCH_LIMIT);
			ox = x; oy = y; oz = z;
			Timeline.frame();
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		if (!mc.isWindowActive()) {
			java.util.Arrays.fill(HELD, false);   // a release that happens elsewhere is never seen
		}
		boolean keys = keysAllowed(mc) && !PhotoCapture.wantsBigFrame();
		Window w = mc.getWindow();
		boolean ctrl = keys && (down(w, GLFW.GLFW_KEY_LEFT_CONTROL) || down(w, GLFW.GLFW_KEY_RIGHT_CONTROL));
		boolean alt = keys && (down(w, GLFW.GLFW_KEY_LEFT_ALT) || down(w, GLFW.GLFW_KEY_RIGHT_ALT));

		double f = 0, r = 0, u = 0;
		// the Replay tab too has every fly key (James 2026-12-16: "so i can still move freely in replay mode"; the spec wants
		// the right mouse button held there): playing has its own key
		if (keys) {
			if (down(w, GLFW.GLFW_KEY_W)) f += 1;
			if (down(w, GLFW.GLFW_KEY_S)) f -= 1;
			if (down(w, GLFW.GLFW_KEY_D)) r += 1;
			if (down(w, GLFW.GLFW_KEY_A)) r -= 1;
			if (down(w, GLFW.GLFW_KEY_E) || down(w, GLFW.GLFW_KEY_SPACE)) u += 1;
			boolean leftMouse = menuLeftHeld
					|| GLFW.glfwGetMouseButton(Input.window(), GLFW.GLFW_MOUSE_BUTTON_LEFT) == GLFW.GLFW_PRESS;
			boolean modifier = Mc.screen() instanceof SettingsPanelScreen menu && menu.shiftIsModifier()
					&& !TimelineUi.rightMouseHeld();
			if (down(w, GLFW.GLFW_KEY_Q) || (!leftMouse && !modifier
					&& (down(w, GLFW.GLFW_KEY_LEFT_SHIFT) || down(w, GLFW.GLFW_KEY_RIGHT_SHIFT)))) u -= 1;
			if (!ctrl) {
				float dr = 0;
				if (down(w, GLFW.GLFW_KEY_Z)) dr -= 1;
				if (down(w, GLFW.GLFW_KEY_C)) dr += 1;
				roll = Mc.clamp(roll + dr * ROLL_SPEED * (float) dt, -ROLL_LIMIT, ROLL_LIMIT);
			}
		}

		double speed = BASE_SPEED * flightScale * (ctrl ? FAST : 1.0) * (alt ? SLOW : 1.0);
		double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
		// Minecraft: yaw 0 looks along +Z, yaw 90 along -X; pitch positive looks down.
		double fx = -Math.sin(yr) * Math.cos(pr), fy = -Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
		double rx = -Math.cos(yr), rz = -Math.sin(yr);
		double wx = (fx * f + rx * r) * speed;
		double wy = (fy * f + u) * speed;
		double wz = (fz * f + rz * r) * speed;

		double k = dt <= 0.0 ? 0.0 : 1.0 - Math.exp(-dt / EASE_S);
		vx += (wx - vx) * k;
		vy += (wy - vy) * k;
		vz += (wz - vz) * k;
		if (f == 0 && r == 0 && u == 0 && vx * vx + vy * vy + vz * vz < 1e-6) {
			vx = vy = vz = 0.0;
		}
		double nx = x + vx * dt, ny = y + vy * dt, nz = z + vz * dt;
		if (collision && mc.level != null && (nx != x || ny != y || nz != z)) {
			// Camera Collision: the camera stops a little short of a block in its way
			net.minecraft.world.phys.Vec3 from = new net.minecraft.world.phys.Vec3(x, y, z);
			net.minecraft.world.phys.Vec3 step = new net.minecraft.world.phys.Vec3(nx - x, ny - y, nz - z);
			double len = step.length();
			net.minecraft.world.phys.Vec3 to = from.add(step.scale((len + COLLIDE_GAP) / len));
			var hit = mc.level.clip(new net.minecraft.world.level.ClipContext(from, to,
					net.minecraft.world.level.ClipContext.Block.COLLIDER,
					net.minecraft.world.level.ClipContext.Fluid.NONE,
					//? if >=1.21 {
					net.minecraft.world.phys.shapes.CollisionContext.empty()));
					//?} else
					/*mc.player));*/
			if (hit.getType() != net.minecraft.world.phys.HitResult.Type.MISS) {
				double free = Math.max(0.0, hit.getLocation().distanceTo(from) - COLLIDE_GAP);
				nx = x + step.x / len * free;
				ny = y + step.y / len * free;
				nz = z + step.z / len * free;
				vx = vy = vz = 0.0;
			}
		}
		x = nx;
		y = ny;
		z = nz;

		// Camera Range: beyond the radius the camera is put back on the sphere (at 0.998 r).
		double rangeM = RANGE_M[rangeIndex];
		if (rangeM > 0.0) {
			double dx = x - ox, dy = y - oy, dz = z - oz;
			double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (d > rangeM * 1.002) {
				double k2 = rangeM * 0.998 / d;
				x = ox + dx * k2; y = oy + dy * k2; z = oz + dz * k2;
				if (!rangeToastShown) {
					rangeToastShown = true;
					Toast.show(String.format("Camera range %.0f m (Camera page: Cam Range)", rangeM));
				}
			}
		}
		Timeline.frame();
	}

	/** Fly keys work with no screen open and with photo mode's own menu open. */
	private static boolean keysAllowed(Minecraft mc) {
		var screen = Mc.screen();
		if (TakeNames.open()) {
			return false;
		}
		if (SettingsPanelScreen.replayShowing() && !TimelineUi.rightMouseHeld() && (Timeline.exporting() || TimelineUi.typing())) {
			return false;
		}
		return mc.isWindowActive() && (screen == null || screen instanceof SettingsPanelScreen && !Studio.naming() && !SideWindow.typingInList());
	}

	/** Camera page, Camera Collision (spec 3.3: default On, a kept preference). */
	private static boolean collision = JbsConfig.cameraCollision();
	/** ESTIMATE: how far from a block the camera stops; the Zelda build's own gap was not looked up. */
	private static final double COLLIDE_GAP = 0.15;

	public static int collisionIndex() { return collision ? 1 : 0; }

	public static void setCollisionIndex(int i) {
		collision = i != 0;
		JbsConfig.setCameraCollision(collision);
	}

	/** How far in front of the camera a place in the world lies (along the view), or -1 with no free camera. */
	public static float depthOf(double px, double py, double pz) {
		if (!floating) {
			return -1.0f;
		}
		double yr = Math.toRadians(yaw), pr = Math.toRadians(pitch);
		double fx = -Math.sin(yr) * Math.cos(pr), fy = -Math.sin(pr), fz = Math.cos(yr) * Math.cos(pr);
		return (float) ((px - x) * fx + (py - y) * fy + (pz - z) * fz);
	}

	public static String testPose() {
		return String.format(java.util.Locale.ROOT, "%.2f %.2f %.2f roll %.1f", x, y, z, roll);
	}

	private static final boolean[] HELD = new boolean[GLFW.GLFW_KEY_LAST + 1];

	/** From the keyboard handler: every key press and release. */
	public static void keyEvent(int key, boolean pressed) {
		if (key >= 0 && key < HELD.length) {
			HELD[key] = pressed;
		}
		if (pressed && key == GLFW.GLFW_KEY_V && floating() && keysAllowed(Minecraft.getInstance())) {
			roll = 0.0f;   // level; on the press itself, a tap can be shorter than a frame
		}
	}

	private static boolean down(Window w, int key) {
		return HELD[key];
	}

	// ------------------------------------------------------------------ time freeze (single player)

	public static boolean canFreeze() {
		return Minecraft.getInstance().getSingleplayerServer() != null;
	}

	public static boolean worldFrozen() {
		return Takes.shown() ? !Timeline.playing : frozeWorld;   // a take shown: time is the timeline's
	}

	/** A gameplay take is shown (true) or left: the single-player server stands still meanwhile. */
	static void holdServer(boolean held) {
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		boolean frozen = held || frozeWorld;
		if (server != null) {
			server.execute(() -> hold(server, frozen, true));
		}
	}

	/** The world the hold is on, and whether the player had it frozen (/tick freeze) before. Server thread only. */
	private static MinecraftServer heldIn;
	private static boolean frozenBefore;

	/** back: as it was before; else it runs, whoever froze it (the freeze key, FREEZE TIME). */
	private static void hold(MinecraftServer server, boolean frozen, boolean back) {
		var rate = server.tickRateManager();
		if (frozen) {
			if (heldIn != server) {
				heldIn = server;
				frozenBefore = rate.isFrozen();
			}
			rate.setFrozen(true);
		} else if (!back || heldIn == server) {
			rate.setFrozen(back && frozenBefore);
			heldIn = null;
		}
	}

	/** Photo mode closes, or a photo that held the world is done: a /tick freeze of the player's own stays. */
	public static void letWorldGo() {
		if (Takes.shown()) {
			setWorldFrozen(false);
			return;
		}
		frozeWorld = false;
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server != null) {
			server.execute(() -> hold(server, false, true));
		}
	}

	public static void setWorldFrozen(boolean frozen) {
		if (Takes.shown()) {   // the freeze key and HOLD TO UNFREEZE pause and play the take
			if (frozen == Timeline.playing) {
				Timeline.togglePlay();
			}
			return;
		}
		MinecraftServer server = Minecraft.getInstance().getSingleplayerServer();
		if (server == null) {
			frozeWorld = false;
			return;
		}
		frozeWorld = frozen;
		server.execute(() -> hold(server, frozen, false));
	}
}
