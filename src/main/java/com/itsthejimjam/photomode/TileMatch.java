package com.itsthejimjam.photomode;

import java.nio.ByteBuffer;

import com.mojang.blaze3d.opengl.GlStateManager;
import com.mojang.blaze3d.opengl.GlTexture;
import com.mojang.blaze3d.textures.GpuTexture;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.system.MemoryUtil;

/**
 * Tiled photos with a shader pack. A pack draws its own exposure, vignette, bloom and other screen-wide looks into
 * every frame, so each tile came out with its own brightness and dark bands at its edges (measured with Alpha
 * Piscium, 2026-12-12 and 12-13). Before the tiles, one frame of the whole photo is taken (the reference, settled like
 * a one-frame photo, so it looks like the live picture). Each tile then keeps its own fine detail and takes the
 * reference's broad light: tile x blur(reference) / blur(tile), in linear light, per colour, with the blur done at the
 * reference's resolution. Where the tile and the reference agree the tile is unchanged.
 *
 * All rows here count from the bottom (OpenGL's order), as the tiles' own places do.
 */
public final class TileMatch {

	/** Blur of the broad light, in reference pixels (box blur run three times: about a Gaussian of this sigma).
	 *  Own choice (ESTIMATE), checked by picture: smaller keeps more of the reference's softness, larger leaves
	 *  more of the tile's own vignette near its edges. */
	static int sigma = 6;

	/** Summed colour difference (0..3, display values) between the matched tile and the reference in one reference
	 *  pixel, below which the tile's detail is used in full and above {@link #DISAGREE} not at all. ESTIMATE, set by
	 *  picture with Alpha Piscium (2026-12-14). */
	static float AGREE = 0.06f, DISAGREE = 0.16f;

	private static int refW, refH;
	private static float[] ref;          // reference, linear RGB, refW x refH
	private static ByteBuffer buf;
	private static int readFbo;

	private TileMatch() {
	}

	/** Test switch: a folder to write the reference and the raw tiles to (null = off). */
	public static java.io.File dumpDir;

	private static void dump(String name, ByteBuffer b, int w, int h, int x0, int y0, int cw, int ch) {
		if (dumpDir == null) {
			return;
		}
		try {
			java.awt.image.BufferedImage im = new java.awt.image.BufferedImage(cw, ch, java.awt.image.BufferedImage.TYPE_INT_RGB);
			for (int y = 0; y < ch; y++) {
				for (int x = 0; x < cw; x++) {
					int p = ((y0 + y) * w + x0 + x) * 4;
					im.setRGB(x, ch - 1 - y, (b.get(p) & 0xFF) << 16 | (b.get(p + 1) & 0xFF) << 8 | (b.get(p + 2) & 0xFF));
				}
			}
			javax.imageio.ImageIO.write(im, "png", new java.io.File(dumpDir, name + ".png"));
		} catch (Exception e) {
			Photomode.LOGGER.warn("[Photomode] tile dump failed: {}", e.toString());
		}
	}

	static boolean haveReference() {
		return ref != null;
	}

	static void clear() {
		ref = null;
		if (buf != null) {
			MemoryUtil.memFree(buf);
			buf = null;
		}
	}

