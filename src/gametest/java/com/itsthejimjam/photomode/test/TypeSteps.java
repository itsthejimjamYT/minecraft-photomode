package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FreeCam;

import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;

import net.minecraft.client.Minecraft;

import org.lwjgl.glfw.GLFW;

/** PM_TYPE=1: the menu's search bars get typed characters (James 2026-12-22: nothing could be typed on 26.3). */
final class TypeSteps {
	private TypeSteps() {
	}

	private static boolean bad;

	/** Whether the system sends typed characters now. The test's typeChars skips this switch, so it is asked here. */
	static boolean live(Minecraft mc) {
		//? if >=26.3 {
		/*return org.lwjgl.sdl.SDLKeyboard.SDL_TextInputActive(mc.getWindow().handle());
		*///?} else
		return true;
	}

	private static void check(ClientGameTestContext context, PhotomodeClientTest t, String what, boolean want) {
		//? if <26.3
		if (!want) return;   // always sent there
		boolean is = context.computeOnClient(TypeSteps::live);
		bad |= is != want;
		t.note("type: " + what + ": characters sent " + is + (is == want ? "" : " WRONG"));
	}

	private static void type(ClientGameTestContext context, PhotomodeClientTest t, String what, String text) {
		context.waitTicks(3);
		check(context, t, what, true);
		if (context.computeOnClient(TypeSteps::live)) {
			context.getInput().typeChars(text);
		}
		context.waitTicks(3);
	}

	static void run(ClientGameTestContext context, PhotomodeClientTest t) {
		context.runOnClient(mc -> {
			FreeCam.start();
			SettingsPanelScreen.testOpenTab("Studio");
		});
		context.waitTicks(4);
		check(context, t, "menu open, nothing typed", false);
		for (int section : new int[] {2, 1}) {
			String what = section == 2 ? "Add Items search" : "Add Player";
			String text = section == 2 ? "sword" : "Notch";
			context.runOnClient(mc -> Studio.testTyping(section));
			type(context, t, what, text);
			String got = context.computeOnClient(mc -> Studio.testTyped(section));
			bad |= !got.equals(text);
			t.note("type: " + what + ": typed '" + text + "', shows '" + got + "'" + (got.equals(text) ? "" : " WRONG"));
			t.shot(context, "type_" + section);
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ESCAPE));
			context.waitTicks(3);
			check(context, t, what + " after Esc", false);
		}
		context.runOnClient(mc -> {
			Studio.addById("zombie");
			Studio.testPage(1);
		});
		context.waitTicks(4);
		context.runOnClient(mc -> SettingsPanelScreen.testOpenStudioList("RIGHT HAND", ""));
		context.waitTicks(3);
		int all = context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount());
		type(context, t, "RIGHT HAND list", "sword");
		int some = context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount());
		bad |= some >= all || some < 3;
		t.note("type: RIGHT HAND list: " + all + " rows, 'sword' leaves " + some + (some < all && some >= 3 ? "" : " WRONG"));
		// the menu closed with the list still open: the game's keys must not stay in typing mode
		context.runOnClient(mc -> SettingsPanelScreen.testClose());
		context.waitTicks(3);
		check(context, t, "menu closed", false);
		t.note("type: " + (bad ? "FAILED" : "ALL TYPING PASSES"));
	}
}
