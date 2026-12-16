package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.Photomode;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SettingsPanelScreen;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/** The menu rebuilt to the Zelda layout: tabs, cells, shutter button, keys, all by real input. */
final class MenuSteps {
	private MenuSteps() {
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			Framing.setSizeIndex(0);   // Screen
		});
		context.waitTicks(20);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		if (!context.computeOnClient(mc -> SettingsPanelScreen.isOpen())) {
			t.note("menu: did not open on Tab");
			return;
		}
		for (String tab : new String[] {"Camera", "Recipes", "Shot", "Lights", "Display", "Advanced Settings"}) {
			if (t.point(context, tab)) {
				context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
				context.waitTicks(4);
				t.shot(context, "m_" + tab.toLowerCase().replace(' ', '_'));
			}
		}
		t.point(context, "Camera");
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);

		// Focal Length: wheel up twice = 50 -> 58 -> 65 mm
		if (t.point(context, "Focal Length")) {
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			context.getInput().scroll(1.0);
			context.waitTicks(2);
			t.note("menu: Focal Length after two wheel steps up: " + context.computeOnClient(mc -> FilterSession.focalLengthMm()) + " mm");
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_MIDDLE));
			context.waitTicks(2);
			t.note("menu: Focal Length after a middle click: " + context.computeOnClient(mc -> FilterSession.focalLengthMm()) + " mm");
		}
		// a 2-option cell flips on a left click
		if (t.point(context, "Realistic Exposure")) {
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(2);
			t.note("menu: Realistic Exposure after a click: " + context.computeOnClient(mc -> FilterSession.realisticIndex()));
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(2);
		}
		// Page Down = next tab
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_PAGE_DOWN));
		context.waitTicks(2);
		t.note("menu: tab after Page Down: " + context.computeOnClient(mc -> SettingsPanelScreen.testTabName()));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_PAGE_UP));
		context.waitTicks(2);

		// the shutter button takes a photo; the menu is not in it
		int before = context.computeOnClient(mc -> PhotoCapture.savedCount());
		t.point(context, "@shutter");
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		boolean saved = false;
		for (int i = 0; i < 300 && !saved; i++) {
			context.waitTicks(2);
			saved = context.computeOnClient(mc -> PhotoCapture.savedCount()) > before;
		}
		t.note("menu: shutter button saved a photo: " + saved);
		if (saved) {
			t.copyLast(context, "m_photo_with_menu_open.png");
		}
		context.waitTicks(10);

		// Clean View (H) hides the menu and shows it again
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_H));
		context.waitTicks(4);
		t.note("menu: Clean View on, menu open: " + context.computeOnClient(mc -> Photomode.cleanView() + ", " + SettingsPanelScreen.isOpen()));
		t.shot(context, "m_clean_view");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_H));
		context.waitTicks(4);
		t.note("menu: Clean View off, menu open again: " + context.computeOnClient(mc -> !Photomode.cleanView() + ", " + SettingsPanelScreen.isOpen()));

		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
		context.waitTicks(5);
		t.shot(context, "m_viewfinder");
	}
}
