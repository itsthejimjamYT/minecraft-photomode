package com.itsthejimjam.photomode;

import java.io.File;
import java.lang.foreign.Arena;
import java.lang.foreign.FunctionDescriptor;
import java.lang.foreign.MemorySegment;
import java.lang.foreign.ValueLayout;
import java.lang.invoke.MethodHandles;
import java.lang.invoke.MethodType;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.ConcurrentLinkedQueue;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.stream.IntStream;

/**
 * Video recording as the Zelda build does it (spec 7b.2, VideoRecorder.cpp): an .mp4 with H.264 High through Windows
 * Media Foundation's sink writer (hardware encoder when present), NV12 input, the game's own sound (Windows process
 * loopback, Windows 10 2004+; falls back to everything on the speakers) as AAC 48 kHz stereo 192 kbit/s. Real time:
 * frames are taken at the chosen rate, a frame is left out when the encoder is behind (never waits). Bitrate =
 * clamp(w * h * fps * 0.12, 4, 120 Mbit/s), Zelda's ESTIMATE. Windows only (the feature is hidden elsewhere).
 */
public final class VideoRecorder {
	private VideoRecorder() {
	}

	private static final org.slf4j.Logger LOG = org.slf4j.LoggerFactory.getLogger("photomode");

	// GUIDs (Windows SDK 10.0.19041 mfapi.h / mfreadwrite.h)
	private static final String MF_MT_MAJOR_TYPE = "48eba18e-f8c9-4687-bf11-0a74c9f96a8f";
	private static final String MF_MT_SUBTYPE = "f7e34c9a-42e8-4714-b74b-cb29d72c35e5";
	private static final String MF_MT_AVG_BITRATE = "20332624-fb0d-4d9e-bd0d-cbf6786c102e";
	private static final String MF_MT_INTERLACE_MODE = "e2724bb8-e676-4806-b4b2-a8d6efb44ccd";
	private static final String MF_MT_FRAME_SIZE = "1652c33d-d6b2-4012-b834-72030849a37d";
	private static final String MF_MT_FRAME_RATE = "c459a2e8-3d2c-4e44-b132-fee5156c7bb0";
	private static final String MF_MT_PIXEL_ASPECT_RATIO = "c6376a1e-8d0a-4027-be45-6d9a0ad39bb6";
	private static final String MF_MT_MPEG2_PROFILE = "ad76a80b-2d5c-4e0b-b375-64e520137036";
	private static final String MF_MT_DEFAULT_STRIDE = "644b4e48-1e02-4516-b0eb-c01ca9d49ac6";
	private static final String MF_MT_AUDIO_BITS_PER_SAMPLE = "f2deb57f-40fa-4764-aa33-ed4f2d1ff669";
	private static final String MF_MT_AUDIO_SAMPLES_PER_SECOND = "5faeeae7-0290-4c31-9e8a-c534f68d9dba";
	private static final String MF_MT_AUDIO_NUM_CHANNELS = "37e48bf5-645e-4c5b-89de-ada9e29b696a";
	private static final String MF_MT_AUDIO_AVG_BYTES_PER_SECOND = "1aab75c8-cfef-451c-ab95-ac034b8e1731";
	private static final String MF_MT_AUDIO_BLOCK_ALIGNMENT = "322de230-9eeb-43bd-ab7a-ff412251541d";
	private static final String MF_READWRITE_ENABLE_HARDWARE_TRANSFORMS = "a634a91c-822b-41b9-a494-4de4643612b0";
	private static final String MF_SINK_WRITER_DISABLE_THROTTLING = "08b845d8-2b74-4afe-9d53-be16d2d5ae4f";
	private static final String MFMediaType_Video = "73646976-0000-0010-8000-00aa00389b71";
	private static final String MFMediaType_Audio = "73647561-0000-0010-8000-00aa00389b71";
	private static final int FOURCC_H264 = 0x34363248, FOURCC_NV12 = 0x3231564E, WAVE_PCM = 1, WAVE_HEAAC = 0x1610;
	// Audioclient.h / mmdeviceapi.h / objidlbase.h
	private static final String IID_IUnknown = "00000000-0000-0000-c000-000000000046";
	private static final String IID_IAudioClient = "1cb9ad4c-dbfa-4c32-b178-c2f568a703b2";
	private static final String IID_IAudioCaptureClient = "c8adbd64-e71e-48a0-a4de-185c395cd317";
	private static final String IID_IMMDeviceEnumerator = "a95664d2-9614-4f35-a746-de8db63617e6";
	private static final String CLSID_MMDeviceEnumerator = "bcde0395-e52f-467c-8e3d-c4579291692e";
	private static final String IID_IActivateCompletion = "41d949ab-9862-444a-80f6-c261334da5eb";
	private static final String IID_IAgileObject = "94ea2b94-e9cc-49e0-c0ff-ee64ca8f5b90";
	private static final int LOOPBACK = 0x00020000, AUTOCONVERTPCM = 0x80000000, SRC_DEFAULT_QUALITY = 0x08000000;
	private static final int RATE = 48000, CHANNELS = 2, BLOCK = 4;

