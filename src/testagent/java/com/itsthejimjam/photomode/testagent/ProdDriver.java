package com.itsthejimjam.photomode.testagent;

import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.Map;
import java.util.Set;
import java.util.function.Consumer;

/**
 * Release-jar smoke test (tools/prodtest.sh, agent argument "drive"): the game runs with only the released mod, so the
 * steps are driven from here, through photo mode's own classes by reflection (their names are the same in every
 * production jar; the game's own members are not, so the game is only looked at by class names and field types, with
 * Fabric's intermediary class names before 26.1: class_638 ClientLevel, class_746 LocalPlayer, class_442 TitleScreen,
 * read from Loom's 1.20.1 mappings).
 * Steps: the title screen and a world are seen, photo mode opens, the camera goes to a set place, the focus distance is
 * read, one photo is taken and saved; then the game ends. Every step says "[pmprod] ..." in the log.
 */
final class ProdDriver {
	private static final String PM = "com.itsthejimjam.photomode.";
	private static Instrumentation inst;
	private static ClassLoader modLoader;
	private static int state, wait, ticks;
	private static String lastScreen = "";
	private static boolean titleSeen;
	private static java.io.File photoBefore;
	private static double[] pose;
	private static java.io.File videoBefore;
	private static int exportAt;

	private ProdDriver() {
	}

	static void start(Instrumentation instrumentation, String args) {
		inst = instrumentation;
		pose = new double[] {0.5, 201.6, -6.0, 0.0, 4.0};   // as FOCUS's focus-point step (FocusSteps)
		for (String a : args.split(",")) {
			if (a.startsWith("pose=")) {
				String[] p = a.substring(5).split(":");
				for (int i = 0; i < p.length && i < 5; i++) {
					pose[i] = Double.parseDouble(p[i]);
				}
			}
		}
		Thread t = new Thread(ProdDriver::attach, "pmprod-attach");
		t.setDaemon(true);
		t.start();
	}

	private static void say(String s) {
		System.out.println("[pmprod] " + s);
	}

	/** Waits for photo mode's Loader class, opens its package to this agent and adds a tick callback through it. */
	private static void attach() {
		try {
			Class<?> loaderClass = null;
			while (loaderClass == null) {
				Thread.sleep(500);
				for (Class<?> c : inst.getAllLoadedClasses()) {
					if (c.getName().equals(PM + "Photomode") && c.getClassLoader() != null) {
						loaderClass = Class.forName(PM + "Loader", false, c.getClassLoader());
						break;
					}
				}
			}
			modLoader = loaderClass.getClassLoader();
			Module mod = loaderClass.getModule();
			if (mod.isNamed()) {   // Forge / NeoForge: the mod is a module; its packages opened to this agent only
				Module me = ProdDriver.class.getModule();
				for (String pkg : new String[] {"com.itsthejimjam.photomode"}) {
					inst.redefineModule(mod, Set.of(), Map.of(), Map.of(pkg, Set.of(me)), Set.of(), Map.of());
				}
			}
			say("photo mode's classes found (" + (mod.isNamed() ? "module " + mod.getName() : "class path") + ")");
			// Photomode.init() has added its own callbacks by the time its class is used; ours comes after them
			Thread.sleep(2000);
			Method tickStart = loaderClass.getDeclaredMethod("tickStart", Consumer.class);
			tickStart.setAccessible(true);
			Consumer<Object> tick = ProdDriver::tick;
			tickStart.invoke(null, tick);
			say("tick callback added");
		} catch (Throwable e) {
			say("FAIL: could not attach: " + e);
			e.printStackTrace();
		}
	}

	private static Object call(String cls, String name, Object... args) throws Exception {
		Class<?> c = Class.forName(PM + cls, true, modLoader);
		for (Method m : c.getDeclaredMethods()) {
			if (m.getName().equals(name) && m.getParameterCount() == args.length) {
				m.setAccessible(true);
				return m.invoke(null, args);
			}
		}
		throw new NoSuchMethodException(cls + "." + name + "/" + args.length);
	}

