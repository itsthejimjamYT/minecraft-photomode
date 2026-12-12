package com.itsthejimjam.photomode;

import java.io.File;

import com.mojang.blaze3d.GpuFormat;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;

import org.lwjgl.glfw.GLFW;

/**
 * The shutter. On request the OS window is genuinely resized to the chosen output
 * resolution ({@link Framing}), {@link WindowSizeMixin} keeps the reported size in step,
 * and the frame is grabbed at the end of {@code renderFrame}, supersample-downscaled,
 * and written to {@code <gameDir>/screenshots/}.
 *
 * <p>Slow shutters (see {@link LongExposure}) run a genuinely real-time exposure: the
 * world is never frozen and no ticks are skipped, so a 30-second shutter really does
 * take 30 real seconds, sampling sub-frames at an even cadence across that whole window
 * and stacking them — exactly like a tripod-mounted camera's shutter staying open,
 * producing real motion blur and star trails from whatever actually happens in that
 * time. Aim is frozen for the duration ({@link PlayerFreezeMixin}) so the frame itself
 * stays put; everything else keeps moving normally.
 */
public final class PhotoCapture {

	private static final int IDLE = 0;
	private static final int RESIZING = 1;
	private static final int EXPOSING = 2;
	private static final int DEVELOP = 3;

	private static volatile int phase = IDLE;
	private static volatile boolean grabQueued = false;
	private static volatile boolean chainReady = false;
	private static int waitFrames = 0;
	private static final int MAX_WAIT_FRAMES = 24;
	/** Hard ceiling on the resize wait so a stuck resize fails loudly instead of hanging. */
	private static int resizeWaitFrames = 0;
	private static final int MAX_RESIZE_WAIT_FRAMES = 200;

	private static int savedWinW = 0;
	private static int savedWinH = 0;
	private static boolean windowResized = false;

	// --- long exposure: real wall-clock time, no world freeze, no tick skipping ---
	private static boolean longExposure = false;
	private static int subFrames = 0;
	private static int stacked = 0;
	private static int lastStackFrames = 0;
	private static long expoStartMs = 0L;
	private static long totalExposureMs = 0L;
	/** A few frames to let the shader pack settle after the resize before the exposure
	 *  clock starts, so the settle time isn't stolen from the requested shutter length. */
	private static int warmupLeft = 0;
	private static volatile boolean readbackInFlight = false;
	/** Decided once per frame, before the HUD renders — see {@link #beginFrame()}. */
	private static volatile boolean sampleThisFrame = false;
	private static final ExposureStack STACK = new ExposureStack();
	private static GpuTexture stackTex;
	private static GpuTextureView stackView;

	private PhotoCapture() {
	}

	private static volatile File lastSaved;
	private static volatile int savedCount;

	/** The photo file written last (null before the first), once it is completely on disk. */
	public static File lastSavedFile() {
		return lastSaved;
	}

	/** How many photos have been written this session. */
	public static int savedCount() {
		return savedCount;
	}

	private static volatile String lastNote = "";

	/** What the last photo did about its size (test and log). */
	public static String lastNote() {
		return lastNote;
	}

	public static void request() {
		if (phase != IDLE) {
			return;
		}
		PanelSounds.shutter();
		double sec = FilterSession.getShutterSeconds();
		longExposure = LongExposure.armed(sec);
		subFrames = longExposure ? LongExposure.subFrames(sec) : 1;
		totalExposureMs = Math.round(sec * 1000.0);
		stacked = 0;
		warmupLeft = 3;
		plan();
		phase = RESIZING;
		grabQueued = false;
		chainReady = false;
		waitFrames = 0;
		resizeWaitFrames = 0;
		windowResized = false;
		readbackInFlight = false;
		sampleThisFrame = false;
	}

	public static boolean wantsBigFrame() {
		return phase != IDLE;
	}

	/** True only while a long exposure is stacking raw sub-frames — the effect chain is
	 *  held off then (each sub-frame must be the raw, ungraded scene) and the stack is
	 *  graded once at the end, in {@link #developStack}. */
	public static boolean isLongExposureStacking() {
		return phase == EXPOSING && longExposure;
	}

	/** True only during the real-time wait, on a frame that will NOT be grabbed as a
	 *  sample — the one window where a progress readout is safe to show without it
	 *  baking into the accumulated image. */
	public static boolean showProgressThisFrame() {
		return phase == EXPOSING && longExposure && warmupLeft <= 0 && !sampleThisFrame;
	}

	public static float exposureElapsedSeconds() {
		return (float) Math.max(0.0, (System.currentTimeMillis() - expoStartMs) / 1000.0);
	}

	public static float exposureTotalSeconds() {
		return (float) (totalExposureMs / 1000.0);
	}