	// IMFAttributes: 21 SetUINT32, 22 SetUINT64, 24 SetGUID. IMFSinkWriter: 3 AddStream, 4 SetInputMediaType,
	// 5 BeginWriting, 6 WriteSample, 11 Finalize. IMFSample: 36 SetSampleTime, 38 SetSampleDuration, 42 AddBuffer.
	// IMFMediaBuffer: 3 Lock, 4 Unlock, 6 SetCurrentLength.
	private static final int SET_U32 = 21, SET_U64 = 22, SET_GUID = 24;

	private static volatile Session current;
	private static volatile Session closing;

	public static boolean supported() {
		return Com.windows();
	}

	public static boolean recording() {
		return current != null;
	}

	public static boolean closingLast() {
		Session c = closing;
		return c != null && c.thread.isAlive();
	}

	/** Frame rate of the recording running now. */
	public static int fps() {
		Session s = current;
		return s == null ? 0 : s.fps;
	}

	/**
	 * Starts writing {@code file}. Waits until the encoder is ready (up to 3 s, as Zelda). Returns null, or an error text
	 * for the toast.
	 */
	public static String start(File file, int w, int h, int fps, boolean systemAudio, boolean audio) {
		if (current != null) {
			return "Already recording";
		}
		if (closingLast()) {
			return "The last video is still being closed";
		}
		Session s = new Session(file, w & ~1, h & ~1, fps, systemAudio, audio);
		s.thread.start();
		try {
			s.ready.await(3, TimeUnit.SECONDS);
		} catch (InterruptedException e) {
			Thread.currentThread().interrupt();
		}
		if (s.error != null) {
			return s.error;
		}
		if (!s.started) {
			s.stop = true;
			return "the encoder did not start in 3 s";
		}
		current = s;
		return null;
	}

	/** The frame number due now (frames counted at the recording's rate from its start), or -1: none due yet. */
	public static long claim() {
		Session s = current;
		if (s == null) {
			return -1;
		}
		long slot = (System.nanoTime() - s.t0) * s.fps / 1_000_000_000L;
		if (slot < s.nextFrame) {
			return -1;
		}
		s.nextFrame = slot + 1;
		return slot;
	}

	static void leftOut() {
		Session s = current;
		if (s != null) {
			s.dropped++;
		}
	}

	/**
	 * A frame read back from the game: RGBA 8-bit, rows bottom-up (OpenGL order), {@code w} x {@code h} (the recording's
	 * size), for frame number {@code slot} (from {@link #claim}). Left out if the encoder is behind.
	 */
	public static void offer(java.nio.ByteBuffer rgba, int w, int h, long slot) {
		Session s = current;
		if (s == null || w != s.w || h != s.h) {
			return;
		}
		byte[] buf = s.pool.poll();
		if (buf == null) {
			s.dropped++;
			return;
		}
		rgba.get(0, buf, 0, w * h * 4);
		if (!s.frames.offer(new Frame(buf, slot))) {
			s.pool.offer(buf);
			s.dropped++;
		}
	}

	/** Gets the text when a recording ends by itself with an error (on the writer thread). */
	static volatile java.util.function.Consumer<String> onFail;

	/** The game is closing: the file gets its end first (without it no player opens it). */
	static void finishNow() {
		stop(null);
		Session s = closing;
		if (s != null) {
			try {
				s.thread.join(8000);
			} catch (InterruptedException e) {
				Thread.currentThread().interrupt();
			}
		}
	}

	/** Stops; {@code done} gets the toast text (on the writer thread). */
	public static void stop(java.util.function.Consumer<String> done) {
		Session s = current;
		current = null;
		if (s == null) {
			return;
		}
		s.done = done;
		s.stop = true;
		closing = s;
	}

	private record Frame(byte[] rgba, long slot) {
	}

