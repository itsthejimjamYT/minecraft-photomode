package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Takes;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.TimelineUi;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.EntityType;

import org.lwjgl.glfw.GLFW;

/** PM_TAKE=1: gameplay takes, timeline speed / play length, Focus on and rack focus (James 2026-12-16). */
final class TakeSteps {
	private TakeSteps() {
	}

	private static double[] live(ClientGameTestContext context, String kind) {
		return context.computeOnClient(mc -> {
			for (var e : mc.level.entitiesForRendering()) {
				if (e.getId() > 0 && EntityType.getKey(e.getType()).getPath().equals(kind)) {
					return new double[] {e.getX(), e.getY(), e.getZ()};
				}
			}
			return null;
		});
	}

	private static String at(double[] p) {
		return p == null ? "none" : String.format(Locale.ROOT, "%.2f %.2f %.2f", p[0], p[1], p[2]);
	}

	private static String block(ClientGameTestContext context, int x, int y, int z) {
		return context.computeOnClient(mc -> mc.level.getBlockState(new BlockPos(x, y, z)).getBlock().getName().getString());
	}

	private static void head(ClientGameTestContext context, double t) {
		context.runOnClient(mc -> Timeline.scrub(t, false));
		context.waitTicks(5);
	}

	/** An hour-long take (this one over and over): file, scrubbing, a timelapse, the strip's zoom, a typed length. */
	private static void hour(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t, double s) {
		String was = context.computeOnClient(mc -> Timeline.serialize());
		t.note("hour: " + context.computeOnClient(mc -> {
			Timeline.tracks.forEach(k -> k.keys.clear());
			try {
				return Takes.testLong(3600, mc.level.registryAccess());
			} catch (Exception e) {
				return "FAILED " + e;
			}
		}));
		context.runOnClient(mc -> {   // a camera move over the whole hour
			FreeCam.goTo(-5.5, 203.5, -4.0, -25.0f, 18.0f, 0.0f);
			Timeline.head = 0;
			Timeline.testCameraKey();
			FreeCam.goTo(5.5, 206.5, -4.0, 15.0f, 25.0f, 0.0f);
			Timeline.head = 3600;
			Timeline.testCameraKey();
		});
		context.waitTicks(10);
		t.note("hour: shown: " + context.computeOnClient(mc -> Takes.describe()));
		for (double h : new double[] {3590, 5, 1800}) {
			t.note(String.format(Locale.ROOT, "hour: jump to %s took %d ms, %s", Timeline.clock(h), context.<Long, RuntimeException>computeOnClient(mc -> {
				Timeline.scrub(h, false);
				long a = System.nanoTime();
				Takes.frame();
				return (System.nanoTime() - a) / 1000000;
			}), context.computeOnClient(mc -> Takes.describe().replaceAll("events.*at tick", "at tick"))));
			context.waitTicks(3);
		}
		t.shot(context, "hour_all");
		// the wheel over the ruler: closer, then Shift + wheel along
		double[] ruler = context.computeOnClient(mc -> TimelineUi.testRuler());
		context.getInput().setCursorPos(ruler[0] * s, ruler[1] * s);
		context.waitTicks(2);
		for (int i = 0; i < 7; i++) {
			context.getInput().scroll(1);
			context.waitTicks(1);
		}
		t.note(String.format(Locale.ROOT, "hour: 7 wheel steps closer: %.1f s shown from %.1f s", context.<Double, RuntimeException>computeOnClient(mc -> Timeline.viewSpan()),
				context.<Double, RuntimeException>computeOnClient(mc -> Timeline.viewStart())));
		context.waitTicks(2);
		t.shot(context, "hour_close");
		double[] row = context.computeOnClient(mc -> TimelineUi.testLane(Timeline.of(0).get(0), Timeline.viewStart() + 1));
		context.getInput().setCursorPos(row[0] * s, row[1] * s);
		context.waitTicks(2);
		context.getInput().scroll(-1);
		context.waitTicks(2);
		t.note(String.format(Locale.ROOT, "hour: wheel over the tracks: from %.1f s", context.<Double, RuntimeException>computeOnClient(mc -> Timeline.viewStart())));
		// a speed key at 0 s with a length typed: 20:00
		context.runOnClient(mc -> {
			Timeline.head = 0;
			Timeline.addTrack(Timeline.SPEED);
		});
		context.waitTicks(2);
		double[] speed = context.computeOnClient(mc -> TimelineUi.testPlus(Timeline.of(Timeline.SPEED).get(0)));
		context.getInput().setCursorPos(speed[0] * s, speed[1] * s);
		context.waitTicks(2);
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(2);
		double[] item = context.computeOnClient(mc -> TimelineUi.testItem("Type a length"));
		context.getInput().setCursorPos(item[0] * s, item[1] * s);
		context.waitTicks(2);
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(2);
		for (int k : new int[] {GLFW.GLFW_KEY_2, GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_SEMICOLON, GLFW.GLFW_KEY_0, GLFW.GLFW_KEY_0}) {
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(k));
			context.waitTicks(1);
		}
		t.shot(context, "hour_typing");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ENTER));
		context.waitTicks(2);
		t.note("hour: typed 20:00: " + context.computeOnClient(mc -> Timeline.num2(Timeline.rate()) + "x, plays in " + Timeline.clock(Timeline.playSeconds())));
		// the whole hour in 20 minutes, 1 minute, 10 seconds
		world.getServer().runOnServer(sv -> sv.tickRateManager().setTickRate(100.0f));   // see "export in 3 s" below
		for (double len : new double[] {1200, 60, 10}) {
			context.runOnClient(mc -> {
				Timeline.testSpeed(1, len);
				Timeline.head = 0;
				Timeline.play(false);
			});
			context.waitTicks(5);
			context.runOnClient(mc -> {
				Takes.testFrames = 0;
				Takes.testLongest = 0;
				Takes.testLast = System.nanoTime();
			});
			double[] a = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			context.waitTicks(40);
			double[] b = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			t.note(String.format(Locale.ROOT, "hour: in %s: %.1f timeline seconds a second (wanted %.1f), %s", Timeline.clock(len), (b[1] - a[1]) / (b[0] - a[0]),
					context.<Double, RuntimeException>computeOnClient(mc -> Timeline.rate()), context.computeOnClient(mc -> Takes.testFrames + " frames in "
							+ Math.round((b[0] - a[0]) * 100) / 100.0 + " s, longest " + Takes.testLongest / 1000000 + " ms, strip from " + Timeline.clock(Timeline.viewStart()))));
			context.runOnClient(mc -> {
				if (Timeline.playing) {
					Timeline.stop(false);
				}
			});
		}
		context.runOnClient(mc -> {
			t.note("hour: file deleted, memory for the game " + Runtime.getRuntime().maxMemory() / 1000000 + " MB");
			Timeline.parse(was);
			new java.io.File(mc.gameDirectory, "photomode/takes/long test.pmtake").delete();
		});
		world.getServer().runOnServer(sv -> sv.tickRateManager().setTickRate(20.0f));
		context.waitTicks(5);
		t.note("hour: the short take again: " + context.computeOnClient(mc -> Takes.describe()));
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("gamerule spawn_mobs false");
		world.getServer().runCommand("kill @e[type=!player]");
		world.getServer().runCommand("fill -12 199 -12 12 199 40 minecraft:grass_block");
		world.getServer().runCommand("fill -12 200 -12 12 206 40 minecraft:air");
		world.getServer().runCommand("time set 1000");
		world.getServer().runCommand("gamemode survival @a");
		world.getServer().runCommand("tp @a 0.5 200 0.5 0 0");
		world.getServer().runCommand("setblock 3 200 8 minecraft:chest");
		context.waitTicks(10);
		if (context.computeOnClient(mc -> FilterSession.isActive())) {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.McWorld.setScreen(null);
				FilterSession.exit();
			});
			context.waitTicks(5);
		}

		// ---- recording with the key, in the game
		context.runOnClient(mc -> Takes.testAutosaveTicks = 40);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(2);
		t.note("take: J in the game: recording " + context.computeOnClient(mc -> Takes.recording()) + ", photo mode "
				+ context.computeOnClient(mc -> FilterSession.isActive()));
		world.getServer().runCommand("summon minecraft:zombie 5.5 200 9.5 {equipment:{head:{id:\"minecraft:iron_helmet\",count:1}}}");
		world.getServer().runCommand("summon minecraft:chicken -3.5 203 7.5");
		List<double[]> zombie = new ArrayList<>(), me = new ArrayList<>();
		List<Double> when = new ArrayList<>();
		for (int i = 0; i < 12; i++) {
			if (i == 2) {
				context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W));
			}
			if (i == 3) {
				world.getServer().runCommand("setblock -2 200 6 minecraft:gold_block");
			}
			if (i == 4) {
				context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_W));
				world.getServer().runCommand("item replace entity @a weapon.mainhand with minecraft:diamond_sword");
			}
			if (i == 5) {
				world.getServer().runCommand("summon minecraft:tnt 8.5 200 14.5 {fuse:15}");
			}
			if (i == 7) {
				world.getServer().runCommand("setblock -2 200 6 minecraft:air destroy");
				context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
			}
			if (i == 9) {
				world.getServer().runCommand("kill @e[type=zombie]");
			}
			if (i == 6) {
				t.shot(context, "take_recording");
			}
			context.waitTicks(10);
			zombie.add(live(context, "zombie"));
			me.add(context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ()}));
			when.add(context.computeOnClient(mc -> Takes.recordedSeconds()));
		}
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(20);
		t.note("take: after J: " + context.computeOnClient(mc -> Takes.testNames()));
		context.runOnClient(mc -> Takes.testPickLast());
		t.note("take: J again: recording " + context.computeOnClient(mc -> Takes.recording()) + "; " + context.computeOnClient(mc -> Takes.describe()));
		t.note("take: saved on the way " + Takes.testAutosaves + " times");
		t.note("take: from its file: " + context.computeOnClient(mc -> Takes.testReload()));
		String hole = block(context, 8, 199, 14);
		double[] liveMe = me.get(me.size() - 1);

		// ---- on the Replay tab
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		context.runOnClient(mc -> {
			Framing.setAspect("16:9");
			Framing.setSizeIndex(0);
			FilterSession.setApertureIndex(10);
			FreeCam.start();
			FreeCam.goTo(-5.5, 203.5, -4.0, -25.0f, 18.0f, 0.0f);
			SettingsPanelScreen.testOpenTab("Replay");
		});
		context.waitTicks(10);
		t.note("take: Replay tab: " + context.computeOnClient(mc -> Takes.describe()));
		for (int i = 0; i < when.size(); i++) {
			// the note was taken at the end of the tick before 'when'
			double at = Math.max(0, when.get(i) - 0.05);
			head(context, at);
			double[] z = context.computeOnClient(mc -> Takes.testGhost("zombie")), p = context.computeOnClient(mc -> Takes.testGhost("player"));
			t.note(String.format(Locale.ROOT, "take: at %.2f s zombie %s (was %s), you %s (was %s), block %s, ground at the TNT %s", at, at(z),
					at(zombie.get(i)), at(p), at(me.get(i)), block(context, -2, 200, 6), block(context, 8, 199, 14)));
			if (i == 1 || i == 4 || i == 7 || i == 9 || i == 11) {
				t.shot(context, "take_" + i);
			}
		}
		head(context, 0);
		t.note("take: back at 0 s: block " + block(context, -2, 200, 6) + ", ground at the TNT " + block(context, 8, 199, 14) + " (now "
				+ hole + " in the live world)");

		// ---- play it: 1x, 4x, in 3 s
		for (double[] sp : new double[][] {{1, 0}, {4, 0}, {0.25, 0}, {1, 3}}) {
			context.runOnClient(mc -> {
				Timeline.testSpeed(sp[0], sp[1]);
				Timeline.head = 0;
				Timeline.play(false);
				Takes.testFrames = 0;
				Takes.testLongest = 0;
			});
			double[] a = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			context.waitTicks(20);
			double[] b = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			t.note("take: frames " + context.computeOnClient(mc -> Takes.testFrames + ", longest " + Takes.testLongest / 1000000 + " ms, fps " + mc.getFps()));
			t.note(String.format(Locale.ROOT, "take: speed %.2f / play length %.0f: %.2f timeline seconds in %.2f s (rate %.2f), playing %s", sp[0],
					sp[1], b[1] - a[1], b[0] - a[0], (double) context.<Double, RuntimeException>computeOnClient(mc -> Timeline.rate()),
					context.computeOnClient(mc -> Timeline.playing)));
			t.note("take: day tick " + context.computeOnClient(mc -> mc.level.getDefaultClockTime() % 24000 + " at " + Timeline.head + " s"));
			context.runOnClient(mc -> {
				if (Timeline.playing) {
					Timeline.stop(false);
				}
			});
		}
		// one daytime key holds the take's sky, also at 10x
		context.runOnClient(mc -> {
			Timeline.testSpeed(10, 0);
			Timeline.head = 2;
			Timeline.addDay(Timeline.addTrack(Timeline.DAY), 18000);
		});
		for (double h : new double[] {0, 3, 5}) {
			context.runOnClient(mc -> Timeline.scrub(h, false));
			context.waitTicks(3);
			t.note("take: midnight key at 2 s: day tick " + context.computeOnClient(mc -> mc.level.getDefaultClockTime() % 24000 + " at " + Timeline.head + " s"));
		}
		context.runOnClient(mc -> Timeline.removeTrack(Timeline.of(Timeline.DAY).get(0)));
		// the explosion while playing
		context.runOnClient(mc -> {
			Timeline.testSpeed(1, 0);
			Timeline.head = 2.4;
			Timeline.play(false);
		});
		context.waitTicks(24);
		t.shot(context, "take_playing");
		context.runOnClient(mc -> Timeline.stop(false));
		context.waitTicks(3);
		t.photo(context, "take_photo");

		// ---- focus: the zombie, then you, then a point, each on a track of its own
		double s = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		context.runOnClient(mc -> {
			FilterSession.setApertureIndex(1);
			Timeline.head = 1.0;
			Timeline.testFocus("Zombie");
			Timeline.head = 2.0;
			Timeline.testFocus("you");
			Timeline.head = 3.0;
			FilterSession.setFocusQuiet(0.5f, 0.8f);
			Timeline.testFocus("point");
		});
		for (double h : new double[] {1.0, 1.9, 2.0, 2.1, 2.25, 2.4, 2.6, 3.25, 3.6}) {
			context.runOnClient(mc -> Timeline.scrub(h, true));
			context.waitTicks(4);
			t.note(String.format(Locale.ROOT, "focus: at %.2f s the focus is at %.2f blocks (%s)", h,
					(double) context.<Double, RuntimeException>computeOnClient(mc -> (double) FilterSession.testFocusDistance()),
					context.computeOnClient(mc -> FilterSession.focusFollowsLabel())));
		}
		context.runOnClient(mc -> Timeline.scrub(2.6, true));
		context.waitTicks(4);
		t.shot(context, "take_focus_you");
		context.runOnClient(mc -> TimelineUi.testFocusMenu(0));
		context.waitTicks(3);
		t.shot(context, "take_focus_menu");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ESCAPE));
		t.note("focus: saved and read again: " + context.computeOnClient(mc -> {
			String before = Timeline.serialize();
			return Timeline.parse(before) + ", same " + before.equals(Timeline.serialize());
		}));

		hour(context, world, t, s);

		// ---- export in 3 s
		// this test framework runs one client tick to one server tick (the game itself doesn't): a server at 20 a second
		// holds the faster client to 20 frames a second, so the (frozen) server ticks faster here
		world.getServer().runOnServer(sv -> sv.tickRateManager().setTickRate(100.0f));
		context.runOnClient(mc -> {
			PhotoCapture.setSaveDir(t.outDir.toFile());
			Timeline.testSpeed(1, 3);
			Timeline.export(30);
		});
		Takes.testFrames = 0;
		context.waitTicks(20);
		for (int i = 0; i < 60 && context.computeOnClient(mc -> Timeline.busy()); i++) {
			context.waitTicks(5);
		}
		context.waitTicks(40);
		t.note("export: still busy " + context.computeOnClient(mc -> Timeline.busy()) + ", frames drawn " + context.computeOnClient(mc -> Takes.testFrames));
		t.note("take: exported in 3 s: " + context.computeOnClient(mc -> {
			var f = t.outDir.toFile().listFiles((d, n) -> n.endsWith(".mp4"));
			return f == null ? "no file" : Arrays.toString(f) + " " + (f.length > 0 ? f[0].length() : 0) + " bytes";
		}));

		world.getServer().runOnServer(sv -> sv.tickRateManager().setTickRate(20.0f));
		// ---- back to the live world
		// photo mode closed in the middle of an export
		context.runOnClient(mc -> {
			SettingsPanelScreen.testOpenTab("Replay");
			Timeline.export(30);
		});
		context.waitTicks(60);
		context.runOnClient(mc -> {
			t.note("closing in an export: exporting " + Timeline.exporting());
			FilterSession.exit();
			t.note("closed: photo mode " + FilterSession.isActive() + ", screen " + Mc.screen() + ", busy " + Timeline.busy());
		});
		context.runOnClient(mc -> {
			com.itsthejimjam.photomode.McWorld.setScreen(null);
			FilterSession.exit();
		});
		context.waitTicks(10);
		t.note("live again: " + context.computeOnClient(mc -> Takes.describe()) + "; ground at the TNT " + block(context, 8, 199, 14) + ", you "
				+ at(live(context, "player")) + " (were " + at(liveMe) + "), frozen "
				+ context.computeOnClient(mc -> mc.level.tickRateManager().isFrozen()) + ", rate "
				+ context.computeOnClient(mc -> mc.level.tickRateManager().tickrate()));

		// ---- the live world at 4x and 0.5x
		world.getServer().runCommand("summon minecraft:pig 2.5 200 8.5");
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		for (double sp : new double[] {4, 12, 0.5}) {
			context.runOnClient(mc -> {
				if (Timeline.take() != null) {
					Timeline.clearAll();
				}
				FreeCam.setWorldFrozen(false);
				SettingsPanelScreen.testOpenTab("Replay");
				Timeline.outPt = 100;
				Timeline.head = 0;
				Timeline.testCameraKey();
				Timeline.testSpeed(sp, 0);
				Timeline.play(false);
			});
			context.waitTicks(10);
			double[] a = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, mc.level.getGameTime(), Timeline.head});
			context.waitTicks(40);
			double[] b = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, mc.level.getGameTime(), Timeline.head});
			double dt = b[0] - a[0];
			t.note(String.format(Locale.ROOT, "live world at %.2fx: %.1f game ticks a second, timeline %.2f s a second", sp, (b[1] - a[1]) / dt,
					(b[2] - a[2]) / dt));
			context.runOnClient(mc -> Timeline.stop(false));
			context.waitTicks(10);
		}
		// the RECORD button
		double[] rec = context.computeOnClient(mc -> TimelineUi.testButton("record"));
		context.getInput().setCursorPos(rec[0] * s, rec[1] * s);
		context.waitTicks(2);
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(15);
		t.note("RECORD clicked: recording " + context.computeOnClient(mc -> Takes.recording()) + ", photo mode "
				+ context.computeOnClient(mc -> FilterSession.isActive()));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(10);
		context.runOnClient(mc -> Takes.testSkipNames());
		context.waitTicks(3);
		t.note("J: recording " + context.computeOnClient(mc -> Takes.recording()) + "; " + context.computeOnClient(mc -> Takes.describe()));
		// memory full: saved and ended by itself
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(30);
		boolean on = context.computeOnClient(mc -> Takes.recording());
		context.runOnClient(mc -> Takes.testMemoryFull());
		context.waitTicks(110);
		t.note("memory full: was recording " + on + ", now " + context.computeOnClient(mc -> Takes.recording() + "; " + Takes.describe()));
		t.note("live world after: server rate " + world.getServer().computeOnServer(sv -> sv.tickRateManager().tickrate()) + ", client "
				+ context.computeOnClient(mc -> mc.level.tickRateManager().tickrate()));
		// left running: the game closing must save it
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(50);
		t.note("left recording as the world closes: " + context.computeOnClient(mc -> Takes.recording()));
	}
}
