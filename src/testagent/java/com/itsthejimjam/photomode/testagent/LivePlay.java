package com.itsthejimjam.photomode.testagent;

import java.awt.image.BufferedImage;
import java.io.BufferedReader;
import java.io.File;
import java.io.InputStreamReader;
import java.io.PrintWriter;
import java.lang.instrument.Instrumentation;
import java.lang.reflect.Field;
import java.lang.reflect.InvocationTargetException;
import java.lang.reflect.Method;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.nio.ByteBuffer;
import java.nio.charset.StandardCharsets;
import java.util.HashMap;
import java.util.HashSet;
import java.util.Map;
import java.util.Set;
import java.util.concurrent.CompletableFuture;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.function.BiConsumer;
import java.util.function.LongBinaryOperator;
import java.util.function.Supplier;

/**
 * The released game played from outside (tools/play.sh, agent argument "live=PORT"): mouse and keyboard go into the
 * game's own window callbacks, where the system's events arrive too, and pictures are read from the window's own back
 * buffer just before it is shown: what a player would see. One command a line on 127.0.0.1:PORT, one answer a line,
 * all of them run where the game asks for its events (glfwPollEvents), on its render thread.
 * GLFW is rewritten by {@link LiveWindow}; the two find each other through System.getProperties(), because LWJGL may sit
 * in a class loader that does not know the agent's classes.
 */
final class LivePlay {
	private static final String PM = "com.itsthejimjam.photomode.";
	private static Instrumentation inst;
	private static final Map<String, Object> CALLBACKS = new HashMap<>();
	private static final Set<Long> KEYS = new HashSet<>();
	private static final Set<Long> BUTTONS = new HashSet<>();
	private static final ConcurrentLinkedQueue<Runnable> TODO = new ConcurrentLinkedQueue<>();
	private static volatile CompletableFuture<String> shot;
	private static String shotFile;
	private static long window;
	private static int mods;
	private static double mx, my;
	private static String clip = "";
	private static long frames;
	private static volatile boolean swaps;   // the game draws with OpenGL
	private static ClassLoader modLoader;

	private LivePlay() {
	}

	static void start(Instrumentation i, int port) {
		inst = i;
		var p = System.getProperties();
		p.put("pmlive.poll", (Runnable) LivePlay::poll);
		p.put("pmlive.swap", (Runnable) LivePlay::swap);
		p.put("pmlive.cb", (BiConsumer<String, Object>) (n, c) -> CALLBACKS.put(n, c == null ? "none" : c));
		p.put("pmlive.win", (java.util.function.LongConsumer) w -> window = w);
		p.put("pmlive.key", (LongBinaryOperator) (w, k) -> KEYS.contains(k) ? 1 : 0);
		p.put("pmlive.button", (LongBinaryOperator) (w, k) -> BUTTONS.contains(k) ? 1 : 0);
		p.put("pmlive.getclip", (Supplier<String>) () -> clip);
		p.put("pmlive.setclip", (java.util.function.Consumer<Object>) s -> clip = String.valueOf(s));
		p.put("pmlive.event", (java.util.function.Predicate<Object>) LiveSdl::next);
		p.put("pmlive.keys", (Supplier<ByteBuffer>) () -> LiveSdl.KEYS);
		p.put("pmlive.mouse", (java.util.function.ToIntBiFunction<Object, Object>) (x, y) -> LiveSdl.mouse(x, y, 0, 0));
		p.put("pmlive.globalmouse", (java.util.function.ToIntBiFunction<Object, Object>) (x, y) -> {
			java.nio.IntBuffer px = intBuffer(), py = intBuffer();
			try {
				lwjgl("sdl.SDLVideo").getMethod("SDL_GetWindowPosition", long.class, java.nio.IntBuffer.class, java.nio.IntBuffer.class).invoke(null, window, px, py);
			} catch (Exception e) {
				e.printStackTrace();
			}
			return LiveSdl.mouse(x, y, px.get(0), py.get(0));
		});
		Thread t = new Thread(() -> serve(port), "pmlive");
		t.setDaemon(true);
		t.start();
	}

	private static void serve(int port) {
		try (ServerSocket s = new ServerSocket(port, 5, InetAddress.getByName("127.0.0.1"))) {
			System.out.println("[pmlive] listening on " + port);
			while (true) {
				try (Socket c = s.accept()) {
					BufferedReader in = new BufferedReader(new InputStreamReader(c.getInputStream(), StandardCharsets.UTF_8));
					PrintWriter out = new PrintWriter(new java.io.OutputStreamWriter(c.getOutputStream(), StandardCharsets.UTF_8), true);
					String line;
					while ((line = in.readLine()) != null) {
						out.println(answer(line).replace("\r", "").replace("\n", "\\n"));
					}
				} catch (java.io.IOException e) {
					// the caller went away
				}
			}
		} catch (Exception e) {
			System.out.println("[pmlive] FAIL: " + e);
		}
	}