	private static final class Session {
		final File file;
		final int w, h, fps;
		final boolean systemAudio, audio;
		final Thread thread;
		final CountDownLatch ready = new CountDownLatch(1);
		final ArrayBlockingQueue<Frame> frames = new ArrayBlockingQueue<>(4);
		final ArrayBlockingQueue<byte[]> pool = new ArrayBlockingQueue<>(4);
		final ConcurrentLinkedQueue<byte[]> pcm = new ConcurrentLinkedQueue<>();
		volatile boolean stop, started;
		volatile String error;
		volatile java.util.function.Consumer<String> done;
		volatile long t0;
		volatile long nextFrame;
		volatile int dropped;
		int written;
		boolean soundOn;
		String soundNote = "";

		Session(File file, int w, int h, int fps, boolean systemAudio, boolean audio) {
			this.file = file;
			this.w = w;
			this.h = h;
			this.fps = fps;
			this.systemAudio = systemAudio;
			this.audio = audio;
			for (int i = 0; i < 4; i++) {
				pool.offer(new byte[w * h * 4]);
			}
			thread = new Thread(this::run, "photomode-video");
			thread.setDaemon(true);
		}

		void run() {
			String result;
			try (Arena a = Arena.ofConfined()) {
				result = write(a);
			} catch (Throwable t) {
				LOG.error("[Photomode] video recording failed", t);
				result = "Video recording ended early" + (t.getMessage() == null ? "" : ": " + t.getMessage());
				if (!started) {
					error = "Video recording could not start: " + t.getMessage();
				}
			}
			ready.countDown();
			java.util.function.Consumer<String> d = done;
			if (current == this) {   // nobody asked for the end: the disk is full, the encoder gave up ...
				current = null;
				d = onFail;
			}
			if (d != null && result != null) {
				d.accept(result);
			}
		}

		private void check(int hr, String what) {
			if (hr < 0) {
				throw new IllegalStateException(what + " failed (" + Com.hr(hr) + ")");
			}
		}

		private MemorySegment newType(Arena a, String major, int subFourcc) {
			MemorySegment pp = a.allocate(ValueLayout.ADDRESS);
			check(Com.fn("mfplat", "MFCreateMediaType", pp), "MFCreateMediaType");
			MemorySegment t = Com.out(pp);
			Com.call(t, SET_GUID, Com.guid(a, MF_MT_MAJOR_TYPE), Com.guid(a, major));
			Com.call(t, SET_GUID, Com.guid(a, MF_MT_SUBTYPE), Com.mediaGuid(a, subFourcc));
			return t;
		}

