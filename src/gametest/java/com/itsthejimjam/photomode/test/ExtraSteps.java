package com.itsthejimjam.photomode.test;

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
			Framing.setTierIndex(0);
			Framing.setSsIndex(0);
			Framing.setAspectIndex(3);
		});
		context.waitTicks(20);

		// --- day: one white point light between the log and the gold block
		t.photo(context, "3_day_off");
		context.runOnClient(mc -> {
			Lights.setSelectedIndex(0);
			Lights.setPosition(-1.5, 201.5, 7.5);
			Lights.setBrightnessIndex(9);      // 400 %
		});
		context.waitTicks(10);
		t.photo(context, "4_day_on");

		// --- night
		context.runOnClient(mc -> Lights.setOnIndex(0));
		world.getServer().runCommand("time set midnight");
		// the mod's camera model makes night dark at base settings: expose for it by hand
		// (fixed, so the pictures with and without the light share one exposure)
		context.runOnClient(mc -> {
			FilterSession.setShutterIndex(21);   // 1/60
			FilterSession.setIsoModeIndex(20);   // ISO 6400
			Lights.setBrightnessIndex(5);        // back to 100 %
		});
		context.waitTicks(60);
		t.note("night exposure: " + context.computeOnClient(mc -> FilterSession.getShutterLabel() + " ISO " + FilterSession.getIso()));
		t.photo(context, "5_night_off");
		context.runOnClient(mc -> Lights.setOnIndex(1));
		context.waitTicks(10);
		t.photo(context, "6_night_on");
		context.runOnClient(mc -> Lights.setShadowsIndex(0));
		context.waitTicks(10);
		t.photo(context, "6b_night_on_noshadow");

		// --- where does the light land? A small light 0.75 block above the floor: the
		// brightest floor point must be right under it. The expected picture position is
		// worked out here from the camera alone (not from the depth buffer).
		double[] under = {5.5, 200.0, 9.5};   // open floor left of the log
		context.runOnClient(mc -> {
			Lights.setShadowsIndex(0);
			Lights.setRangeIndex(2);           // 4 blocks
			Lights.setPosition(under[0], under[1] + 0.75, under[2]);
		});
		context.waitTicks(10);
		t.photo(context, "7_night_place");
		t.note("7_night_place: floor point under the light should be at picture uv "
				+ context.computeOnClient(mc -> project(mc.gameRenderer.mainCamera(), under,
						(double) Framing.outputWidth() / Framing.outputHeight())));

		// --- a second light: blue spot from the camera; light 1 off
		context.runOnClient(mc -> {
			Lights.setOnIndex(0);
			Lights.setSelectedIndex(1);
			Lights.moveTo(0);
			Lights.setTypeIndex(1);
			Lights.setConeIndex(2);            // 30 degrees
			Lights.setHueIndex(16);            // blue 240
			Lights.setBrightnessIndex(9);      // 400 %
			Lights.setRangeIndex(8);           // 32 blocks
		});
		context.waitTicks(10);
		t.photo(context, "8_night_blue_spot");

		// --- the panel: open with Tab, click the Lights tab, scroll light 3's State cell on
		context.runOnClient(mc -> Lights.setOnIndex(0));
		context.getInput().pressKey(GLFW.GLFW_KEY_TAB);
		context.waitTicks(5);
		boolean open = context.computeOnClient(mc -> SettingsPanelScreen.isOpen());
		t.note("panel opened by Tab: " + open);
		if (open) {
			String[] names = {"EXPOSURE", "RECIPES", "FILTERS", "FRAME", "LIGHTS"};
			double[] click = context.computeOnClient(mc -> {
				int x = 10;
				for (int i = 0; i < names.length - 1; i++) {
					x += mc.font.width(names[i]) + (mc.getWindow().getGuiScaledWidth() < 520 ? 10 : 18);
				}
				double scale = mc.getWindow().getGuiScale();
				int h = mc.getWindow().getGuiScaledHeight();
				int w = mc.getWindow().getGuiScaledWidth();
				return new double[] {(x + 4) * scale, (h - 62 + 8) * scale, scale, w, h};
			});
			context.getInput().setCursorPos(click[0], click[1]);
			context.waitTicks(2);
			context.getInput().pressMouse(GLFW.GLFW_MOUSE_BUTTON_LEFT);
			context.waitTicks(3);
			boolean tab = context.computeOnClient(mc -> SettingsPanelScreen.lightsTabShowing());
			t.note("Lights tab opened by a click: " + tab);
			double scale = click[2];
			double rowRight = click[3] - 28;
			double cellY = (click[4] - 20) * scale;
			// cell 0 "Light": two steps up -> light 3
			context.getInput().setCursorPos(0.5 * rowRight / 7.0 * scale, cellY);
			context.waitTicks(2);
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			// cell 1 "State": on (places it at the camera)
			context.getInput().setCursorPos(1.5 * rowRight / 7.0 * scale, cellY);
			context.waitTicks(2);
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			// cell 5 "Near / Far": 16 steps = 4 blocks away
			context.getInput().setCursorPos(5.5 * rowRight / 7.0 * scale, cellY);
			context.waitTicks(2);
			for (int i = 0; i < 16; i++) {
				context.getInput().scroll(1.0);
				context.waitTick();
			}
			// cell 4 "Up / Down": 2 steps up
			context.getInput().setCursorPos(4.5 * rowRight / 7.0 * scale, cellY);
			context.waitTicks(2);
			context.getInput().scroll(1.0);
			context.waitTick();
			context.getInput().scroll(1.0);
			context.waitTicks(5);
			t.note("after the panel steps: light " + context.computeOnClient(mc -> (Lights.selectedIndex() + 1)
					+ " state " + Lights.onIndex() + " away " + Lights.nudgeValue(2) + " up " + Lights.nudgeValue(1)));
			t.shot(context, "9_panel_lights");
			context.getInput().pressKey(GLFW.GLFW_KEY_TAB);
			context.waitTicks(5);
			t.note("panel closed by Tab: " + !context.computeOnClient(mc -> SettingsPanelScreen.isOpen()));
			t.photo(context, "10_night_panel_light");
		}
		context.runOnClient(mc -> Lights.clear());
	}

	/** Picture uv (origin bottom-left) of a world point, from the camera's position, axes and view angle. */
	private static String project(Camera cam, double[] w, double aspect) {
		Vec3 p = cam.position();
		Vector3fc f = cam.forwardVector();
		Vector3fc u = cam.upVector();
		Vector3fc l = cam.leftVector();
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