	private static ByteBuffer read(GpuTexture src, int x, int y, int w, int h) {
		long need = (long) w * h * 4;
		if (buf == null || buf.capacity() < need) {
			if (buf != null) {
				MemoryUtil.memFree(buf);
			}
			buf = MemoryUtil.memAlloc((int) need);
		}
		buf.clear();
		if (readFbo == 0) {
			readFbo = GL30.glGenFramebuffers();
		}
		int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, readFbo);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_DEPTH_ATTACHMENT, GL11.GL_TEXTURE_2D, 0, 0);
		GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D,
				((GlTexture) src).glId(), 0);
		// the game reads pictures back through a pixel buffer and may leave one bound: then the address below would
		// be taken as a place in that buffer (crashed the driver, 2026-12-13)
		int oldPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
		GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, 0);
		GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
		GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, 0);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
		GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
		GL11.glReadPixels(x, y, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, buf);
		GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, oldPack);
		GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
		int err = GL11.glGetError();
		if (err != 0) {
			throw new IllegalStateException("tile read: OpenGL error " + err);
		}
		return buf;
	}

	/**
	 * The whole photo drawn filling the render (rw x rh): kept as the reference at the tile's size (w x h), so its
	 * edges get the pack's own vignette where the photo's edges are, and the pack meters exactly the photo.
	 */
	static void takeReference(GpuTexture color, int rw, int rh, int w, int h) {
		ByteBuffer b = read(color, 0, 0, rw, rh);
		dump("tm_ref_n" + System.nanoTime() % 100000, b, rw, rh, 0, 0, rw, rh);
		refW = w;
		refH = h;
		ref = new float[w * h * 3];
		for (int y = 0; y < h; y++) {
			double v = (y + 0.5) * rh / h - 0.5;
			int vy = (int) Math.floor(v);
			float fy = (float) (v - vy);
			int y0 = Math.max(0, Math.min(rh - 1, vy)), y1 = Math.max(0, Math.min(rh - 1, vy + 1));
			for (int x = 0; x < w; x++) {
				double u = (x + 0.5) * rw / w - 0.5;
				int ux = (int) Math.floor(u);
				float fx = (float) (u - ux);
				int x0 = Math.max(0, Math.min(rw - 1, ux)), x1 = Math.max(0, Math.min(rw - 1, ux + 1));
				for (int k = 0; k < 3; k++) {
					float a = (b.get((y0 * rw + x0) * 4 + k) & 0xFF) * (1 - fx) + (b.get((y0 * rw + x1) * 4 + k) & 0xFF) * fx;
					float c = (b.get((y1 * rw + x0) * 4 + k) & 0xFF) * (1 - fx) + (b.get((y1 * rw + x1) * 4 + k) & 0xFF) * fx;
					ref[(y * w + x) * 3 + k] = (a * (1 - fy) + c * fy) / 255.0f;
				}
			}
		}
	}

	/**
	 * One tile: the render is rw x rh with the tile's own part (tw x th) at mx, my; it is tile i, j of an n x n photo
	 * of tw*n x th*n. The corrected part is written into {@code dst} at i*tw, j*th.
	 *
	 * The match is a local straight-line map in display values (as the picture is shown): out = mean_ref + gain x
	 * (tile - mean_tile), mean per colour, gain from the spread of brightness, both measured over the same area at
	 * the reference's resolution. A pack's tone curve squeezes a brighter-metered tile's contrast, which a plain
	 * brightness factor kept (first try: the tiles came out flatter than the one-frame photo).
	 */
	static void placeTile(GpuTexture color, GpuTexture dst, int rw, int rh, int mx, int my, int tw, int th, int i, int j,
			int n) {
		ByteBuffer b = read(color, 0, 0, rw, rh);
		dump("tm_tile" + n + "_" + i + "_" + j + "_raw", b, rw, rh, mx, my, tw, th);
		// the tile's footprint in reference pixels (a reference pixel = n x n photo pixels), margins included
		double bx0 = i * (double) tw - mx, by0 = j * (double) th - my;   // photo place of the render's corner
		int gx0 = (int) Math.floor(bx0 / n), gy0 = (int) Math.floor(by0 / n);
		int gx1 = (int) Math.ceil((bx0 + rw) / n), gy1 = (int) Math.ceil((by0 + rh) / n);
		int gw = gx1 - gx0, gh = gy1 - gy0, cells = gw * gh;
		float[] low = new float[cells * 3];
		float[] cnt = new float[cells];
		for (int y = 0; y < rh; y++) {
			int gy = (int) Math.floor((by0 + y) / n) - gy0;
			for (int x = 0; x < rw; x++) {
				int gx = (int) Math.floor((bx0 + x) / n) - gx0;
				int c = gy * gw + gx, p = (y * rw + x) * 4;
				low[c * 3] += (b.get(p) & 0xFF) / 255.0f;
				low[c * 3 + 1] += (b.get(p + 1) & 0xFF) / 255.0f;
				low[c * 3 + 2] += (b.get(p + 2) & 0xFF) / 255.0f;
				cnt[c] += 1.0f;
			}
		}
		// the same footprint of the reference (outside it: its nearest edge pixel); only cells the tile filled count
		float[] rr = new float[cells * 3];
		float[] wt = new float[cells];
		for (int gy = 0; gy < gh; gy++) {
			int ry = Math.max(0, Math.min(refH - 1, gy0 + gy));
			for (int gx = 0; gx < gw; gx++) {
				int rx = Math.max(0, Math.min(refW - 1, gx0 + gx));
				int c = gy * gw + gx;
				if (cnt[c] <= 0.0f) {
					continue;
				}
				for (int k = 0; k < 3; k++) {
					low[c * 3 + k] /= cnt[c];
					rr[c * 3 + k] = ref[(ry * refW + rx) * 3 + k];
				}
				wt[c] = 1.0f;
			}
		}
		// local means and the local spread of brightness (luma), both images at the same scale
		float[] tl2 = new float[cells * 3], rl2 = new float[cells * 3];
		for (int c = 0; c < cells; c++) {
			float lt = luma(low, c), lr = luma(rr, c);
			tl2[c * 3] = lt;
			tl2[c * 3 + 1] = lt * lt;
			rl2[c * 3] = lr;
			rl2[c * 3 + 1] = lr * lr;
		}
		float[] mt = low.clone(), mr = rr.clone();
		blur(mt, wt, gw, gh);
		blur(mr, wt, gw, gh);
		blur(tl2, wt, gw, gh);
		blur(rl2, wt, gw, gh);
		float[] gain = new float[cells];
		for (int c = 0; c < cells; c++) {
			float vt = Math.max(0.0f, tl2[c * 3 + 1] - tl2[c * 3] * tl2[c * 3]);
			float vr = Math.max(0.0f, rl2[c * 3 + 1] - rl2[c * 3] * rl2[c * 3]);
			gain[c] = (float) Math.max(0.5, Math.min(2.0, Math.sqrt((vr + 2e-4) / (vt + 2e-4))));
		}
		// The tile matched to the reference, per cell; where it still disagrees with the reference (a pack draws
		// clouds, reflections and its temporal smoothing differently in every view: 2026-12-14, solid clouds cut at
		// the tile edges and ghost copies of the character in James's 2x2) the tile's detail is not used there.
		float[] mc = new float[cells * 3];
		float[] dis = new float[cells * 3];
		float[] ew = new float[cells];
		for (int c = 0; c < cells; c++) {
			if (wt[c] <= 0.0f) {
				continue;
			}
			for (int k = 0; k < 3; k++) {
				mc[c * 3 + k] = mr[c * 3 + k] + gain[c] * (low[c * 3 + k] - mt[c * 3 + k]);
			}
			float e = Math.abs(mc[c * 3] - rr[c * 3]) + Math.abs(mc[c * 3 + 1] - rr[c * 3 + 1])
					+ Math.abs(mc[c * 3 + 2] - rr[c * 3 + 2]);
			dis[c * 3] = e;
			ew[c] = 1.0f;
		}
		int keep = sigma;
		sigma = 1;
		blur(dis, ew, gw, gh);
		sigma = keep;
		float[] use = new float[cells];
		for (int c = 0; c < cells; c++) {
			float e = dis[c * 3];
			float t = Math.max(0.0f, Math.min(1.0f, (e - AGREE) / (DISAGREE - AGREE)));
			use[c] = 1.0f - t * t * (3.0f - 2.0f * t);
		}
		// out = the reference, enlarged + the tile's own finer detail where they agree
		for (int y = my; y < my + th; y++) {
			double v = (by0 + y + 0.5) / n - 0.5 - gy0;
			int vy = (int) Math.floor(v);
			float fy = (float) (v - vy);
			int y0 = Math.max(0, Math.min(gh - 1, vy)), y1 = Math.max(0, Math.min(gh - 1, vy + 1));
			for (int x = mx; x < mx + tw; x++) {
				double u = (bx0 + x + 0.5) / n - 0.5 - gx0;
				int ux = (int) Math.floor(u);
				float fx = (float) (u - ux);
				int x0 = Math.max(0, Math.min(gw - 1, ux)), x1 = Math.max(0, Math.min(gw - 1, ux + 1));
				int c00 = y0 * gw + x0, c01 = y0 * gw + x1, c10 = y1 * gw + x0, c11 = y1 * gw + x1;
				float w00 = (1 - fx) * (1 - fy), w01 = fx * (1 - fy), w10 = (1 - fx) * fy, w11 = fx * fy;
				float g = gain[c00] * w00 + gain[c01] * w01 + gain[c10] * w10 + gain[c11] * w11;
				float on = use[c00] * w00 + use[c01] * w01 + use[c10] * w10 + use[c11] * w11;
				int p = (y * rw + x) * 4;
				for (int k = 0; k < 3; k++) {
					float at = mt[c00 * 3 + k] * w00 + mt[c01 * 3 + k] * w01 + mt[c10 * 3 + k] * w10 + mt[c11 * 3 + k] * w11;
					float ar = mr[c00 * 3 + k] * w00 + mr[c01 * 3 + k] * w01 + mr[c10 * 3 + k] * w10 + mr[c11 * 3 + k] * w11;
					float up = rr[c00 * 3 + k] * w00 + rr[c01 * 3 + k] * w01 + rr[c10 * 3 + k] * w10 + rr[c11 * 3 + k] * w11;
					float upm = mc[c00 * 3 + k] * w00 + mc[c01 * 3 + k] * w01 + mc[c10 * 3 + k] * w10 + mc[c11 * 3 + k] * w11;
					float matched = ar + g * ((b.get(p + k) & 0xFF) / 255.0f - at);
					float val = up + on * (matched - upm);
					b.put(p + k, (byte) Math.round(Math.max(0.0f, Math.min(1.0f, val)) * 255.0f));
				}
			}
		}
		dump("tm_tile" + n + "_" + i + "_" + j + "_fix", b, rw, rh, mx, my, tw, th);
		// upload the tile's own part
		int oldUnpack = GL11.glGetInteger(GL21.GL_PIXEL_UNPACK_BUFFER_BINDING);
		GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, 0);
		GlStateManager._bindTexture(((GlTexture) dst).glId());
		GL11.glPixelStorei(GL11.GL_UNPACK_ALIGNMENT, 4);
		GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH, rw);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, mx);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, my);
		GL11.glTexSubImage2D(GL11.GL_TEXTURE_2D, 0, i * tw, j * th, tw, th, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, b);
		GL11.glPixelStorei(GL12.GL_UNPACK_ROW_LENGTH, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_PIXELS, 0);
		GL11.glPixelStorei(GL11.GL_UNPACK_SKIP_ROWS, 0);
		GlStateManager._bindTexture(0);
		GL15.glBindBuffer(GL21.GL_PIXEL_UNPACK_BUFFER, oldUnpack);
		int err = GL11.glGetError();
		if (err != 0) {
			throw new IllegalStateException("tile write: OpenGL error " + err);
		}
	}

	private static float luma(float[] img, int c) {
		return 0.2126f * img[c * 3] + 0.7152f * img[c * 3 + 1] + 0.0722f * img[c * 3 + 2];
	}

	/** Box blur of radius sigma, three times, weighted (cells with weight 0 neither give nor change values). */
	private static void blur(float[] img, float[] w, int gw, int gh) {
		int r = Math.max(1, sigma);
		float[] a = new float[img.length], aw = new float[w.length];
		float[] cur = img.clone(), cw = new float[w.length];
		for (int c = 0; c < w.length; c++) {
			cw[c] = w[c];
			for (int k = 0; k < 3; k++) {
				cur[c * 3 + k] *= w[c];
			}
		}
		for (int pass = 0; pass < 3; pass++) {
			box(cur, cw, a, aw, gw, gh, r, true);
			box(a, aw, cur, cw, gw, gh, r, false);
		}
		for (int c = 0; c < w.length; c++) {
			if (w[c] > 0.0f) {
				for (int k = 0; k < 3; k++) {
					img[c * 3 + k] = cw[c] > 1e-6f ? cur[c * 3 + k] / cw[c] : 0.0f;
				}
			}
		}
	}

	private static void box(float[] s, float[] sw, float[] d, float[] dw, int gw, int gh, int r, boolean horiz) {
		int len = horiz ? gw : gh, lines = horiz ? gh : gw;
		float k = 1.0f / (2 * r + 1);
		for (int l = 0; l < lines; l++) {
			float s0 = 0, s1 = 0, s2 = 0, sws = 0;
			for (int t = -r; t <= r; t++) {
				int q = idx(Math.max(0, Math.min(len - 1, t)), l, horiz, gw);
				s0 += s[q * 3];
				s1 += s[q * 3 + 1];
				s2 += s[q * 3 + 2];
				sws += sw[q];
			}
			for (int t = 0; t < len; t++) {
				int o = idx(t, l, horiz, gw);
				d[o * 3] = s0 * k;
				d[o * 3 + 1] = s1 * k;
				d[o * 3 + 2] = s2 * k;
				dw[o] = sws * k;
				int out = idx(Math.max(0, Math.min(len - 1, t - r)), l, horiz, gw);
				int in = idx(Math.max(0, Math.min(len - 1, t + r + 1)), l, horiz, gw);
				s0 += s[in * 3] - s[out * 3];
				s1 += s[in * 3 + 1] - s[out * 3 + 1];
				s2 += s[in * 3 + 2] - s[out * 3 + 2];
				sws += sw[in] - sw[out];
			}
		}
	}

	private static int idx(int t, int l, boolean horiz, int gw) {
		return horiz ? l * gw + t : t * gw + l;
	}
}