	private static Object field(String cls, String name) throws Exception {
		Field f = Class.forName(PM + cls, true, modLoader).getDeclaredField(name);
		f.setAccessible(true);
		return f.get(null);
	}

	private static void setField(String cls, String name, Object value) throws Exception {
		Field f = Class.forName(PM + cls, true, modLoader).getDeclaredField(name);
		f.setAccessible(true);
		f.set(null, value);
	}

	/** The Minecraft object's field whose type is the named game class (names of the game's members differ by loader). */
	private static Object byType(Object mc, String... typeNames) throws Exception {
		java.util.List<String> names = java.util.List.of(typeNames);
		for (Class<?> c = mc.getClass(); c != null; c = c.getSuperclass()) {
			for (Field f : c.getDeclaredFields()) {
				if (names.contains(f.getType().getName())) {
					f.setAccessible(true);
					return f.get(mc);
				}
			}
		}
		throw new NoSuchFieldException("a field of type " + names);
	}

	private static boolean opened;

	/** The game's own "load this world", found by its shape (the names differ per loader): 1.19's
	 *  Minecraft.createWorldOpenFlows().loadLevel(Screen, String), 1.18's Minecraft.loadLevel(String). */
	private static String openWorld(Object mc, Object screen) throws Exception {
		Class<?> game = mc.getClass();
		for (var m : game.getDeclaredMethods()) {
			if (m.getParameterCount() != 0 || m.getReturnType().isPrimitive() || !java.lang.reflect.Modifier.isPublic(m.getModifiers())) {
				continue;
			}
			for (var o : m.getReturnType().getDeclaredMethods()) {
				Class<?>[] p = o.getParameterTypes();
				if (java.lang.reflect.Modifier.isPublic(o.getModifiers()) && o.getReturnType() == void.class && p.length == 2 && p[1] == String.class
						&& p[0] != Object.class && p[0].isInstance(screen) && p[0].getPackageName().startsWith("net.minecraft")) {
					o.invoke(m.invoke(mc), screen, "pmprod");
					return m.getName() + "()." + o.getName();
				}
			}
		}
		for (var m : game.getDeclaredMethods()) {
			int mod = m.getModifiers();
			if (java.lang.reflect.Modifier.isPublic(mod) && !java.lang.reflect.Modifier.isStatic(mod) && m.getReturnType() == void.class
					&& m.getParameterCount() == 1 && m.getParameterTypes()[0] == String.class) {
				m.invoke(mc, "pmprod");
				return m.getName();
			}
		}
		return "no such method found";
	}

	/** Env, for finding where an exit code comes from: PM_PROD_STOP=world / photo ends there (before photo mode / before the
	 *  video); It ends as a player does (Minecraft.stop); PM_PROD_HALT=1 cuts the game off
	 *  instead, which gives 0xC0000409 on 1.20.4 .. 1.21.8 Fabric also without photo mode ever opened. */
	private static final String STOP = String.valueOf(System.getenv("PM_PROD_STOP"));
	private static Object game;