	private static String answer(String line) {
		CompletableFuture<String> f = new CompletableFuture<>();
		TODO.add(() -> {
			try {
				if (line.startsWith("shot ")) {
					shotFile = line.substring(5).trim();
					if (!swaps) {
						gamePicture(f, shotFile);   // Vulkan: no back buffer to read
						return;
					}
					shot = f;   // taken at the end of this frame
					return;
				}
				f.complete("ok " + run(line));
			} catch (InvocationTargetException e) {
				e.getCause().printStackTrace();
				f.complete("ERR " + e.getCause());
			} catch (Throwable e) {
				e.printStackTrace();
				f.complete("ERR " + e);
			}
		});
		try {
			return f.get(60, java.util.concurrent.TimeUnit.SECONDS);
		} catch (Exception e) {
			return "ERR no answer from the game within 60 s";
		}
	}

	/** Without OpenGL (26.4 by default): the game's own main picture, menus included, through the mod's Mc.screenshot. */
	private static void gamePicture(CompletableFuture<String> f, String file) throws Exception {
		Class<?> mc = pm("Mc");
		Method main = mc.getDeclaredMethod("main");
		main.setAccessible(true);
		Object target = main.invoke(null);
		for (Method m : mc.getDeclaredMethods()) {
			if (m.getName().equals("screenshot") && m.getParameterCount() == 3) {
				m.setAccessible(true);
				m.invoke(null, target, 1, (java.util.function.Consumer<Object>) image -> {
					try {
						File png = new File(file + ".png");
						image.getClass().getMethod("writeToFile", java.nio.file.Path.class).invoke(image, png.toPath());
						image.getClass().getMethod("close").invoke(image);
						BufferedImage in = javax.imageio.ImageIO.read(png), out = new BufferedImage(in.getWidth(), in.getHeight(), BufferedImage.TYPE_INT_RGB);
						out.getGraphics().drawImage(in, 0, 0, null);
						javax.imageio.ImageIO.write(out, file.endsWith(".png") ? "png" : "jpg", new File(file));
						png.delete();
						f.complete("ok " + file);
					} catch (Throwable e) {
						e.printStackTrace();
						f.complete("ERR " + e);
					}
				});
				return;
			}
		}
		throw new NoSuchMethodException("Mc.screenshot");
	}

	static void poll() {
		frames++;
		for (Runnable r = TODO.poll(); r != null; r = TODO.poll()) {
			r.run();
			if (shot != null) {
				return;
			}
		}
	}

	static java.nio.IntBuffer intBuffer() {
		return ByteBuffer.allocateDirect(4).order(java.nio.ByteOrder.nativeOrder()).asIntBuffer();
	}

	private static Object cb(String name, Object... args) throws Exception {
		if (sdl()) {
			LiveSdl.event(window, name, args);
			return null;
		}
		Object c = CALLBACKS.get(name);
		if (c == null || c instanceof String) {
			throw new IllegalStateException("the game has no " + name + " callback");
		}
		for (Class<?> k = c.getClass(); k != null; k = k.getSuperclass()) {
			for (Class<?> in : k.getInterfaces()) {
				if (in.getName().startsWith("org.lwjgl.glfw.GLFW")) {
					for (Method m : in.getMethods()) {
						if (m.getName().equals("invoke") && m.getParameterCount() == args.length) {
							return m.invoke(c, args);
						}
					}
				}
			}
		}
		throw new NoSuchMethodException(name + ".invoke");
	}

	private static int modBit(int key) {
		return switch (key) {
			case 340, 344 -> 1;
			case 341, 345 -> 2;
			case 342, 346 -> 4;
			default -> 0;
		};
	}