	/** Real window size before the capture resize (0 if not resized yet / fullscreen). */
	public static int savedWindowWidth() {
		return savedWinW;
	}

	public static int savedWindowHeight() {
		return savedWinH;
	}

	/** The window/framebuffer size the capture renders at. Long exposure is capped smaller. */
	public static int overrideWidth() {
		return renderSize()[0];
	}

	public static int overrideHeight() {
		return renderSize()[1];
	}

	// ---- the size this photo is drawn at, decided once when the shutter is pressed ----
	/** Graphics memory one drawn pixel of the big frame takes, in bytes. MEASURED 2026-12-12 on an RTX 5070 (free
	 *  memory before the photo minus the lowest during it, over the added pixels): plain game 61-62 at every size;
	 *  Iris + Alpha Piscium 608-632 at 2 megapixels, 422 at 9.8. Other packs differ: after each photo the figure
	 *  measured for the pack in use replaces the starting one. */
	static final double BYTES_PER_PIXEL_PACK = 640.0;
	static final double BYTES_PER_PIXEL_PLAIN = 64.0;
	private static double learnedPack = 0.0;
	/** Memory left alone for the rest of the PC (this mod's choice, not a measurement). */
	static final int RESERVE_MB = 1024;
	/** Where the driver can't say how much is free (not NVIDIA or AMD): the most pixels drawn with a shader pack,
	 *  2560x1708 = about 2.7 GB at the measured 640 bytes a pixel. ESTIMATE: what such a card has free is not known. */
	static final long BLIND_PIXELS_PACK = 2560L * 1708L;

	private static int planW, planH, planSs = 1;
	private static int freeBeforeMb = -1, freeLowMb = -1;

	/** Pick the drawn size for the photo about to be taken: the chosen size, then less supersampling, then a
	 *  smaller photo, until the frame fits the free graphics memory. */
	private static void plan() {
		int outW = Framing.outputWidth(), outH = Framing.outputHeight();
		int ss = Framing.effectiveSupersample();
		if (longExposure) {
			// a long exposure adds up whole frames on the CPU: drawn at the photo's size, long edge capped
			ss = 1;
			int edge = Math.max(outW, outH);
			if (edge > LongExposure.MAX_EDGE) {
				double k = (double) LongExposure.MAX_EDGE / edge;
				outW = (int) Math.round(outW * k) & ~1;
				outH = (int) Math.round(outH * k) & ~1;
			}
		}
		boolean pack = ShaderPackCompat.shaderPackActive();
		double bpp = pack ? (learnedPack > 0 ? learnedPack : BYTES_PER_PIXEL_PACK) : BYTES_PER_PIXEL_PLAIN;
		planPack = pack;
		int free = GpuMemory.freeMb();
		freeBeforeMb = free;
		freeLowMb = free;
		long most = free >= 0 ? (long) (Math.max(0, free - RESERVE_MB) * 1048576.0 / bpp)
				: pack ? BLIND_PIXELS_PACK : Long.MAX_VALUE;
		Window win = Minecraft.getInstance().getWindow();
		most = Math.max(most, (long) win.getScreenWidth() * win.getScreenHeight());   // never below the live view
		int ss0 = ss;
		while (ss > 1 && (long) outW * ss * outH * ss > most) {
			ss >>= 1;
		}
		int w = outW, h = outH;
		if ((long) w * h > most) {
			double k = Math.sqrt((double) most / ((double) w * h));
			w = Math.max(2, (int) (w * k) & ~1);
			h = Math.max(2, (int) (h * k) & ~1);
		}
		planSs = ss;
		planW = w * ss;
		planH = h * ss;
		sizeNote = "";
		if (w != outW) {
			sizeNote = "Photo made " + w + "×" + h + ": not enough graphics memory for " + outW + "×" + outH;
		} else if (ss != ss0) {
			sizeNote = "Supersample ×" + ss + " used: not enough graphics memory for ×" + ss0;
		}
		lastNote = String.format(java.util.Locale.ROOT, "asked %dx%d x%d, drawn %dx%d (x%d), free %d MB, %s%s",
				outW, outH, ss0, planW, planH, ss, free, pack ? "shader pack" : "plain", longExposure ? ", long exposure" : "");
		Photomode.LOGGER.info("[Photomode] photo size: {}", lastNote);
		Photomode.LOGGER.info("[Photomode] driver memory figures: {}", GpuMemory.describe());
	}

	private static String sizeNote = "";
	private static boolean planPack = false;

	private static int[] renderSize() {
		if (phase == IDLE) {
			int ss = Framing.effectiveSupersample();
			return new int[] {Framing.outputWidth() * ss, Framing.outputHeight() * ss};
		}
		return new int[] {planW, planH};
	}

	/** Downscale applied when grabbing (1 for long exposure — it renders at output size). */
	private static int grabDownscale() {
		return planSs;
	}

