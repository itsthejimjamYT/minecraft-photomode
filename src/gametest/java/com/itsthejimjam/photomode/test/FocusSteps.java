package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.Locale;

import com.itsthejimjam.photomode.AutoFocus;
import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.TimelineUi;
import com.itsthejimjam.photomode.Ui;
import com.itsthejimjam.photomode.View;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

import org.lwjgl.glfw.GLFW;

/** PM_FOCUS=1: the three focus tracks, speed keys, unlimited tracks, menus that close, the wheel (James 2026-12-16). */
final class FocusSteps {
	private static ClientGameTestContext c;
	private static PhotomodeClientTest t;

	private static void clickAt(double[] gui) {
		double s = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		c.getInput().setCursorPos(gui[0] * s, gui[1] * s);
		c.waitTicks(2);
		c.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		c.waitTicks(3);
	}

	/** A click on the picture where a place in the world is seen. */
	private static void clickWorld(double x, double y, double z) {
		clickAt(c.computeOnClient(mc -> {
			View.update();
			Ui.measure();
			float[] p = View.project(x, y, z);
			return new double[] {Ui.toGui(p[0]), Ui.toGui(p[1])};
		}));
		c.waitTicks(12);
	}

	private static void button(String id) {
		clickAt(c.computeOnClient(mc -> TimelineUi.testButton(id)));
	}

	private static void item(String start) {
		clickAt(c.computeOnClient(mc -> TimelineUi.testItem(start)));
	}

	private static void plus(int kind, int i) {
		clickAt(c.computeOnClient(mc -> TimelineUi.testPlus(Timeline.of(kind).get(i))));
	}

	private static void track(String name) {
		button("track");
		item(name);
	}

	private static String focus() {
		return c.computeOnClient(mc -> String.format(Locale.ROOT, "%.2f%s", FilterSession.testFocusDistance() > 0 ? FilterSession.testFocusDistance()
				: AutoFocus.held(), FilterSession.testFocusDistance() > 0 ? "" : " (the + mark)"));
	}

	private static void at(String what, double... times) {
		StringBuilder b = new StringBuilder();
		for (double h : times) {
			c.runOnClient(mc -> Timeline.scrub(h, true));
			c.waitTicks(3);
			b.append(String.format(Locale.ROOT, "  %.2f s: %s", h, focus()));
		}
		t.note("focus: " + what + ":" + b);
	}

