package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Ui;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/** The Studio tab: add yourself and mobs, drag, turn, pose a joint, photo; gone when photo mode closes. */
final class StudioSteps {
	private StudioSteps() {
	}

	private static double k(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (double) Ui.toGui(1.0f) * mc.getWindow().getGuiScale());
	}

	private static float[] delta(float[] a, float[] b) {
		return b == null ? null : new float[] {Math.round(b[0] - a[0]), Math.round(b[1] - a[1])};
	}

	private static void dragFrom(ClientGameTestContext context, float[] from, double dx, double dy) {
		dragFrom(context, from, dx, dy, 0);
	}

	/** heldKey (0 = none) goes down after the mouse button, as a person does it, and up before it. */
	private static void dragFrom(ClientGameTestContext context, float[] from, double dx, double dy, int heldKey) {
		double k = k(context);
		context.getInput().setCursorPos(from[0] * k, from[1] * k);
		context.waitTicks(2);
		context.getInput().holdMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(2);
		if (heldKey != 0) {
			context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(heldKey));
			context.waitTick();
		}
		for (int i = 1; i <= 5; i++) {
			context.getInput().setCursorPos((from[0] + dx * i / 5.0) * k, (from[1] + dy * i / 5.0) * k);
			context.waitTick();
		}
		context.waitTicks(2);
		if (heldKey != 0) {
			context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(heldKey));
			context.waitTick();
		}
		context.getInput().releaseMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);
	}

	private static void where(ClientGameTestContext context, PhotomodeClientTest t, String at) {
		t.note("studio: camera " + at + ": " + context.computeOnClient(mc -> {
			var c = Mc.camera();
			return String.format(Locale.ROOT, "pos %.2f %.2f %.2f forward %.2f %.2f %.2f fov %.1f, player %.2f %.2f %.2f",
					com.itsthejimjam.photomode.McWorld.camPos(c).x, com.itsthejimjam.photomode.McWorld.camPos(c).y, com.itsthejimjam.photomode.McWorld.camPos(c).z, com.itsthejimjam.photomode.McWorld.camForward(c).x(), com.itsthejimjam.photomode.McWorld.camForward(c).y(),
					com.itsthejimjam.photomode.McWorld.camForward(c).z(), FilterSession.effectiveFov(), mc.player.getX(), mc.player.getY(), mc.player.getZ());
		}));
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setFocalIndex(2);   // 18 mm
			// the default photo size (4K x2) on purpose: this is the photo that ended the game with a shader pack
			com.itsthejimjam.photomode.Framing.resetOutput();
		});
		context.waitTicks(40);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		t.point(context, "Studio");
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);
		t.note("studio: tab after a click: " + context.computeOnClient(mc -> SettingsPanelScreen.testTabName()));
		t.shot(context, "st1_empty");
		// the player's own character is in the scene from the start (index 0); a copy is added through the list's own path
		t.note("studio: on opening: characters " + context.computeOnClient(mc -> Studio.count()) + ", first: "
				+ context.computeOnClient(mc -> Studio.describe(0)));
		context.runOnClient(mc -> Studio.addSelf());
		context.waitTicks(15);
		context.runOnClient(mc -> Studio.get(1).x += 1.0);   // out from under the Studio window
		context.waitTicks(5);
		int n = context.computeOnClient(mc -> Studio.count());
		t.note("studio: a copy added: characters " + n);
		t.note("studio: " + context.computeOnClient(mc -> Studio.describe(1)));
		t.shot(context, "st2_added");
		where(context, t, "after adding");

		// drag it 40 units to the right, then Shift-drag 30 units (= 30 degrees)
		double[] before = context.computeOnClient(mc -> new double[] {Studio.get(1).x, Studio.get(1).y, Studio.get(1).z, Studio.get(1).yaw});
		float[] at = context.computeOnClient(mc -> Studio.screenPoint(1, -1));
		dragFrom(context, at, 40, 0);
		float[] now = context.computeOnClient(mc -> Studio.screenPoint(1, -1));
		double[] after = context.computeOnClient(mc -> new double[] {Studio.get(1).x, Studio.get(1).y, Studio.get(1).z, Studio.get(1).yaw});
		t.note(String.format(Locale.ROOT, "studio: dragged 40 units right: on screen it moved %.1f, %.1f; in the world %.2f blocks, height change %.3f",
				now[0] - at[0], now[1] - at[1], Math.hypot(after[0] - before[0], after[2] - before[2]), after[1] - before[1]));
		dragFrom(context, now, 30, 0, GLFW.GLFW_KEY_LEFT_SHIFT);
		t.note(String.format(Locale.ROOT, "studio: Shift-dragged 30 units: turned %.1f degrees",
				context.computeOnClient(mc -> (double) Studio.get(1).yaw) - after[3]));
		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_Z));
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
		context.waitTicks(3);
		t.note(String.format(Locale.ROOT, "studio: camera height after the Shift-drag: %.2f (201.62 before)", context.<Double, RuntimeException>computeOnClient(mc -> com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).y)));
		t.note(String.format(Locale.ROOT, "studio: Ctrl+Z: turn is back to %.1f (was %.1f before the turn)",
				context.computeOnClient(mc -> (double) Studio.get(1).yaw), after[3]));

		where(context, t, "after the drags and Ctrl+Z");
		t.shot(context, "st2b_after_drags");
		// joints: EDIT JOINTS on by its row, then drag the right arm's joint
		double[] row = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#EDIT JOINTS"));
		if (row != null) {
			double s = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
			context.getInput().setCursorPos((row[3] - 3.0 * Ui.toGui(1.0f)) * s, row[1] * s);
			context.waitTicks(2);
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
		}
		t.note("studio: EDIT JOINTS row clicked: editing " + context.computeOnClient(mc -> Studio.editingJoints())
				+ ", joints " + context.computeOnClient(mc -> Studio.jointCount()));
		int arm = context.computeOnClient(mc -> Studio.jointIndex(1, "right_arm"));
		float[] jp = arm < 0 ? null : context.computeOnClient(mc -> Studio.screenPoint(1, arm));
		if (jp != null) {
			dragFrom(context, jp, -40, -20);
			float[] e = context.computeOnClient(mc -> Studio.jointEdit(1, "right_arm"));
			t.note(String.format(Locale.ROOT, "studio: right arm handle (at the elbow) dragged 40 left, 20 up: rotate x %.1f y %.1f z %.1f; the handle moved %s", e[0], e[1], e[2],
					java.util.Arrays.toString(delta(jp, context.computeOnClient(mc -> Studio.screenPoint(1, arm))))));
		} else {
			t.note("studio: no right_arm joint point on screen (index " + arm + ")");
		}
		context.runOnClient(mc -> {
			Studio.testJoint(1, "left_arm", -150.0f, 0.0f, -20.0f);
			Studio.testJoint(1, "head", 0.0f, 30.0f, 0.0f);
		});
		context.waitTicks(5);
		t.shot(context, "st3_joints");
		where(context, t, "after the joint edits");

		// two mobs through the same add path
		context.runOnClient(mc -> {
			Studio.addById("zombie");
			Studio.addById("cow");
		});
		context.waitTicks(15);
		t.note("studio: " + context.computeOnClient(mc -> Studio.describe(2)));
		t.note("studio: " + context.computeOnClient(mc -> Studio.describe(3)));
		double[] back = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#Character List"));
		if (back != null) {
			t.point(context, "#Character List");
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
		}
		context.getInput().setCursorPos(40, 40);
		context.waitTicks(2);
		t.shot(context, "st4_scene_list");
		// the player's own character: put 3 blocks in front of the camera (in the picture only), turned and posed
		double[] pl = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
		context.runOnClient(mc -> {
			Studio.Actor me = Studio.get(0);
			me.x += 1.4;
			me.z += 3.0;
			me.yaw += 180.0f;
			Studio.testJoint(0, "right_arm", -120.0f, 0.0f, 0.0f);
			Studio.testJoint(0, "right_arm_lower", -70.0f, 0.0f, 0.0f);
			Studio.testJoint(0, "left_arm", 0.0f, 0.0f, -50.0f);
			Studio.testJoint(0, "left_arm_lower", -90.0f, 0.0f, 0.0f);
			Studio.testJoint(0, "left_leg", -50.0f, 0.0f, 0.0f);
			Studio.testJoint(0, "left_leg_lower", 70.0f, 0.0f, 0.0f);
			Studio.testJoint(0, "torso", 0.0f, 0.0f, 12.0f);
			Studio.testJoint(0, "head", 0.0f, 25.0f, 0.0f);
		});
		context.waitTicks(10);
		double[] pl2 = context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
		t.note(String.format(Locale.ROOT, "studio: own character moved 1.4 / 3.0 in the picture: the player itself moved %.3f blocks; %s",
				Math.sqrt((pl2[0] - pl[0]) * (pl2[0] - pl[0]) + (pl2[1] - pl[1]) * (pl2[1] - pl[1]) + (pl2[2] - pl[2]) * (pl2[2] - pl[2])),
				context.computeOnClient(mc -> Studio.describe(0))));
		t.shot(context, "st4b_me");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		t.photo(context, "st5_photo");

		// Time / Weather: 22:00 and rain, in the picture only
		long serverTime = world.getServer().computeOnServer(sv -> sv.overworld().getDefaultClockTime());
		context.runOnClient(mc -> {
			com.itsthejimjam.photomode.TimeWeather.setHour(22);
			com.itsthejimjam.photomode.TimeWeather.setWeatherIndex(2);
		});
		context.waitTicks(40);
		t.note(String.format(Locale.ROOT, "time: DAY TIME set to 22: the menu shows %02d:%02d; the world's own clock moved %d ticks in 40 ticks",
				context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour()),
				context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.minute()),
				world.getServer().computeOnServer(sv -> sv.overworld().getDefaultClockTime()) - serverTime));
		t.note("time: rain level in the picture " + context.computeOnClient(mc -> mc.level.getRainLevel(1.0f))
				+ ", in the world " + world.getServer().computeOnServer(sv -> sv.overworld().getRainLevel(1.0f)));
		t.photo(context, "st6_night_rain");

		// closing photo mode removes the characters and puts time and weather back (as the Zelda build)
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		t.note("close: characters " + context.computeOnClient(mc -> Studio.count()) + ", entities with our ids left "
				+ context.computeOnClient(mc -> {
					int c = 0;
					for (var e : mc.level.entitiesForRendering()) {
						c += e.getId() <= -7_000_000 ? 1 : 0;
					}
					return c;
				}) + String.format(Locale.ROOT, ", clock %02d:%02d, rain %.1f",
						context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour()),
						context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.minute()),
						context.computeOnClient(mc -> mc.level.getRainLevel(1.0f))));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		context.runOnClient(mc -> Studio.clear());
		context.waitTicks(5);
	}
}
