package com.itsthejimjam.photomode.test;

import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/** The floating camera: real keys fly it, the player stays put and is drawn, culling follows. */
final class FreeCamSteps {
	private FreeCamSteps() {
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setShootModeIndex(1);
			FilterSession.setApertureIndex(24);
			Framing.setSizeIndex(0);   // Screen
			Framing.setAspect("16:9");
		});
		context.waitTicks(40);
		t.note("free camera floating after opening: " + context.computeOnClient(mc -> FreeCam.floating()));

		double[] p0 = pose(context);
		double[] pl0 = player(context);
		context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W), 20);
		context.waitTicks(10);
		double[] p1 = pose(context);
		double[] pl1 = player(context);
		t.note(String.format(Locale.ROOT, "W held 20 ticks: camera moved %.2f blocks (dx %.2f dy %.2f dz %.2f), player moved %.3f",
				dist(p0, p1), p1[0] - p0[0], p1[1] - p0[1], p1[2] - p0[2], dist(pl0, pl1)));

		context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_E), 20);
		context.waitTicks(10);
		double[] p2 = pose(context);
		t.note(String.format(Locale.ROOT, "E held 20 ticks: camera rose %.2f blocks", p2[1] - p1[1]));

		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
		context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_D), 20);
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_LEFT_CONTROL));
		context.waitTicks(10);
		double[] p3 = pose(context);
		t.note(String.format(Locale.ROOT, "Ctrl + D held 20 ticks: camera moved %.2f blocks sideways (dx %.2f)", dist(p2, p3), p3[0] - p2[0]));

		context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_C), 20);
		context.waitTicks(5);
		t.note(String.format(Locale.ROOT, "C held 20 ticks: roll %.1f deg", (double) context.<Float, RuntimeException>computeOnClient(mc -> FreeCam.roll())));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_V));
		context.waitTicks(3);
		t.note(String.format(Locale.ROOT, "V: roll %.1f deg", (double) context.<Float, RuntimeException>computeOnClient(mc -> FreeCam.roll())));

		// high behind the player, looking down at them and the scene
		context.runOnClient(mc -> FreeCam.setPose(6.5, 207.0, -7.0, -25.0f, 35.0f, 0.0f));
		context.waitTicks(60);
		t.photo(context, "f1_free_high");
		context.runOnClient(mc -> FreeCam.setPose(6.5, 207.0, -7.0, -25.0f, 35.0f, 30.0f));
		context.waitTicks(20);
		t.photo(context, "f2_free_roll30");
		// far side of the wall, looking back: everything behind the old view must be drawn
		context.runOnClient(mc -> FreeCam.setPose(0.5, 204.0, 60.0, 180.0f, 10.0f, 0.0f));
		context.waitTicks(60);
		t.photo(context, "f3_free_behind_wall");

		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_F4));
		context.waitTicks(5);
		t.note("F4: floating " + context.computeOnClient(mc -> FreeCam.floating()));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_F4));
		context.waitTicks(5);
		double[] p4 = pose(context);
		t.note(String.format(Locale.ROOT, "F4 again: floating %s, camera %.2f blocks from the player's eyes",
				context.computeOnClient(mc -> FreeCam.floating()),
				dist(p4, context.computeOnClient(mc -> {
					var e = mc.player.getEyePosition();
					return new double[] {e.x, e.y, e.z};
				}))));

		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_X));
		context.waitTicks(10);
		t.note("X: time frozen " + context.computeOnClient(mc -> mc.level.tickRateManager().isFrozen()));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_X));
		context.waitTicks(10);
		t.note("X again: time frozen " + context.computeOnClient(mc -> mc.level.tickRateManager().isFrozen()));
	}

	private static double[] pose(ClientGameTestContext context) {
		return context.computeOnClient(mc -> new double[] {FreeCam.x(), FreeCam.y(), FreeCam.z()});
	}

	private static double[] player(ClientGameTestContext context) {
		return context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()});
	}

	private static double dist(double[] a, double[] b) {
		return Math.sqrt((a[0] - b[0]) * (a[0] - b[0]) + (a[1] - b[1]) * (a[1] - b[1]) + (a[2] - b[2]) * (a[2] - b[2]));
	}
}
