package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.Lights;
import com.itsthejimjam.photomode.SettingsPanelScreen;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

import org.joml.Vector3fc;
import org.lwjgl.glfw.GLFW;

/** Feature checks added after the base check: the photo lights. */
final class ExtraSteps {
	private ExtraSteps() {
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		// default settings, no recipe: lights are judged ungraded
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setRealisticIndex(1);
			FilterSession.setFocalIndex(2);   // 18 mm: wide enough for the light placement check
			Framing.setSizeIndex(0);   // Screen
			Framing.setAspect("16:9");
		});
		context.waitTicks(20);

		// --- day: one white light above the scene, pointing straight down
		t.photo(context, "3_day_off");
		context.runOnClient(mc -> {
			Lights.Light l = Lights.addAt(-1.5, 203.0, 7.5, 0.0f, 90.0f);
			l.coneDeg = 60.0f;
			l.power = 6.0f;
			l.radius = 4.0f;
		});
		context.waitTicks(10);
		t.photo(context, "4_day_on");

		// --- night
		context.runOnClient(mc -> Lights.get(0).on = false);
		world.getServer().runCommand("time set midnight");
		// the mod's camera model makes night dark at base settings: expose for it by hand
		// (fixed, so the pictures with and without the light share one exposure)
		context.runOnClient(mc -> {
			FilterSession.setShutterIndex(21);   // 1/60
			FilterSession.setIsoModeIndex(20);   // ISO 6400
			Lights.get(0).power = 2.7f;          // the default brightness
		});
		context.waitTicks(60);
		t.note("night exposure: " + context.computeOnClient(mc -> FilterSession.getShutterLabel() + " ISO " + FilterSession.getIso()));
		t.photo(context, "5_night_off");
		context.runOnClient(mc -> Lights.get(0).on = true);
		context.waitTicks(10);
		t.photo(context, "6_night_on");
		context.runOnClient(mc -> Lights.get(0).shadow = false);
		context.waitTicks(10);
		t.photo(context, "6b_night_on_noshadow");

		// --- where does the light land? A light 0.75 block above the floor pointing down:
		// the brightest floor point must be right under it. The expected picture position is
		// worked out here from the camera alone (not from the depth buffer).
		double[] under = {5.5, 200.0, 9.5};   // open floor left of the log
		context.runOnClient(mc -> {
			Lights.Light l = Lights.get(0);
			l.x = under[0];
			l.y = under[1] + 0.75;
			l.z = under[2];
			l.radius = 1.0f;
		});
		context.waitTicks(10);
		t.photo(context, "7_night_place");
		t.note("7_night_place: floor point under the light should be at picture uv "
				+ context.computeOnClient(mc -> project(Mc.camera(), under,
						(double) Framing.outputWidth() / Framing.outputHeight())));

		// --- a blue spot from the camera, 30 degrees
		context.runOnClient(mc -> {
			Lights.clear();
			Lights.add();
			Lights.moveToCamera();
			Lights.Light l = Lights.sel();
			l.coneDeg = 15.0f;
			l.hue = 235.0f;
			l.sat = 1.0f;
			l.power = 12.0f;
			l.radius = 12.0f;
		});
		context.waitTicks(10);
		t.photo(context, "8_night_blue_spot");

		// --- the menu, by mouse: Tab, the Lights tab, the LIGHTING window's ADD LIGHT row,
		// the BRIGHTNESS slider, a drag of the light itself, Ctrl+Z, the L key
		context.runOnClient(mc -> Lights.forget());
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		boolean open = context.computeOnClient(mc -> SettingsPanelScreen.isOpen());
		t.note("panel opened by Tab: " + open);
		if (open) {
			t.point(context, "Lights");
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
			t.note("Lights tab opened by a click: " + context.computeOnClient(mc -> SettingsPanelScreen.lightsTabShowing()));
			t.shot(context, "9a_lights_empty");
			// "+" buttons sit at the row's right edge (since 2026-12-19): click there, not the row's middle
			double[] add = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#ADD LIGHT"));
			context.getInput().setCursorPos(scale(context) * (add[3] - 8.0), scale(context) * add[1]);
			context.waitTicks(2);
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
			t.note("ADD LIGHT row clicked: lights " + context.computeOnClient(mc -> Lights.count()) + ", selected "
					+ context.computeOnClient(mc -> Lights.selectedIndex() + 1) + ", "
					+ context.computeOnClient(mc -> Lights.count() == 0 ? "-" : String.format(Locale.ROOT,
							"at %.2f %.2f %.2f range %.2f", Lights.get(0).x, Lights.get(0).y, Lights.get(0).z, Lights.get(0).radius)));
			// BRIGHTNESS: press at 3/4 of the slider -> power 24 x 0.75^2 = 13.5
			double[] row = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#BRIGHTNESS"));
			if (row != null) {
				context.getInput().setCursorPos(scale(context) * (row[2] + (row[3] - row[2]) * 0.75), scale(context) * row[1]);
				context.waitTicks(2);
				context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
				context.waitTicks(3);
			}
			t.note("BRIGHTNESS slider pressed at 3/4: power " + context.computeOnClient(mc -> Lights.count() == 0 ? -1.0f : Lights.get(0).power)
					+ " (slider maths says about 13.5)");
			// drag the light itself 60 menu units to the left
			float[] fix = context.computeOnClient(mc -> Lights.count() == 0 ? null : Lights.screenPoint(0, 0));
			if (fix != null) {
				double k = context.computeOnClient(mc -> (double) com.itsthejimjam.photomode.Ui.toGui(1.0f)) * scale(context);
				double[] before = context.computeOnClient(mc -> new double[] {Lights.get(0).x, Lights.get(0).y, Lights.get(0).z});
				context.getInput().setCursorPos(fix[0] * k, fix[1] * k);
				context.waitTicks(2);
				context.getInput().holdMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
				context.waitTicks(2);
				for (int i = 1; i <= 6; i++) {
					context.getInput().setCursorPos((fix[0] - 10.0 * i) * k, fix[1] * k);
					context.waitTick();
				}
				context.waitTicks(2);
				t.shot(context, "9b_lights_dragging");
				context.getInput().releaseMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
				context.waitTicks(3);
				float[] now = context.computeOnClient(mc -> Lights.screenPoint(0, 0));
				double[] after = context.computeOnClient(mc -> new double[] {Lights.get(0).x, Lights.get(0).y, Lights.get(0).z});
				t.note(String.format(Locale.ROOT, "light dragged 60 units left: on screen it moved %.1f, %.1f; in the world %.2f blocks",
						now[0] - fix[0], now[1] - fix[1], Math.sqrt(Math.pow(after[0] - before[0], 2)
								+ Math.pow(after[1] - before[1], 2) + Math.pow(after[2] - before[2], 2))));
				context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
				context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_Z));
				context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
				context.waitTicks(3);
				double[] undone = context.computeOnClient(mc -> new double[] {Lights.get(0).x, Lights.get(0).y, Lights.get(0).z});
				t.note(String.format(Locale.ROOT, "Ctrl+Z: light is %.3f blocks from where the drag began",
						Math.sqrt(Math.pow(undone[0] - before[0], 2) + Math.pow(undone[1] - before[1], 2)
								+ Math.pow(undone[2] - before[2], 2))));
			}
			context.getInput().setCursorPos(40, 40);
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_L));
			context.waitTicks(3);
			t.note("L key: lights " + context.computeOnClient(mc -> Lights.count()));
			t.point(context, "Brightness");
			context.waitTicks(2);
			t.shot(context, "9_panel_lights");
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_DELETE));
			context.waitTicks(3);
			t.note("Delete key: lights " + context.computeOnClient(mc -> Lights.count()));
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
			context.waitTicks(5);
			t.note("panel closed by Tab: " + !context.computeOnClient(mc -> SettingsPanelScreen.isOpen()));
			t.photo(context, "10_night_panel_light");
		}
		context.runOnClient(mc -> Lights.forget());
	}

	private static double scale(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
	}

	/** Picture uv (origin bottom-left) of a world point, from the camera's position, axes and view angle. */
	private static String project(Camera cam, double[] w, double aspect) {
		Vec3 p = com.itsthejimjam.photomode.McWorld.camPos(cam);
		Vector3fc f = com.itsthejimjam.photomode.McWorld.camForward(cam);
		Vector3fc u = com.itsthejimjam.photomode.McWorld.camUp(cam);
		Vector3fc l = com.itsthejimjam.photomode.McWorld.camLeft(cam);
		double dx = w[0] - p.x;
		double dy = w[1] - p.y;
		double dz = w[2] - p.z;
		double vx = -(dx * l.x() + dy * l.y() + dz * l.z());
		double vy = dx * u.x() + dy * u.y() + dz * u.z();
		double vz = dx * f.x() + dy * f.y() + dz * f.z();
		double tanY = Math.tan(Math.toRadians(FilterSession.effectiveFov() * 0.5));
		double tanX = tanY * aspect;
		return String.format(Locale.ROOT, "%.4f, %.4f (camera %.2f %.2f %.2f, view angle %.1f)",
				vx / (vz * tanX) * 0.5 + 0.5, vy / (vz * tanY) * 0.5 + 0.5, p.x, p.y, p.z,
				FilterSession.effectiveFov());
	}
}
