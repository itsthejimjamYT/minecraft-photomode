package com.itsthejimjam.photomode;

import java.io.File;

import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.blaze3d.platform.NativeImage;
import com.mojang.blaze3d.platform.Window;
import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.textures.GpuTexture;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;
import net.minecraft.client.Screenshot;
import net.minecraft.client.renderer.PostChain;
import net.minecraft.network.chat.Component;
import net.minecraft.util.Util;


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
	/**
	 * With a shader pack, frames drawn at the photo's size before it is taken: a pack starts its own exposure, clouds
	 * and other smoothing over frames again when the picture changes size, so the first frame at the new size is
	 * darker and has no clouds (James 2026-12-13: "in game preview vs actual photo, much different").
	 */
	public static int packSettleFrames = 90;
	private static int packSettled = 0;
	private static boolean packNeedsSettle = false;
	private static final int MAX_WAIT_FRAMES = 24;
	/** Hard ceiling on the resize wait so a stuck resize fails loudly instead of hanging. */
	private static int resizeWaitFrames = 0;
	private static final int MAX_RESIZE_WAIT_FRAMES = 200;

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
		if (phase != IDLE || !FilterSession.isActive()) {
			return;
		}
		if (Timeline.exportRunning()) {   // a photo draws the game at its own size, and the video would show a corner of that
			Toast.error("Not while a video is exported");
			return;
		}
		PanelSounds.shutter();
		shot++;
		progressAt = System.currentTimeMillis();
		double sec = FilterSession.getShutterSeconds();
		longExposure = LongExposure.armed(sec);
		subFrames = longExposure ? LongExposure.subFrames(sec) : 1;
		totalExposureMs = Math.round(sec * 1000.0);
		stacked = 0;
		warmupLeft = 3;
		plan(false);
		if (tiled && Timeline.playing) {
			Timeline.stop(false);   // its tiles must all be drawn from one place
		}
		if (tiled && FreeCam.canFreeze() && !FreeCam.worldFrozen()) {
			FreeCam.setWorldFrozen(true);   // spec 7b.4: time is frozen for a tiled photo and let go after
			frozeForShot = true;
		}
		phase = RESIZING;
		grabQueued = false;
		chainReady = false;
		waitFrames = 0;
		packSettled = 0;
		var live = Mc.main();
		if (live == null || live.width != planW || live.height != planH || tiled) {
			HeldFrame.hold();   // the window keeps the live picture while the game draws at the photo's size
		}
		packNeedsSettle = ShaderPackCompat.shaderPackActive() && !longExposure
				&& (live == null || live.width != planW || live.height != planH);
		resizeWaitFrames = 0;
		readbackInFlight = false;
		sampleThisFrame = false;
	}

	public static boolean wantsBigFrame() {
		return phase != IDLE;
	}

	/** A 16-bit photo can be taken now (not a double exposure: that blend is 8-bit; not a raw long-exposure frame). */
	public static boolean wants16() {
		return phase != IDLE && doubleExposure == 0 && !isLongExposureStacking();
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

	/** The window's real size while a photo is taken ({@code Window} then answers with the photo's); 0 at other times. */
	public static int savedWindowWidth() {
		return phase != IDLE ? realW : 0;
	}

	public static int savedWindowHeight() {
		return phase != IDLE ? realH : 0;
	}

	/** The window as it was when the photo was asked for: the field of view of every frame of the photo is worked
	 *  out from it, so the photo holds what the bars showed. */
	private static int realW, realH;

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
	/** Long-edge cap of a shader-pack photo: Realistic Digital Camera's MAX_CAPTURE_EDGE (Framing.java). */
	public static int PACK_MAX_EDGE = 8192;
	/** Where the driver can't say how much is free (not NVIDIA or AMD): the most pixels drawn with a shader pack,
	 *  2560x1708 = about 2.7 GB at the measured 640 bytes a pixel. ESTIMATE: what such a card has free is not known. */
	static final long BLIND_PIXELS_PACK = 2560L * 1708L;

	private static int planW, planH, planSs = 1;
	private static int freeBeforeMb = -1, freeLowMb = -1;

	// ---- tiled photo (spec 7b.4): N x N frames of the framed picture, each drawn with a margin, put together on the
	// graphics card (picture and depth), then blur / lights / look run once over the whole photo ----
	/** Margin drawn round each tile and thrown away, so a shader pack's screen effects have picture to read past the
	 *  tile's edge (the Zelda build overlaps its tiles by 48 px). */
	private static final int TILE_MARGIN = 48;
	private static final int TILING = 4;
	private static final int FINAL = 5;
	private static boolean tiled;
	private static int tN, tIndex, tSettle, tMx, tMy, tBw, tBh;
	private static boolean tCopyNow, tCopied, frozeForShot;
	private static GpuTexture bigColor, bigDepth, bigMask;
	private static GpuTextureView bigColorView, bigDepthView;
	private static com.mojang.blaze3d.pipeline.TextureTarget bigTarget;
	/** Advanced Settings, Settle Frames: frames waited before a tile is taken (spec 3.8: 0..8, default 2). */
	public static int settleFrames = 2;
	/** Test only: 1 = always one big frame, 2 = always tiles, 3 = tiles with no effects (the bare stitch). */
	public static int testRoute = 0;

	public static boolean tiling() {
		return phase == TILING || phase == FINAL;
	}

	/** While a tiled photo is taken the chain does not run on the game's frames. */
	public static boolean holdsChain() {
		return isLongExposureStacking() || tiling() || (tiled && phase == RESIZING);
	}

	/** What to put in front of the game's projection this frame, or null. */
	public static org.joml.Matrix4f tileMatrix() {
		if (!tiled || phase == IDLE) {
			return null;
		}
		// the game built its projection for the tile's shape (with margins); the whole photo has the frame's shape
		float sx = ((float) planW / planH) / ((float) tBw / tBh);
		org.joml.Matrix4f m = new org.joml.Matrix4f();
		if (phase == TILING && tIndex < tN * tN) {
			int i = tIndex % tN, j = tIndex / tN;   // j counts from the bottom
			float hx = (float) planW / (tN * tBw), hy = (float) planH / (tN * tBh);
			float cx = (2 * i + 1) / (float) tN - 1.0f, cy = (2 * j + 1) / (float) tN - 1.0f;
			m.scale(1.0f / hx, 1.0f / hy, 1.0f).translate(-cx, -cy, 0.0f);
		}
		return m.scale(sx, 1.0f, 1.0f);
	}

	/** Pick the drawn size for the photo about to be taken: one big frame where it fits the free graphics memory,
	 *  else tiles, else a smaller photo. */
	private static void plan(boolean preview) {
		realW = Minecraft.getInstance().getWindow().getWidth();
		realH = Minecraft.getInstance().getWindow().getHeight();
		int[] base = Framing.baseSize();
		int n = doubleExposure != 0 ? 1 : Framing.factor();
		int outW = base[0] * n, outH = base[1] * n;
		boolean pack = ShaderPackCompat.shaderPackActive();
		double bpp = pack ? (learnedPack > 0 ? learnedPack : BYTES_PER_PIXEL_PACK) : BYTES_PER_PIXEL_PLAIN;
		planPack = pack;
		int free = GpuMemory.freeMb();
		freeBeforeMb = free;
		freeLowMb = free;
		double budget = free >= 0 ? Math.max(0, free - RESERVE_MB) * 1048576.0 : -1;
		long most = free >= 0 ? (long) (budget / bpp) : pack ? BLIND_PIXELS_PACK : Long.MAX_VALUE;
		Window win = Minecraft.getInstance().getWindow();
		long live = (long) win.getScreenWidth() * win.getScreenHeight();
		most = Math.max(most, live);   // never below the live view
		int maxEdge = GpuMemory.maxTextureSize();
		if (pack) {
			// With a shader pack: one frame at the size asked for (hotsampling), as James's Realistic Digital Camera
			// does it ("we had it working fine with my camera mod", 2026-12-14): no free-memory cut (the driver pages
			// what doesn't fit), long edge capped at its MAX_CAPTURE_EDGE 8192 (its note: 15360 crashed a 12 GB card).
			// No tiles: the pack's own exposure, clouds and frame-to-frame smoothing differ in every tile.
			most = Long.MAX_VALUE;
			maxEdge = Math.min(maxEdge, PACK_MAX_EDGE);
		}
		tiled = false;
		sizeNote = "";
		int asked = n;
		if (longExposure) {
			// a long exposure adds up whole frames on the CPU: long edge capped; never tiled (spec 7b.4)
			int edge = Math.max(outW, outH);
			if (edge > LongExposure.MAX_EDGE) {
				double k = (double) LongExposure.MAX_EDGE / edge;
				outW = (int) Math.round(outW * k) & ~1;
				outH = (int) Math.round(outH * k) & ~1;
			}
		}
		boolean oneFrame = (long) outW * outH <= most && Math.max(outW, outH) <= maxEdge;
		if (testRoute == 1) {
			oneFrame = true;
		} else if (testRoute >= 2 && n > 1 && !longExposure) {
			oneFrame = false;
		}
		boolean canTile = !pack
				&& TileBlit.usable(Mc.colorTexture(Mc.main()));
		if (!oneFrame && n > 1 && !longExposure && canTile) {
			// tiles: each frame is the screen's size; what must fit is the whole photo's picture, depth and our own
			// passes (the plain game's measured figure covers those)
			long mostBig = free >= 0 ? (long) (budget / BYTES_PER_PIXEL_PLAIN) : Long.MAX_VALUE;
			while (n > 1 && ((long) base[0] * n * base[1] * n > mostBig || Math.max(base[0], base[1]) * n > maxEdge)
					&& testRoute < 2) {
				n--;
			}
			if (n > 1) {
				tiled = true;
				tN = n;
				tBw = base[0];
				tBh = base[1];
				tMx = TILE_MARGIN;
				tMy = Math.max(2, Math.round(TILE_MARGIN * (float) tBh / tBw) & ~1);
				planW = tBw + 2 * tMx;
				planH = tBh + 2 * tMy;
				planSs = 1;
				outW = base[0] * n;
				outH = base[1] * n;
			} else {
				outW = base[0];
				outH = base[1];
			}
			if (n != asked) {
				sizeNote = "Photo Size " + Framing.SIZE_OPTIONS[n - 1] + " used: not enough graphics memory for "
						+ Framing.SIZE_OPTIONS[asked - 1];
			}
		}
		if (!tiled) {
			int w = outW, h = outH;
			if (((long) w * h > most || Math.max(w, h) > maxEdge) && testRoute != 1) {
				double k = Math.min(Math.sqrt((double) most / ((double) w * h)), (double) maxEdge / Math.max(w, h));
				w = Math.max(2, (int) (w * k) & ~1);
				h = Math.max(2, (int) (h * k) & ~1);
				sizeNote = "Photo made " + w + "x" + h + (pack ? ": " + PACK_MAX_EDGE + " pixels is the most with a shader pack"
						: ": not enough graphics memory for " + outW + "x" + outH);
			}
			planSs = 1;
			planW = w;
			planH = h;
		}
		if (preview) {
			return;
		}
		lastNote = String.format(java.util.Locale.ROOT, "asked %s %dx%d, %s, drawn %dx%d, free %d MB, %s%s",
				Framing.SIZE_OPTIONS[asked - 1], base[0] * asked, base[1] * asked,
				tiled ? tN + "x" + tN + " tiles" : "one frame", planW, planH, free, pack ? "shader pack" : "plain",
				longExposure ? ", long exposure" : "");
		Photomode.LOGGER.info("[Photomode] photo size: {}", lastNote);
	}

	private static String sizeNote = "";
	private static int[] previewSize;
	private static long previewAt;
	private static String previewKey;

	/**
	 * The size the photo will really be saved at, worked out the same way as when the shutter is pressed (shader pack
	 * cap, graphics memory, tiles), for the Photo Size row: James 2026-12-14, "so people dont think theyre taking a
	 * 10,000 pixel photo and end up with 8k". Worked out again when the size, frame or pack changes, and once a second (free memory moves).
	 */
	public static int[] realSize() {
		if (phase != IDLE) {
			return tiled ? new int[] {tBw * tN, tBh * tN} : new int[] {planW, planH};
		}
		long now = System.currentTimeMillis();
		String key = Framing.outputWidth() + "x" + Framing.outputHeight() + " " + ShaderPackCompat.shaderPackActive()
				+ " " + doubleExposure + " " + PACK_MAX_EDGE;
		if (previewSize == null || now - previewAt > 1000 || !key.equals(previewKey)) {
			previewAt = now;
			previewKey = key;
			try {
				plan(true);   // only fills the plan fields, which nothing reads while no photo is being taken
				previewSize = tiled ? new int[] {tBw * tN, tBh * tN} : new int[] {planW, planH};
			} catch (Throwable t) {
				previewSize = new int[] {Framing.outputWidth(), Framing.outputHeight()};
			}
			tiled = false;
		}
		return previewSize;
	}
	private static final int[][] SIZE_FOR = new int[Framing.SIZE_OPTIONS.length][];
	private static long sizeForAt;
	private static String sizeForKey;

	/**
	 * The size a photo at Photo Size {@code index} (0 = Screen .. 3 = 4x) would really be saved at, for the row's list
	 * (James 2026-12-16: stop at the biggest size, show only the resolution). All four worked out together, once a
	 * second or when the frame / pack changes.
	 */
	public static int[] realSizeFor(int index) {
		long now = System.currentTimeMillis();
		int[] base = Framing.baseSize();
		String key = base[0] + "x" + base[1] + " " + ShaderPackCompat.shaderPackActive() + " " + doubleExposure + " "
				+ PACK_MAX_EDGE;
		if (phase == IDLE && (SIZE_FOR[0] == null || now - sizeForAt > 1000 || !key.equals(sizeForKey))) {
			sizeForAt = now;
			sizeForKey = key;
			int keep = Framing.getSizeIndex();
			try {
				for (int i = 0; i < SIZE_FOR.length; i++) {
					Framing.rawSizeIndex(i);
					try {
						plan(true);
						SIZE_FOR[i] = tiled ? new int[] {tBw * tN, tBh * tN} : new int[] {planW, planH};
					} catch (Throwable t) {
						SIZE_FOR[i] = new int[] {Framing.outputWidth(), Framing.outputHeight()};
					}
					tiled = false;
				}
			} finally {
				Framing.rawSizeIndex(keep);
			}
		}
		int[] r = SIZE_FOR[Math.max(0, Math.min(SIZE_FOR.length - 1, index))];
		return r != null ? r : new int[] {base[0], base[1]};
	}

	private static boolean planPack = false;

	private static int[] renderSize() {
		if (phase == IDLE) {
			return new int[] {Framing.outputWidth(), Framing.outputHeight()};
		}
		return new int[] {planW, planH};
	}


	/** Downscale applied when grabbing (1 for long exposure — it renders at output size). */
	private static int grabDownscale() {
		return planSs;
	}

	/** Called from the effect-chain hooks once the chain has run at the full capture
	 *  size. */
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
		if (menuInTheWay()) {
			return;
		}
		if (phase != IDLE) {
			int now = java.util.Objects.hash(phase, grabQueued, stacked, warmupLeft, waitFrames, packSettled, resizeWaitFrames, tIndex, tSettle, tCopied);
			if (now != progress) {
				progress = now;
				progressAt = System.currentTimeMillis();
			} else if (System.currentTimeMillis() - progressAt > STUCK_MS) {
				Photomode.LOGGER.error("[Photomode] photo stuck in step {} ({} of {} frames), given up", phase, stacked, subFrames);
				cancel("Photo cancelled: nothing happened for " + STUCK_MS / 1000 + " seconds");
				return;
			}
		}
		if (phase != EXPOSING || !longExposure || readbackInFlight
				|| stacked >= subFrames || warmupLeft > 0) {
			return;
		}
		long targetElapsed = Math.round((double) (stacked + 1) * totalExposureMs / subFrames);
		if (System.currentTimeMillis() - expoStartMs >= targetElapsed) {
			sampleThisFrame = true;
		}
	}

	/** Counts the photos: an answer from the graphics card for one that was dropped meanwhile is thrown away. */
	private static int shot;
	/** A photo that gets no further is given up after this long (this mod's choice). */
	private static final long STUCK_MS = 30_000L;
	private static int progress;
	private static long progressAt;

	/** The pause menu, the chat ...: it would be in the picture, and a paused world stands still in a long exposure. */
	private static boolean menuInTheWay() {
		if (phase == IDLE || grabQueued) {
			return false;
		}
		var screen = Mc.screen();
		if (screen == null || screen instanceof SettingsPanelScreen) {
			return false;
		}
		cancel("Photo cancelled: a menu was opened");
		return true;
	}

	/** Drop the photo being taken and say why; photo mode stays on. */
	private static void cancel(String why) {
		reset();
		Toast.error(why);
	}

	/** Called at the end of {@code renderFrame}. Drives the state machine: wait for the
	 *  resize, run the exposure (real time for a long exposure), then grab. */
	public static void tick(RenderTarget mainTarget) {
		if (phase == IDLE || mainTarget == null || menuInTheWay()) {   // (before 26.1 a key opens its menu between beginFrame and here)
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
			if (tiled) {
				// the first tile waits a little longer (spec 7b.4: 4 frames before the first)
				phase = TILING;
				tIndex = 0;
				tSettle = perTileSettle() + 4;
				tCopyNow = false;
				tCopied = false;
				Toast.show("Shooting tile 1/" + tN * tN + " (" + tBw * tN + "x" + tBh * tN + ")");
				return;
			}
			if (!longExposure) {
				grabIfReady(mainTarget);
				return;
			}
			// Begin the real exposure: the world is never frozen or stepped, so whatever
			// actually happens for the shutter's real duration blurs/trails naturally.
			try {
				STACK.begin(mainTarget.width, mainTarget.height);
			} catch (OutOfMemoryError e) {   // about 24 bytes a pixel of the game's own memory
				giveUp("Not enough memory for a long exposure this big: pick a smaller Photo Size", e);
				return;
			}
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
				int n = shot;
				try {
					Mc.screenshot(mainTarget, 1, image -> {
						if (phase != EXPOSING || n != shot) {
							image.close();
							return;
						}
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
			if (developStack(mainTarget.width, mainTarget.height)) {
				phase = DEVELOP;
			}
			return;
		}

		if (phase == DEVELOP) {
			grabIfReady(mainTarget);
		}
		if (phase == TILING && atSize) {
			if (tCopied) {
				tCopied = false;
				tIndex++;
				tSettle = perTileSettle();
				if (tIndex >= tN * tN) {
					phase = FINAL;
				} else {
					Toast.show("Shooting tile " + (tIndex + 1) + "/" + tN * tN);
				}
			} else if (tSettle > 0) {
				tSettle--;
			} else {
				tCopyNow = true;   // the next frame is this tile, settled: its hook copies it
			}
		}
	}

	/** Spec 7b.4: 8 frames a tile; the plain game has nothing that builds up over frames, so the Settle Frames
	 *  setting alone there. */
	private static int perTileSettle() {
		return planPack ? Math.max(packSettleFrames, settleFrames) : settleFrames;
	}

	/** From the frame hooks, with this frame's finished picture and depth: put the tile in its place. */
	public static void copyTile(GpuTexture color, GpuTexture depth) {
		if (phase != TILING || !tCopyNow || color == null || depth == null
				|| color.getWidth(0) != planW || color.getHeight(0) != planH
				|| depth.getWidth(0) != planW || depth.getHeight(0) != planH) {
			return;
		}
		try {
			int outW = tBw * tN, outH = tBh * tN;
			if (bigColor == null) {
				var dev = RenderSystem.getDevice();
				bigColor = Mc.edges(dev.createTexture("photomode tiled picture",
						GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_COPY_SRC | GpuTexture.USAGE_TEXTURE_BINDING, color.getFormat(), outW, outH, 1, 1));
				bigDepth = Mc.edges(dev.createTexture("photomode tiled depth",
						GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, depth.getFormat(), outW, outH, 1, 1));
			}
			int i = tIndex % tN, j = tIndex / tN;
			TileBlit.copy(color, bigColor, tMx, tMy, i * tBw, j * tBh, tBw, tBh);
			TileBlit.copy(depth, bigDepth, tMx, tMy, i * tBw, j * tBh, tBw, tBh);
			GpuTexture mask = CharMask.outlineDepth();   // Lights > LIGHTS: the characters' depth, tile by tile
			if (mask != null && mask.getWidth(0) == planW && mask.getHeight(0) == planH) {
				if (bigMask == null) {
					bigMask = Mc.edges(RenderSystem.getDevice().createTexture("photomode tiled characters",
							GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, mask.getFormat(), outW, outH, 1, 1));
				}
				TileBlit.copy(mask, bigMask, tMx, tMy, i * tBw, j * tBh, tBw, tBh);
			}
			tCopyNow = false;
			tCopied = true;
		} catch (Throwable t) {
			Photomode.LOGGER.error("[Photomode] tiled photo: tile copy failed", t);
			Toast.show("Not enough memory for a tiled photo that big");
			reset();
		}
	}

	public static boolean wantsFinal() {
		return phase == FINAL && !grabQueued;
	}

	/** After the last tile: blur, lights and the look run once over the whole photo, then it is saved. */
	public static void runFinal(PostChain chain) {
		if (!wantsFinal() || bigColor == null) {
			return;
		}
		grabQueued = true;
		int outW = tBw * tN, outH = tBh * tN;
		try {
			var dev = RenderSystem.getDevice();
			bigColorView = dev.createTextureView(bigColor);
			bigDepthView = dev.createTextureView(bigDepth);
			bigTarget = Mc.target("photomode tiled photo", outW, outH, true);
			dev.createCommandEncoder().copyTextureToTexture(bigColor, Mc.colorTexture(bigTarget), 0, 0, 0, 0, 0, outW, outH);
			boolean sixteen = Photo16.isOurs(chain) && testRoute != 3;
			if (chain != null && testRoute != 3) {
				CharMask.setBig(bigMask);
				FilterSession.pushParams(chain);
				FilterSession.setColorViewOverride(bigColorView);
				FilterSession.setDepthViewOverride(bigDepthView);
				try {
					if (sixteen) {
						Photo16.process(chain, bigTarget, com.mojang.blaze3d.resource.GraphicsResourceAllocator.UNPOOLED);
					} else {
						chain.process(bigTarget, com.mojang.blaze3d.resource.GraphicsResourceAllocator.UNPOOLED);
					}
				} finally {
					FilterSession.setColorViewOverride(null);
					FilterSession.setDepthViewOverride(null);
					CharMask.setBig(null);
				}
			}
			noteMemory(outW, outH);
			Toast.show("Tiled photo " + outW + "x" + outH + " captured, saving...");
			String note = sizeNote;
			int n = shot;
			if (sixteen && Photo16.ready(outW, outH)) {
				Photo16.read(rgb -> {
					if (n != shot) {
						return;
					}
					finishCapture();
					save16(rgb, outW, outH, "", note, "tiled" + tN + "x" + tN);
				});
				return;
			}
			Mc.screenshot(bigTarget, 1, image -> {
				if (n != shot) {
					image.close();
					return;
				}
				finishCapture();
				save(image, outW, outH, "", note, "tiled" + tN + "x" + tN);
			});
		} catch (Throwable t) {
			Photomode.LOGGER.error("[Photomode] tiled photo failed", t);
			Toast.show("Tiled photo failed (see the log)");
			reset();
		}
	}

	private static void closeBig() {
		for (AutoCloseable c : new AutoCloseable[] {bigColorView, bigDepthView, bigColor, bigDepth, bigMask}) {
			try {
				if (c != null) {
					c.close();
				}
			} catch (Throwable ignored) {
			}
		}
		if (bigTarget != null) {
			try {
				bigTarget.destroyBuffers();
			} catch (Throwable ignored) {
			}
		}
		bigColorView = null;
		bigDepthView = null;
		bigColor = null;
		bigDepth = null;
		bigMask = null;
		bigTarget = null;
		if (frozeForShot) {
			frozeForShot = false;
			FreeCam.letWorldGo();
		}
		tiled = false;
	}

	private static void noteMemory(int w, int h) {
		if (freeBeforeMb < 0) {
			return;
		}
		int f = GpuMemory.freeMb();
		freeLowMb = f >= 0 ? Math.min(freeLowMb, f) : freeLowMb;
		long extra = (long) w * h - (long) realW * realH;
		double measured = extra > 0 ? (freeBeforeMb - freeLowMb) * 1048576.0 / extra : 0.0;
		if (planPack && !tiled && extra > 1_000_000L && measured > 32.0) {
			learnedPack = Math.min(measured, 4096.0);
		}
		lastNote += String.format(java.util.Locale.ROOT, "; lowest free %d MB = %.0f bytes a pixel", freeLowMb, measured);
		Photomode.LOGGER.info("[Photomode] photo memory: {}", lastNote);
	}

	/** No photo comes out of this one: say why, and put everything back. */
	private static void giveUp(String why, Throwable t) {
		Photomode.LOGGER.error("[Photomode] {}", why, t);
		finishCapture();
		Toast.error(why);
	}

	private static boolean developStack(int w, int h) {
		try {
			lastStackFrames = STACK.frames();
			NativeImage stackedImage = STACK.finish();
			if (stackTex == null || stackTex.getWidth(0) != w || stackTex.getHeight(0) != h) {
				closeStackTex();
				stackTex = Mc.texture("photomode long-exposure",
						GpuTexture.USAGE_COPY_DST | GpuTexture.USAGE_TEXTURE_BINDING, w, h);
			}
			Mc.upload(stackTex, stackedImage);
			stackedImage.close();
			stackView = RenderSystem.getDevice().createTextureView(stackTex);
			FilterSession.setColorViewOverride(stackView);
			chainReady = false;
			waitFrames = 0;
			return true;
		} catch (Throwable t) {
			giveUp("The long exposure could not be put together", t);
			return false;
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
		if (packNeedsSettle && packSettled < packSettleFrames) {
			if (packSettled == 0) {
				Toast.show("Developing...");
			}
			packSettled++;
			return;
		}

		grabQueued = true;
		noteMemory(mainTarget.width, mainTarget.height);
		String note = sizeNote;
		int n = shot;
		int ss = grabDownscale();
		int outW = mainTarget.width / ss;
		int outH = mainTarget.height / ss;
		String modeNote = longExposure ? "  (long exposure · " + lastStackFrames + " frames)" : "";
		String tag = String.format(java.util.Locale.ROOT, "f%d_%ss_iso%d", Math.round(FilterSession.getAperture() * 10.0f),
				FilterSession.getShutterLabel().replace('/', '-').replace("\"", ""), FilterSession.getIso());

		if (ss == 1 && Photo16.on() && doubleExposure == 0 && Photo16.ready(mainTarget.width, mainTarget.height)) {
			Photo16.read(rgb -> {
				if (n != shot) {
					return;
				}
				finishCapture();
				save16(rgb, outW, outH, modeNote, note, tag);
			});
			return;
		}
		Mc.screenshot(mainTarget, ss, image -> {
			if (n != shot) {
				image.close();
				return;
			}
			finishCapture();
			save(image, outW, outH, modeNote, note, tag);
		});
	}

	// ---- double exposure (spec 7b.3): the first photo is kept, the second is blended with it and saved ----
	/** 0 off, 1 waiting for the first photo, 2 waiting for the second. */
	private static int doubleExposure = 0;
	/** Test switch: a folder to write the two shots of a double exposure to, before the blend (null = off). */
	public static File doublePartsDir;
	private static NativeImage firstExposure;
	public static final String[] BLEND_OPTIONS = {"Even", "Screen", "Lighten", "Darken"};
	public static int doubleBlend = 0;
	/** Second shot's share = (index + 1) x 10 %. */
	public static int doubleBalance = 4;

	public static boolean doubleOn() {
		return doubleExposure != 0;
	}

	public static String doubleLabel() {
		return doubleExposure == 0 ? "Off" : doubleExposure == 1 ? "First shot" : "Second shot";
	}

	public static void toggleDouble() {
		if (doubleExposure != 0) {
			doubleOff();
		} else {
			doubleExposure = 1;
			Toast.show("Double exposure: take two photos at screen size");
		}
	}

	public static void doubleOff() {
		doubleExposure = 0;
		DoubleGhost.clear();
		if (firstExposure != null) {
			firstExposure.close();
			firstExposure = null;
		}
	}

	private static double lin(int c) {
		double v = c / 255.0;
		return v <= 0.04045 ? v / 12.92 : Math.pow((v + 0.055) / 1.055, 2.4);
	}

	private static int srgb(double v) {
		v = Math.max(0.0, Math.min(1.0, v));
		return (int) Math.round((v <= 0.0031308 ? v * 12.92 : 1.055 * Math.pow(v, 1.0 / 2.4) - 0.055) * 255.0);
	}

	/**
	 * Blend the second photo into the first, in place of the second: the Zelda build's Accumulator::Blend
	 * (core\src\logic\Shutter.cpp). Even = a mix by the second shot's share in linear light; Screen / Lighten /
	 * Darken work on the display values with the second shot scaled by twice its share (50 % = the plain blend).
	 */
	private static void blend(NativeImage first, NativeImage second) {
		float share = Math.max(0.0f, Math.min(1.0f, (doubleBalance + 1) / 10.0f));
		float k = share * 2.0f;
		double[] lut = new double[256];
		for (int i = 0; i < 256; i++) {
			lut[i] = lin(i);
		}
		for (int y = 0; y < second.getHeight(); y++) {
			for (int x = 0; x < second.getWidth(); x++) {
				int pa = Mc.pixel(first, x, y), pb = Mc.pixel(second, x, y);
				int out = 0xFF000000;
				for (int sh = 0; sh <= 16; sh += 8) {
					out |= blendChannel((pa >> sh) & 0xFF, (pb >> sh) & 0xFF, lut, share, k) << sh;
				}
				Mc.setPixel(second, x, y, out);
			}
		}
	}

	private static int blendChannel(int ca, int cb, double[] lut, float share, float k) {
		if (doubleBlend <= 0) {
			return srgb(lut[ca] * (1.0 - share) + lut[cb] * share);
		}
		float a = ca / 255.0f, b = cb / 255.0f, o;
		if (doubleBlend == 1) {
			o = 1.0f - (1.0f - a) * (1.0f - Math.min(1.0f, b * k));
		} else if (doubleBlend == 2) {
			o = Math.max(a, Math.min(1.0f, b * k));
		} else {
			o = Math.min(a, Math.max(0.0f, Math.min(1.0f, 1.0f - (1.0f - b) * k)));
		}
		return Math.round(Math.max(0.0f, Math.min(1.0f, o)) * 255.0f);
	}

	/** Test: each blend at 30 % and 50 % for the channel pairs (40, 200), (200, 40), (128, 128). */
	public static String testBlendText() {
		double[] lut = new double[256];
		for (int i = 0; i < 256; i++) {
			lut[i] = lin(i);
		}
		int keep = doubleBlend;
		StringBuilder sb = new StringBuilder();
		for (int m = 0; m < 4; m++) {
			doubleBlend = m;
			sb.append(BLEND_OPTIONS[m]).append(':');
			for (float share : new float[] {0.3f, 0.5f}) {
				for (int[] p : new int[][] {{40, 200}, {200, 40}, {128, 128}}) {
					sb.append(' ').append(blendChannel(p[0], p[1], lut, share, share * 2.0f));
				}
			}
			sb.append("  ");
		}
		doubleBlend = keep;
		return sb.toString().trim();
	}

	// ---- where photos go (Shot tab, Save To) ----
	private static File saveDir;

	public static File saveDir() {
		if (saveDir == null) {
			String s = JbsConfig.photoDir();
			saveDir = s == null || s.isEmpty() ? defaultDir() : new File(s);
		}
		return saveDir;
	}

	public static File defaultDir() {
		return new File(Minecraft.getInstance().gameDirectory, "screenshots");
	}

	public static void setSaveDir(File dir) {
		saveDir = dir == null ? defaultDir() : dir;
		JbsConfig.setPhotoDir(dir == null ? "" : dir.getAbsolutePath());
		Toast.show("Photos go to " + saveDir.getAbsolutePath());
	}

	/** Write the photo on the game's file thread and say so. */
	private static void save(NativeImage image, int outW, int outH, String modeNote, String note, String tag) {
		try {
			Minecraft mc = Minecraft.getInstance();
			if (doubleExposure == 1) {
				firstExposure = image;
				doubleExposure = 2;
				mc.execute(() -> {
					if (firstExposure == image) {
						DoubleGhost.set(image);   // shown over the view until the second shot
					}
					announce(mc, "First exposure kept. Line up the second photo.");
				});
				return;
			}
			boolean second = doubleExposure == 2 && firstExposure != null;
			if (second && (firstExposure.getWidth() != image.getWidth() || firstExposure.getHeight() != image.getHeight())) {
				image.close();
				mc.execute(() -> announce(mc, "Use the first exposure's aspect and render size, or cancel Double Exposure"));
				return;
			}
			NativeImage first = second ? firstExposure : null;
			if (second) {
				firstExposure = null;
				doubleExposure = 0;
				mc.execute(DoubleGhost::clear);
			}
			File dir = saveDir();
			// the time stamp is to the second: a second photo in the same second gets _2, _3 ...
			String stamp = fileStem() + "_" + (second ? "double" : tag);
			File named = new File(dir, stamp + ".png");
			for (int n = 2; named.exists(); n++) {
				named = new File(dir, stamp + "_" + n + ".png");
			}
			File file = named;
			Util.ioPool().execute(() -> {
				try (image) {
					if (first != null) {
						try (first) {
							if (doublePartsDir != null) {
								first.writeToFile(new File(doublePartsDir, "dx_part1.png"));
								image.writeToFile(new File(doublePartsDir, "dx_part2.png"));
							}
							blend(first, image);
						}
					}
					dir.mkdirs();
					image.writeToFile(file);
					lastSaved = file;
					savedCount++;
					mc.execute(() -> announce(mc, note.isEmpty() ? "Saved " + file.getName() + modeNote : note));
				} catch (Throwable e) {   // also out of memory: say so
					Photomode.LOGGER.error("[Photomode] failed to save photo", e);
					mc.execute(() -> announce(mc, "Saving failed: " + file.getName()));
				}
			});
		} catch (Exception e) {
			Photomode.LOGGER.error("[Photomode] capture failed", e);
			image.close();
		}
	}

	/** A 16-bit photo (RGB, 16 bits a channel, big-endian rows top first): named as save() does, written on the
	 *  game's file thread. */
	/** Zelda's photo names (ImageWriter.cpp): {@code <game>_YYYYMMDD_HHMMSS}; the tag follows. */
	private static String fileStem() {
		return "Minecraft_" + java.time.LocalDateTime.now().format(java.time.format.DateTimeFormatter.ofPattern("yyyyMMdd_HHmmss"));
	}

	private static void save16(byte[] rgb, int w, int h, String modeNote, String note, String tag) {
		Minecraft mc = Minecraft.getInstance();
		if (rgb == null) {
			announce(mc, "Saving failed: the 16-bit photo could not be read (try PNG 8-bit)");
			return;
		}
		File dir = saveDir();
		String stamp = fileStem() + "_" + tag;
		File named = new File(dir, stamp + ".png");
		for (int n = 2; named.exists(); n++) {
			named = new File(dir, stamp + "_" + n + ".png");
		}
		File file = named;
		Util.ioPool().execute(() -> {
			try {
				dir.mkdirs();
				Photo16.writePng(file, rgb, w, h);
				lastSaved = file;
				savedCount++;
				mc.execute(() -> announce(mc, note.isEmpty() ? "Saved " + file.getName() + modeNote : note));
			} catch (Throwable e) {
				Photomode.LOGGER.error("[Photomode] failed to save photo", e);
				mc.execute(() -> announce(mc, "Saving failed: " + file.getName()));
			}
		});
	}

	/** Runs in the screenshot callback: tear the capture state down. */
	private static void finishCapture() {
		Photo16.forget();
		closeBig();
		FilterSession.setColorViewOverride(null);
		closeStackView();
		STACK.reset();
		phase = IDLE;
		grabQueued = false;
		longExposure = false;
	}

	public static void reset() {
		closeBig();
		FilterSession.setColorViewOverride(null);
		closeStackView();
		STACK.reset();
		phase = IDLE;
		grabQueued = false;
		chainReady = false;
		waitFrames = 0;
		resizeWaitFrames = 0;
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