	private static void tick(Object mc) {
		game = mc;
		ticks++;
		try {
			Object screen = call("Mc", "screen");
			String name = screen == null ? "none" : screen.getClass().getName();
			if (!name.equals(lastScreen)) {
				say("screen: " + name);
				lastScreen = name;
				titleSeen |= name.endsWith(".TitleScreen") || name.equals("net.minecraft.class_442");   // Fabric before 26.1: intermediary names
			}
			if (wait > 0) {
				wait--;
				return;
			}
			switch (state) {
				case 0 -> {   // a world: the game's level and player are there
					if (byType(mc, "net.minecraft.client.multiplayer.ClientLevel", "net.minecraft.class_638") != null
							&& byType(mc, "net.minecraft.client.player.LocalPlayer", "net.minecraft.class_746") != null && screen == null) {
						say("in a world after " + ticks + " ticks; title screen seen " + titleSeen);
						state = 1;
						wait = 60;
					} else if (!opened && (name.endsWith(".TitleScreen") || name.equals("net.minecraft.class_442")) && ticks > 100) {
						opened = true;   // before 1.20 the game has no quick play option: the test opens the world itself
						say("opening the world from the title screen: " + openWorld(mc, screen));
					}
				}
				case 1 -> {
					if (STOP.equals("world")) {
						end(0);
						return;
					}
					call("FilterSession", "enter");
					say("photo mode open: " + call("FilterSession", "isActive"));
					call("FreeCam", "goTo", pose[0], pose[1], pose[2], (float) pose[3], (float) pose[4], 0.0f);
					state = 2;
					wait = 60;
				}
				case 2 -> {
					// the test worlds' floor is at y 200 (FOCUS and the other parts fill y 199 with grass): the + mark's ray
					// from this pose meets it at (y - 200) / sin(pitch), along the ray
					double floor = (pose[1] - 200.0) / Math.sin(Math.toRadians(pose[4]));
					say(String.format(java.util.Locale.ROOT, "focus distance: held %.2f, last measured %.2f, the floor along the ray %.2f",
							((Number) call("AutoFocus", "held")).floatValue(), ((Number) field("AutoFocus", "lastMeasured")).floatValue(), floor));
					photoBefore = (java.io.File) call("PhotoCapture", "lastSavedFile");
					call("PhotoCapture", "request");
					state = 3;
					wait = 0;
				}
				case 3 -> {
					java.io.File f = (java.io.File) call("PhotoCapture", "lastSavedFile");
					if (f != null && !f.equals(photoBefore) && f.isFile() && f.length() > 0) {
						say("photo saved: " + f.getName() + " (" + f.length() + " bytes)");
						if (STOP.equals("photo")) {
							end(0);
							return;
						}
						// a 2 s camera move, exported at 30 frames a second (the recorder: Media Foundation, through
						// java.lang.foreign, or Minecraft's JNA before 1.20.5)
						say("video export supported: " + call("VideoGrab", "supported"));
						videoBefore = (java.io.File) call("VideoGrab", "lastFile");
						setField("Timeline", "head", 0.0);
						call("Timeline", "testCameraKey");
						call("FreeCam", "goTo", pose[0] + 2.0, pose[1], pose[2], (float) pose[3] + 20.0f, (float) pose[4], 0.0f);
						setField("Timeline", "head", 2.0);
						call("Timeline", "testCameraKey");
						call("Timeline", "testSpeed", 1.0, 2.0);
						call("Timeline", "export", 30);
						exportAt = ticks;
						state = 4;
						wait = 20;
					} else if (ticks > 20 * 60 * 6) {
						say("FAIL: no photo saved");
						end(1);
					}
				}
				case 4 -> {
					java.io.File f = (java.io.File) call("VideoGrab", "lastFile");
					if (!(Boolean) call("Timeline", "busy") && f != null && !f.equals(videoBefore) && f.isFile() && f.length() > 0) {
						say("video saved: " + f.getName() + " (" + f.length() + " bytes)");
						end(0);
					} else if (!(Boolean) call("Timeline", "busy") && ticks - exportAt > 20 * 20) {
						say("FAIL: export ended without a file");
						end(1);
					} else if (ticks - exportAt > 20 * 60 * 3) {
						say("FAIL: no video after 3 minutes");
						end(1);
					} else if (ticks > 20 * 60 * 6) {
						say("FAIL: no photo saved");
						end(1);
					}
				}
				default -> {
				}
			}
		} catch (Throwable e) {
			say("FAIL: " + e);
			e.printStackTrace();
			end(1);
		}
	}

	private static void end(int code) {
		state = 99;
		say("done, ending the game (" + code + ")");
		if (code == 0 && System.getenv("PM_PROD_HALT") == null) {
			for (String n : new String[] {"stop", "method_1592"}) {
				try {
					game.getClass().getMethod(n).invoke(game);
					say("quit as a player does");
					return;
				} catch (ReflectiveOperationException e) {
					// the other name
				}
			}
			say("no stop method");
		}
		Thread t = new Thread(() -> {
			try {
				Thread.sleep(1500);
			} catch (InterruptedException e) {
				// ends anyway
			}
			Runtime.getRuntime().halt(code);   // test-only end: no world save needed (a copy)
		}, "pmprod-end");
		t.start();
	}
}
