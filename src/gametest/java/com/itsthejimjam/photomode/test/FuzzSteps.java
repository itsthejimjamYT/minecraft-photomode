package com.itsthejimjam.photomode.test;

import java.util.Random;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Input;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Timeline;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

import org.lwjgl.glfw.GLFW;

/** PM_HUNTFUZZ=1, PM_SEED=n: random clicks, drags, wheel and keys all over photo mode; now and then closed and checked. */
final class FuzzSteps {
	private FuzzSteps() {
	}

	private static final String[] TABS = {"Camera", "Recipes", "Shot", "Lights", "Editor", "Save Scene", "Replay", "Display",
			"Studio", "Time / Weather", "Advanced Settings"};
	private static final int[] KEYS = {GLFW.GLFW_KEY_W, GLFW.GLFW_KEY_A, GLFW.GLFW_KEY_S, GLFW.GLFW_KEY_D, GLFW.GLFW_KEY_E, GLFW.GLFW_KEY_Q,
			GLFW.GLFW_KEY_Z, GLFW.GLFW_KEY_C, GLFW.GLFW_KEY_X, GLFW.GLFW_KEY_F, GLFW.GLFW_KEY_L, GLFW.GLFW_KEY_K, GLFW.GLFW_KEY_B,
			GLFW.GLFW_KEY_G, GLFW.GLFW_KEY_R, GLFW.GLFW_KEY_H, GLFW.GLFW_KEY_I, GLFW.GLFW_KEY_O, GLFW.GLFW_KEY_Y, GLFW.GLFW_KEY_J,
			GLFW.GLFW_KEY_F4, GLFW.GLFW_KEY_F6, GLFW.GLFW_KEY_F8, GLFW.GLFW_KEY_TAB, GLFW.GLFW_KEY_DELETE, GLFW.GLFW_KEY_ESCAPE,
			GLFW.GLFW_KEY_ENTER, GLFW.GLFW_KEY_BACKSPACE, GLFW.GLFW_KEY_SPACE, 263, GLFW.GLFW_KEY_RIGHT,
			265, 264, GLFW.GLFW_KEY_PAGE_UP, GLFW.GLFW_KEY_PAGE_DOWN, GLFW.GLFW_KEY_HOME,
			GLFW.GLFW_KEY_END, 49, GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_5, GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_PERIOD};

	static void run(ClientGameTestContext c, TestServerContext server, PhotomodeClientTest t) {
		String s0 = System.getenv("PM_SEED");
		long seed = s0 == null ? 1 : Long.parseLong(s0);
		Random r = new Random(seed);
		com.itsthejimjam.photomode.Dialogs.testOff = true;
		t.note("FUZZ seed " + seed);
		var in = c.getInput();
		int n = 0;
		long end = System.currentTimeMillis() + 65_000L, check = System.currentTimeMillis() + 30_000L;
		while (System.currentTimeMillis() < end) {
			if (System.currentTimeMillis() > check) {
				after(c, t, n);
				check = System.currentTimeMillis() + 30_000L;
			}
			c.runOnClient(mc -> {
				if (!FilterSession.isActive()) {
					FilterSession.enter();
				}
			});
			if (r.nextInt(12) == 0 || !c.computeOnClient(mc -> SettingsPanelScreen.isOpen())) {
				String tab = TABS[r.nextInt(TABS.length)];
				log(t, n, "tab " + tab);
				c.runOnClient(mc -> SettingsPanelScreen.testOpenTab(tab));
				c.waitTicks(1);
			}
			int what = r.nextInt(10);
			boolean ctrl = r.nextInt(12) == 0, shift = r.nextInt(8) == 0;
			if (what < 8) {
				double[] p = place(c, r);
				in.setCursorPos(p[0], p[1]);
				c.waitTicks(1);
				if (shift) {
					in.holdShift();
				} else if (ctrl) {
					in.holdControl();
				}
				String mod = shift ? "Shift+" : ctrl ? "Ctrl+" : "";
				String at = (int) p[0] + "," + (int) p[1];
				if (what < 5) {
					int b = r.nextInt(8) == 0 ? r.nextInt(2) + 1 : 0;
					log(t, n, mod + "click " + b + " at " + at);
					in.pressMouse(Input.gameButton(b));
				} else if (what < 7) {
					double[] q = place(c, r);
					log(t, n, mod + "drag " + at + " to " + (int) q[0] + "," + (int) q[1]);
					in.holdMouse(Input.gameButton(0));
					c.waitTicks(1);
					in.setCursorPos((p[0] + q[0]) / 2, (p[1] + q[1]) / 2);
					c.waitTicks(1);
					if (r.nextInt(6) == 0) {
						int k = KEYS[r.nextInt(KEYS.length)];
						log(t, n, "key " + k + " while dragging");
						in.pressKey(Input.game(k));
					}
					in.setCursorPos(q[0], q[1]);
					c.waitTicks(1);
					in.releaseMouse(Input.gameButton(0));
				} else {
					int w = r.nextBoolean() ? 1 : -1;
					log(t, n, mod + "wheel " + w + " at " + at);
					in.scroll(w);
				}
				if (shift) {
					in.releaseShift();
				} else if (ctrl) {
					in.releaseControl();
				}
			} else {
				int k = KEYS[r.nextInt(KEYS.length)];
				log(t, n, "key " + k);
				in.pressKey(Input.game(k));
			}
			c.waitTicks(1);
			// anything of the game's own that opened (pause menu ...) is closed at once: nothing there is clicked
			c.runOnClient(mc -> {
				var s = com.itsthejimjam.photomode.Mc.screen();
				if (s != null && !s.getClass().getName().startsWith("com.itsthejimjam.photomode")) {
					com.itsthejimjam.photomode.McWorld.setScreen(null);
				}
			});
			n++;
		}
		after(c, t, n);
		c.runOnClient(mc -> {   // it rebinds keys on the KEYS page too: the tests after it press the usual ones
			for (var k : mc.options.keyMappings) {
				if (k.getName().startsWith("key.photomode.")) {
					k.setKey(k.getDefaultKey());
				}
			}
			net.minecraft.client.KeyMapping.resetMapping();
			mc.options.save();
			new java.io.File(mc.gameDirectory, "config/photomode_keys.properties").delete();
		});
		t.note("FUZZ DONE after " + n + " actions, seed " + seed);
	}

