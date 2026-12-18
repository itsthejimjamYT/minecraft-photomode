package com.itsthejimjam.photomode.test;

import java.util.Arrays;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.GpuTimer;
import com.itsthejimjam.photomode.Histogram;
import com.itsthejimjam.photomode.Timeline;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;

/**
 * PM_STUTTER=1 (James 2026-12-18: the free camera and replays stutter with a shader pack on 1.18.2 .. 1.21.4): the time
 * and camera position of every camera update while flying and while the Replay timeline plays, at his window size.
 * Stutter = uneven frame times or uneven camera steps from one drawn frame to the next.
 */
final class StutterSteps {
	private StutterSteps() {
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.getInput().resizeWindow(3840, 1606);
		context.runOnClient(mc -> TestOptions.frameLimit(mc.options, 260, false));
		context.waitTicks(40);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(20);
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setDofIndex(1);
		});
		t.note("stutter: photo mode " + context.computeOnClient(mc -> FilterSession.isActive()) + ", floating "
				+ context.computeOnClient(mc -> FreeCam.floating()) + ", readings wanted: histogram "
				+ context.computeOnClient(mc -> FilterSession.histogramOn()) + " meter " + context.computeOnClient(mc -> FilterSession.meterOn())
				+ " shoot mode " + context.computeOnClient(mc -> FilterSession.shootModeIndex()) + " auto ISO "
				+ context.computeOnClient(mc -> FilterSession.isoAuto()));
		context.waitTicks(60);

		before(context, true);
		fly(context, t, GLFW.GLFW_KEY_S, "BEFORE the fix: fly, defaults + blur");
		before(context, false);
		fly(context, t, GLFW.GLFW_KEY_W, "fly, defaults + blur");
		context.runOnClient(mc -> {
			FilterSession.setHistogramIndex(0);
			FilterSession.setMeterIndex(0);
			FilterSession.setShootModeIndex(3);
			FilterSession.resetIso();
		});
		context.waitTicks(20);
		Thread render = context.computeOnClient(mc -> Thread.currentThread());
		Sampler sampler = System.getenv("PM_PROFILE") != null ? new Sampler(render) : null;
		fly(context, t, GLFW.GLFW_KEY_D, "fly, no picture readings (manual, histogram + meter off)");
		if (sampler != null) {
			sampler.stop(t);
		}
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setDofIndex(1);
		});
		context.waitTicks(20);

		// the Replay timeline: two camera keys 8 s apart, played on the live world
		context.runOnClient(mc -> {
			Timeline.tracks.forEach(k -> k.keys.clear());
			FreeCam.goTo(-5.5, 203.5, -4.0, -25.0f, 18.0f, 0.0f);
			Timeline.head = 0;
			Timeline.testCameraKey();
			FreeCam.goTo(5.5, 206.5, -4.0, 15.0f, 25.0f, 0.0f);
			Timeline.head = 8;
			Timeline.testCameraKey();
			Timeline.head = 0;
			Timeline.play(false);
		});
		context.waitTicks(10);
		before(context, true);
		begin(context);
		context.waitTicks(60);
		report(context, t, "BEFORE the fix: replay plays, defaults + blur");
		before(context, false);
		begin(context);
		context.waitTicks(60);
		report(context, t, "replay plays, defaults + blur");
		context.runOnClient(mc -> {
			if (Timeline.playing) {
				Timeline.stop(false);
			}
		});
		context.waitTicks(5);
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(5);
		context.getInput().resizeWindow(854, 480);
		context.waitTicks(10);
	}

	private static void fly(ClientGameTestContext context, PhotomodeClientTest t, int key, String what) {
		context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(key));
		context.waitTicks(10);   // past the easing at the start
		begin(context);
		context.waitTicks(120);
		report(context, t, what);
		context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(key));
		context.waitTicks(10);
	}

	/** The histogram read as before 2026-12-18 (and, before 1.21.5, the copy waited for). */
	private static void before(ClientGameTestContext context, boolean on) {
		context.runOnClient(mc -> {
			Histogram.testOldWay = on;
			//? if <1.21.5
			/*com.itsthejimjam.photomode.legacy.CommandEncoder.testAtOnce = on;*/
		});
		context.waitTicks(15);
	}

	private static void begin(ClientGameTestContext context) {
		context.runOnClient(mc -> {
			Histogram.testSamples = 0;
			Histogram.testCallNs = 0;
			Histogram.testComputeNs = 0;
			//? if <1.21.5
			/*com.itsthejimjam.photomode.legacy.CommandEncoder.testDone = com.itsthejimjam.photomode.legacy.CommandEncoder.testWaited = 0;*/
			FreeCam.testStampN = 0;
			FreeCam.testStamps = new double[4 * 4000];
		});
	}

	private static void report(ClientGameTestContext context, PhotomodeClientTest t, String what) {
		String s = context.computeOnClient(mc -> {
			double[] a = FreeCam.testStamps;
			int n = FreeCam.testStampN / 4;
			FreeCam.testStamps = null;
			return stats(a, n) + String.format(Locale.ROOT, "; histogram readings %d, %.1f ms in the call each, %.1f ms working out each; PM %.1f ms",
					Histogram.testSamples, Histogram.testCallNs / 1e6 / Math.max(1, Histogram.testSamples),
					Histogram.testComputeNs / 1e6 / Math.max(1, Histogram.testSamples), GpuTimer.ms())
					//? if <1.21.5
					/*+ String.format(Locale.ROOT, "; copies finished %d, %.1f frames later on average", com.itsthejimjam.photomode.legacy.CommandEncoder.testDone, com.itsthejimjam.photomode.legacy.CommandEncoder.testWaited / (double) Math.max(1, com.itsthejimjam.photomode.legacy.CommandEncoder.testDone))*/
					;
		});
		t.note("stutter: " + what + ": " + s);
	}

	/** PM_PROFILE=1: where the render thread is, sampled every millisecond (each method counted once a sample). */
	static final class Sampler implements Runnable {
		private final Thread target;
		private volatile boolean on = true;
		private final java.util.Map<String, Integer> count = new java.util.HashMap<>();
		private int samples;
		private final Thread thread;

		Sampler(Thread target) {
			this.target = target;
			thread = new Thread(this, "pm-sampler");
			thread.setDaemon(true);
			thread.start();
		}

		@Override
		public void run() {
			while (on) {
				StackTraceElement[] st = target.getStackTrace();
				java.util.Set<String> seen = new java.util.HashSet<>();
				for (StackTraceElement e : st) {
					seen.add(e.getClassName() + "." + e.getMethodName());
				}
				synchronized (count) {
					samples++;
					for (String k : seen) {
						count.merge(k, 1, Integer::sum);
					}
				}
				try {
					Thread.sleep(1);
				} catch (InterruptedException e) {
					return;
				}
			}
		}

		void stop(PhotomodeClientTest t) {
			on = false;
			try {
				thread.join(1000);
			} catch (InterruptedException e) {
				// fine
			}
			synchronized (count) {
				count.entrySet().stream().sorted((a, b) -> b.getValue() - a.getValue()).limit(70)
						.forEach(e -> t.note(String.format(Locale.ROOT, "profile: %5.1f %% %s", e.getValue() * 100.0 / samples, e.getKey())));
			}
		}
	}

	/** Frame times (between camera updates) and camera steps per frame. */
	static String stats(double[] a, int n) {
		if (n < 10) {
			return "only " + n + " frames";
		}
		double[] dt = new double[n - 1], step = new double[n - 1];
		int tiny = 0;
		for (int i = 1; i < n; i++) {
			dt[i - 1] = a[4 * i] - a[4 * (i - 1)];
			double dx = a[4 * i + 1] - a[4 * (i - 1) + 1], dy = a[4 * i + 2] - a[4 * (i - 1) + 2], dz = a[4 * i + 3] - a[4 * (i - 1) + 3];
			step[i - 1] = Math.sqrt(dx * dx + dy * dy + dz * dz);
			if (dt[i - 1] < 0.3) {
				tiny++;
			}
		}
		double[] sd = dt.clone();
		Arrays.sort(sd);
		double med = sd[sd.length / 2];
		int slow = 0;
		double jump = 0;
		for (int i = 0; i < dt.length; i++) {
			if (dt[i] > 2.0 * med) {
				slow++;
			}
			if (i > 0) {
				jump += Math.abs(dt[i] - dt[i - 1]);
			}
		}
		double mean = 0;
		for (double d : step) {
			mean += d;
		}
		mean /= step.length;
		double var = 0;
		for (double d : step) {
			var += (d - mean) * (d - mean);
		}
		double cv = mean > 0 ? Math.sqrt(var / step.length) / mean : 0;
		double total = a[4 * (n - 1)] - a[0];
		return String.format(Locale.ROOT, "%d frames in %.2f s (%.0f fps), frame ms median %.1f p95 %.1f p99 %.1f longest %.1f, "
				+ "frames over 2x median %d, mean change frame to frame %.1f ms, updates under 0.3 ms apart %d, "
				+ "camera step a frame %.4f blocks, spread %.0f %%",
				n, total / 1000.0, (n - 1) / (total / 1000.0), med, sd[(int) (sd.length * 0.95)], sd[(int) (sd.length * 0.99)],
				sd[sd.length - 1], slow, jump / (dt.length - 1), tiny, mean, cv * 100.0);
	}
}
