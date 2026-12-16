package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.InputConstants;

//? if >=1.21.9 {
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
//?}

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

	/** The game window's GLFW handle. */
	public static long window() {
		//? if >=1.21.2 {
		return net.minecraft.client.Minecraft.getInstance().getWindow().handle();
		//?} else
		/*return net.minecraft.client.Minecraft.getInstance().getWindow().getWindow();*/
	}

	/** The key mapping is bound to the key of this event. */
	public static boolean matches(net.minecraft.client.KeyMapping map, KeyEvent e) {
		//? if >=1.21.9 {
		return map.matches(e);
		//?} else
		/*return map.matches(e.key(), e.scancode());*/
	}
}
//? if <1.21.9 {
/*
/^ Before 1.21.9 the game hands keys, mouse buttons and typed characters over as plain numbers: these stand in for the
   game's own event records of later versions (same names, same answers), so the mod's code reads the same. ^/
interface InputWithModifiers {
	int input();

	int modifiers();

	default boolean isSelection() {
		return input() == 257 || input() == 32 || input() == 335;
	}

	default boolean isConfirmation() {
		return input() == 257 || input() == 335;
	}

	default boolean isEscape() {
		return input() == 256;
	}

	default boolean isLeft() {
		return input() == 263;
	}

	default boolean isRight() {
		return input() == 262;
	}

	default boolean isUp() {
		return input() == 265;
	}

	default boolean isDown() {
		return input() == 264;
	}

	default boolean isCycleFocus() {
		return input() == 258;
	}

	default int getDigit() {
		int d = input() - 48;
		return d >= 0 && d <= 9 ? d : -1;
	}

	default boolean hasAltDown() {
		return (modifiers() & 4) != 0;
	}

	default boolean hasShiftDown() {
		return (modifiers() & 1) != 0;
	}

	default boolean hasControlDown() {
		return (modifiers() & 2) != 0;
	}

	default boolean hasControlDownWithQuirk() {
		return (modifiers() & (net.minecraft.client.Minecraft.ON_OSX ? 8 : 2)) != 0;
	}

	default boolean isSelectAll() {
		return input() == 65 && hasControlDownWithQuirk() && !hasShiftDown() && !hasAltDown();
	}

	default boolean isCopy() {
		return input() == 67 && hasControlDownWithQuirk() && !hasShiftDown() && !hasAltDown();
	}

	default boolean isPaste() {
		return input() == 86 && hasControlDownWithQuirk() && !hasShiftDown() && !hasAltDown();
	}

	default boolean isCut() {
		return input() == 88 && hasControlDownWithQuirk() && !hasShiftDown() && !hasAltDown();
	}
}

record KeyEvent(int key, int scancode, int modifiers) implements InputWithModifiers {
	@Override
	public int input() {
		return key;
	}
}

record MouseButtonInfo(int button, int modifiers) implements InputWithModifiers {
	@Override
	public int input() {
		return button;
	}
}

record MouseButtonEvent(double x, double y, MouseButtonInfo buttonInfo) implements InputWithModifiers {
	@Override
	public int input() {
		return buttonInfo.button();
	}

	public int button() {
		return buttonInfo.button();
	}

	@Override
	public int modifiers() {
		return buttonInfo.modifiers();
	}
}

record CharacterEvent(int codepoint) {
	public String codepointAsString() {
		return Character.toString(codepoint);
	}
}
*///?}
