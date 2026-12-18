package com.itsthejimjam.photomode;

import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.textures.GpuTexture;

import net.minecraft.resources.Identifier;

/**
 * Double exposure, between the two shots (James 2026-12-16: "show a preview of the combined result before the
 * second, so settings / exposure type can be changed first"; 2026-12-18: the preview must follow the Exposure Blend
 * setting). The first exposure goes into a fixed-size texture (textures/effect/double_first.png, an input of the last
 * pass of the effect chains) and blit.fsh blends the live picture with it by the chosen blend and Second Shot share,
 * the same four blends as the saved photo ({@code PhotoCapture.blend}). Off while a photo is being taken, so the
 * second shot itself is not blended twice.
 */
public final class DoubleGhost {
	private DoubleGhost() {
	}

	private static final Identifier ID = Photomode.id("textures/effect/double_first.png");
	private static final int W = 1920, H = 1080;
	/** The first shot stretched to the texture's size; kept while the double exposure lasts (for a texture reload). */
	private static NativeImage scaled;
	private static boolean dirty;
	private static GpuTexture uploadedTo;

	/** On the render thread: keep a copy of the first exposure for the preview. */
	static void set(NativeImage first) {
		clear();
		try {
			int sw = first.getWidth(), sh = first.getHeight();
			NativeImage out = new NativeImage(W, H, false);
			// each texel = the mean of a few samples of the source cell it covers
			int nx = Math.max(1, Math.min(4, sw / W + 1)), ny = Math.max(1, Math.min(4, sh / H + 1));
			for (int y = 0; y < H; y++) {
				for (int x = 0; x < W; x++) {
					int r = 0, g = 0, b = 0;
					for (int j = 0; j < ny; j++) {
						int sy = Math.min(sh - 1, (int) ((y + (j + 0.5f) / ny) * sh / H));
						for (int i = 0; i < nx; i++) {
							int sx = Math.min(sw - 1, (int) ((x + (i + 0.5f) / nx) * sw / W));
							int p = Mc.pixel(first, sx, sy);
							r += p & 0xFF;
							g += (p >> 8) & 0xFF;
							b += (p >> 16) & 0xFF;
						}
					}
					int n = nx * ny;
					Mc.setPixel(out, x, y, 0xFF000000 | (b / n) << 16 | (g / n) << 8 | (r / n));
				}
			}
			scaled = out;
			dirty = true;
		} catch (Throwable t) {
			Photomode.LOGGER.warn("[Photomode] double exposure: first shot not shown over the view: {}", t.toString());
			clear();
		}
	}

	static void clear() {
		if (scaled != null) {
			scaled.close();
			scaled = null;
		}
		dirty = false;
	}

	/** True while the live picture is blended with the first shot (not while a photo is being taken). */
	public static boolean shown() {
		return scaled != null && PhotoCapture.doubleOn() && !PhotoCapture.wantsBigFrame();
	}

	/** Each frame, from Editor.apply: put the first shot into the texture; the value for the shader's E2.w
	 *  (0 = no preview, else blend mode + 1 + Second Shot step / 10). */
	static float shaderValue() {
		if (scaled == null) {
			return 0.0f;
		}
		GpuTexture gpu = Mc.fileTexture(ID);
		if (gpu == null) {
			return 0.0f;
		}
		if (dirty || gpu != uploadedTo) {
			Mc.upload(gpu, scaled);
			uploadedTo = gpu;
			dirty = false;
		}
		if (!shown()) {
			return 0.0f;
		}
		return PhotoCapture.doubleBlend + 1 + Mc.clamp(PhotoCapture.doubleBalance, 0, 9) / 10.0f;
	}
}
