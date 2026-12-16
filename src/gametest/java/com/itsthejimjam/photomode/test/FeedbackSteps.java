package com.itsthejimjam.photomode.test;

import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.HeldFrame;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.TimeWeather;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.TimelineUi;
import com.itsthejimjam.photomode.Ui;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/** PM_FB=1: James's 2026-12-16 feedback list, each fix by real input where the test window takes it. */
final class FeedbackSteps {
	private FeedbackSteps() {
	}

	private static double k(ClientGameTestContext context) {
		return context.computeOnClient(mc -> (double) Ui.toGui(1.0f) * mc.getWindow().getGuiScale());
	}

	private static double gs(ClientGameTestContext context) {
		return context.computeOnClient(mc -> mc.getWindow().getGuiScale());
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("fill -12 199 -4 12 199 40 minecraft:grass_block");
		world.getServer().runCommand("time set 1000");
		context.runOnClient(mc -> {
			Framing.setAspect("16:9");
			Framing.setSizeIndex(0);
			FilterSession.setApertureIndex(10);
			FreeCam.goTo(0.5, 201.5, -3.0, 0.0f, 10.0f, 0.0f);
		});
		context.waitTicks(20);

		// ---- 1 / 2: the PLAY button pauses; the zoom stays where the timeline had it
		context.runOnClient(mc -> {
			SettingsPanelScreen.testOpenTab("Replay");
			var cam = Timeline.of(0).get(0);
			var z = Timeline.addTrack(1);
			Timeline.head = 0;
			Timeline.addKey(cam);
			FilterSession.setFocalIndex(4);    // 24 mm
			Timeline.addKey(z);
			Timeline.head = 5;
			Timeline.addKey(z);
			FreeCam.goTo(2.5, 202.0, -1.0, -30.0f, 10.0f, 0.0f);
			Timeline.head = 8;
			Timeline.addKey(cam);
			FilterSession.setFocalIndex(12);   // 100 mm
			Timeline.addKey(z);
			FilterSession.setFocalIndex(12);   // the zoom set by hand: 100 mm
			Timeline.head = 0;
		});
		context.waitTicks(10);
		double[] play = context.computeOnClient(mc -> TimelineUi.testButton("play"));
		double s = gs(context);
		if (play == null) {
			t.note("fb replay: no PLAY button");
		} else {
			context.getInput().setCursorPos(play[0] * s, play[1] * s);
			context.waitTicks(2);
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(38);   // about 1.9 s
			t.note("fb replay: after a click on PLAY: playing " + context.computeOnClient(mc -> Timeline.playing)
					+ String.format(Locale.ROOT, ", head %.2f s", (double) context.<Double, RuntimeException>computeOnClient(mc -> Timeline.head)));
			context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
			t.note("fb replay: after a second click: " + context.computeOnClient(mc -> String.format(Locale.ROOT,
					"playing %s, head %.2f s, zoom %.1f mm (keyed there %.1f mm), button reads %s", Timeline.playing,
					Timeline.head, FilterSession.currentFocalMm(), Timeline.zoomAt(Timeline.head),
					Timeline.busy() ? "PAUSE" : "PLAY")));
			t.shot(context, "fb_replay_paused");
		}
		// ---- 4: zoom the strip out before any keys
		context.runOnClient(mc -> Timeline.clearAll());
		context.waitTicks(3);   // the strip gets shorter without rows: read the ruler after it was drawn again
		double[] ruler = context.computeOnClient(mc -> TimelineUi.testRuler());
		if (ruler != null) {
			// the wheel over the middle of the time ruler
			context.getInput().setCursorPos(ruler[0] * s, ruler[1] * s);
			context.waitTicks(2);
			for (int i = 0; i < 3; i++) {
				context.getInput().scroll(-1.0);
				context.waitTicks(2);
			}
		}
		t.note("fb replay: strip length with no keys after 3 wheel steps down over the ruler: "
				+ context.computeOnClient(mc -> Timeline.viewSpan()) + " s");
		t.shot(context, "fb_replay_zoomed");
		context.runOnClient(mc -> {
			Timeline.viewAll();
			Timeline.clearAll();
		});

		// ---- 9: HOLD TO UNFREEZE by a real held mouse button
		context.runOnClient(mc -> {
			SettingsPanelScreen.testOpenTab("Time / Weather");
			FreeCam.setWorldFrozen(true);
		});
		context.waitTicks(10);
		t.shot(context, "fb_time_tabs");
		double[] row = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#HOLD TO UNFREEZE"));
		if (row == null) {
			t.note("fb time: no HOLD TO UNFREEZE row");
		} else {
			long g0 = context.computeOnClient(mc -> mc.level.getGameTime());
			context.waitTicks(20);
			long g1 = context.computeOnClient(mc -> mc.level.getGameTime());
			context.getInput().setCursorPos((row[2] + Ui.toGui(14)) * s, row[1] * s);
			context.waitTicks(2);
			context.getInput().holdMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
			boolean frozenWhileHeld = context.computeOnClient(mc -> FreeCam.worldFrozen());
			context.waitTicks(20);
			long g2 = context.computeOnClient(mc -> mc.level.getGameTime());
			context.getInput().releaseMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(5);
			long g3 = context.computeOnClient(mc -> mc.level.getGameTime());
			context.waitTicks(20);
			long g4 = context.computeOnClient(mc -> mc.level.getGameTime());
			t.note(String.format(Locale.ROOT, "fb time: frozen, 20 ticks: +%d game ticks; held: frozen %s, +%d in 20 ticks; "
					+ "released: frozen %s, +%d in 20 ticks", g1 - g0, frozenWhileHeld, g2 - g1,
					context.computeOnClient(mc -> FreeCam.worldFrozen()), g4 - g3));
		}

		// ---- 13 / 15 / 14: Studio page (no IDLE ANIMATION, drop-down text fit), drag while editing joints, your own
		// character moved away from where the player stands
		context.runOnClient(mc -> {
			FreeCam.setWorldFrozen(false);
			SettingsPanelScreen.testOpenTab("Studio");
			Studio.addById("creeper");
		});
		context.waitTicks(30);
		int cr = context.computeOnClient(mc -> Studio.count() - 1);
		context.runOnClient(mc -> {
			Studio.testFaceActor(cr, 3.2);
			Studio.testShowHandles(0, "head", 1);
			Studio.testShowHandles(cr, "head", 1);
		});
		context.waitTicks(5);
		double[] before = context.computeOnClient(mc -> new double[] {Studio.get(cr).x, Studio.get(cr).z});
		float[] off = context.computeOnClient(mc -> Studio.testPointOffJoints(cr));
		if (off == null) {
			t.note("fb studio: no point on the creeper away from its joints");
		} else {
			double kk = k(context);
			context.getInput().setCursorPos(off[0] * kk, off[1] * kk);
			context.waitTicks(2);
			context.getInput().holdMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(2);
			for (int i = 1; i <= 5; i++) {
				context.getInput().setCursorPos((off[0] + 30 * i) * kk, off[1] * kk);
				context.waitTick();
			}
			context.getInput().releaseMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			context.waitTicks(3);
			double[] after = context.computeOnClient(mc -> new double[] {Studio.get(cr).x, Studio.get(cr).z});
			t.note(String.format(Locale.ROOT, "fb studio: a 150-unit drag on the creeper while editing joints moved it %.3f blocks",
					Math.hypot(after[0] - before[0], after[1] - before[1])));
		}
		t.shot(context, "fb_studio_page");
		// your own character moved 8 blocks forward, camera turned to it, the real player behind the camera
		context.runOnClient(mc -> {
			var me = Studio.get(0);
			me.z += 8.0;
			me.x += 3.0;
			Studio.testShowHandles(0, "head", 1);
		});
		context.waitTicks(3);
		context.runOnClient(mc -> {
			var me = Studio.get(0);
			FreeCam.goTo(me.x, me.y + 1.6, me.z - 3.0, 0.0f, 10.0f, 0.0f);   // looking +z: the player is 5+ blocks behind
		});
		context.waitTicks(10);
		t.note("fb studio: own character moved to " + context.computeOnClient(mc -> String.format(Locale.ROOT,
				"%.1f %.1f %.1f, player at %.1f %.1f %.1f", Studio.get(0).x, Studio.get(0).y, Studio.get(0).z,
				mc.player.getX(), mc.player.getY(), mc.player.getZ())));
		t.shot(context, "fb_own_moved");
		context.runOnClient(mc -> {
			var me = Studio.get(0);
			me.z -= 8.0;
			me.x -= 3.0;
		});

		// ---- 8: freeze time: two pictures of a creeper a second apart
		world.getServer().runCommand("summon minecraft:creeper 0.5 200 6.5 {NoAI:1b,Rotation:[180f,0f]}");
		world.getServer().runCommand("summon minecraft:zombie 2.5 200 6.5 {NoAI:0b,Rotation:[180f,0f]}");
		context.runOnClient(mc -> {
			Studio.clear();
			SettingsPanelScreen.testOpenTab("Camera");
			FreeCam.goTo(1.5, 201.4, 3.5, 0.0f, 10.0f, 0.0f);
		});
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));   // menu down
		context.waitTicks(40);
		context.runOnClient(mc -> FreeCam.setWorldFrozen(true));
		context.waitTicks(40);
		t.shot(context, "fb_frozen_a");
		context.waitTicks(20);
		t.shot(context, "fb_frozen_b");
		context.runOnClient(mc -> FreeCam.setWorldFrozen(false));
		context.waitTicks(10);

		// ---- 10: Photo Size list = resolutions, stops at the biggest
		t.note("fb size: list " + context.computeOnClient(mc -> String.join(" | ", Framing.sizeOptions()))
				+ ", label " + context.computeOnClient(mc -> Framing.sizeLabel()));
		context.runOnClient(mc -> {
			for (int i = 0; i < 6; i++) {
				Framing.stepSize(1);
			}
		});
		t.note("fb size: six steps up: index " + context.computeOnClient(mc -> Framing.getSizeIndex()) + " (max "
				+ context.computeOnClient(mc -> Framing.maxSizeIndex()) + "), label "
				+ context.computeOnClient(mc -> Framing.sizeLabel()) + ", summary "
				+ context.computeOnClient(mc -> SettingsPanelScreen.summaryLine()));

		// ---- 12: a 2x photo: the window keeps the live frame
		context.runOnClient(mc -> {
			HeldFrame.testShownFrames = 0;
			Framing.setSizeIndex(1);
		});
		t.photo(context, "fb_photo_2x");
		t.note("fb photo: window showed the kept frame " + context.computeOnClient(mc -> HeldFrame.testShownFrames)
				+ " frames at " + context.computeOnClient(mc -> HeldFrame.testSize) + "; window "
				+ context.computeOnClient(mc -> mc.getWindow().getScreenWidth() + "x" + mc.getWindow().getScreenHeight())
				+ "; " + context.computeOnClient(mc -> PhotoCapture.lastNote()));
		context.runOnClient(mc -> Framing.setSizeIndex(0));

		// ---- 11: double exposure: the first shot shows over the view before the second
		context.runOnClient(mc -> {
			PhotoCapture.doubleBalance = 4;
			PhotoCapture.toggleDouble();
			FreeCam.goTo(1.5, 202.5, 2.0, 0.0f, 30.0f, 0.0f);
		});
		context.waitTicks(40);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_F8));
		for (int i = 0; i < 300 && !"Second shot".equals(context.computeOnClient(mc -> PhotoCapture.doubleLabel())); i++) {
			context.waitTicks(2);
		}
		context.runOnClient(mc -> FreeCam.goTo(1.5, 201.2, 1.0, 25.0f, 0.0f, 0.0f));
		context.waitTicks(20);
		t.note("fb double: " + context.computeOnClient(mc -> PhotoCapture.doubleLabel()) + ", first shot shown: "
				+ context.computeOnClient(mc -> com.itsthejimjam.photomode.DoubleGhost.shown()));
		t.shot(context, "fb_double_preview");
		t.photo(context, "fb_double_result");
		t.note("fb double: after the second: shown " + context.computeOnClient(mc -> com.itsthejimjam.photomode.DoubleGhost.shown()));
	}
}