	public static void ensureWindowSized() {
		if (phase == IDLE || windowResized) {
			return;
		}
		windowResized = true;
		Window w = Minecraft.getInstance().getWindow();
		// Record the real size even in fullscreen — the framebuffer is still spoofed to
		// the capture size, and a restore needs the original.
		savedWinW = w.getScreenWidth();
		savedWinH = w.getScreenHeight();
		if (w.isFullscreen()) {
			return;
		}
		GLFW.glfwSetWindowSize(w.handle(), overrideWidth(), overrideHeight());
	}

	private static void restoreWindow() {
		if (savedWinW <= 0) {
			return;
		}
		Window w = Minecraft.getInstance().getWindow();
		if (!w.isFullscreen()) {
			GLFW.glfwSetWindowSize(w.handle(), savedWinW, savedWinH);
		}
		savedWinW = 0;
		savedWinH = 0;
	}

	/** Called from the effect-chain hooks once the chain has run at the full capture
	 *  size (and, on the shader-pack path, with the real OS window caught up too). */
	public static void markChainReady() {
		if (phase == RESIZING || phase == DEVELOP) {
			chainReady = true;
		}
	}

	/** Called at the HEAD of {@code Minecraft.renderFrame}, before anything — including
	 *  the HUD — renders this frame. Decides, with no side effects yet, whether this
	 *  frame's render should be grabbed as the next long-exposure sub-frame, so the
	 *  HUD-suppression mixin and the overlay can hide the progress readout on exactly
	 *  that one frame and never bake it into the accumulated image. */
	public static void beginFrame() {
		sampleThisFrame = false;
		if (phase != EXPOSING || !longExposure || readbackInFlight
				|| stacked >= subFrames || warmupLeft > 0) {
			return;
		}
		long targetElapsed = Math.round((double) (stacked + 1) * totalExposureMs / subFrames);
		if (System.currentTimeMillis() - expoStartMs >= targetElapsed) {
			sampleThisFrame = true;
		}
	}

	/** Called at the end of {@code renderFrame}. Drives the state machine: wait for the
	 *  resize, run the exposure (real time for a long exposure), then grab. */
	public static void tick(RenderTarget mainTarget) {
		if (phase == IDLE || mainTarget == null) {
			return;
		}
		boolean atSize = mainTarget.width == overrideWidth() && mainTarget.height == overrideHeight();
		if (freeBeforeMb >= 0) {
			int f = GpuMemory.freeMb();
			if (f >= 0 && f < freeLowMb) {
				freeLowMb = f;
			}
		}

		if (phase == RESIZING) {
			if (!atSize) {
				if (resizeWaitFrames++ >= MAX_RESIZE_WAIT_FRAMES) {
					Photomode.LOGGER.error(
							"[Photomode] capture resize timed out ({}x{} never reached {}x{})",
							mainTarget.width, mainTarget.height, overrideWidth(), overrideHeight());
					announce(Minecraft.getInstance(), "Capture resize timed out — see log");
					reset();
				}
				return;
			}
			if (!longExposure) {
				grabIfReady(mainTarget);
				return;
			}
			// Begin the real exposure: the world is never frozen or stepped, so whatever
			// actually happens for the shutter's real duration blurs/trails naturally.
			STACK.begin(mainTarget.width, mainTarget.height);
			phase = EXPOSING;
			return;
		}

		if (phase == EXPOSING) {
			if (!atSize) {
				return;
			}
			if (warmupLeft > 0) {
				warmupLeft--;
				if (warmupLeft == 0) {
					expoStartMs = System.currentTimeMillis(); // the shutter "opens" now
				}
				return;
			}
			if (readbackInFlight) {
				return;
			}
			if (stacked < subFrames) {
				if (!sampleThisFrame) {
					return; // not due for the next sample yet — see beginFrame()
				}
				readbackInFlight = true;
				try {
					Screenshot.takeScreenshot(mainTarget, 1, image -> {
						try (image) {
							STACK.add(image);
						} catch (Throwable t) {
							Photomode.LOGGER.warn(
									"[Photomode] stack add failed: {}", t.toString());
						} finally {
							stacked++;
							readbackInFlight = false;
						}
					});
				} catch (Throwable t) {
					readbackInFlight = false;
					Photomode.LOGGER.warn(
							"[Photomode] stack readback failed: {}", t.toString());
					stacked = subFrames; // bail to develop
				}
				return;
			}
			// stacking done -> develop the averaged image, then grab it like a normal shot.
			developStack(mainTarget.width, mainTarget.height);
			phase = DEVELOP;
			return;
		}

		if (phase == DEVELOP) {
			grabIfReady(mainTarget);
		}
	}