	private static double[] place(ClientGameTestContext c, Random r) {
		double[] wh = c.computeOnClient(mc -> new double[] {mc.getWindow().getScreenWidth(), mc.getWindow().getScreenHeight()});
		int where = r.nextInt(10);
		double x = r.nextDouble(), y = r.nextDouble();
		if (where < 4) {            // the strip and the tab bar (Replay: the timeline)
			y = 0.72 + 0.28 * y;
		} else if (where < 8) {     // the side windows
			x = 0.68 + 0.31 * x;
			y = 0.05 + 0.8 * y;
		}
		return new double[] {x * (wh[0] - 1), y * (wh[1] - 1)};
	}

	private static void log(PhotomodeClientTest t, int n, String s) {
		t.quiet(n + " " + s);
	}

	/** Photo mode closed: is the game as it was? */
	private static void after(ClientGameTestContext c, PhotomodeClientTest t, int n) {
		for (int i = 0; i < 300 && c.computeOnClient(mc -> PhotoCapture.wantsBigFrame() || Timeline.exporting()); i++) {
			c.waitTicks(1);
		}
		c.runOnClient(mc -> {
			if (com.itsthejimjam.photomode.Mc.screen() != null) {
				com.itsthejimjam.photomode.McWorld.setScreen(null);
			}
			if (FilterSession.isActive()) {
				FilterSession.exit();
			}
		});
		c.waitTicks(30);
		String bad = c.computeOnClient(mc -> {
			StringBuilder b = new StringBuilder();
			var sv = mc.getSingleplayerServer();
			if (sv.tickRateManager().isFrozen()) {
				b.append(" WORLD FROZEN;");
			}
			if (Math.abs(sv.tickRateManager().tickrate() - 20.0f) > 0.01f) {
				b.append(" SPEED ").append(sv.tickRateManager().tickrate()).append(';');
			}
			if (mc.level.tickRateManager().isFrozen() || Math.abs(mc.level.tickRateManager().tickrate() - 20.0f) > 0.01f) {
				b.append(" CLIENT FROZEN OR SLOW;");
			}
			int left = 0;
			for (var e : mc.level.entitiesForRendering()) {
				if (e.getId() < 0) {
					left++;
				}
			}
			if (left > 0) {
				b.append(" LEFT-OVER CHARACTERS ").append(left).append(';');
			}
			if (Math.abs(sv.overworld().getRainLevel(1.0f) - mc.level.getRainLevel(1.0f)) > 0.05f) {
				b.append(" RAIN shown ").append(mc.level.getRainLevel(1.0f)).append(" real ").append(sv.overworld().getRainLevel(1.0f)).append(';');
			}
			if (com.itsthejimjam.photomode.VideoRecorder.recording()) {
				b.append(" STILL RECORDING VIDEO;");
			}
			if (FreeCam.floating()) {
				b.append(" STILL FLOATING;");
			}
			return b.toString();
		});
		t.note("FUZZ check after " + n + " actions:" + (bad.isEmpty() ? " all as before" : " BAD" + bad));
	}
}
