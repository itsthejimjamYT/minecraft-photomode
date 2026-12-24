package com.itsthejimjam.photomode.test;

import java.io.File;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.Collection;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import org.lwjgl.glfw.GLFW;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.TimeWeather;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.TimelineUi;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

/** PM_HUNT=1 (one world), PM_HUNTLEAVE=1 (two worlds): suspects from reading the code, each tried in the game. */
final class HuntSteps {
	private HuntSteps() {
	}

	private static final String P = "com.itsthejimjam.photomode.";

	static Field f(String cls, String name) throws Exception {
		Field x = Class.forName(P + cls).getDeclaredField(name);
		x.setAccessible(true);
		return x;
	}

	static Object get(String cls, String name) throws Exception {
		return f(cls, name).get(null);
	}

	static Object call(String cls, String name, Object... args) throws Exception {
		for (Method m : Class.forName(P + cls).getDeclaredMethods()) {
			if (m.getName().equals(name) && m.getParameterCount() == args.length) {
				m.setAccessible(true);
				return m.invoke(null, args);
			}
		}
		throw new NoSuchMethodException(cls + "." + name);
	}

	interface Step {
		void go() throws Exception;
	}

	private static void part(PhotomodeClientTest t, String name, Step s) {
		try {
			s.go();
		} catch (Throwable e) {
			t.note("HUNT " + name + ": FAIL, could not run: " + e + " " + (e.getCause() == null ? "" : e.getCause()));
		}
	}

	/** One checked line: suite.sh calls the part WRONG when a line says FAIL or the last line is missing. */
	private static void check(PhotomodeClientTest t, String name, boolean ok, String what) {
		t.note("HUNT " + (ok ? "PASS " : "FAIL ") + name + ": " + what);
	}

	/** {passed, what was seen}, worked out in the game. */
	private static void check(ClientGameTestContext c, PhotomodeClientTest t, String name, java.util.concurrent.Callable<Object[]> s) {
		Object[] r = c.computeOnClient(mc -> {
			try {
				return s.call();
			} catch (Exception e) {
				return new Object[] {false, "threw " + e + " " + e.getCause()};
			}
		});
		check(t, name, (Boolean) r[0], String.valueOf(r[1]));
	}

	private static String on(ClientGameTestContext c, java.util.concurrent.Callable<String> s) {
		return c.computeOnClient(mc -> {
			try {
				return s.call();
			} catch (Exception e) {
				return "threw " + e;
			}
		});
	}

