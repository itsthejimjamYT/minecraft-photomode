package com.itsthejimjam.photomode.testagent;

import java.lang.reflect.Method;
import java.nio.ByteBuffer;
import java.nio.FloatBuffer;
import java.nio.charset.StandardCharsets;
import java.util.ArrayDeque;
import java.util.Map;

/** {@link LivePlay}'s input for the versions on SDL (26.3 and newer): SDL_Event structures as SDL 3's headers lay them out. */
final class LiveSdl {
	/** What SDL_GetKeyboardState answers: one byte a scancode. */
	static final ByteBuffer KEYS = ByteBuffer.allocateDirect(512);
	private static final ArrayDeque<ByteBuffer> EVENTS = new ArrayDeque<>();
	private static float mx, my;
	private static final sun.misc.Unsafe U = unsafe();
	private static Method address;
	/** GLFW key number (what the commands speak) -> SDL scancode, SDL keycode. */
	private static final Map<Integer, int[]> SPECIAL = Map.ofEntries(Map.entry(256, new int[] {41, 27}), Map.entry(257, new int[] {40, 13}),
			Map.entry(258, new int[] {43, 9}), Map.entry(259, new int[] {42, 8}), Map.entry(261, new int[] {76, 127}), Map.entry(32, new int[] {44, 32}),
			Map.entry(262, far(79)), Map.entry(263, far(80)), Map.entry(264, far(81)), Map.entry(265, far(82)), Map.entry(266, far(75)),
			Map.entry(267, far(78)), Map.entry(268, far(74)), Map.entry(269, far(77)), Map.entry(340, far(225)), Map.entry(341, far(224)),
			Map.entry(342, far(226)), Map.entry(47, new int[] {56, 47}), Map.entry(46, new int[] {55, 46}), Map.entry(44, new int[] {54, 44}),
			Map.entry(48, new int[] {39, 48}));

	private LiveSdl() {
	}

	private static int[] far(int scan) {
		return new int[] {scan, 0x40000000 | scan};
	}

	private static sun.misc.Unsafe unsafe() {
		try {
			var f = sun.misc.Unsafe.class.getDeclaredField("theUnsafe");
			f.setAccessible(true);
			return (sun.misc.Unsafe) f.get(null);
		} catch (ReflectiveOperationException e) {
			throw new IllegalStateException(e);
		}
	}

	static int mouse(Object x, Object y, int dx, int dy) {
		if (x instanceof FloatBuffer b) {
			b.put(b.position(), mx + dx);
		}
		if (y instanceof FloatBuffer b) {
			b.put(b.position(), my + dy);
		}
		return 0;
	}

	private static int[] key(int k) {
		int[] s = SPECIAL.get(k);
		if (s != null) {
			return s;
		} else if (k >= 'A' && k <= 'Z') {
			return new int[] {4 + k - 'A', k + 32};
		} else if (k >= '1' && k <= '9') {
			return new int[] {30 + k - '1', k};
		} else if (k >= 290 && k <= 301) {
			return far(58 + k - 290);
		}
		throw new IllegalArgumentException("no SDL key for " + k);
	}

	private static ByteBuffer make(long window, int type) throws Exception {
		ByteBuffer b = ByteBuffer.allocate(128).order(java.nio.ByteOrder.nativeOrder());
		b.putInt(0, type).putLong(8, System.nanoTime());
		b.putInt(16, (int) LivePlay.lwjgl("sdl.SDLVideo").getMethod("SDL_GetWindowID", long.class).invoke(null, window));
		EVENTS.add(b);
		return b;
	}

	static void event(long window, String name, Object... a) throws Exception {
		switch (name) {
			case "Focus" -> {
				make(window, 0x20E);   // focus gained
				make(window, 0x20C);   // mouse inside
			}
			case "Quit" -> make(window, 0x100);
			case "CursorPos" -> {
				float x = ((Number) a[1]).floatValue(), y = ((Number) a[2]).floatValue();
				make(window, 0x400).putFloat(28, x).putFloat(32, y).putFloat(36, x - mx).putFloat(40, y - my);
				mx = x;
				my = y;
			}
			case "MouseButton" -> {
				int b = (int) a[1];
				boolean down = (int) a[2] == 1;
				make(window, down ? 0x401 : 0x402).put(24, (byte) (b == 0 ? 1 : b == 1 ? 3 : 2)).put(25, (byte) (down ? 1 : 0)).put(26, (byte) 1)
						.putFloat(28, mx).putFloat(32, my);
			}
			case "Scroll" -> make(window, 0x403).putFloat(24, 0.0f).putFloat(28, ((Number) a[2]).floatValue()).putFloat(36, mx).putFloat(40, my);
			case "Key" -> {
				int[] k = key((int) a[1]);
				int act = (int) a[3], glfw = (int) a[4];
				short mod = (short) ((glfw & 1) != 0 ? 1 : 0);
				mod |= (short) ((glfw & 2) != 0 ? 0x40 : 0);
				mod |= (short) ((glfw & 4) != 0 ? 0x100 : 0);
				LivePlay.lwjgl("sdl.SDLKeyboard").getMethod("SDL_SetModState", short.class).invoke(null, mod);
				KEYS.put(k[0], (byte) (act == 0 ? 0 : 1));
				make(window, act == 0 ? 0x301 : 0x300).putInt(24, k[0]).putInt(28, k[1]).putShort(32, mod)
						.put(36, (byte) (act == 0 ? 0 : 1)).put(37, (byte) (act == 2 ? 1 : 0));
			}
			default -> throw new IllegalArgumentException(name);
		}
	}

	static void text(long window, String s) throws Exception {
		byte[] u = s.getBytes(StandardCharsets.UTF_8);
		long at = U.allocateMemory(u.length + 1);   // (left there: a test)
		for (int i = 0; i < u.length; i++) {
			U.putByte(at + i, u[i]);
		}
		U.putByte(at + u.length, (byte) 0);
		make(window, 0x303).putLong(24, at);
	}

	/** In place of SDL_PollEvent: the waiting commands, then their events, then the system's own (window and quit only). */
	static boolean next(Object event) {
		try {
			if (EVENTS.isEmpty()) {
				LivePlay.poll();
			}
			if (address == null) {
				address = LivePlay.lwjgl("system.Pointer$Default").getMethod("address");
			}
			long at = (long) address.invoke(event);
			ByteBuffer b = EVENTS.poll();
			if (b != null) {
				for (int i = 0; i < 128; i++) {
					U.putByte(at + i, b.get(i));
				}
				return true;
			}
			Method poll = LivePlay.lwjgl("sdl.SDLEvents").getMethod("nSDL_PollEvent", long.class);
			while ((boolean) poll.invoke(null, at)) {
				int type = U.getInt(at);
				if ((type < 0x300 || type >= 0x500) && type != 0x20F) {   // the real mouse and keyboard stay out, focus is never lost
					return true;
				}
			}
		} catch (Exception e) {
			e.printStackTrace();
		}
		return false;
	}
}