		private String write(Arena a) throws Exception {
			check(Com.fn("ole32", "CoInitializeEx", MemorySegment.NULL, 0), "CoInitializeEx");
			check(Com.fn("mfplat", "MFStartup", 0x00020070, 0), "MFStartup");
			MemorySegment writer = MemorySegment.NULL, audioClient = MemorySegment.NULL, capture = MemorySegment.NULL;
			Thread audioThread = null;
			boolean open = false;   // begun and not finished: the file has no end yet
			try {
				// the game's sound first: its stream must be added before writing starts
				if (audio) {
					MemorySegment[] got = Loopback.open(a, systemAudio);
					if (got != null) {
						audioClient = got[0];
						capture = got[1];
						soundOn = true;
					} else {
						soundNote = Loopback.lastError;
					}
				}
				MemorySegment pp = a.allocate(ValueLayout.ADDRESS);
				check(Com.fn("mfplat", "MFCreateAttributes", pp, 2), "MFCreateAttributes");
				MemorySegment attrs = Com.out(pp);
				Com.call(attrs, SET_U32, Com.guid(a, MF_READWRITE_ENABLE_HARDWARE_TRANSFORMS), 1);
				Com.call(attrs, SET_U32, Com.guid(a, MF_SINK_WRITER_DISABLE_THROTTLING), 1);
				file.getParentFile().mkdirs();
				check(Com.fn("mfreadwrite", "MFCreateSinkWriterFromURL", Com.wide(a, file.getAbsolutePath()), MemorySegment.NULL,
						attrs, pp), "MFCreateSinkWriterFromURL");
				Com.release(attrs);
				writer = Com.out(pp);

				int bitrate = (int) Math.max(4.0e6, Math.min(120.0e6, (double) w * h * fps * 0.12));
				MemorySegment out = newType(a, MFMediaType_Video, FOURCC_H264);
				Com.call(out, SET_U32, Com.guid(a, MF_MT_AVG_BITRATE), bitrate);
				Com.call(out, SET_U32, Com.guid(a, MF_MT_INTERLACE_MODE), 2);   // progressive
				Com.call(out, SET_U32, Com.guid(a, MF_MT_MPEG2_PROFILE), 100);  // eAVEncH264VProfile_High
				Com.call(out, SET_U64, Com.guid(a, MF_MT_FRAME_SIZE), ((long) w << 32) | h);
				Com.call(out, SET_U64, Com.guid(a, MF_MT_FRAME_RATE), ((long) fps << 32) | 1);
				Com.call(out, SET_U64, Com.guid(a, MF_MT_PIXEL_ASPECT_RATIO), (1L << 32) | 1);
				MemorySegment idx = a.allocate(ValueLayout.JAVA_INT);
				check(Com.call(writer, 3, out, idx), "AddStream (video)");
				int vStream = idx.get(ValueLayout.JAVA_INT, 0);
				Com.release(out);
				MemorySegment in = newType(a, MFMediaType_Video, FOURCC_NV12);
				Com.call(in, SET_U32, Com.guid(a, MF_MT_INTERLACE_MODE), 2);
				Com.call(in, SET_U32, Com.guid(a, MF_MT_DEFAULT_STRIDE), w);
				Com.call(in, SET_U64, Com.guid(a, MF_MT_FRAME_SIZE), ((long) w << 32) | h);
				Com.call(in, SET_U64, Com.guid(a, MF_MT_FRAME_RATE), ((long) fps << 32) | 1);
				Com.call(in, SET_U64, Com.guid(a, MF_MT_PIXEL_ASPECT_RATIO), (1L << 32) | 1);
				check(Com.call(writer, 4, vStream, in, MemorySegment.NULL), "SetInputMediaType (video)");
				Com.release(in);

				int aStream = -1;
				if (soundOn) {
					MemorySegment ao = newType(a, MFMediaType_Audio, WAVE_HEAAC);
					Com.call(ao, SET_U32, Com.guid(a, MF_MT_AUDIO_BITS_PER_SAMPLE), 16);
					Com.call(ao, SET_U32, Com.guid(a, MF_MT_AUDIO_SAMPLES_PER_SECOND), RATE);
					Com.call(ao, SET_U32, Com.guid(a, MF_MT_AUDIO_NUM_CHANNELS), CHANNELS);
					Com.call(ao, SET_U32, Com.guid(a, MF_MT_AUDIO_AVG_BYTES_PER_SECOND), 24000);   // 192 kbit/s
					MemorySegment ai = newType(a, MFMediaType_Audio, WAVE_PCM);
					Com.call(ai, SET_U32, Com.guid(a, MF_MT_AUDIO_BITS_PER_SAMPLE), 16);
					Com.call(ai, SET_U32, Com.guid(a, MF_MT_AUDIO_SAMPLES_PER_SECOND), RATE);
					Com.call(ai, SET_U32, Com.guid(a, MF_MT_AUDIO_NUM_CHANNELS), CHANNELS);
					Com.call(ai, SET_U32, Com.guid(a, MF_MT_AUDIO_BLOCK_ALIGNMENT), BLOCK);
					Com.call(ai, SET_U32, Com.guid(a, MF_MT_AUDIO_AVG_BYTES_PER_SECOND), RATE * BLOCK);
					int hr = Com.call(writer, 3, ao, idx);
					if (hr >= 0) {
						aStream = idx.get(ValueLayout.JAVA_INT, 0);
						hr = Com.call(writer, 4, aStream, ai, MemorySegment.NULL);
					}
					Com.release(ao);
					Com.release(ai);
					if (hr < 0) {
						soundOn = false;
						aStream = -1;
						soundNote = "the AAC encoder refused the sound (" + Com.hr(hr) + ")";
					}
				}
				check(Com.call(writer, 5), "BeginWriting");
				open = true;
				t0 = System.nanoTime();
				nextFrame = 0;
				if (soundOn) {
					final MemorySegment cap = capture, client = audioClient;
					audioThread = new Thread(() -> Loopback.pump(client, cap, this), "photomode-video-sound");
					audioThread.setDaemon(true);
					audioThread.start();
				}
				started = true;
				ready.countDown();
				LOG.info("[Photomode] video: writing {}x{} at {} fps, {} Mbit/s, sound {}", w, h, fps,
						bitrate / 1_000_000, soundOn ? (systemAudio ? "everything on the speakers" : "the game's own") : "off " + soundNote);

				int nv12 = w * h * 3 / 2;
				long audioWritten = 0;   // in sample frames
				while (true) {
					Frame f = frames.poll(5, TimeUnit.MILLISECONDS);
					if (f != null) {
						writeVideo(a, writer, vStream, f, nv12);
						pool.offer(f.rgba);
					}
					for (byte[] chunk; (chunk = pcm.poll()) != null; ) {
						audioWritten = writeAudio(a, writer, aStream, chunk, audioWritten);
					}
					if (stop && frames.isEmpty() && (audioThread == null || !audioThread.isAlive())) {
						for (byte[] chunk; (chunk = pcm.poll()) != null; ) {
							audioWritten = writeAudio(a, writer, aStream, chunk, audioWritten);
						}
						break;
					}
				}
				open = false;
				int hr = Com.call(writer, 11);   // Finalize
				double secs = written / (double) fps;
				if (written == 0) {
					return "Video recording saved no frames";
				}
				if (hr < 0) {
					return "Video recording ended early: finishing the file failed (" + Com.hr(hr) + ")";
				}
				LOG.info("[Photomode] video saved: {} ({} frames, {} left out, sound {} s)", file, written, dropped,
						String.format(java.util.Locale.ROOT, "%.1f", audioWritten / (double) RATE));
				return String.format(java.util.Locale.ROOT, "Saved %s (%.1f s%s) in %s", file.getName(), secs,
						dropped > 0 ? ", " + dropped + " frames left out" : "", file.getParent());
			} finally {
				stop = true;
				if (audioThread != null) {
					audioThread.join(2000);
				}
				if (open) {   // an error on the way: what was written so far may still play
					Com.call(writer, 11);
				}
				if (!audioClient.equals(MemorySegment.NULL)) {
					Com.call(audioClient, 11);   // Stop
				}
				Com.release(capture);
				Com.release(audioClient);
				Com.release(writer);
				Com.fn("mfplat", "MFShutdown");
				Com.fn("ole32", "CoUninitialize");
			}
		}

