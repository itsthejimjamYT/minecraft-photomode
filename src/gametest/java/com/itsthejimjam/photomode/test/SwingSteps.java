package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Takes;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.TimelineUi;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

import net.minecraft.client.Minecraft;
//? if >=1.21.2
import net.minecraft.client.renderer.entity.state.HumanoidRenderState;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.player.Player;

import org.lwjgl.glfw.GLFW;

/** PM_SWING=1: your own arm in a take while you mine (button held) and place blocks, against the live game. */
final class SwingSteps {
	private static String arm(Entity e) {
		if (!(e instanceof Player p)) {
			return "-";
		}
		// before 1.21.2 (no render state) the renderer gives the model getAttackAnim itself (a take's moment: TakeSwingMixin)
		//? if >=1.21.2 {
		var s = (HumanoidRenderState) LookSteps.extract(Minecraft.getInstance(), p, 0.5f);
		//? if >=26.3 {
		/*float a = s.swingAnimation;
		*///?} else
		float a = s.attackTime;
		//?} else
		/*float a = p.getAttackAnim(0.5f);*/
		return String.format(Locale.ROOT, "%.2f/%.2f", com.itsthejimjam.photomode.Swings.at(p), a);
	}

	private static String live(ClientGameTestContext context, int ticks) {
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < ticks; i++) {
			context.waitTick();
			String a = context.computeOnClient(mc -> arm(mc.player));
			b.append(' ').append(a);
		}
		return b.toString();
	}

	private static void click(ClientGameTestContext context, String button, String item) {
		double s = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		double[] at = context.computeOnClient(mc -> button != null ? TimelineUi.testButton(button) : TimelineUi.testItem(item));
		context.getInput().setCursorPos(at[0] * s, at[1] * s);
		context.waitTicks(2);
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(5);
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		for (String c : new String[] {"gamerule spawn_mobs false", "kill @e[type=!player]", "time set 1000", "gamemode survival @a",
				"fill -10 199 -10 10 199 20 minecraft:grass_block", "fill -10 200 -10 10 206 20 minecraft:air",
				"fill -1 200 2 1 202 2 minecraft:dirt", "tp @a 0.5 200 0.5 0 0", "item replace entity @a weapon.mainhand with minecraft:stone 64"}) {
			server.runCommand(c);
		}
		context.waitTicks(20);
		if (context.computeOnClient(mc -> FilterSession.isActive())) {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.McWorld.setScreen(null);
				FilterSession.exit();
			});
			context.waitTicks(5);
		}
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(5);
		context.getInput().holdMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.runOnClient(mc -> Takes.testCam = new double[] {-2.4, 201.4, 0.7, -90.0, 6.0});
		t.note("swing: live, mining (anim/drawn):" + live(context, 10));
		for (int i = 0; i < 4; i++) {
			t.shot(context, "swing_live_" + i);
			context.waitTick();
		}
		context.runOnClient(mc -> Takes.testCam = null);
		context.waitTicks(16);
		context.getInput().releaseMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(10);
		context.runOnClient(mc -> mc.player.setXRot(60.0f));
		context.waitTicks(5);
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_RIGHT));
		t.note("swing: live, placing:" + live(context, 10));
		t.note("swing: block placed " + context.computeOnClient(mc -> mc.player.getMainHandItem().getCount() < 64));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(20);
		t.note("names: stopped: " + context.computeOnClient(mc -> Takes.testNames()));
		String p0 = context.computeOnClient(mc -> mc.player.position() + " " + mc.level.getGameTime());
		context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W), 5);
		t.note("names: characters sent " + context.computeOnClient(TypeSteps::live));
		context.getInput().typeChars("jump: dig & place. ");
		context.waitTicks(3);
		t.shot(context, "names_ask");
		t.note("names: player and time stood still " + p0.equals(context.computeOnClient(mc -> mc.player.position() + " " + mc.level.getGameTime())));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ENTER));
		context.waitTicks(10);
		t.note("names: Enter: screen " + context.computeOnClient(mc -> Mc.screen()) + "; " + context.computeOnClient(mc -> Takes.testNames()));
		for (int i = 0; i < 3; i++) {   // more takes in the same run: named the same, skipped, ended by itself
			int k = i;
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
			context.waitTicks(25);
			if (k == 2) {
				context.runOnClient(mc -> Takes.testMemoryFull());
				context.waitTicks(110);
			} else {
				context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
				context.waitTicks(5);
				if (k == 0) {
					context.getInput().typeChars("Jump dig & place");
				}
				context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(k == 0 ? GLFW.GLFW_KEY_ENTER : GLFW.GLFW_KEY_ESCAPE));
			}
			context.waitTicks(10);
			t.note("names: take " + (k + 2) + ": screen " + context.computeOnClient(mc -> Mc.screen()) + "; " + context.computeOnClient(mc -> Takes.testNames()));
		}
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Replay"));
		context.waitTicks(5);
		t.note("names: Replay, the one that ended by itself: " + context.computeOnClient(mc -> Takes.testNames()));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ESCAPE));
		context.waitTicks(5);
		t.note("names: skipped: " + context.computeOnClient(mc -> Takes.testNames() + ", menu open " + SettingsPanelScreen.isOpen()));
		click(context, "takes", null);
		t.shot(context, "names_menu");
		click(context, null, "jump dig & place  ");
		t.note("names: picked: " + context.computeOnClient(mc -> Takes.testNames()));
		t.shot(context, "names_picked");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_Y));
		context.waitTicks(5);
		t.note("names: Y: playing " + context.computeOnClient(mc -> Timeline.playing));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_Y));
		context.waitTicks(5);
		t.note("names: Y again: playing " + context.computeOnClient(mc -> Timeline.playing));
		context.runOnClient(mc -> {
			FreeCam.start();
			FreeCam.goTo(-2.4, 201.4, 0.7, -90.0f, 6.0f, 0.0f);
			FilterSession.setApertureIndex(24);
			SettingsPanelScreen.testOpenTab("Replay");
			t.note("swing: shown " + Takes.show(Timeline.take()) + " " + Takes.describe());
		});
		context.waitTicks(10);
		for (int i = 0; i < 4; i++) {   // the same stretch played, not jumped to
			context.runOnClient(mc -> {
				Timeline.head = 0.3;
				Timeline.play(false);
			});
			context.waitTicks(8 + i);
			t.shot(context, "swing_play_" + i);
			context.runOnClient(mc -> Timeline.stop(false));
			context.waitTicks(2);
		}
		StringBuilder b = new StringBuilder();
		int shots = 0;
		for (int i = 0; i < 64; i++) {
			int k = i;
			context.runOnClient(mc -> {
				Timeline.scrub((k + 0.5) / 20.0, false);
				Takes.frame();
			});
			context.waitTick();
			String a = context.computeOnClient(mc -> {
				for (int n = 0; n < 200; n++) {
					if (Takes.testTrackKind(n) == null) {
						break;
					}
					if (Takes.testStandIn(n) instanceof Player p) {
						return arm(p);
					}
				}
				return "none";
			});
			b.append(' ').append(a);
			if (a.startsWith("0.33") && shots < 2) {
				t.shot(context, "swing_" + ++shots);
			}
		}
		t.note("swing: replay:" + b);
	}
}
