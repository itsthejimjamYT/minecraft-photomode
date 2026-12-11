package com.itsthejimjam.photomode;

/** One short line of text shown for 1.5 s (flight speed, floating camera ...). */
public final class Toast {
	private static String text = "";
	private static long until = 0L;

	private Toast() {
	}

	public static void show(String s) {
		text = s;
		until = System.currentTimeMillis() + 1500L;
	}

	public static String current() {
		return System.currentTimeMillis() < until ? text : null;
	}
}