		private void writeVideo(Arena a, MemorySegment writer, int stream, Frame f, int bytes) {
			try (Arena fa = Arena.ofConfined()) {
				MemorySegment pp = fa.allocate(ValueLayout.ADDRESS);
				check(Com.fn("mfplat", "MFCreateMemoryBuffer", bytes, pp), "MFCreateMemoryBuffer");
				MemorySegment buf = Com.out(pp);
				MemorySegment data = fa.allocate(ValueLayout.ADDRESS);
				check(Com.call(buf, 3, data, MemorySegment.NULL, MemorySegment.NULL), "Lock");
				MemorySegment dst = Com.out(data).reinterpret(bytes);
				toNv12(f.rgba, w, h, dst);
				Com.call(buf, 4);
				Com.call(buf, 6, bytes);
				check(Com.fn("mfplat", "MFCreateSample", pp), "MFCreateSample");
				MemorySegment sample = Com.out(pp);
				Com.call(sample, 42, buf);
				Com.call(sample, 36, f.slot * 10_000_000L / fps);
				Com.call(sample, 38, 10_000_000L / fps);
				int hr = Com.call(writer, 6, stream, sample);
				Com.release(sample);
				Com.release(buf);
				check(hr, "WriteSample (video)");
				written++;
			}
		}

		private long writeAudio(Arena a, MemorySegment writer, int stream, byte[] chunk, long at) {
			if (stream < 0 || chunk.length == 0) {
				return at;
			}
			try (Arena fa = Arena.ofConfined()) {
				MemorySegment pp = fa.allocate(ValueLayout.ADDRESS);
				check(Com.fn("mfplat", "MFCreateMemoryBuffer", chunk.length, pp), "MFCreateMemoryBuffer");
				MemorySegment buf = Com.out(pp);
				MemorySegment data = fa.allocate(ValueLayout.ADDRESS);
				check(Com.call(buf, 3, data, MemorySegment.NULL, MemorySegment.NULL), "Lock");
				Com.out(data).reinterpret(chunk.length).copyFrom(MemorySegment.ofArray(chunk));
				Com.call(buf, 4);
				Com.call(buf, 6, chunk.length);
				check(Com.fn("mfplat", "MFCreateSample", pp), "MFCreateSample");
				MemorySegment sample = Com.out(pp);
				Com.call(sample, 42, buf);
				long frames = chunk.length / BLOCK;
				Com.call(sample, 36, at * 10_000_000L / RATE);
				Com.call(sample, 38, frames * 10_000_000L / RATE);
				Com.call(writer, 6, stream, sample);
				Com.release(sample);
				Com.release(buf);
				return at + frames;
			}
		}
	}

