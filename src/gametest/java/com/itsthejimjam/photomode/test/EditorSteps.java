package com.itsthejimjam.photomode.test;

import java.io.File;

import com.itsthejimjam.photomode.Editor;
import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.Keys;
import com.itsthejimjam.photomode.SettingsPanelScreen;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/** The Editor tab, the Recipes tab's effect rows and the KEYS window. */
final class EditorSteps {
	private EditorSteps() {
	}

	private static void click(ClientGameTestContext context) {
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			Framing.setSizeIndex(0);
			Framing.setAspect("3:2");
		});
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> SettingsPanelScreen.isOpen())) {
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
			context.waitTicks(5);
		}
		if (!t.point(context, "Editor")) {
			t.note("editor: no Editor tab");
			return;
		}
		click(context);
		t.shot(context, "ed0_plain");

		// the whole photo: +1 EV, warmer, more saturation, a curve point
		context.runOnClient(mc -> {
			Editor.testSet(0, Editor.EXPOSURE, 40);
			Editor.testSet(0, Editor.TEMP, 50);
			Editor.testSet(0, Editor.SATURATION, 60);
			Editor.testCurve(0.25f, 0.15f);
		});
		context.waitTicks(4);
		t.shot(context, "ed1_basic");
		// a point on the left edge is the curve's start: lifted to 0.2 it must not bend down next to it
		context.runOnClient(mc -> Editor.testCurve(0.0f, 0.2f));
		context.waitTicks(4);
		t.shot(context, "ed1b_corner");

		// a row by the real mouse: a click in the middle of the Contrast slider
		if (t.point(context, "#Basic/Contrast")) {
			click(context);
			t.note("editor: " + context.computeOnClient(mc -> Editor.describe()));
		} else {
			t.note("editor: the Contrast row was not found");
		}
		// the middle mouse button on a slider puts it back to its default (Saturation was set to +60 above)
		if (t.point(context, "#Basic/Saturation")) {
			t.note("editor: before the middle click: " + context.computeOnClient(mc -> Editor.describe()));
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_MIDDLE));
			context.waitTicks(3);
			t.note("editor: after the middle click: " + context.computeOnClient(mc -> Editor.describe()));
		}

		// masks: the + button and its menu by the mouse, then a darker radial and a grey linear gradient
		context.runOnClient(mc -> Editor.resetAll());
		context.waitTicks(2);
		context.runOnClient(mc -> {
			Editor.addMask(0);
			Editor.testSet(1, Editor.EXPOSURE, -80);
			Editor.addMask(1);
			Editor.testSet(2, Editor.SATURATION, -100);
			Editor.testPick(1);
		});
		context.waitTicks(4);
		t.shot(context, "ed2_masks");
		t.note("editor: after two masks: " + context.computeOnClient(mc -> Editor.describe()));
		t.photo(context, "ed2_masks_photo");

		// the Recipes tab's effects
		context.runOnClient(mc -> {
			Editor.resetAll();
			Editor.setVignette(100);
			Editor.setBloom(true);
			Editor.setEffect(0, 100);
			Editor.setCa(true);
			Editor.setEffect(3, 100);
			Editor.setFull(Editor.GRAIN, 100);
			Editor.setFull(Editor.GRAIN_SIZE, 5);
		});
		if (t.point(context, "Recipes")) {
			click(context);
		}
		context.waitTicks(4);
		t.shot(context, "ed3_effects");
		context.runOnClient(mc -> {
			Editor.resetAll();
			Editor.setTweak(2, 5);
			Editor.setTweak(3, 5);
		});
		context.waitTicks(4);
		t.shot(context, "ed4_tweaks");
		if (t.point(context, "Highlights")) {
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			t.note("editor: Highlights after one wheel step up: " + context.computeOnClient(mc -> Editor.tweak(0)));
		}

		// a recipe file: written, everything reset, read back
		String same = context.computeOnClient(mc -> {
			Editor.addMask(3);
			Editor.testSet(0, Editor.CONTRAST, 33);
			String before = Editor.write(false);
			File f = new File(mc.gameDirectory, "pmtest_look.pmrecipe");
			boolean saved = Editor.saveTo(f);
			Editor.resetAll();
			String msg = Editor.loadFrom(f);
			return "saved " + saved + ", '" + msg + "', same after reading back: " + before.equals(Editor.write(false));
		});
		t.note("editor: recipe file " + same);
		context.runOnClient(mc -> Editor.resetAll());

		// KEYS: the bar button opens the window; a hotkey is changed and put back
		if (t.point(context, "@bar:KEYS")) {
			click(context);
			t.shot(context, "ed5_keys");
			t.note("keys: window open after the KEYS button: " + context.computeOnClient(mc -> Keys.isOpen()));
			context.runOnClient(mc -> Keys.testBind("shoot", GLFW.GLFW_KEY_F9, Keys.CTRL));
			t.note("keys: after binding Shoot to Ctrl+F9: " + context.computeOnClient(mc -> Keys.describe()));
			context.runOnClient(mc -> Keys.testBind("shoot", -1, 0));
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ESCAPE));
			context.waitTicks(3);
			t.note("keys: window open after Esc: " + context.computeOnClient(mc -> Keys.isOpen()) + ", menu still open: "
					+ context.computeOnClient(mc -> SettingsPanelScreen.isOpen()));
		} else {
			t.note("keys: no KEYS button");
		}
		if (t.point(context, "Camera")) {
			click(context);
		}
	}
}