	private static String run(String line) throws Exception {
		String[] a = line.trim().split(" +");
		switch (a[0]) {
			case "ping" -> {
				return (sdl() ? "SDL, " : "GLFW, ") + "frames " + frames + " window " + window + " callbacks " + CALLBACKS.keySet();
			}
			case "focus" -> cb("Focus", window, true);
			case "move" -> {
				mx = Double.parseDouble(a[1]);
				my = Double.parseDouble(a[2]);
				cb("CursorPos", window, mx, my);
			}
			case "rel" -> {
				mx += Double.parseDouble(a[1]);
				my += Double.parseDouble(a[2]);
				cb("CursorPos", window, mx, my);
			}
			case "down", "up" -> {
				int b = Integer.parseInt(a[1]);
				boolean d = a[0].equals("down");
				if (d) {
					BUTTONS.add((long) b);
				} else {
					BUTTONS.remove((long) b);
				}
				cb("MouseButton", window, b, d ? 1 : 0, mods);
			}
			case "wheel" -> cb("Scroll", window, 0.0, Double.parseDouble(a[1]));
			case "press", "release", "repeat" -> {
				int k = Integer.parseInt(a[1]);
				int act = a[0].equals("press") ? 1 : a[0].equals("release") ? 0 : 2;
				if (act == 1) {
					KEYS.add((long) k);
					mods |= modBit(k);
				} else if (act == 0) {
					KEYS.remove((long) k);
					mods &= ~modBit(k);
				}
				int scan = sdl() ? 0 : (int) lwjgl("glfw.GLFW").getMethod("glfwGetKeyScancode", int.class).invoke(null, k);
				cb("Key", window, k, scan, act, mods);
			}
			case "type" -> {
				String s = line.substring(5);
				if (sdl()) {
					if (!(boolean) lwjgl("sdl.SDLKeyboard").getMethod("SDL_TextInputActive", long.class).invoke(null, window)) {
						return "NOT TYPED: the game has not asked for text";   // as the system does
					}
					LiveSdl.text(window, s);
					return "";
				}
				for (int cp : s.codePoints().toArray()) {
					if (CALLBACKS.get("CharMods") != null && !(CALLBACKS.get("CharMods") instanceof String)) {
						cb("CharMods", window, cp, mods);
					} else {
						cb("Char", window, cp);
					}
				}
			}
			case "clip" -> clip = line.substring(5);
			case "size" -> (sdl() ? lwjgl("sdl.SDLVideo").getMethod("SDL_SetWindowSize", long.class, int.class, int.class)
					: lwjgl("glfw.GLFW").getMethod("glfwSetWindowSize", long.class, int.class, int.class))
					.invoke(null, window, Integer.parseInt(a[1]), Integer.parseInt(a[2]));
			case "call" -> {   // call Class method [arguments as text]
				Class<?> c = pm(a[1]);
				for (Method m : c.getDeclaredMethods()) {
					if (m.getName().equals(a[2]) && java.lang.reflect.Modifier.isStatic(m.getModifiers())) {
						String[] rest = m.getParameterCount() == 0 ? new String[0] : line.trim().split(" +", 4)[3].split("\\|");
						if (rest.length != m.getParameterCount()) {
							continue;
						}
						Object[] v = new Object[rest.length];
						for (int i = 0; i < v.length; i++) {
							v[i] = value(rest[i], m.getParameterTypes()[i]);
						}
						m.setAccessible(true);
						return text(m.invoke(null, v));
					}
				}
				throw new NoSuchMethodException(a[1] + "." + a[2]);
			}
			case "rows" -> {
				return rows();
			}
			case "selected" -> {
				Object sc = menu();
				Object w = sc == null ? null : ask(sc, pm("SettingsPanelScreen"), "sideWindow", new Class<?>[0]);
				return w == null ? "-1" : String.valueOf(of(w, pm("SideWindow"), "selected"));
			}
			case "cells" -> {
				return cells();
			}
			case "get" -> {
				Field f = pm(a[1]).getDeclaredField(a[2]);
				f.setAccessible(true);
				return text(f.get(null));
			}
			case "quit" -> {
				if (sdl()) {
					LiveSdl.event(window, "Quit");
				} else {
					lwjgl("glfw.GLFW").getMethod("glfwSetWindowShouldClose", long.class, boolean.class).invoke(null, window, true);
				}
			}
			default -> throw new IllegalArgumentException("unknown command " + a[0]);
		}
		return "";
	}

	private static Object of(Object o, Class<?> c, String field) throws Exception {
		Field f = c.getDeclaredField(field);
		f.setAccessible(true);
		return f.get(o);
	}

	private static Object ask(Object o, Class<?> c, String method, Class<?>[] types, Object... args) throws Exception {
		Method m = c.getDeclaredMethod(method, types);
		m.setAccessible(true);
		return m.invoke(o, args);
	}

	private static float unit() throws Exception {
		return ((Number) of(null, pm("Ui"), "g")).floatValue();
	}

