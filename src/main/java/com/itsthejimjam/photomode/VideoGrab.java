package com.itsthejimjam.photomode;

import com.mojang.blaze3d.buffers.GpuBuffer;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;

import java.io.File;
import java.nio.ByteBuffer;
import java.text.SimpleDateFormat;
import java.util.Date;

import net.minecraft.client.Minecraft;

import org.lwjgl.opengl.GL11;
import org.lwjgl.opengl.GL12;
import org.lwjgl.opengl.GL15;
import org.lwjgl.opengl.GL21;
import org.lwjgl.opengl.GL30;
import org.lwjgl.opengl.GL32;

/**
 * Takes the finished game picture for {@link VideoRecorder} at the end of each frame: the framing aspect's crop of the
 * screen (no bars, even size), read into one of 4 pixel buffers without waiting (as the universal DX11 recorder's 4
 * staging textures); a frame is left out when all 4 are still busy.
 */
public final class VideoGrab {
	private VideoGrab() {
	}

	private static final int RING = 4;
	private static final int[] pbo = new int[RING];
	private static final long[] fence = new long[RING];
	private static final long[] slotOf = new long[RING];
	/** Zelda's `_recAudio` (on) and `_recSystemAudio` (off: the game's own sound only); no menu row in Zelda. */
	static final boolean RECORD_AUDIO = true, RECORD_SYSTEM_AUDIO = false;
	private static int fbo, w, h, x0, y0;
	private static String tag = "video";
	private static File lastFile;

	//? if >=1.20.5 {
	/** Java's foreign-function API, which the recorder calls Windows with, is there from Java 21: without it the
	 *  recorder's class is never touched. */
	private static final boolean FOREIGN = Runtime.version().feature() >= 21;
	//?} else
	/*private static final boolean FOREIGN = true;   /^ before 1.20.5 the recorder calls Windows through JNA (legacy/foreign), on Java 17 too ^/*/

	/** Video can be recorded here (Windows, Java 21 or newer). */
	public static boolean supported() {
		return FOREIGN && VideoRecorder.supported();
	}

	public static boolean recording() {
		return FOREIGN && VideoRecorder.recording();
	}

	public static File lastFile() {
		return lastFile;
	}

	/** Starts a recording of the picture as it is framed now. Returns null or the error toast. */
	public static String start(int fps, String fileTag) {
		if (!FOREIGN) {
			return "Video recording needs Java 21";
		}
		if (!VideoRecorder.supported()) {
			return "Video recording works on Windows only";
		}
		Minecraft mc = Minecraft.getInstance();
		RenderTarget main = Mc.main();
		int[] c = Framing.cropRect(main.width, main.height);
		w = c[2] & ~1;
		h = c[3] & ~1;
		x0 = c[0];
		y0 = c[1];
		tag = fileTag;
		File dir = PhotoCapture.saveDir();
		String stamp = new SimpleDateFormat("yyyy-MM-dd_HH.mm.ss").format(new Date());
		File f = new File(dir, stamp + "_" + tag + ".mp4");
		for (int i = 2; f.exists(); i++) {
			f = new File(dir, stamp + "_" + tag + "_" + i + ".mp4");
		}
		lastFile = f;
		VideoRecorder.onFail = text -> Minecraft.getInstance().execute(() -> {
			Timeline.stop(false);
			Toast.error(text);
		});
		String err = VideoRecorder.start(f, w, h, fps, RECORD_SYSTEM_AUDIO, RECORD_AUDIO);
		return err == null ? null : err.startsWith("Already") || err.startsWith("The last") ? err
				: err.startsWith("Video") ? err : "Video recording could not start: " + err;
	}

	/** The game is closing in the middle of a video. */
	static void finishNow() {
		if (FOREIGN) {
			VideoRecorder.finishNow();
		}
	}

	public static void stop() {
		if (!FOREIGN) {
			return;
		}
		VideoRecorder.stop(text -> Minecraft.getInstance().execute(() -> Toast.show(text)));
		freeBuffers();
	}

