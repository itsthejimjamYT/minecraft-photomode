package com.itsthejimjam.photomode;

import java.util.OptionalLong;

import com.mojang.blaze3d.systems.GpuQueryPool;
import com.mojang.blaze3d.systems.RenderSystem;

/**
 * The FPS box's "PM n ms" (spec 4, Zelda's LastGpuMs): how long the GPU spends on photomode's effects a frame, from
 * two GPU timestamps around them. Results are read a few frames later (never waits for the GPU); smoothed.
 */
public final class GpuTimer {
	private GpuTimer() {
	}

	private static final int SLOTS = 4;
	private static GpuQueryPool pool;
	private static final boolean[] pending = new boolean[SLOTS];
	private static int slot;
	private static boolean open;
	private static double smoothMs = -1.0;
	private static long lastUse;

	/** Before photomode's passes (render thread). */
	public static void begin() {
		try {
			if (pool == null) {
				pool = RenderSystem.getDevice().createTimestampQueryPool(SLOTS * 2);
			}
			collect();
			slot = (slot + 1) % SLOTS;
			if (pending[slot]) {
				return;   // the GPU is more than SLOTS frames behind: skip this frame
			}
			RenderSystem.getDevice().createCommandEncoder().writeTimestamp(pool, slot * 2);
			open = true;
		} catch (Throwable t) {
			open = false;
		}
	}

	/** After photomode's passes. */
	public static void end() {
		if (!open) {
			return;
		}
		open = false;
		try {
			RenderSystem.getDevice().createCommandEncoder().writeTimestamp(pool, slot * 2 + 1);
			pending[slot] = true;
			lastUse = System.currentTimeMillis();
		} catch (Throwable t) {
			// no timing this frame
		}
	}

	private static void collect() {
		for (int i = 0; i < SLOTS; i++) {
			if (!pending[i]) {
				continue;
			}
			OptionalLong a = pool.getValue(i * 2);
			OptionalLong b = pool.getValue(i * 2 + 1);
			if (a.isEmpty() || b.isEmpty()) {
				continue;
			}
			pending[i] = false;
			double ms = Math.max(0L, b.getAsLong() - a.getAsLong()) / 1.0e6;
			smoothMs = smoothMs < 0 ? ms : smoothMs * 0.9 + ms * 0.1;
		}
	}

	/** Smoothed milliseconds, or -1 when nothing was timed in the last second. */
	public static double ms() {
		return System.currentTimeMillis() - lastUse > 1000L ? -1.0 : smoothMs;
	}
}
