package com.itsthejimjam.photomode;

/**
 * Long exposure. It is automatic: whenever the shutter is slow enough that the scene
 * would visibly move during it, a capture genuinely runs for the shutter's real-world
 * duration — the world is never frozen and no ticks are skipped, so whatever actually
 * happens while the shutter is open (moving mobs, weather, the sky) blurs and trails
 * exactly like a real long exposure on a tripod. Sub-frames are read back at an even
 * real-time cadence across that whole window and stacked; fast shutters take one frame
 * and finish instantly.
 */
public final class LongExposure {

	/** Below this shutter time the scene barely moves, so skip the multi-frame path. */
	private static final double MIN_SHUTTER_SECONDS = 1.0 / 40.0;
	/** Long edge cap for a long-exposure render (CPU accumulation is memory + readback
	 *  heavy, and this exact cap is the size the camera mod confirmed stable after a real
	 *  crash investigation — see the project memory before raising it). */
	public static final int MAX_EDGE = 4096;

	private LongExposure() {
	}

	public static boolean armed(double shutterSeconds) {
		return shutterSeconds >= MIN_SHUTTER_SECONDS;
	}

	/** Sub-frames to stack for the given shutter. Low end is kept low so a moving subject
	 *  reads as a solid blur along its path rather than a faint ghost; the cap covers the
	 *  full shutter range (30s) uncapped, since a low cap leaves star trails badly
	 *  undersampled — the sky rotates the same amount regardless of sample count, so fewer
	 *  samples just means bigger gaps between them. */
	public static int subFrames(double shutterSeconds) {
		int n = (int) Math.round(shutterSeconds * 5.0) + 4;
		return Math.max(6, Math.min(160, n));
	}
}
