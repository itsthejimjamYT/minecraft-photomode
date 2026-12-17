package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Lights;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import org.lwjgl.glfw.GLFW;

/** Frames a second at 3840x2160 with photo mode off, on, and with single parts switched off. */
final class PerfSteps {
	private PerfSteps() {
	}

	static void run(ClientGameTestContext context, PhotomodeClientTest t) {
		context.getInput().resizeWindow(3840, 2160);
		context.runOnClient(mc -> {
			mc.options.framerateLimit().set(260);
			mc.options.enableVsync().set(false);
		});
		context.waitTicks(100);
		measure(context, t, "photo mode off");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(5);
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setHistogramIndex(0);
			FilterSession.setMeterIndex(0);
			FilterSession.setDofIndex(0);
		});
		measure(context, t, "on, blur off, histogram off, meter off");
		context.runOnClient(mc -> FilterSession.setDofIndex(1));
		measure(context, t, "on, blur ON (50 mm f/2.8)");
		context.runOnClient(mc -> com.itsthejimjam.photomode.DofParams.testFullQuality = true);
		measure(context, t, "the same with every blur sample (as before the change)");
		context.runOnClient(mc -> com.itsthejimjam.photomode.DofParams.testFullQuality = false);
		context.runOnClient(mc -> FilterSession.setApertureIndex(0));
		measure(context, t, "on, blur ON at f/1.4");
		context.runOnClient(mc -> {
			FilterSession.setDofIndex(0);
			FilterSession.setHistogramIndex(1);
			FilterSession.setMeterIndex(1);
		});
		measure(context, t, "on, blur off, histogram + meter ON");
		context.runOnClient(mc -> {
			FilterSession.setHistogramIndex(0);
			FilterSession.setMeterIndex(0);
			Lights.addAt(-1.5, 203.0, 7.5, 0.0f, 90.0f);
		});
		measure(context, t, "on, blur off, one light ON");
		context.runOnClient(mc -> FilterSession.resetAll());
		measure(context, t, "on, everything at its default");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		t.point(context, "Lights");
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		measure(context, t, "on, defaults, menu open on Lights with one light");
		t.shot(context, "p_4k_lights");
		t.point(context, "Camera");
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(5);
		t.shot(context, "p_4k_camera");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		t.shot(context, "p_4k_viewfinder");
		context.runOnClient(mc -> Lights.forget());
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(5);
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(10);
	}

	private static void measure(ClientGameTestContext context, PhotomodeClientTest t, String what) {
		context.waitTicks(70);
		int a = context.computeOnClient(mc -> com.itsthejimjam.photomode.Mc.fps());
		context.waitTicks(25);
		int b = context.computeOnClient(mc -> com.itsthejimjam.photomode.Mc.fps());
		t.note("fps at 3840x2160, " + what + ": " + a + " / " + b);
	}
}