	/** End of a frame (FrameEndCaptureMixin): pick up finished reads, start a new one when a frame is due. */
	public static void onFrameEnd(RenderTarget main) {
		if (!FOREIGN) {
			return;
		}
		boolean rec = VideoRecorder.recording();
		if (VulkanInfo.active()) {
			if (rec) {
				grabVulkan(main);
			}
			return;
		}
		if (!rec) {
			if (pbo[0] != 0 && !VideoRecorder.closingLast()) {
				freeBuffers();
			}
			return;
		}
		int bytes = w * h * 4;
		if (pbo[0] == 0) {
			int was = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
			for (int i = 0; i < RING; i++) {
				pbo[i] = GL15.glGenBuffers();
				GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
				GL15.glBufferData(GL21.GL_PIXEL_PACK_BUFFER, bytes, GL15.GL_STREAM_READ);
			}
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, was);
			return;   // the first read into a buffer made in the same frame came back empty (seen 3 of 3 runs): read from the next frame on
		}
		int oldPack = GL11.glGetInteger(GL21.GL_PIXEL_PACK_BUFFER_BINDING);
		try {
			// finished reads, oldest first
			for (int i = 0; i < RING; i++) {
				if (fence[i] == 0) {
					continue;
				}
				int st = GL32.glClientWaitSync(fence[i], 0, 0);
				if (st != GL32.GL_ALREADY_SIGNALED && st != GL32.GL_CONDITION_SATISFIED) {
					continue;
				}
				GL32.glDeleteSync(fence[i]);
				fence[i] = 0;
				GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[i]);
				ByteBuffer m = GL15.glMapBuffer(GL21.GL_PIXEL_PACK_BUFFER, GL15.GL_READ_ONLY, bytes, null);
				if (m != null) {
					VideoRecorder.offer(m, w, h, slotOf[i]);
					GL15.glUnmapBuffer(GL21.GL_PIXEL_PACK_BUFFER);
				}
			}
			int free = -1;
			for (int i = 0; i < RING; i++) {
				if (fence[i] == 0) {
					free = i;
					break;
				}
			}
			GpuTexture color = Mc.colorTexture(main);
			if (free < 0 || TileBlit.id(color) < 0 || main.width < x0 + w || main.height < y0 + h) {
				if (VideoRecorder.claim() >= 0) {
					VideoRecorder.leftOut();   // a frame was due and all buffers are busy
				}
				return;
			}
			long slot = VideoRecorder.claim();
			if (slot < 0) {
				return;
			}
			slotOf[free] = slot;
			if (fbo == 0) {
				fbo = GL30.glGenFramebuffers();
			}
			int oldRead = GL11.glGetInteger(GL30.GL_READ_FRAMEBUFFER_BINDING);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, fbo);
			GL30.glFramebufferTexture2D(GL30.GL_READ_FRAMEBUFFER, GL30.GL_COLOR_ATTACHMENT0, GL11.GL_TEXTURE_2D, TileBlit.id(color), 0);
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, pbo[free]);
			GL11.glPixelStorei(GL11.GL_PACK_ALIGNMENT, 4);
			GL11.glPixelStorei(GL12.GL_PACK_ROW_LENGTH, 0);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_ROWS, 0);
			GL11.glPixelStorei(GL11.GL_PACK_SKIP_PIXELS, 0);
			GL11.glReadPixels(x0, y0, w, h, GL11.GL_RGBA, GL11.GL_UNSIGNED_BYTE, 0L);
			fence[free] = GL32.glFenceSync(GL32.GL_SYNC_GPU_COMMANDS_COMPLETE, 0);
			GL30.glBindFramebuffer(GL30.GL_READ_FRAMEBUFFER, oldRead);
		} finally {
			GL15.glBindBuffer(GL21.GL_PIXEL_PACK_BUFFER, oldPack);
		}
	}

	private static int reading;

	/** The same through the game's own copy: at most 4 reads under way. The whole picture is read, the frame cut out of it. */
	private static void grabVulkan(RenderTarget main) {
		GpuTexture color = Mc.colorTexture(main);
		if (reading >= RING || color == null || main.width < x0 + w || main.height < y0 + h) {
			if (VideoRecorder.claim() >= 0) {
				VideoRecorder.leftOut();
			}
			return;
		}
		long slot = VideoRecorder.claim();
		if (slot < 0) {
			return;
		}
		int fullW = main.width, cutX = x0, cutY = y0, cutW = w, cutH = h;
		GpuBuffer buffer = Mc.buffer(() -> "photomode video read",
				GpuBuffer.USAGE_MAP_READ | GpuBuffer.USAGE_COPY_DST, (long) fullW * main.height * 4);
		reading++;
		Mc.copyToBuffer(color, buffer, () -> {
			reading--;
			try {
				if (VideoRecorder.recording()) {
					Mc.read(buffer, data -> {
						ByteBuffer cut = org.lwjgl.system.MemoryUtil.memAlloc(cutW * cutH * 4);
						try {
							for (int y = 0; y < cutH; y++) {
								cut.put(y * cutW * 4, data, ((cutY + y) * fullW + cutX) * 4, cutW * 4);
							}
							VideoRecorder.offer(cut, cutW, cutH, slot);
						} finally {
							org.lwjgl.system.MemoryUtil.memFree(cut);
						}
					});
				}
			} finally {
				buffer.close();
			}
		});
	}

	private static void freeBuffers() {
		for (int i = 0; i < RING; i++) {
			if (fence[i] != 0) {
				GL32.glDeleteSync(fence[i]);
				fence[i] = 0;
			}
			if (pbo[i] != 0) {
				GL15.glDeleteBuffers(pbo[i]);
				pbo[i] = 0;
			}
		}
	}
}