	private static void developStack(int w, int h) {
		try {
			lastStackFrames = STACK.frames();
			NativeImage stackedImage = STACK.finish();
			if (stackTex == null || stackTex.getWidth(0) != w || stackTex.getHeight(0) != h) {
				closeStackTex();
				stackTex = RenderSystem.getDevice().createTexture("photomode long-exposure",
						GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING,
						GpuFormat.RGBA8_UNORM, w, h, 1, 1);
			}
			RenderSystem.getDevice().createCommandEncoder().writeToTexture(stackTex, stackedImage);
			stackedImage.close();
			stackView = RenderSystem.getDevice().createTextureView(stackTex);
			FilterSession.setColorViewOverride(stackView);
			chainReady = false;
			waitFrames = 0;
		} catch (Throwable t) {
			Photomode.LOGGER.error(
					"[Photomode] developing the exposure stack failed", t);
		}
	}

	private static void grabIfReady(RenderTarget mainTarget) {
		if (grabQueued) {
			return;
		}
		if (mainTarget.width != overrideWidth() || mainTarget.height != overrideHeight()) {
			return;
		}
		if (!chainReady && waitFrames++ < MAX_WAIT_FRAMES) {
			return;
		}
		if (!chainReady) {
			Photomode.LOGGER.warn(
					"[Photomode] capturing without a confirmed effect-chain pass");
		}

		grabQueued = true;
		if (freeBeforeMb >= 0) {
			int f = GpuMemory.freeMb();
			freeLowMb = f >= 0 ? Math.min(freeLowMb, f) : freeLowMb;
			Window win = Minecraft.getInstance().getWindow();
			long extra = (long) mainTarget.width * mainTarget.height - (long) savedWinW * savedWinH;
			double measured = extra > 0 ? (freeBeforeMb - freeLowMb) * 1048576.0 / extra : 0.0;
			if (planPack && extra > 1_000_000L && measured > 32.0) {
				learnedPack = Math.min(measured, 4096.0);
			}
			lastNote += String.format(java.util.Locale.ROOT, "; lowest free %d MB = %.0f bytes a pixel", freeLowMb, measured);
			Photomode.LOGGER.info("[Photomode] photo memory: {}", lastNote);
		}
		String note = sizeNote;
		int ss = grabDownscale();
		int outW = mainTarget.width / ss;
		int outH = mainTarget.height / ss;
		String modeNote = longExposure ? "  (long exposure · " + lastStackFrames + " frames)" : "";

		Screenshot.takeScreenshot(mainTarget, ss, image -> {
			finishCapture();
			try {
				Minecraft mc = Minecraft.getInstance();
				File dir = new File(mc.gameDirectory, "screenshots");
				// the time stamp is to the second: a second photo in the same second gets _2, _3 ...
				String stamp = Util.getFilenameFormattedDateTime();
				File named = new File(dir, stamp + ".png");
				for (int n = 2; named.exists(); n++) {
					named = new File(dir, stamp + "_" + n + ".png");
				}
				File file = named;
				Util.ioPool().execute(() -> {
					try (image) {
						dir.mkdirs();
						image.writeToFile(file);
						lastSaved = file;
						savedCount++;
						mc.execute(() -> announce(mc, note.isEmpty() ? "Saved  " + file.getName() + "   " + outW + "×" + outH + modeNote : note));
					} catch (Exception e) {
						Photomode.LOGGER.error("[Photomode] failed to save photo", e);
						mc.execute(() -> announce(mc, "Photo save failed — see log"));
					}
				});
			} catch (Exception e) {
				Photomode.LOGGER.error("[Photomode] capture failed", e);
				image.close();
			}
		});
	}

	/** Runs in the screenshot callback: tear the capture state down. */
	private static void finishCapture() {
		FilterSession.setColorViewOverride(null);
		closeStackView();
		STACK.reset();
		restoreWindow();
		phase = IDLE;
		grabQueued = false;
		longExposure = false;
	}

	public static void reset() {
		FilterSession.setColorViewOverride(null);
		closeStackView();
		STACK.reset();
		restoreWindow();
		phase = IDLE;
		grabQueued = false;
		chainReady = false;
		waitFrames = 0;
		resizeWaitFrames = 0;
		windowResized = false;
		stacked = 0;
		readbackInFlight = false;
		sampleThisFrame = false;
		longExposure = false;
	}

	private static void closeStackView() {
		if (stackView != null) {
			try {
				stackView.close();
			} catch (Throwable ignored) {
			}
			stackView = null;
		}
	}

	private static void closeStackTex() {
		if (stackTex != null) {
			try {
				stackTex.close();
			} catch (Throwable ignored) {
			}
			stackTex = null;
		}
	}

	private static void announce(Minecraft mc, String text) {
		Toast.show(text);   // photo mode's own notice line, not the game's action bar
	}
}