	/**
	 * sRGB 8-bit RGBA (rows bottom-up) -> NV12, BT.709 video range, Zelda's integer coefficients x128 (VideoRecorder.cpp
	 * ToNv12): Y = 16 + (23 R + 79 G + 8 B) / 128, U = 128 + (-13 R - 43 G + 56 B) / 128, V = 128 + (56 R - 51 G - 5 B) / 128,
	 * chroma of the 2 x 2 average.
	 */
	static void toNv12(byte[] src, int w, int h, MemorySegment dst) {
		long uvBase = (long) w * h;
		IntStream.range(0, h / 2).parallel().forEach(p -> {
			int y0 = p * 2;
			int s0 = (h - 1 - y0) * w * 4, s1 = (h - 2 - y0) * w * 4;   // flip: OpenGL rows are bottom-up
			byte[] yRow0 = new byte[w], yRow1 = new byte[w], uv = new byte[w];
			for (int x = 0; x < w; x += 2) {
				int i = s0 + x * 4, j = s1 + x * 4;
				int r00 = src[i] & 255, g00 = src[i + 1] & 255, b00 = src[i + 2] & 255;
				int r01 = src[i + 4] & 255, g01 = src[i + 5] & 255, b01 = src[i + 6] & 255;
				int r10 = src[j] & 255, g10 = src[j + 1] & 255, b10 = src[j + 2] & 255;
				int r11 = src[j + 4] & 255, g11 = src[j + 5] & 255, b11 = src[j + 6] & 255;
				yRow0[x] = (byte) ((23 * r00 + 79 * g00 + 8 * b00 + 16 * 128 + 64) >> 7);
				yRow0[x + 1] = (byte) ((23 * r01 + 79 * g01 + 8 * b01 + 16 * 128 + 64) >> 7);
				yRow1[x] = (byte) ((23 * r10 + 79 * g10 + 8 * b10 + 16 * 128 + 64) >> 7);
				yRow1[x + 1] = (byte) ((23 * r11 + 79 * g11 + 8 * b11 + 16 * 128 + 64) >> 7);
				int r = (r00 + r01 + r10 + r11 + 2) >> 2, g = (g00 + g01 + g10 + g11 + 2) >> 2, b = (b00 + b01 + b10 + b11 + 2) >> 2;
				uv[x] = (byte) Math.max(0, Math.min(255, (-13 * r - 43 * g + 56 * b + 128 * 128 + 64) >> 7));
				uv[x + 1] = (byte) Math.max(0, Math.min(255, (56 * r - 51 * g - 5 * b + 128 * 128 + 64) >> 7));
			}
			MemorySegment.copy(MemorySegment.ofArray(yRow0), 0, dst, (long) y0 * w, w);
			MemorySegment.copy(MemorySegment.ofArray(yRow1), 0, dst, (long) (y0 + 1) * w, w);
			MemorySegment.copy(MemorySegment.ofArray(uv), 0, dst, uvBase + (long) p * w, w);
		});
	}

	/** Windows loopback capture, 48 kHz 16-bit stereo (Zelda's OpenLoopback). */
	static final class Loopback {
		static String lastError = "";
		private static MemorySegment handler;

