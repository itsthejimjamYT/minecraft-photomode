package com.itsthejimjam.photomode;

import net.minecraft.client.Minecraft;

/**
 * Minecraft 26.3 and later (SDL) send typed characters only while something has asked for text input. The game's own text
 * boxes do that by themselves; the menu's search bars and names are drawn by the mod and have to ask here.
 */
final class TextInput {
	private TextInput() {
	}

	//? if >=26.3 {
	/*private static final Object OWNER = new Object();
	private static boolean on;

	static void tick(Minecraft mc) {
		boolean want = SettingsPanelScreen.typingText() || TakeNames.open();
		if (want) {
			mc.textInputManager().startTextInput(OWNER);   // asked every tick: a new screen switches it off
		} else if (on) {
			mc.textInputManager().stopTextInput(OWNER);   // only if it is still ours
		}
		on = want;
	}
	*///?} else {
	static void tick(Minecraft mc) {
	}
	//?}
}
