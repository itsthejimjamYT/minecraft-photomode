package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.InputConstants;

import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;

/**
 * Keys and mouse buttons as the mod knows them (GLFW's numbers: left button 0, right 1, middle 2; Shift 1, Ctrl 2,
 * Alt 4) from what the game hands over, which since 26.3 are SDL's.
 */
public final class Input {
	public static final InputConstants.Type KEYBOARD =
			//? if >=26.3 {
			/*InputConstants.Type.KEYBOARD;
			*///?} else
			InputConstants.Type.KEYSYM;

	private Input() {
	}

	public static int key(KeyEvent e) {
		//? if >=26.3 {
		/*return GLFW.fromSdl(e.key());
		*///?} else
		return e.key();
	}

	/** The game's number of a key. */
	public static int game(int key) {
		//? if >=26.3 {
		/*return GLFW.toSdl(key);
		*///?} else
		return key;
	}

	public static int mods(KeyEvent e) {
		int m = e.modifiers();
		//? if >=26.3 {
		/*return ((m & InputConstants.MOD_SHIFT) != 0 ? 1 : 0) | ((m & InputConstants.MOD_CONTROL) != 0 ? 2 : 0)
				| ((m & InputConstants.MOD_ALT) != 0 ? 4 : 0) | ((m & InputConstants.MOD_SUPER) != 0 ? 8 : 0);
		*///?} else
		return m;
	}

	public static int button(MouseButtonEvent e) {
		int b = e.button();
		//? if >=26.3 {
		/*return b == 1 ? 0 : b == 3 ? 1 : b == 2 ? 2 : b - 1;
		*///?} else
		return b;
	}

	/** The game's number of a mouse button. */
	public static int gameButton(int b) {
		//? if >=26.3 {
		/*return b == 0 ? 1 : b == 1 ? 3 : b == 2 ? 2 : b + 1;
		*///?} else
		return b;
	}
}