		/** {client, capture} started, or null (lastError says why). */
		static MemorySegment[] open(Arena a, boolean system) {
			MemorySegment client = MemorySegment.NULL;
			try {
				MemorySegment pp = a.allocate(ValueLayout.ADDRESS);
				int hr;
				if (system) {
					hr = Com.fn("ole32", "CoCreateInstance", Com.guid(a, CLSID_MMDeviceEnumerator), MemorySegment.NULL, 0x17,
							Com.guid(a, IID_IMMDeviceEnumerator), pp);
					if (hr < 0) {
						lastError = "no sound devices (" + Com.hr(hr) + ")";
						return null;
					}
					MemorySegment en = Com.out(pp);
					hr = Com.call(en, 4, 0, 0, pp);   // GetDefaultAudioEndpoint(eRender, eConsole)
					Com.release(en);
					if (hr < 0) {
						lastError = "no speakers (" + Com.hr(hr) + ")";
						return null;
					}
					MemorySegment dev = Com.out(pp);
					hr = Com.call(dev, 3, Com.guid(a, IID_IAudioClient), 0x17, MemorySegment.NULL, pp);   // Activate
					Com.release(dev);
					if (hr < 0) {
						lastError = "the speakers' sound could not be opened (" + Com.hr(hr) + ")";
						return null;
					}
					client = Com.out(pp);
				} else {
					client = activateProcessLoopback(a);
					if (client == null) {
						return null;
					}
				}
				MemorySegment wf = a.allocate(18, 4);   // WAVEFORMATEX
				wf.set(ValueLayout.JAVA_SHORT_UNALIGNED, 0, (short) 1);
				wf.set(ValueLayout.JAVA_SHORT_UNALIGNED, 2, (short) CHANNELS);
				wf.set(ValueLayout.JAVA_INT_UNALIGNED, 4, RATE);
				wf.set(ValueLayout.JAVA_INT_UNALIGNED, 8, RATE * BLOCK);
				wf.set(ValueLayout.JAVA_SHORT_UNALIGNED, 12, (short) BLOCK);
				wf.set(ValueLayout.JAVA_SHORT_UNALIGNED, 14, (short) 16);
				hr = Com.call(client, 3, 0, LOOPBACK | AUTOCONVERTPCM | SRC_DEFAULT_QUALITY, 2_000_000L, 0L, wf,
						MemorySegment.NULL);
				if (hr < 0) {
					lastError = "the sound capture could not start (" + Com.hr(hr) + ")";
					Com.release(client);
					return null;
				}
				hr = Com.call(client, 14, Com.guid(a, IID_IAudioCaptureClient), pp);   // GetService
				if (hr < 0) {
					lastError = "no capture service (" + Com.hr(hr) + ")";
					Com.release(client);
					return null;
				}
				MemorySegment cap = Com.out(pp);
				Com.call(client, 10);   // Start
				return new MemorySegment[] {client, cap};
			} catch (Throwable t) {
				lastError = String.valueOf(t.getMessage());
				Com.release(client);
				return null;
			}
		}

		private static MemorySegment activateProcessLoopback(Arena a) throws Exception {
			MemorySegment params = a.allocate(12, 4);   // AUDIOCLIENT_ACTIVATION_PARAMS
			params.set(ValueLayout.JAVA_INT, 0, 1);   // AUDIOCLIENT_ACTIVATION_TYPE_PROCESS_LOOPBACK
			params.set(ValueLayout.JAVA_INT, 4, (int) ProcessHandle.current().pid());
			params.set(ValueLayout.JAVA_INT, 8, 0);   // PROCESS_LOOPBACK_MODE_INCLUDE_TARGET_PROCESS_TREE
			MemorySegment pv = a.allocate(24, 8);   // PROPVARIANT, VT_BLOB
			pv.set(ValueLayout.JAVA_SHORT, 0, (short) 65);
			pv.set(ValueLayout.JAVA_INT, 8, 12);
			pv.set(ValueLayout.ADDRESS, 16, params);
			MemorySegment pp = a.allocate(ValueLayout.ADDRESS);
			int hr = Com.fn("mmdevapi", "ActivateAudioInterfaceAsync", Com.wide(a, "VAD\\Process_Loopback"),
					Com.guid(a, IID_IAudioClient), pv, handler(), pp);
			if (hr < 0) {
				lastError = "the game's own sound needs Windows 10 2004 or later (" + Com.hr(hr) + ")";
				return null;
			}
			MemorySegment op = Com.out(pp);
			MemorySegment res = a.allocate(ValueLayout.JAVA_INT);
			long until = System.currentTimeMillis() + 3000;
			try {
				while (true) {
					hr = Com.call(op, 3, res, pp);   // GetActivateResult
					if (hr != 0x8000000E || System.currentTimeMillis() > until) {   // E_ILLEGAL_METHOD_CALL = not done yet
						break;
					}
					Thread.sleep(5);
				}
			} finally {
				Com.release(op);
			}
			if (hr < 0 || res.get(ValueLayout.JAVA_INT, 0) < 0) {
				lastError = "the game's own sound could not be opened (" + Com.hr(hr < 0 ? hr : res.get(ValueLayout.JAVA_INT, 0)) + ")";
				return null;
			}
			MemorySegment unk = Com.out(pp);
			hr = Com.call(unk, 0, Com.guid(a, IID_IAudioClient), pp);
			Com.release(unk);
			return hr < 0 ? null : Com.out(pp);
		}