	private static void play(double from, int samples) {
		c.runOnClient(mc -> {
			FilterSession.setFocus(0.5f, 0.95f);
			Timeline.head = from;
			Timeline.play(false);
		});
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < samples; i++) {
			c.waitTicks(10);
			String h = c.computeOnClient(mc -> String.format(Locale.ROOT, "  %.2f s: ", Timeline.head));
			b.append(h).append(focus());
		}
		t.note("focus: played from " + from + ":" + b);
		c.runOnClient(mc -> Timeline.stop(false));
	}

	private static String shader() {
		return c.computeOnClient(mc -> {
			try {
				Object timer = Class.forName("net.irisshaders.iris.uniforms.SystemTimeUniforms").getField("TIMER").get(null);
				return String.format(Locale.ROOT, ", shader clock %.2f", (float) timer.getClass().getMethod("getFrameTimeCounter").invoke(timer));
			} catch (ReflectiveOperationException e) {
				return "";
			}
		});
	}

	private static String day() {
		return c.computeOnClient(mc -> String.format(Locale.ROOT, "%.2f s (%sx): day tick %d, game tick %d", Timeline.head, Timeline.num2(Timeline.rate()),
				mc.level.getDefaultClockTime() % 24000, mc.level.getGameTime())) + shader();
	}

	private static void type(String s) {
		for (char k : s.toCharArray()) {
			c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(k == ':' ? GLFW.GLFW_KEY_SEMICOLON : GLFW.GLFW_KEY_0 + k - '0'));
			c.waitTicks(1);
		}
		c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ENTER));
		c.waitTicks(2);
	}

	/** Daytime keys: one holds it, more move the sun, also past midnight and over a speed stretch; by hand in between. */
	private static void daytime() {
		c.runOnClient(mc -> {
			Timeline.clearAll();
			com.itsthejimjam.photomode.TimeWeather.setHold(false);
			FreeCam.goTo(0.5, 203, -6.0, -90.0f, 10.0f, 0.0f);
			Timeline.head = 3;
		});
		c.waitTicks(3);
		track("Daytime");
		plus(Timeline.DAY, 0);
		t.shot(c, "day_menu");
		item("Sunset");
		t.note("daytime: Sunset at 3 s: " + day() + ", end " + c.computeOnClient(mc -> Timeline.rangeEnd()));
		c.runOnClient(mc -> {
			Timeline.head = 0;
			Timeline.play(false);
		});
		for (int i = 0; i < 4; i++) {
			c.waitTicks(40);
			t.note("daytime: one key, playing: " + day());
		}
		c.runOnClient(mc -> {
			Timeline.stop(false);
			Timeline.head = 7;
		});
		plus(Timeline.DAY, 0);
		item("Type a time");
		type("05:30");
		c.runOnClient(mc -> Timeline.testSpeedKey(4, 10));
		t.note("daytime: " + c.computeOnClient(mc -> Timeline.serialize().lines().filter(l -> l.startsWith("tl_day")).toList().toString()));
		for (double h : new double[] {0, 3, 5, 7, 9}) {
			long dbg0 = System.nanoTime();
			c.runOnClient(mc -> Timeline.scrub(h, false));
			c.waitTicks(3);
			t.note("daytime: 18:00 to 05:30: " + day());
			if (System.getenv("PM_DBG") != null) {   // DEBUG, not committed
				t.note("DBG day_" + (int) h + ": " + c.computeOnClient(mc -> String.format(java.util.Locale.ROOT,
						"mode %d shutter %s f/%.1f iso %d comp %.2f realistic %d meter %.2f fps %d", com.itsthejimjam.photomode.FilterSession.shootModeIndex(),
						com.itsthejimjam.photomode.FilterSession.getShutterLabel(), com.itsthejimjam.photomode.FilterSession.getAperture(),
						com.itsthejimjam.photomode.FilterSession.getIso(), com.itsthejimjam.photomode.FilterSession.getExposureComp(),
						com.itsthejimjam.photomode.FilterSession.realisticIndex(), com.itsthejimjam.photomode.Histogram.meterStops(), mc.getFps()))
						+ String.format(java.util.Locale.ROOT, " ms since scrub %.0f", (System.nanoTime() - dbg0) / 1e6));
			}
			t.shot(c, "day_" + (int) h);
		}
		c.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setHour(12));
		c.waitTicks(5);
		t.note("daytime: set to 12:00 by hand: " + day());
		c.runOnClient(mc -> Timeline.scrub(5, false));
		c.waitTicks(5);
		t.note("daytime: playhead moved: " + day() + ", saved and read the same " + c.computeOnClient(mc -> {
			String a = Timeline.serialize();
			return Timeline.parse(a) && a.equals(Timeline.serialize());
		}));
		c.runOnClient(mc -> Timeline.removeTrack(Timeline.of(Timeline.DAY).get(0)));
		c.waitTicks(5);
		t.note("daytime: track removed: " + day());
		c.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setHold(true));
	}

	/** A 60x stretch over the live world, its length typed; the world frozen before. */
	private static void timelapse(TestServerContext server) {
		server.runCommand("time set 1000");
		c.waitTicks(10);
		c.runOnClient(mc -> {
			Timeline.clearAll();
			com.itsthejimjam.photomode.TimeWeather.setHour(8);
			FreeCam.goTo(0.5, 203, -6.0, -90.0f, -25.0f, 0.0f);
			FilterSession.setApertureIndex(20);
			FreeCam.setWorldFrozen(true);
			Timeline.head = 1;
		});
		c.waitTicks(3);
		track("Speed");
		plus(Timeline.SPEED, 0);
		item("Type a length");
		type("0:04");
		t.note("timelapse: typed 0:04: " + c.computeOnClient(mc -> Timeline.serialize().lines().filter(l -> l.startsWith("tl_speed")).toList().toString()));
		c.runOnClient(mc -> Timeline.head = 1);
		plus(Timeline.SPEED, 0);
		item("60x");
		t.shot(c, "lapse_track");
		t.note("timelapse: " + c.computeOnClient(mc -> Timeline.serialize().lines().filter(l -> l.startsWith("tl_speed")).toList() + ", plays in "
				+ Timeline.playSeconds() + " s"));
		c.runOnClient(mc -> {
			Timeline.outPt = 7;
			Timeline.head = 0;
			Timeline.play(false);
		});
		int shots = 0;
		for (int i = 0; i < 2000 && c.computeOnClient(mc -> Timeline.playing); i++) {
			if (c.computeOnClient(mc -> Timeline.head) >= shots + 0.5) {
				t.note("timelapse: " + day());
				t.shot(c, "lapse_" + shots++);
			}
			c.waitTicks(1);
		}
		t.note("timelapse: ended: " + day() + ", frozen again " + c.computeOnClient(mc -> FreeCam.worldFrozen()));
		for (double h : new double[] {3, 0}) {
			c.runOnClient(mc -> Timeline.scrub(h, true));
			c.waitTicks(3);
			t.note("timelapse: scrubbed: " + day());
		}
		c.runOnClient(mc -> FreeCam.setWorldFrozen(false));
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest test) {
		c = context;
		t = test;
		for (String s : new String[] {"gamerule spawn_mobs false", "gamerule natural_health_regeneration false", "kill @e[type=!player]", "time set 6000",
				"gamemode survival @a", "fill -14 199 -10 14 199 24 minecraft:grass_block", "fill -14 200 -10 14 210 24 minecraft:air",
				"fill -14 200 20 14 208 20 minecraft:bricks", "fill -2 200 -2 -2 201 -2 minecraft:gold_block", "tp @a 2.5 200 2.5 180 0",
				"spawnpoint @a 2 200 2", "summon minecraft:pig 0.5 200 8.5 {NoAI:1b}"}) {
			server.runCommand(s);
		}
		c.waitTicks(20);
		if (!c.computeOnClient(mc -> FilterSession.isActive())) {
			c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		}
		c.waitTicks(10);
		c.runOnClient(mc -> {
			Timeline.clearAll();
			FreeCam.goTo(0.5, 201.6, -6.0, 0.0f, 4.0f, 0.0f);
			FilterSession.setApertureIndex(1);
			SettingsPanelScreen.testOpenTab("Replay");
		});
		c.waitTicks(20);
		// ---- the focus point: near at 0 s, the wall at 6 s
		track("Focus: focus point");
		t.note("focus: menu closed " + !c.computeOnClient(mc -> TimelineUi.popupOpen()));
		clickWorld(-1.5, 201.0, -2.0);
		plus(Timeline.FOCUS, 0);
		t.note("focus: near key: " + focus() + ", a menu open " + c.computeOnClient(mc -> TimelineUi.popupOpen()));
		c.runOnClient(mc -> Timeline.head = 6);
		clickWorld(5.5, 203.5, 20.0);
		t.note("focus: wall clicked: " + focus());
		plus(Timeline.FOCUS, 0);
		at("point to point (gold 4, wall 26)", 0, 1.5, 3, 4.5, 6, 8);
		c.runOnClient(mc -> Timeline.scrub(3, true));
		c.waitTicks(3);
		t.shot(c, "focus_mid");
		play(0, 13);
		play(3, 5);
		// the camera moved: the point stays the same place
		c.runOnClient(mc -> {
			Timeline.scrub(0, true);
			FreeCam.goTo(0.5, 201.6, -9.0, 0.0f, 4.0f, 0.0f);
		});
		c.waitTicks(12);
		t.note("focus: paused, then flown off: " + focus());
		at("camera 3 blocks back (7, 29)", 0, 6);
		c.runOnClient(mc -> FreeCam.goTo(0.5, 201.6, -6.0, 0.0f, 4.0f, 0.0f));
		c.waitTicks(5);
		// ---- your character from 3 s (8.5 off), on its own track
		c.runOnClient(mc -> Timeline.head = 3);
		track("Focus: my character");
		at("character from 3 s", 0, 2.4, 2.75, 3, 4.5, 5.4, 5.75, 6);
		// ---- selected: the pig from 8 s (14.5 off), then it moves
		c.runOnClient(mc -> Timeline.head = 8);
		track("Focus: selected");
		clickWorld(0.5, 200.5, 8.1);
		plus(Timeline.FOCUS, 2);
		t.note("focus: keys " + c.computeOnClient(mc -> Timeline.serialize().lines().filter(l -> l.startsWith("tl_focus")).toList().toString()));
		at("the pig from 8 s", 6, 7.4, 8, 12);
		server.runCommand("tp @e[type=pig] 0.5 200 14.5");
		c.waitTicks(15);
		t.note("focus: paused on the pig, it walked off to 20.5: " + focus());
		t.shot(c, "focus_tracks");
		c.runOnClient(mc -> TimelineUi.testFocusMenu(0));
		c.waitTicks(3);
		t.shot(c, "focus_key_menu");
		c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_ESCAPE));
		t.note("focus: saved and read again the same " + c.computeOnClient(mc -> {
			String a = Timeline.serialize();
			return Timeline.parse(a) && a.equals(Timeline.serialize());
		}));
		// ---- by hand after the timeline had it: from the Camera page too
		at("on your character", 4.5);
		c.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Camera"));
		c.waitTicks(5);
		clickWorld(-1.5, 201.0, -2.0);
		t.note("focus: Camera page, gold clicked: " + focus());
		c.runOnClient(mc -> FilterSession.setFocusFollowsIndex(1));
		c.waitTicks(5);
		String f1 = focus();
		clickWorld(5.5, 203.5, 20.0);
		t.note("focus: follows you " + f1 + ", wall clicked: " + focus() + ", " + c.computeOnClient(mc -> FilterSession.focusFollowsLabel()));
		// ---- you die in camera mode
		server.runCommand("kill @a");
		c.waitTicks(30);
		t.note("death: screen " + c.computeOnClient(mc -> Mc.screen()) + ", photo mode " + c.computeOnClient(mc -> FilterSession.isActive()));
		t.shot(c, "focus_dead");
		c.runOnClient(mc -> mc.player.respawn());
		c.waitTicks(30);
		t.note("death: after the respawn: screen " + c.computeOnClient(mc -> Mc.screen()) + ", photo mode "
				+ c.computeOnClient(mc -> FilterSession.isActive() + ", floating " + FreeCam.floating()));
		c.runOnClient(mc -> {
			if (!FilterSession.isActive()) {
				FilterSession.enter();
			}
			FreeCam.goTo(0.5, 201.6, -6.0, 0.0f, 4.0f, 0.0f);
			SettingsPanelScreen.testOpenTab("Replay");
		});
		c.waitTicks(15);
		clickWorld(-1.5, 201.0, -2.0);
		t.note("death: gold clicked: " + focus());
		clickWorld(5.5, 203.5, 20.0);
		t.note("death: wall clicked: " + focus());
		at("after the death, your character's key", 4.5);
		t.note("death: you are at " + c.computeOnClient(mc -> mc.player.position().toString()));
		t.shot(c, "focus_after_death");
		// ---- many tracks, menus that close
		for (String k : new String[] {"Focus: my character", "Focus: focus point", "Focus: selected", "Zoom", "Zoom", "Camera", "Speed", "Speed"}) {
			track(k);
		}
		t.note("tracks: " + c.computeOnClient(mc -> Timeline.tracks.stream().map(Timeline::rowName).toList().toString()));
		t.shot(c, "focus_many");
		for (String id : new String[] {"takes", "track", "more", "export"}) {
			button(id);
			boolean open = c.computeOnClient(mc -> TimelineUi.popupOpen());
			button(id);
			t.note("menu " + id + ": open " + open + ", clicked again " + c.computeOnClient(mc -> TimelineUi.popupOpen()));
		}
		// ---- speed: 1x, 0.25x from 2 s, 1x from 3 s
		c.runOnClient(mc -> {
			Timeline.clearAll();
			Timeline.head = 0;
			Timeline.testCameraKey();
			Timeline.outPt = 5;
		});
		c.waitTicks(3);
		track("Speed");
		c.runOnClient(mc -> Timeline.head = 2);
		plus(Timeline.SPEED, 0);
		t.shot(c, "speed_menu");
		item("0.25x");
		c.runOnClient(mc -> Timeline.head = 3);
		plus(Timeline.SPEED, 0);
		plus(Timeline.SPEED, 0);
		t.note("speed: + clicked twice: menu open " + c.computeOnClient(mc -> TimelineUi.popupOpen()));
		plus(Timeline.SPEED, 0);
		item("1x");
		t.note("speed: " + c.computeOnClient(mc -> Timeline.speedAt(1) + " " + Timeline.speedAt(2.5) + " " + Timeline.speedAt(4) + ", 0 to 5 s plays in "
				+ Timeline.playSeconds()));
		t.shot(c, "speed_track");
		c.runOnClient(mc -> {
			Timeline.head = 0;
			Timeline.play(false);
		});
		double[] last = null, first = null;
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < 400; i++) {
			double[] n = c.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head, mc.level.getGameTime(), Timeline.playing ? 1 : 0});
			first = first == null ? n : first;
			last = last == null ? n : last;
			if (n[0] - last[0] >= 1) {
				b.append(String.format(Locale.ROOT, "  %.2f s (%.2fx, %.0f ticks/s)", n[1], (n[1] - last[1]) / (n[0] - last[0]), (n[2] - last[2]) / (n[0] - last[0])));
				last = n;
			}
			if (n[3] == 0) {
				t.note(String.format(Locale.ROOT, "speed: played 0 to 5 s in %.2f s", n[0] - first[0]));
				break;
			}
			c.waitTicks(1);
		}
		t.note("speed: each second:" + b);
		c.waitTicks(10);
		t.note("speed: stopped: the world at " + c.computeOnClient(mc -> mc.level.tickRateManager().tickrate()) + " ticks a second");
		timelapse(server);
		daytime();
		c.runOnClient(mc -> {
			Timeline.clearAll();
			Timeline.head = 0;
			Timeline.testCameraKey();
			Timeline.outPt = 5;
		});
		c.waitTicks(3);
		// ---- the wheel
		double s = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		double[] r = c.computeOnClient(mc -> TimelineUi.testRuler());
		c.getInput().setCursorPos(r[0] * s, r[1] * s);
		c.waitTicks(2);
		c.getInput().scroll(1);
		c.getInput().scroll(1);
		c.waitTicks(2);
		String z = c.computeOnClient(mc -> Timeline.viewSpan() + " s from " + Timeline.viewStart());
		double[] l = c.computeOnClient(mc -> TimelineUi.testLane(Timeline.of(0).get(0), Timeline.viewStart() + 1));
		c.getInput().setCursorPos(l[0] * s, l[1] * s);
		c.waitTicks(2);
		c.getInput().scroll(-1);
		c.waitTicks(2);
		t.note("wheel: on the time: " + z + "; then down on the tracks: " + c.computeOnClient(mc -> Timeline.viewSpan() + " s from " + Timeline.viewStart()));
		// ---- an older file
		c.runOnClient(mc -> {
			Timeline.parse("photomode_timeline 1\ntl_speed 0.5000 0.000\ntl_cam\ntl_focustrack 1 0\n"
					+ "tl_focus 0.0000 0 0 0 0.3800 0.5000 0 0 0 0 -1 0 0.500 0 0 \ntl_focus 4.0000 0 0 0 0.6500 0.5500 0 0 0 0 -1 0 0.500 0 0 \n");
			FreeCam.goTo(0.5, 201.6, -6.0, 0.0f, 4.0f, 0.0f);
		});
		c.waitTicks(3);
		at("older file, " + c.computeOnClient(mc -> Timeline.rate()) + "x", 0, 2, 4);
	}
}
