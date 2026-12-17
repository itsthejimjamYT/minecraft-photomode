package com.itsthejimjam.photomode;

import java.util.ArrayDeque;
import java.util.Deque;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.network.chat.Component;

import org.lwjgl.glfw.GLFW;
//? if >=1.21.9
import net.minecraft.client.input.KeyEvent;

/**
 * NAME THIS TAKE, as in the Zelda build (CameraUi.cpp DrawTakeName): asked in the game as soon as a recording is
 * stopped (James 2026-12-16). One that ended by itself (memory full, world left) is asked for on the Replay tab. Enter keeps the name, Esc the date and time.
 */
final class TakeNames {
	private TakeNames() {
	}

	private record New(String name, String world, double seconds) {
	}

	private static final Deque<New> WAITING = new ArrayDeque<>();
	private static final int MAX = 48;
	private static String typed = "";
	private static int asked;

	static void add(Takes.Take t) {
		WAITING.add(new New(t.name, t.world, t.seconds()));
	}

	/** The window is up: every key and click belongs to it. */
	static boolean open() {
		if (WAITING.isEmpty() || Timeline.busy()
				|| !SettingsPanelScreen.replayShowing() && !(Mc.screen() instanceof Ask)) {
			return false;
		}
		String w = SaveStates.world();
		WAITING.removeIf(n -> !n.world().equals(w));
		return !WAITING.isEmpty();
	}

	/** A recording was stopped by hand. */
	static void ask() {
		typed = "";
		if (!WAITING.isEmpty()) {
			McWorld.setScreen(new Ask());
		}
	}

	/** The window over the running game; a single-player world waits meanwhile. */
	private static final class Ask extends Screen {
		Ask() {
			super(Component.literal("Name this take"));
		}

		@Override
		public boolean isPauseScreen() {
			return true;
		}

		@Override
		//? if >=26.4 {
		/*public void extractBackground(GuiGraphicsExtractor gr) {
		*///?} else if >=26.1 {
		public void extractBackground(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
		//?} else if >=1.20.2 {
		/*public void renderBackground(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
		*///?} else if >=1.20 {
		/*public void renderBackground(GuiGraphicsExtractor gr) {
		*///?} else {
		/*public void renderBackground(com.mojang.blaze3d.vertex.PoseStack pose) {
		*///?}
			// the picture is not dimmed
		}

		@Override
		//? if >=26.4 {
		/*public void extractRenderState(GuiGraphicsExtractor gr) {
		*///?} else if >=26.1 {
		public void extractRenderState(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
		//?} else if >=1.20 {
		/*public void render(GuiGraphicsExtractor gr, int mouseX, int mouseY, float a) {
		*///?} else {
		/*public void render(com.mojang.blaze3d.vertex.PoseStack pose, int mouseX, int mouseY, float a) {
			GuiGraphicsExtractor gr = new GuiGraphicsExtractor(pose);
		*///?}
			Ui.begin(gr);
			try {
				TakeNames.draw(gr);
			} finally {
				Ui.end(gr);
			}
		}

		@Override
		//? if >=1.21.9 {
		public boolean charTyped(net.minecraft.client.input.CharacterEvent event) {
			type(event.codepoint());
		//?} else {
		/*public boolean charTyped(char c, int mods) {
			type(c);
		*///?}
			return true;
		}

		@Override
		//? if >=1.21.9 {
		public boolean keyPressed(net.minecraft.client.input.KeyEvent event) {
		//?} else {
		/*public boolean keyPressed(int k, int scan, int mods) {
			KeyEvent event = new KeyEvent(k, scan, mods);
		*///?}
			key(event);
			if (!TakeNames.open()) {
				McWorld.setScreen(null);
			}
			return true;
		}
	}

	static void type(int c) {
		if (typed.length() < MAX && (Character.isLetterOrDigit(c) || " -_().'!&".indexOf(c) >= 0)) {
			typed += Character.toString(c);
		}
	}

	static void key(KeyEvent e) {
		if (e.isEscape()) {
			next();
		} else if (Input.key(e) == GLFW.GLFW_KEY_BACKSPACE) {
			typed = typed.isEmpty() ? "" : typed.substring(0, typed.offsetByCodePoints(typed.length(), -1));
		} else if (e.isPaste()) {
			Minecraft.getInstance().keyboardHandler.getClipboard().codePoints().forEach(TakeNames::type);
		} else if (Input.key(e) == GLFW.GLFW_KEY_ENTER || Input.key(e) == GLFW.GLFW_KEY_KP_ENTER) {
			String n = typed.strip().replaceAll("[ .]+$", "");
			if (!n.isEmpty()) {
				Takes.rename(WAITING.peek().name(), n);
			}
			next();
		}
	}

	static void testSkip() {
		WAITING.clear();
		if (Mc.screen() instanceof Ask) {
			McWorld.setScreen(null);
		}
	}

	private static void next() {
		WAITING.poll();
		typed = "";
		asked = WAITING.isEmpty() ? 0 : asked + 1;
	}

	static void draw(GuiGraphicsExtractor gr) {
		if (!open()) {
			return;
		}
		New t = WAITING.peek();
		float f = Ui.FONT * 1.1f, small = Ui.FONT * 0.95f, big = Ui.FONT * 1.3f;
		String title = "NAME THIS TAKE" + (asked + WAITING.size() > 1 ? "  (" + (asked + 1) + " of " + (asked + WAITING.size()) + ")" : "");
		String field = typed + (System.currentTimeMillis() / 500 % 2 == 0 ? "_" : "");
		String hint = "Enter: save with this name    Esc: skip (named by date and time)";
		float w = Math.max(210, Math.max(Ui.textW(typed + "_", big) + 30, Ui.textW(hint, small) + 30)), h = 75;
		float x = (Ui.w() - w) / 2, y = (Ui.h() - h) / 2 - 20;
		Ui.fill(gr, x, y, x + w, y + h, 0xF2000000);
		Ui.frame(gr, x, y, x + w, y + h, Ui.px(), 0x33FFFFFF);
		Ui.fill(gr, x, y, x + w, y + 1.5f, 0xFFFFE24D);
		Ui.text(gr, title, x + 10, y + 9, f, 0xFFFFE24D, false);
		String info = Timeline.clock(t.seconds());
		Ui.text(gr, info, x + w - 10 - Ui.textW(info, f), y + 9, f, 0xFF9A9A9A, false);
		Ui.fill(gr, x + 10, y + 25, x + w - 10, y + 47, 0x26FFFFFF);
		Ui.text(gr, field, x + 15, y + 36 - big / 2 - 1, big, 0xFFFFFFFF, false);
		Ui.text(gr, hint, x + 10, y + h - 10 - small, small, 0xFF808080, false);
	}
}