		/** A static COM object implementing IActivateAudioInterfaceCompletionHandler + IAgileObject (never freed). */
		private static synchronized MemorySegment handler() throws Exception {
			if (handler != null) {
				return handler;
			}
			Arena g = Arena.global();
			var lk = MethodHandles.lookup();
			FunctionDescriptor qiD = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
			FunctionDescriptor refD = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS);
			FunctionDescriptor doneD = FunctionDescriptor.of(ValueLayout.JAVA_INT, ValueLayout.ADDRESS, ValueLayout.ADDRESS);
			MemorySegment vt = g.allocate(8 * 4, 8);
			vt.setAtIndex(ValueLayout.ADDRESS, 0, Com.LINKER.upcallStub(lk.findStatic(Loopback.class, "qi",
					MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class, MemorySegment.class)), qiD, g));
			var ref = lk.findStatic(Loopback.class, "ref", MethodType.methodType(int.class, MemorySegment.class));
			vt.setAtIndex(ValueLayout.ADDRESS, 1, Com.LINKER.upcallStub(ref, refD, g));
			vt.setAtIndex(ValueLayout.ADDRESS, 2, Com.LINKER.upcallStub(ref, refD, g));
			vt.setAtIndex(ValueLayout.ADDRESS, 3, Com.LINKER.upcallStub(lk.findStatic(Loopback.class, "completed",
					MethodType.methodType(int.class, MemorySegment.class, MemorySegment.class)), doneD, g));
			MemorySegment obj = g.allocate(8, 8);
			obj.set(ValueLayout.ADDRESS, 0, vt);
			iids = new MemorySegment[] {Com.guid(g, IID_IUnknown), Com.guid(g, IID_IActivateCompletion), Com.guid(g, IID_IAgileObject)};
			handler = obj;
			return obj;
		}

		private static MemorySegment[] iids;

		private static int qi(MemorySegment self, MemorySegment iid, MemorySegment out) {
			MemorySegment o = out.reinterpret(8);
			for (MemorySegment k : iids) {
				if (Com.sameGuid(iid, k)) {
					o.set(ValueLayout.ADDRESS, 0, self);
					return 0;
				}
			}
			o.set(ValueLayout.ADDRESS, 0, MemorySegment.NULL);
			return 0x80004002;   // E_NOINTERFACE
		}

		private static int ref(MemorySegment self) {
			return 1;
		}

		private static int completed(MemorySegment self, MemorySegment op) {
			return 0;
		}

		/** Reads the capture every 10 ms until the session stops; fills gaps with silence so sound stays in time. */
		static void pump(MemorySegment client, MemorySegment cap, Session s) {
			Com.fn("ole32", "CoInitializeEx", MemorySegment.NULL, 0);
			long given = 0;   // sample frames handed over
			try (Arena a = Arena.ofConfined()) {
				MemorySegment data = a.allocate(ValueLayout.ADDRESS), frames = a.allocate(ValueLayout.JAVA_INT),
						flags = a.allocate(ValueLayout.JAVA_INT), next = a.allocate(ValueLayout.JAVA_INT);
				while (!s.stop) {
					boolean any = false;
					while (Com.call(cap, 5, next) >= 0 && next.get(ValueLayout.JAVA_INT, 0) > 0) {
						if (Com.call(cap, 3, data, frames, flags, MemorySegment.NULL, MemorySegment.NULL) < 0) {
							break;
						}
						int n = frames.get(ValueLayout.JAVA_INT, 0);
						byte[] chunk = new byte[n * BLOCK];
						if ((flags.get(ValueLayout.JAVA_INT, 0) & 2) == 0) {   // AUDCLNT_BUFFERFLAGS_SILENT
							MemorySegment.copy(Com.out(data).reinterpret(chunk.length), 0, MemorySegment.ofArray(chunk), 0, chunk.length);
						}
						Com.call(cap, 4, n);
						s.pcm.offer(chunk);
						given += n;
						any = true;
					}
					// nothing playing: the capture gives no packets; keep the sound in time with silence (50 ms behind)
					long due = (System.nanoTime() - s.t0) * RATE / 1_000_000_000L - RATE / 20;
					if (!any && due > given) {
						s.pcm.offer(new byte[(int) (due - given) * BLOCK]);
						given = due;
					}
					try {
						Thread.sleep(10);
					} catch (InterruptedException e) {
						break;
					}
				}
			} finally {
				Com.fn("ole32", "CoUninitialize");
			}
		}
	}
}