	private static Object menu() throws Exception {
		Object sc = ask(null, pm("Mc"), "screen", new Class<?>[0]);
		return sc != null && pm("SettingsPanelScreen").isInstance(sc) ? sc : null;
	}

	/** The open side window's rows as last drawn: kind, label, value, y, label column's and value column's x range, enabled, in view. */
	private static String rows() throws Exception {
		Object sc = menu();
		Object w = sc == null ? null : ask(sc, pm("SettingsPanelScreen"), "sideWindow", new Class<?>[0]);
		if (w == null) {
			return "";
		}
		Class<?> c = pm("SideWindow"), rc = pm("SideWindow$Row");
		float g = unit(), x0 = (float) of(w, c, "x0"), x1 = (float) of(w, c, "x1"), col = (float) of(w, c, "labelCol");
		float top = (float) of(w, c, "rowsTop"), bottom = (float) of(w, c, "rowsBottom");
		java.util.List<?> rs = (java.util.List<?>) of(w, c, "rows"), ys = (java.util.List<?>) of(w, c, "rowY");
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < rs.size() && i < ys.size(); i++) {
			Object r = rs.get(i);
			float[] y = (float[]) ys.get(i);
			float mid = (y[0] + y[1]) * 0.5f;
			Object[] o = (Object[]) of(r, rc, "options");
			b.append(of(r, rc, "kind")).append('\t').append(of(r, rc, "label")).append('\t').append(String.valueOf(of(r, rc, "value")).replace('\t', ' '))
					.append('\t').append(mid * g).append('\t').append((x0 + 10) * g).append('\t').append((x0 + col) * g).append('\t').append((x1 - 10) * g)
					.append('\t').append(of(r, rc, "enabled")).append('\t').append(mid > top && mid < bottom).append('\t').append(of(r, rc, "t"))
					.append('\t').append(o == null ? 0 : o.length).append('\t').append(of(r, rc, "on")).append("\u00a6");
		}
		return b.toString();
	}

	/** The strip's cells on the page showing: label, value, centre x, y. */
	private static String cells() throws Exception {
		Object sc = menu();
		if (sc == null) {
			return "";
		}
		Class<?> c = pm("SettingsPanelScreen"), cc = pm("SettingsPanelScreen$Cell");
		Object[] cs = (Object[]) ask(sc, c, "pageCells", new Class<?>[0]);
		float g = unit(), h = ((Number) ask(null, pm("Ui"), "h", new Class<?>[0])).floatValue();
		StringBuilder b = new StringBuilder();
		for (int i = 0; i < cs.length; i++) {
			float[] sp = (float[]) ask(sc, c, "span", new Class<?>[] {int.class, int.class}, i, cs.length);
			b.append(ask(cs[i], cc, "label", new Class<?>[0])).append('\t').append(ask(cs[i], cc, "value", new Class<?>[0])).append('\t')
					.append((sp[0] + sp[1]) / 2 * g).append('\t').append((h - 20) * g).append("\u00a6");
		}
		return b.toString();
	}

	private static Object value(String s, Class<?> t) {
		if (t == int.class) {
			return Integer.parseInt(s);
		} else if (t == float.class) {
			return Float.parseFloat(s);
		} else if (t == double.class) {
			return Double.parseDouble(s);
		} else if (t == boolean.class) {
			return Boolean.parseBoolean(s);
		}
		return s;
	}

	private static String text(Object o) {
		if (o == null) {
			return "null";
		}
		if (o.getClass().isArray()) {
			StringBuilder b = new StringBuilder("[");
			for (int i = 0; i < java.lang.reflect.Array.getLength(o); i++) {
				b.append(i > 0 ? ", " : "").append(text(java.lang.reflect.Array.get(o, i)));
			}
			return b + "]";
		}
		return String.valueOf(o);
	}

	private static final Map<String, Class<?>> LWJGL = new HashMap<>();
	private static Boolean isSdl;

	private static boolean sdl() {
		if (isSdl == null) {
			if (window == 0) {
				throw new IllegalStateException("the game has no window yet");
			}
			isSdl = CALLBACKS.isEmpty();   // the game never handed GLFW a callback: it runs on SDL
		}
		return isSdl;
	}

	/** An LWJGL class as the game has it. */
	static Class<?> lwjgl(String name) throws Exception {
		Class<?> c = LWJGL.get(name);
		if (c == null) {
			for (Class<?> l : inst.getAllLoadedClasses()) {
				if (l.getName().equals("org.lwjgl." + name)) {
					LWJGL.put(name, c = l);
				}
			}
		}
		if (c == null) {
			throw new ClassNotFoundException("org.lwjgl." + name);
		}
		return c;
	}

	private static Class<?> pm(String name) throws Exception {
		if (modLoader == null) {
			for (Class<?> c : inst.getAllLoadedClasses()) {
				if (c.getName().equals(PM + "Photomode") && c.getClassLoader() != null) {
					modLoader = c.getClassLoader();
					Module mod = c.getModule();
					if (mod.isNamed()) {
						inst.redefineModule(mod, Set.of(), Map.of(), Map.of("com.itsthejimjam.photomode", Set.of(LivePlay.class.getModule())), Set.of(), Map.of());
					}
				}
			}
		}
		return Class.forName(PM + name, true, modLoader);
	}

	/** Just before the window is shown its new picture: the back buffer, read as it is. */
	private static void swap() {
		swaps = true;
		CompletableFuture<String> f = shot;
		if (f == null) {
			return;
		}
		shot = null;
		try {
			ClassLoader l = lwjgl(sdl() ? "sdl.SDLVideo" : "glfw.GLFW").getClassLoader();
			Class<?> gl11 = Class.forName("org.lwjgl.opengl.GL11", true, l), gl30 = Class.forName("org.lwjgl.opengl.GL30", true, l);
			Class<?> gl15 = Class.forName("org.lwjgl.opengl.GL15", true, l);
			Method geti = gl11.getMethod("glGetInteger", int.class), store = gl11.getMethod("glPixelStorei", int.class, int.class);
			int[] w = new int[1], h = new int[1];
			if (sdl()) {
				java.nio.IntBuffer pw = intBuffer(), ph = intBuffer();
				lwjgl("sdl.SDLVideo").getMethod("SDL_GetWindowSizeInPixels", long.class, java.nio.IntBuffer.class, java.nio.IntBuffer.class).invoke(null, window, pw, ph);
				w[0] = pw.get(0);
				h[0] = ph.get(0);
			} else {
				lwjgl("glfw.GLFW").getMethod("glfwGetFramebufferSize", long.class, int[].class, int[].class).invoke(null, window, w, h);
			}
			Method bindF = gl30.getMethod("glBindFramebuffer", int.class, int.class), bindB = gl15.getMethod("glBindBuffer", int.class, int.class);
			int readWas = (int) geti.invoke(null, 0x8CAA), packWas = (int) geti.invoke(null, 0x88ED), align = (int) geti.invoke(null, 0x0D05);
			int row = (int) geti.invoke(null, 0x0D02), sr = (int) geti.invoke(null, 0x0D03), sp = (int) geti.invoke(null, 0x0D04);
			bindF.invoke(null, 0x8CA8, 0);
			bindB.invoke(null, 0x88EB, 0);
			store.invoke(null, 0x0D05, 1);
			store.invoke(null, 0x0D02, 0);
			store.invoke(null, 0x0D03, 0);
			store.invoke(null, 0x0D04, 0);
			ByteBuffer b = ByteBuffer.allocateDirect(w[0] * h[0] * 4);
			gl11.getMethod("glReadPixels", int.class, int.class, int.class, int.class, int.class, int.class, ByteBuffer.class)
					.invoke(null, 0, 0, w[0], h[0], 0x1908, 0x1401, b);
			bindF.invoke(null, 0x8CA8, readWas);
			bindB.invoke(null, 0x88EB, packWas);
			store.invoke(null, 0x0D05, align);
			store.invoke(null, 0x0D02, row);
			store.invoke(null, 0x0D03, sr);
			store.invoke(null, 0x0D04, sp);
			String file = shotFile;
			new Thread(() -> {
				try {
					BufferedImage im = new BufferedImage(w[0], h[0], BufferedImage.TYPE_INT_RGB);
					for (int y = 0; y < h[0]; y++) {
						for (int x = 0; x < w[0]; x++) {
							int i = ((h[0] - 1 - y) * w[0] + x) * 4;
							im.setRGB(x, y, (b.get(i) & 255) << 16 | (b.get(i + 1) & 255) << 8 | b.get(i + 2) & 255);
						}
					}
					javax.imageio.ImageIO.write(im, file.endsWith(".jpg") ? "jpg" : "png", new File(file));
					f.complete("ok " + w[0] + "x" + h[0]);
				} catch (Throwable e) {
					f.complete("ERR " + e);
				}
			}, "pmlive-shot").start();
		} catch (Throwable e) {
			e.printStackTrace();
			f.complete("ERR " + e);
		}
	}
}