	/** Where the first left forearm made by Rig stands. */
	private static String forearm() throws Exception {
		StringBuilder b = new StringBuilder();
		for (Object seg : ((Map<?, ?>) get("Rig", "SEGS")).values()) {
			Field lf = seg.getClass().getDeclaredField("lowers");
			lf.setAccessible(true);
			Object lw = ((Map<?, ?>) lf.get(seg)).get("left_arm");
			if (lw == null) {
				continue;
			}
			Field pf = lw.getClass().getDeclaredField("part");
			pf.setAccessible(true);
			net.minecraft.client.model.geom.ModelPart p = (net.minecraft.client.model.geom.ModelPart) pf.get(lw);
			b.append(String.format(Locale.ROOT, "y %.2f; ", p.y));
		}
		return b.toString();
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		part(t, "elbow move", () -> {
			context.runOnClient(mc -> {
				FreeCam.start();
				SettingsPanelScreen.testOpenTab("Studio");
				Studio.addById("zombie");
				var a = Studio.get(1);
				a.x = 0.5;   // up in the clear sky: nothing hides it
				a.y = 215;
				a.z = 0.5;
				a.yaw = 180.0f;
				FreeCam.goTo(3.5, 216.2, -4.0, 35, 5, 0.0f);
			});
			context.waitTicks(20);
			context.runOnClient(mc -> Studio.testJoint(1, "left_arm_lower", 1, 0, 0));
			context.waitTicks(3);
			String unmoved = on(context, HuntSteps::forearm);
			context.runOnClient(mc -> {
				Studio.jointEdit(1, "left_arm_lower")[4] = 0.3f;
			});
			context.waitTicks(3);
			String soon = on(context, HuntSteps::forearm);
			t.shot(context, "hunt_elbow_3");
			context.waitTicks(40);
			String later = on(context, HuntSteps::forearm);
			// (before 1.21.2 the model is put back after each drawing: there only the pictures show the move)
			boolean seen = !soon.equals(unmoved);
			//? if <1.21.2
			/*seen = true;*/
			check(t, "elbow moved 0.3 m stays there", soon.equals(later) && seen, "before " + unmoved + "after 3 ticks " + soon + "after 43 " + later);
			t.shot(context, "hunt_elbow_43");
			context.runOnClient(mc -> Studio.jointEdit(1, "left_arm_lower")[4] = 0.0f);
			context.waitTicks(5);
			String back = on(context, HuntSteps::forearm);
			check(t, "elbow put back to 0", back.equals(unmoved), back);
			t.shot(context, "hunt_elbow_reset");
			context.runOnClient(mc -> Studio.clear());
		});
		part(t, "undo darken", () -> check(context, t, "undo scene darken", () -> {
			call("Lights", "commit");
			Object before = get("Lights", "ambient");
			f("Lights", "ambient").setFloat(null, 0.4f);
			call("Lights", "commit");
			call("Lights", "undo", false);
			Object after = get("Lights", "ambient");
			f("Lights", "ambient").setFloat(null, ((Number) before).floatValue());
			call("Lights", "commit");
			return new Object[] {before.equals(after), "before " + before + ", set 0.4, after Ctrl+Z " + after};
		}));
		part(t, "broken config", () -> check(context, t, "broken config", () -> {
			Path p = (Path) get("JbsConfig", "PATH");
			call("JbsConfig", "save");
			String good = Files.readString(p, StandardCharsets.UTF_8);
			String mine = good.replaceFirst("\\{", "{\n  \"photoDir\": \"E:/my photos\",,");
			Files.writeString(p, mine, StandardCharsets.UTF_8);
			call("JbsConfig", "load");
			Path kept = p.resolveSibling(p.getFileName() + ".bad");
			boolean safe = Files.exists(kept) && Files.readString(kept, StandardCharsets.UTF_8).contains("my photos");
			Files.writeString(p, good, StandardCharsets.UTF_8);
			call("JbsConfig", "load");
			return new Object[] {safe, "typo in the file, the player's settings kept beside it: " + safe};
		}));
		part(t, "broken scenes", () -> check(context, t, "broken scenes", () -> {
			Path p = ((Path) call("Poses", "dir")).resolve("scenes.txt");
			Files.createDirectories(p.getParent());
			byte[] old = Files.exists(p) ? Files.readAllBytes(p) : null;
			var bytes = new java.io.ByteArrayOutputStream();
			for (int i = 1; i <= 3; i++) {
				bytes.write(("scene Scene " + i + "\nworld w" + i + "\nactor x\n").getBytes(StandardCharsets.UTF_8));
			}
			bytes.write("scene Caf\u00e9\nworld w\n".getBytes(StandardCharsets.ISO_8859_1));
			Files.write(p, bytes.toByteArray());
			Object store = get("SaveStates", "SCENES");
			Field loaded = store.getClass().getDeclaredField("loaded"), all = store.getClass().getDeclaredField("all");
			loaded.setAccessible(true);
			all.setAccessible(true);
			loaded.setBoolean(store, false);
			((Collection<?>) all.get(store)).clear();
			call("SaveStates", "saveScene");
			String now = new String(Files.readAllBytes(p), StandardCharsets.ISO_8859_1);
			int n = now.split("(?m)^scene ", -1).length - 1;
			if (old != null) {
				Files.write(p, old);
			} else {
				Files.delete(p);
			}
			loaded.setBoolean(store, false);
			((Collection<?>) all.get(store)).clear();
			return new Object[] {n == 5, "4 scenes in the file (one not UTF-8), after Save Scene it holds " + n};
		}));
		part(t, "letters", () -> check(context, t, "letters", () -> {
			float[] adv = (float[]) get("Ui", "ADV");
			int wrong = 0;
			StringBuilder b = new StringBuilder();
			for (String s : new String[] {"Stein", "K\u00fcrbis", "\u00c9p\u00e9e", "\u041a\u0430\u043c\u0435\u043d\u044c", "\u77f3"}) {
				int bad = 0;
				for (char c : s.toCharArray()) {
					bad += c >= adv.length || adv[c] <= 0 ? 1 : 0;
				}
				boolean own = (Boolean) call("Ui", "own", s);   // else the game's font draws it
				wrong += own ? bad : 0;
				b.append(s.length()).append(own ? " letters, menu font, shown as ?: " + bad : " letters, game font").append("; ");
			}
			return new Object[] {wrong == 0, "english, german, french, russian, chinese: " + b};
		}));
		part(t, "letters picture", () -> {
			context.runOnClient(mc -> {
				SettingsPanelScreen.testOpenTab("Studio");
				Studio.addById("zombie");
				Field nm = Studio.get(1).getClass().getDeclaredFields()[0];
				for (Field x : Studio.get(1).getClass().getDeclaredFields()) {
					nm = x.getName().equals("name") ? x : nm;
				}
				nm.setAccessible(true);
				try {
					nm.set(Studio.get(1), "K\u00fcrbis \u041a\u0430\u043c \u00c9p\u00e9e");
					Studio.addById("cow");
					nm.set(Studio.get(2), "\u77f3\u5934");
				} catch (IllegalAccessException e) {
					throw new IllegalStateException(e);
				}
			});
			context.waitTicks(10);
			t.shot(context, "hunt_letters");
			context.runOnClient(mc -> Studio.clear());
		});
		part(t, "cube", () -> check(context, t, "cube files", () -> {
			StringBuilder rows = new StringBuilder();
			for (int i = 0; i < 8; i++) {
				rows.append(i & 1).append(' ').append(i >> 1 & 1).append(' ').append(i >> 2 & 1).append('\n');
			}
			File a = File.createTempFile("hunt", ".cube"), b = File.createTempFile("hunt", ".cube");
			Files.write(a.toPath(), ("TITLE \"plain\"\nLUT_3D_SIZE 2\n" + rows).getBytes(StandardCharsets.UTF_8));
			Files.write(b.toPath(), ("TITLE \"\u00a9 me\"\nLUT_3D_SIZE 2\n" + rows).getBytes(StandardCharsets.ISO_8859_1));
			String r = "plain: " + call("Editor", "loadFrom", a) + " / with an ANSI (c): " + call("Editor", "loadFrom", b);
			// a table for 0..2 that changes nothing: as one for 0..1 it must change nothing either
			float[] same = new float[5 * 5 * 5 * 3];
			for (int i = 0; i < 125; i++) {
				same[i * 3] = i % 5 * 0.5f;
				same[i * 3 + 1] = i / 5 % 5 * 0.5f;
				same[i * 3 + 2] = i / 25 * 0.5f;
			}
			float[] u = (float[]) call("Editor", "toUnit", same, 5, new float[] {0, 0, 0}, new float[] {2, 2, 2});
			float off = 0;
			for (int i = 0; i < same.length; i++) {
				off = Math.max(off, Math.abs(u[i] - same[i] * 0.5f));
			}
			a.delete();
			b.delete();
			call("Editor", "resetAll");
			return new Object[] {!r.contains("Could not") && off < 1e-4f, r + " / DOMAIN_MAX 2 off by " + off};
		}));
		part(t, "exposure", () -> {
			context.runOnClient(mc -> {
				FreeCam.goTo(0.5, 201.5, -3.0, 0, 10, 0.0f);
				FilterSession.setShootModeIndex(1);
				com.itsthejimjam.photomode.McWorld.setScreen(null);
			});
			context.waitTicks(100);
			String closed = on(context, FilterSession::getShutterLabel);
			int c0 = context.computeOnClient(mc -> FilterSession.shutterCellIndex());
			context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Studio"));
			context.waitTicks(120);
			t.shot(context, "hunt_expo_menu");
			int c1 = context.computeOnClient(mc -> FilterSession.shutterCellIndex());
			check(t, "auto exposure ignores the menu", Math.abs(c1 - c0) <= 1, "menu closed " + closed + ", Studio open " + on(context, FilterSession::getShutterLabel));
			context.runOnClient(mc -> FilterSession.setShootModeIndex(3));
		});
		part(t, "photo16", () -> {
			context.runOnClient(mc -> PhotoCapture.request());
			for (int i = 0; i < 300 && context.computeOnClient(mc -> PhotoCapture.wantsBigFrame()); i++) {
				context.waitTicks(2);
			}
			context.runOnClient(mc -> FilterSession.exit());
			context.waitTicks(20);
			check(context, t, "16-bit picture freed", () -> {
				var r = (com.mojang.blaze3d.pipeline.RenderTarget) get("Photo16", "target");
				return new Object[] {r == null, r == null ? "none" : "still there " + r.width + "x" + r.height};
			});
			context.runOnClient(mc -> FilterSession.enter());
			context.waitTicks(20);
		});
		part(t, "f8 in export", () -> {
			context.runOnClient(mc -> {
				FreeCam.goTo(0.5, 201.5, -3.0, 0, 10, 0.0f);
				Timeline.clearAll();
				Timeline.head = 0;
				Timeline.testCameraKey();
				Timeline.head = 3;
				Timeline.testCameraKey();
				Timeline.export(30);
			});
			for (int i = 0; i < 200 && !context.computeOnClient(mc -> Timeline.exporting()); i++) {
				context.waitTicks(1);
			}
			context.waitTicks(20);
			int before = context.computeOnClient(mc -> PhotoCapture.savedCount());
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.Framing.setSizeIndex(1);
				PhotoCapture.request();
			});
			boolean ex = context.computeOnClient(mc -> Timeline.exporting()), big = context.computeOnClient(mc -> PhotoCapture.wantsBigFrame());
			check(t, "no photo in an export", ex && !big, "exporting " + ex + ", photo started " + big);
			for (int i = 0; i < 400 && context.computeOnClient(mc -> Timeline.exporting()); i++) {
				context.waitTicks(1);
			}
			context.waitTicks(40);
			t.note("HUNT F8 in an export: photos " + (context.computeOnClient(mc -> PhotoCapture.savedCount()) - before));
			String copied = on(context, () -> {
				File newest = null;
				for (File x : ((File) call("PhotoCapture", "saveDir")).listFiles()) {
					if (x.getName().endsWith(".mp4") && (newest == null || x.lastModified() > newest.lastModified())) {
						newest = x;
					}
				}
				if (newest == null) {
					return "no video";
				}
				Files.copy(newest.toPath(), Path.of("pmtest", "hunt_export.mp4"), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
				return newest.getName();
			});
			t.note("HUNT F8 in an export: video " + copied);
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.Framing.setSizeIndex(0);
				Timeline.clearAll();
			});
		});
		part(t, "bad gear", () -> {
			context.runOnClient(mc -> {
				SettingsPanelScreen.testOpenTab("Studio");
				Studio.addById("zombie");
			});
			context.waitTicks(10);
			context.runOnClient(mc -> Studio.testGear(1, "head", "minecraft:Diamond Helmet"));
			context.waitTicks(20);
			check(t, "bad gear id", true, "still running");
		});
		t.note("HUNT DONE");
	}

	/** PM_HUNTB=1: fine steps of the sliders, a Custom slot in a recipe file, F3 (with Iris). */
	static void more(ClientGameTestContext context, PhotomodeClientTest t) {
		context.runOnClient(mc -> FreeCam.start());
		context.waitTicks(10);
		for (String tab : new String[] {"Editor", "TimeWeather"}) {
			part(t, "sliders " + tab, () -> check(context, t, "sliders of " + tab, () -> {
				if (tab.equals("Editor")) {
					f("Editor", "FOLDED").get(null).getClass().getMethod("clear").invoke(f("Editor", "FOLDED").get(null));
				}
				StringBuilder b = new StringBuilder();
				int n = 0;
				for (Object row : (List<?>) call(tab, "rows")) {
					Field ft = row.getClass().getDeclaredField("t"), fg = row.getClass().getDeclaredField("grid"), fs = row.getClass().getDeclaredField("set"), fl = row.getClass().getDeclaredField("label");
					ft.setAccessible(true);
					fs.setAccessible(true);
					fl.setAccessible(true);
					Object set = fs.get(row);
					if (set == null) {
						continue;
					}
					n++;
					fg.setAccessible(true);
					float grid = fg.getFloat(row);
					String label = (String) fl.get(row);
					float old = ft.getFloat(row);
					Method accept = setter(set);
					accept.setAccessible(true);
					accept.invoke(set, 0.5f);
					float mid = now(tab, label, ft, fl);
					for (int i = 0; i < 10; i++) {
						accept.invoke(set, now(tab, label, ft, fl) + Math.max(grid, 0.002f));
					}
					float fine = now(tab, label, ft, fl);
					for (int i = 0; i < 10; i++) {
						accept.invoke(set, now(tab, label, ft, fl) - Math.max(grid, 0.01f));
					}
					float step = now(tab, label, ft, fl);
					accept.invoke(set, old);
					if (fine == mid || step == fine) {
						b.append(label).append(fine == mid ? " (Shift+wheel dead)" : "").append(step == fine ? " (arrow keys dead)" : "").append("; ");
					}
				}
				return new Object[] {b.length() == 0, n + " sliders, 10 steps each: " + (b.length() == 0 ? "all move" : b)};
			}));
		}
		part(t, "recipe file", () -> check(context, t, "Custom slot in a recipe file", () -> {
			String[] names = (String[]) get("FilmParams", "RECIPE_NAMES");
			int idx = -1;
			for (int i = 0; i < names.length; i++) {
				if ((Integer) call("CustomRecipes", "editingSlot", i) == 0) {
					idx = i;
				}
			}
			FilterSession.setRecipeIndex(idx);
			Object slot = call("CustomRecipes", "slot", 0);
			Field color = slot.getClass().getDeclaredField("color");
			color.setAccessible(true);
			int was = color.getInt(slot);
			color.setInt(slot, 4);
			File out = File.createTempFile("hunt", ".pmrecipe");
			call("Editor", "saveTo", out);
			color.setInt(slot, -3);
			Object msg = call("Editor", "loadFrom", out);
			int at = (Integer) call("CustomRecipes", "editingSlot", FilterSession.getRecipeIndex());
			int got = at < 0 ? 99 : color.getInt(call("CustomRecipes", "slot", at)), own = color.getInt(slot);
			if (at > 0) {
				Method neutral = slot.getClass().getDeclaredMethod("resetToNeutral");
				neutral.setAccessible(true);
				neutral.invoke(call("CustomRecipes", "slot", at));
			}
			String line = Files.readString(out.toPath()).lines().filter(l -> l.startsWith("recipe=")).findFirst().orElse("?");
			out.delete();
			color.setInt(slot, was);
			FilterSession.setRecipeIndex(0);
			return new Object[] {got == 4 && own == -3, "saved with colour +4, slot 1 then changed to -3; after importing slot " + (at + 1) + " is in use with "
					+ got + ", slot 1 still has " + own + " (" + msg + "), file says " + line};
		}));
		part(t, "video that fails", () -> {
			export(context);
			context.runOnClient(mc -> {
				try {
					Object s = get("VideoRecorder", "current");
					Field th = s.getClass().getDeclaredField("thread");
					th.setAccessible(true);
					((Thread) th.get(s)).interrupt();   // stands in for a full disk
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
			context.waitTicks(40);
			boolean ex = context.computeOnClient(mc -> Timeline.exporting());
			String said = on(context, () -> String.valueOf(get("Toast", "text")));
			check(t, "video that fails", !ex && said.contains("ended early"), "still exporting " + ex + ", said: " + said);
			keep(context, "hunt_failed.mp4");
		});
		part(t, "quit in a video", () -> {
			export(context);
			context.runOnClient(mc -> {
				try {
					call("VideoGrab", "finishNow");   // what closing the game does
				} catch (Exception e) {
					throw new IllegalStateException(e);
				}
			});
			keep(context, "hunt_quit.mp4");
			context.runOnClient(mc -> Timeline.stop(false));
			context.waitTicks(10);
		});
		part(t, "f3", () -> {
			String before = on(context, HuntSteps::timer);
			t.note("HUNT F3 before: " + before);
			key(context, 292);
			context.waitTicks(60);
			t.shot(context, "hunt_f3_on");
			t.note("HUNT F3 on: " + on(context, HuntSteps::timer));
			key(context, 292);
			context.waitTicks(60);
			t.shot(context, "hunt_f3_off");
			String after = on(context, HuntSteps::timer);
			check(t, "F3 on and off", after.endsWith("GL error 0") && !after.contains("true, true, true, true")
					&& after.contains("copied true") == before.contains("copied true"), after);
		});
		t.note("HUNT DONE");
	}

	private static void export(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Timeline.clearAll();
			Timeline.head = 0;
			Timeline.testCameraKey();
			Timeline.head = 5;
			Timeline.testCameraKey();
			Timeline.export(30);
		});
		for (int i = 0; i < 200 && !context.computeOnClient(mc -> Timeline.exporting()); i++) {
			context.waitTicks(1);
		}
		context.waitTicks(30);
	}

	private static void keep(ClientGameTestContext context, String as) {
		context.runOnClient(mc -> {
			try {
				Files.copy(((File) get("VideoGrab", "lastFile")).toPath(), Path.of("pmtest", as), java.nio.file.StandardCopyOption.REPLACE_EXISTING);
			} catch (Exception e) {
				throw new IllegalStateException(e);
			}
		});
	}

	private static Method setter(Object set) {
		for (Method m : set.getClass().getInterfaces()[0].getMethods()) {
			if (java.lang.reflect.Modifier.isAbstract(m.getModifiers())) {
				return m;
			}
		}
		throw new IllegalStateException();
	}

	private static float now(String tab, String label, Field ft, Field fl) throws Exception {
		for (Object row : (List<?>) call(tab, "rows")) {
			if (label.equals(fl.get(row)) && ft.getFloat(row) >= 0) {
				return ft.getFloat(row);
			}
		}
		return -1;
	}

	private static String timer() throws Exception {
		return "timer slots waiting " + java.util.Arrays.toString((boolean[]) get("GpuTimer", "pending")) + ", own depth copied "
				+ ((Long) get("ShaderPackCompat", "ownDepthFrame") >= 0) + ", GL error " + org.lwjgl.opengl.GL11.glGetError();
	}

	private static void click(ClientGameTestContext c, double[] gui, int button) {
		double s = c.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
		c.getInput().setCursorPos(gui[0] * s, gui[1] * s);
		c.waitTicks(2);
		c.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(button));
		c.waitTicks(4);
	}

	private static void key(ClientGameTestContext c, int k) {
		c.getInput().pressKey(com.itsthejimjam.photomode.Input.game(k));
		c.waitTicks(4);
	}

	private static void button(ClientGameTestContext c, String id) {
		click(c, c.computeOnClient(mc -> TimelineUi.testButton(id)), GLFW.GLFW_MOUSE_BUTTON_LEFT);
	}

	private static void item(ClientGameTestContext c, String start) {
		click(c, c.computeOnClient(mc -> TimelineUi.testItem(start)), GLFW.GLFW_MOUSE_BUTTON_LEFT);
	}

	/** PM_HUNTKEYS=1 / PM_HUNTDEL=1: the Replay tab with real clicks and keys; a crash ends the run. */
	static void replay(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t, boolean del) {
		if (!del) {
			part(t, "time in scene", () -> {
				context.runOnClient(mc -> TimeWeather.setHour(18));
				context.waitTicks(5);
				List<String> saved = new ArrayList<>();
				int was = context.computeOnClient(mc -> TimeWeather.hour());
				context.runOnClient(mc -> TimeWeather.write(saved));
				context.runOnClient(mc -> TimeWeather.setHour(12));
				context.waitTicks(5);
				context.runOnClient(mc -> TimeWeather.read(saved));
				context.waitTicks(5);
				int now = context.computeOnClient(mc -> TimeWeather.hour());
				check(t, "scene time of day", now == was, "saved at " + was + " h, set 12 h, after loading " + now + " h");
			});
			part(t, "weather", () -> {
				server.runCommand("weather rain");
				context.waitTicks(160);
				context.runOnClient(mc -> TimeWeather.setWeatherIndex(1));
				context.waitTicks(10);
				server.runCommand("weather clear");
				context.waitTicks(200);
				context.runOnClient(mc -> FilterSession.exit());
				context.waitTicks(100);
				float real = context.computeOnClient(mc -> mc.getSingleplayerServer().overworld().getRainLevel(1.0f)), shown = context.computeOnClient(mc -> mc.level.getRainLevel(1.0f));
				check(t, "weather after closing", Math.abs(real - shown) < 0.02f, "server rain " + real + ", shown " + shown);
				context.runOnClient(mc -> FilterSession.enter());
				context.waitTicks(10);
			});
			part(t, "hold to unfreeze", () -> {
				context.runOnClient(mc -> {
					SettingsPanelScreen.testOpenTab("Camera");
					FreeCam.setWorldFrozen(true);
				});
				context.waitTicks(10);
				context.runOnClient(mc -> TimeWeather.holdRun(true));
				context.waitTicks(10);
				key(context, GLFW.GLFW_KEY_P);
				context.waitTicks(20);
				long a = context.computeOnClient(mc -> mc.level.getGameTime());
				context.waitTicks(40);
				long b = context.computeOnClient(mc -> mc.level.getGameTime());
				boolean up = context.computeOnClient(mc -> FilterSession.isActive());
				check(t, "P while holding HOLD TO UNFREEZE", !up && b - a >= 30, "photo mode open " + up + ", game ticks in the next 40: " + (b - a));
				context.runOnClient(mc -> {
					FilterSession.enter();
					FreeCam.setWorldFrozen(false);
				});
				context.waitTicks(10);
			});
			part(t, "f4 in export", () -> {
				context.runOnClient(mc -> {
					FreeCam.start();
					Timeline.clearAll();
					Timeline.head = 0;
					Timeline.testCameraKey();
					Timeline.head = 2;
					Timeline.testCameraKey();
					Timeline.export(30);
				});
				for (int i = 0; i < 200 && !context.computeOnClient(mc -> Timeline.exporting()); i++) {
					context.waitTicks(1);
				}
				context.waitTicks(10);
				key(context, GLFW.GLFW_KEY_F4);
				context.waitTicks(160);
				boolean ex = context.computeOnClient(mc -> Timeline.exporting());
				check(t, "F4 in a 2 s export", !ex, "8 s later still exporting " + ex + ", playhead " + context.computeOnClient(mc -> Timeline.head));
				context.runOnClient(mc -> {
					Timeline.stop(false);
					FreeCam.start();
					Timeline.clearAll();
				});
				context.waitTicks(40);
			});
		}
		context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Replay"));
		context.waitTicks(10);
		if (del) {
			context.runOnClient(mc -> {
				Timeline.clearAll();
				Timeline.head = 1;
				Timeline.testCameraKey();
			});
			context.waitTicks(10);
			double[] at = context.computeOnClient(mc -> TimelineUi.testLane(Timeline.of(Timeline.CAM).get(0), 1.0));
			click(context, at, GLFW.GLFW_MOUSE_BUTTON_LEFT);
			click(context, at, GLFW.GLFW_MOUSE_BUTTON_RIGHT);
			t.shot(context, "hunt_del_menu");
			key(context, GLFW.GLFW_KEY_DELETE);
			t.shot(context, "hunt_del_after");
			t.note("HUNT delete with the key's menu open: keys left " + context.computeOnClient(mc -> Timeline.of(Timeline.CAM).get(0).keys.size())
					+ "; now 'Set to' is clicked");
			try {
				item(context, "Set to");
			} catch (RuntimeException gone) {
				t.note("HUNT the menu closed with its key");
			}
			check(t, "delete with the key's menu open", true, "still running");
		} else {
			button(context, "track");
			item(context, "Speed");
			click(context, context.computeOnClient(mc -> TimelineUi.testPlus(Timeline.of(Timeline.SPEED).get(0))), GLFW.GLFW_MOUSE_BUTTON_LEFT);
			item(context, "Type a speed");
			t.shot(context, "hunt_type_speed");
			item(context, "2x");
			button(context, "takes");
			t.shot(context, "hunt_type_takes");
			t.note("HUNT W after a dropped 'Type a speed': now W is pressed");
			key(context, GLFW.GLFW_KEY_W);
			check(t, "W after a dropped 'Type a speed'", true, "still running");
		}
		t.note("HUNT DONE");
	}

	private static boolean frozen(ClientGameTestContext context) {
		context.waitTicks(10);
		return context.computeOnClient(mc -> {
			var server = mc.getSingleplayerServer();
			return server.tickRateManager().isFrozen();
		});
	}

	private static void freeze(ClientGameTestContext context, boolean on) {
		context.runOnClient(mc -> {
			var server = mc.getSingleplayerServer();
			server.execute(() -> server.tickRateManager().setFrozen(on));
		});
		context.waitTicks(10);
	}

	/** PM_HUNTC=1: what the camera mod had too (its GitHub issue 1 and its bug hunt, 2026-12-24). */
	static void shared(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		part(t, "window", () -> {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.Framing.setAspect("3:2");
				com.itsthejimjam.photomode.Framing.setSizeIndex(1);
				FilterSession.setApertureIndex(0);
				com.itsthejimjam.photomode.HeldFrame.testShownFrames = 0;
			});
			context.waitTicks(20);
			String size = on(context, () -> window());
			int before = context.computeOnClient(mc -> PhotoCapture.savedCount());
			context.runOnClient(mc -> PhotoCapture.request());
			java.util.Set<String> seen = new java.util.TreeSet<>();
			for (int i = 0; i < 1200 && context.computeOnClient(mc -> PhotoCapture.savedCount()) == before; i++) {
				seen.add(on(context, () -> window()));
				context.waitTick();
			}
			check(t, "the window keeps its size during a 2x photo", seen.size() == 1 && seen.contains(size), size + ", during it " + seen);
			String[] held = context.computeOnClient(mc -> new String[] {com.itsthejimjam.photomode.HeldFrame.testSize,
					com.itsthejimjam.photomode.HeldFrame.testDrawn, com.itsthejimjam.photomode.HeldFrame.testShownFrames + ""});
			check(t, "the held picture is drawn at the window's size", !held[2].equals("0") && (held[1].isEmpty() || held[1].equals(held[0])),
					"kept " + held[0] + ", drawn " + held[1] + ", frames " + held[2]);
			String file = context.computeOnClient(mc -> {
				try (var in = Files.newInputStream(PhotoCapture.lastSavedFile().toPath())) {
					byte[] b = in.readNBytes(24);
					return ((b[18] & 255) << 8 | b[19] & 255) + "x" + ((b[22] & 255) << 8 | b[23] & 255) + " " + com.itsthejimjam.photomode.Framing.sizeLabel();
				} catch (java.io.IOException e) {
					return e.toString();
				}
			});
			check(t, "the photo has its full size", file.split(" ")[1].startsWith(file.split(" ")[0]), file);
			context.waitTicks(20);
		});
		part(t, "menu", () -> {
			int before = context.computeOnClient(mc -> PhotoCapture.savedCount());
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.FilterSession.setApertureIndex(0);
				PhotoCapture.request();
				com.itsthejimjam.photomode.McWorld.setScreen(new net.minecraft.client.gui.screens.PauseScreen(true));
			});
			context.waitTicks(20);
			boolean busy = context.computeOnClient(mc -> PhotoCapture.wantsBigFrame());
			check(t, "the pause menu drops a photo", !busy && context.computeOnClient(mc -> PhotoCapture.savedCount()) == before,
					"still taking it " + busy);
			t.shot(context, "hunt_menu_in_photo");
			context.runOnClient(mc -> com.itsthejimjam.photomode.McWorld.setScreen(null));
			context.waitTicks(20);
			t.photo(context, "hunt_photo_after_menu");
			check(t, "a photo after that", true, "saved");
		});
		part(t, "freeze", () -> {
			context.runOnClient(mc -> FilterSession.exit());
			freeze(context, true);
			context.runOnClient(mc -> {
				FilterSession.enter();
				FreeCam.setWorldFrozen(true);
			});
			context.waitTicks(10);
			context.runOnClient(mc -> FilterSession.exit());
			check(t, "the player's own /tick freeze stays after photo mode", frozen(context), "");
			context.runOnClient(mc -> {
				FilterSession.enter();
				FreeCam.setWorldFrozen(true);
			});
			context.waitTicks(10);
			context.runOnClient(mc -> FreeCam.setWorldFrozen(false));
			check(t, "the freeze key lets it go", !frozen(context), "");
			context.runOnClient(mc -> FreeCam.setWorldFrozen(true));
			context.waitTicks(10);
			context.runOnClient(mc -> FilterSession.exit());
			check(t, "photo mode's own freeze ends with it", !frozen(context), "");
			context.runOnClient(mc -> {
				FilterSession.enter();
				FreeCam.start();
			});
			context.waitTicks(20);
			if (com.itsthejimjam.photomode.ShaderPackCompat.shaderPackActive()) {
				return;   // no tiled photos with a pack
			}
			freeze(context, true);
			context.runOnClient(mc -> PhotoCapture.testRoute = 2);
			t.photo(context, "hunt_tiled");
			check(t, "and after a tiled photo", frozen(context), context.computeOnClient(mc -> PhotoCapture.lastNote()));
			context.runOnClient(mc -> PhotoCapture.testRoute = 0);
			freeze(context, false);
			t.photo(context, "hunt_tiled_2");
			check(t, "a running world runs on", !frozen(context), "");
		});
		part(t, "reset page", () -> {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.Framing.setSizeIndex(0);
				SettingsPanelScreen.testOpenTab("Editor");
				com.itsthejimjam.photomode.Editor.testSet(0, com.itsthejimjam.photomode.Editor.SATURATION, 60);
			});
			context.waitTicks(10);
			String a = context.computeOnClient(mc -> com.itsthejimjam.photomode.Editor.describe());
			click(context, context.computeOnClient(mc -> SettingsPanelScreen.testPoint("@bar:RESET PAGE")), GLFW.GLFW_MOUSE_BUTTON_LEFT);
			context.waitTicks(5);
			String b = context.computeOnClient(mc -> com.itsthejimjam.photomode.Editor.describe());
			check(t, "Reset Page, Editor", !a.equals(b), a + " -> " + b);
			context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Time / Weather"));
			context.runOnClient(mc -> TimeWeather.setWeatherIndex(2));
			context.waitTicks(10);
			click(context, context.computeOnClient(mc -> SettingsPanelScreen.testPoint("@bar:RESET PAGE")), GLFW.GLFW_MOUSE_BUTTON_LEFT);
			context.waitTicks(5);
			int w = context.computeOnClient(mc -> TimeWeather.weatherIndex());
			check(t, "Reset Page, Time / Weather", w == 0, "weather 2 -> " + w);
			context.runOnClient(mc -> com.itsthejimjam.photomode.McWorld.setScreen(null));
		});
		part(t, "level number", () -> {
			server.runCommand("gamemode survival @a");
			server.runCommand("xp add @a 30 levels");
			context.waitTicks(20);
			t.shot(context, "hunt_level");
			context.runOnClient(mc -> FilterSession.exit());
			context.waitTicks(10);
			t.shot(context, "hunt_level_off");
			server.runCommand("gamemode creative @a");
		});
		t.note("HUNT DONE");
	}

	private static String window() {
		var w = net.minecraft.client.Minecraft.getInstance().getWindow();
		return w.getScreenWidth() + "x" + w.getScreenHeight();
	}

	/** Freeze and slow motion on, world left with photo mode open, a second world: does its time run? */
	static void leave(ClientGameTestContext context, PhotomodeClientTest t) {
		for (int w = 1; w <= 2; w++) {
			try (TestSingleplayerContext world = context.worldBuilder().create()) {
				context.waitTicks(60);
				long[] a = clock(context);
				context.waitTicks(100);
				long[] b = clock(context);
				check(t, "world " + w + " runs", b[0] - a[0] > 80, "game ticks " + (b[0] - a[0]) + " in " + (b[1] - a[1]) / 1000000 + " ms");
				if (w == 1) {
					context.runOnClient(mc -> {
						FilterSession.enter();
						FreeCam.start();
					});
					context.waitTicks(20);
					context.runOnClient(mc -> FreeCam.setWorldFrozen(true));
					context.waitTicks(20);
					t.note("HUNT leave: frozen in world 1: " + context.computeOnClient(mc -> FreeCam.worldFrozen()));
				}
			}
			context.waitTicks(20);
		}
		t.note("HUNT DONE");
	}

	private static long[] clock(ClientGameTestContext context) {
		return context.computeOnClient(mc -> new long[] {mc.level.getGameTime(), System.nanoTime()});
	}
}
