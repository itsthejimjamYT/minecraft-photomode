package com.itsthejimjam.photomode.test;

import java.awt.image.BufferedImage;
import java.util.Locale;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Lights;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

/**
 * PM_EDGE=1: lit blocks and mobs in front of a bright sky are lit out to their edges (James 2026-12-23: they looked
 * see-through). Three plain blocks with one even light: how much light (linear) a face gains at its rim against its
 * middle. Then mobs and rough blocks, lights off / on, to look at.
 */
final class EdgeSteps {
	private EdgeSteps() {
	}

	private static final double CAM_X = 64.5, CAM_Y = 201.5, CAM_Z = 2.0, FACE_Z = 10.0;

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		server.runCommand("fill 54 199 -4 75 199 13 minecraft:stone");
		String[] blocks = {"green_concrete", "brown_concrete", "gray_concrete"};
		for (int i = 0; i < 3; i++) {
			int x = 62 + 2 * i;
			server.runCommand("fill " + x + " 200 10 " + x + " 203 10 minecraft:" + blocks[i]);
		}
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			FilterSession.setRealisticIndex(0);   // no metering: brightness follows Exposure Comp. only
			FilterSession.setDofIndex(0);
			Framing.setSizeIndex(0);
			Framing.setAspect("16:9");
			FreeCam.goTo(CAM_X, CAM_Y, CAM_Z, 0.0f, 0.0f, 0.0f);
		});
		context.waitTicks(100);
		t.photo(context, "edge_0_none");
		context.runOnClient(mc -> {
			Lights.Light l = Lights.addAt(CAM_X, 202.5, 3.0, 0.0f, 0.0f);
			l.aimAt(CAM_X, 202.5, FACE_Z);
			l.coneDeg = 60.0f;
			l.radius = 7.0f;
			l.power = 0.4f;
			l.spec = false;
			l.shadow = false;
			l.on = false;
		});
		context.waitTicks(10);
		t.photo(context, "edge_1_off");
		context.runOnClient(mc -> Lights.get(0).on = true);
		context.waitTicks(10);
		t.photo(context, "edge_2_on");
		boolean ok = true;
		boolean pack = context.computeOnClient(mc -> com.itsthejimjam.photomode.ShaderPackCompat.shaderPackActive());
		try {
			double[][] none = linear(t, "edge_0_none"), off = linear(t, "edge_1_off"), on = linear(t, "edge_2_on");
			int h = off.length, w = off[0].length;
			int mm = context.computeOnClient(mc -> FilterSession.focalLengthMm());
			double block = w * mm / (36.0 * (FACE_Z - CAM_Z));   // pixels a block
			double diff = 0.0;
			int n = 0;
			for (int i = 0; i < 3; i++) {
				double left = w / 2.0 + (CAM_X - (63 + 2 * i)) * block, right = left + block;   // looking south: +x is to the left
				double[] g = new double[3];
				int top = (int) (h / 2.0 - 1.4 * block), bottom = (int) (h / 2.0 - 0.7 * block);
				int[][] cols = {{(int) left + 3, (int) left + 8}, {(int) (left + right) / 2 - 12, (int) (left + right) / 2 + 12},
						{(int) right - 8, (int) right - 3}};
				for (int k = 0; k < 3; k++) {
					double a = 0.0;
					int m = 0;
					for (int y = top; y < bottom; y++) {
						for (int x = cols[k][0]; x <= cols[k][1]; x++) {
							a += on[y][x] - off[y][x];
							m++;
							diff += Math.abs(off[y][x] - none[y][x]) / Math.max(none[y][x], 1e-4);
							n++;
						}
					}
					g[k] = a / m;
				}
				double rl = g[0] / g[1], rr = g[2] / g[1];
				// (a shader pack's own bloom brightens the rims, and the light builds on that: more is fine there, less is the bug)
				double most = pack ? 99.0 : 1.25;
				boolean good = g[1] > 0.005 && rl > 0.8 && rl < most && rr > 0.8 && rr < most;
				ok &= good;
				t.note(String.format(Locale.ROOT, "edge: %s: light adds %.3f in the middle; left rim %.2f, right rim %.2f of that%s",
						blocks[i], g[1], rl, rr, good ? "" : " WRONG"));
			}
			diff /= n;
			ok &= diff < 0.05;
			t.note(String.format(Locale.ROOT, "edge: light switched off against no light: %.4f apart%s", diff, diff < 0.05 ? "" : " WRONG"));
		} catch (Exception e) {
			ok = false;
			t.note("edge: pictures not read: " + e);
		}

		// to look at: mobs and rough blocks with lights as a player sets them
		server.runCommand("fill 54 200 10 75 204 10 minecraft:air");
		server.runCommand("fill 67 200 10 67 201 10 minecraft:grass_block");
		server.runCommand("fill 66 202 10 67 202 10 minecraft:oak_leaves[persistent=true]");
		server.runCommand("fill 61 200 10 61 201 10 minecraft:spruce_log");
		server.runCommand("setblock 61 202 10 minecraft:coal_block");
		String[] mobs = {"creeper 65.6", "enderman 64.3", "husk 63"};
		for (String m : mobs) {
			server.runCommand("summon minecraft:" + m + " 200 9.5 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
		}
		context.runOnClient(mc -> {
			Lights.clear();
			FreeCam.goTo(CAM_X, 201.0, CAM_Z, 0.0f, -4.0f, 0.0f);
		});
		context.waitTicks(40);
		t.photo(context, "edge_3_mobs_off");
		context.runOnClient(mc -> {
			lamp(67.5, 203.0, 6.0, 4800.0f);
			lamp(61.0, 202.5, 6.0, 3200.0f);
		});
		context.waitTicks(10);
		t.photo(context, "edge_4_mobs_on");
		t.shot(context, "edge_4_mobs_on_screen");
		context.runOnClient(mc -> {
			Framing.setSizeIndex(1);
			com.itsthejimjam.photomode.TimeWeather.setHour(0);
		});
		context.waitTicks(60);
		t.photo(context, "edge_5_mobs_night_2x");
		context.runOnClient(mc -> {
			Lights.clear();
			Framing.setSizeIndex(0);
		});
		if (System.getenv("PM_EDGE_FPS") != null) {   // what three lamps cost at 4K
			context.getInput().resizeWindow(3840, 2160);
			context.runOnClient(mc -> {
				TestOptions.frameLimit(mc.options, 260, false);
				com.itsthejimjam.photomode.TimeWeather.setHour(12);
				FilterSession.setHistogramIndex(0);
				FilterSession.setMeterIndex(0);
				FreeCam.goTo(CAM_X, 201.0, 6.0, 0.0f, 10.0f, 0.0f);
				lamp(67.5, 203.0, 6.0, 4800.0f);
				lamp(61.0, 202.5, 6.0, 3200.0f);
				lamp(64.5, 203.0, 5.0, 5600.0f);
			});
			for (int k = 0; k < 2; k++) {
				boolean lit = k == 0;
				context.runOnClient(mc -> {
					for (int i = 0; i < 3; i++) {
						Lights.get(i).on = lit;
					}
				});
				context.waitTicks(100);
				StringBuilder s = new StringBuilder();
				for (int i = 0; i < 6; i++) {
					context.waitTicks(25);
					int fps = context.computeOnClient(mc -> com.itsthejimjam.photomode.Mc.fps());
					double ms = context.computeOnClient(mc -> com.itsthejimjam.photomode.GpuTimer.ms());
					s.append(String.format(Locale.ROOT, " %d (%.2f ms)", fps, ms));
				}
				t.note("edge: fps (and our GPU time) at 3840x2160, " + (lit ? "three lamps:" : "lamps off:") + s);
			}
			context.runOnClient(mc -> Lights.clear());
			context.getInput().resizeWindow(854, 480);
			context.waitTicks(10);
		}
		t.note("edge: " + (ok ? "ALL EDGES PASS" : "FAILED"));
	}

	private static void lamp(double x, double y, double z, float kelvin) {
		Lights.Light l = Lights.addAt(x, y, z, 0.0f, 0.0f);
		l.aimAt(64.5, 201.2, 9.7);
		l.kelvin = kelvin;
		l.coneDeg = 45.0f;
		l.radius = 4.0f;
		l.power = 5.0f;
	}

	private static double[][] linear(PhotomodeClientTest t, String name) throws java.io.IOException {
		BufferedImage im = javax.imageio.ImageIO.read(t.outDir.resolve(name + ".png").toFile());
		double[][] l = new double[im.getHeight()][im.getWidth()];
		for (int y = 0; y < l.length; y++) {
			for (int x = 0; x < l[0].length; x++) {
				int p = im.getRGB(x, y);
				l[y][x] = 0.2126 * lin(p >> 16 & 255) + 0.7152 * lin(p >> 8 & 255) + 0.0722 * lin(p & 255);
			}
		}
		return l;
	}

	private static double lin(int v) {
		double c = v / 255.0;
		return c <= 0.04045 ? c / 12.92 : Math.pow((c + 0.055) / 1.055, 2.4);
	}
}
