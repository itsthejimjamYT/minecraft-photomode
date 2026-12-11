package com.itsthejimjam.photomode;

/** One short line of text shown for 2.5 s, fading over the last half second (as the Zelda menu's) (flight speed, floating camera ...). */
public final class Toast {
	private static String text = "";
	private static long until = 0L;

	private Toast() {
	}

	public static void show(String s) {
		text = s;
		until = System.currentTimeMillis() + 2500L;
	}

	public static String current() {
		return System.currentTimeMillis() < until ? text : null;
	}

	/** 1 while showing, falling to 0 over the last 0.5 s. */
	public static float alpha() {
		long left = until - System.currentTimeMillis();
		return left <= 0 ? 0.0f : Math.min(1.0f, left / 500.0f);
	}
}
