package com.itsthejimjam.photomode.test;

import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.PhotoCapture;

import net.fabricmc.fabric.api.client.gametest.v1.FabricClientGameTest;
import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;

import org.lwjgl.glfw.GLFW;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

/**
 * Background check of the mod in a real client: builds a small scene in a fresh world,
 * opens photo mode with the real key, and saves photos through the real shutter. The
 * pictures land in {@code <run dir>/pmtest/}; judging them is done outside (see CLAUDE.md).
 */
public class PhotomodeClientTest implements FabricClientGameTest {
	private static final Logger LOG = LoggerFactory.getLogger("photomode-test");

	Path outDir;
	private File gameDir;
	private final java.util.Set<String> seen = new java.util.HashSet<>();
	private final List<String> report = new ArrayList<>();

	@Override
	public void runTest(ClientGameTestContext context) {
		gameDir = context.<File, RuntimeException>computeOnClient(mc -> mc.gameDirectory);
		outDir = gameDir.toPath().resolve("pmtest");
		try {
			Files.createDirectories(outDir);
			File[] old = new File(gameDir, "screenshots").listFiles();
			if (old != null) {
				for (File f : old) {
					f.delete();
				}
			}
		} catch (Exception e) {
			throw new RuntimeException(e);
		}

		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			buildScene(server);
			world.getConnection().waitForChunksRender();
			context.waitTicks(40);

			note("shader pack active: " + context.computeOnClient(
					mc -> com.itsthejimjam.photomode.ShaderPackCompat.shaderPackActive()));

			// 1. the plain game picture, photo mode off
			shot(context, "0_plain");

			// 2. photo mode on with the real key
			context.getInput().pressKey(GLFW.GLFW_KEY_P);
			context.waitTicks(5);
			boolean active = context.computeOnClient(mc -> FilterSession.isActive());
			note("photo mode opened by key P: " + active);
			if (!active) {
				throw new AssertionError("photo mode did not open on key P");
			}

			// 3. a lens that blurs: zoom to about 50 mm, f/1.4, focus on the centre (the near log)
			context.runOnClient(mc -> {
				FilterSession.resetAll();
				FilterSession.setRealisticIndex(1);   // the camera model the earlier checks were made with
				FilterSession.setShootModeIndex(1);   // A: the shutter follows the meter
				FilterSession.setApertureIndex(0);
				Framing.setTierIndex(0);   // FHD
				Framing.setSsIndex(0);     // x1
				Framing.setAspectIndex(3); // 16:9
			});
			note("lens: " + context.computeOnClient(mc -> FilterSession.focalLengthMm() + " mm f/"
					+ FilterSession.getAperture()));
			context.waitTicks(80);
			photo(context, "1_f1.4");

			// 4. the same view stopped down: the sharp reference
			context.runOnClient(mc -> FilterSession.setApertureIndex(24));
			context.waitTicks(80);
			photo(context, "2_f22");

			// PM_BIG=1: only the big-photo steps (growing photo sizes, to find where a shader pack runs out)
			if (System.getenv("PM_BIG") != null) {
				int[][] sizes = {{0, 1}, {2, 0}, {2, 1}, {4, 0}, {4, 1}, {4, 2}};   // tier, supersample index
				for (int[] z : sizes) {
					context.runOnClient(mc -> {
						Framing.setAspectIndex(4);   // 3:2, the default
						FilterSession.setApertureIndex(0);   // f/1.4: a short shutter, so no long exposure
						Framing.setTierIndex(z[0]);
						Framing.setSsIndex(z[1]);
					});
					context.waitTicks(10);
					note("big: asking for " + context.computeOnClient(mc -> Framing.label() + ", drawn at "
							+ PhotoCapture.overrideWidth() + "x" + PhotoCapture.overrideHeight()));
					photo(context, "big_" + z[0] + "_" + z[1]);
					note("big: after it: " + context.computeOnClient(mc -> PhotoCapture.lastNote()));
					context.waitTicks(20);
				}
				return;
			}
			ExtraSteps.run(context, world, this);
			MenuSteps.run(context, world, this);
			StudioSteps.run(context, world, this);
		FreeCamSteps.run(context, world, this);

			context.getInput().pressKey(GLFW.GLFW_KEY_P);
			context.waitTicks(5);
			note("photo mode closed by key P: " + !context.computeOnClient(mc -> FilterSession.isActive()));
			PerfSteps.run(context, this);
		} finally {
			try {
				Files.write(outDir.resolve("report.txt"), report);
			} catch (Exception e) {
				LOG.error("report not written", e);
			}
		}
	}

	/** A lit corridor of things at known distances, high above the terrain. */
	private static void buildScene(TestServerContext server) {
		server.runCommand("time set noon");
		server.runCommand("weather clear");
		server.runCommand("gamemode creative @p");
		server.runCommand("fill -12 199 -6 12 199 44 minecraft:white_concrete");
		server.runCommand("fill -12 200 40 12 212 40 minecraft:bricks");
		server.runCommand("fill 0 200 4 0 201 4 minecraft:oak_log");
		server.runCommand("setblock -3 200 10 minecraft:gold_block");
		server.runCommand("fill 4 200 14 4 203 14 minecraft:red_wool");
		server.runCommand("fill -6 200 22 -6 204 22 minecraft:blue_wool");
		server.runCommand("setblock 2 200 26 minecraft:bookshelf");
		server.runCommand("tp @p 0.5 200 0.5 0 2");
	}

	void note(String line) {
		LOG.info("[pmtest] {}", line);
		report.add(line);
	}

	/** The game's own picture of the current frame (not the mod's shutter). */
	void shot(ClientGameTestContext context, String name) {
		Path p = context.takeScreenshot(name);
		copy(p, name + ".png");
	}

	/** One photo through the mod's shutter, started with the real left mouse button. */
	void photo(ClientGameTestContext context, String name) {
		int before = context.computeOnClient(mc -> PhotoCapture.savedCount());
		// one real click; the mod reads it at the start of the next game tick
		boolean byMouse = false;
		context.getInput().pressKey(GLFW.GLFW_KEY_F8);
		for (int i = 0; i < 8 && !byMouse; i++) {
			context.waitTick();
			byMouse = context.computeOnClient(mc -> PhotoCapture.wantsBigFrame() || PhotoCapture.savedCount() > before);
		}
		if (!byMouse) {
			note(name + ": the F8 key did not start a capture; started in code instead");
			context.runOnClient(mc -> PhotoCapture.request());
		}
		File found = null;
		for (int i = 0; i < 600 && found == null; i++) {
			context.waitTicks(2);
			if (context.computeOnClient(mc -> PhotoCapture.savedCount()) > before) {
				found = context.<File, RuntimeException>computeOnClient(mc -> PhotoCapture.lastSavedFile());
			}
		}
		if (found == null) {
			note(name + ": NO PHOTO saved");
			throw new AssertionError("no photo saved for " + name);
		}
		for (int i = 0; i < 200 && context.computeOnClient(mc -> PhotoCapture.wantsBigFrame()); i++) {
			context.waitTick();
		}
		context.waitTicks(4);
		copy(found.toPath(), name + ".png");
		note(name + ": photo saved (" + (byMouse ? "F8 key" : "in code") + ")");
	}

	/** Put the mouse on a tab title, a cell of the open menu, or "@shutter". */
	boolean point(ClientGameTestContext context, String name) {
		double[] p = context.computeOnClient(mc -> {
			double[] g = com.itsthejimjam.photomode.SettingsPanelScreen.testPoint(name);
			if (g == null) {
				return null;
			}
			double scale = mc.getWindow().getGuiScale();
			return new double[] {g[0] * scale, g[1] * scale};
		});
		if (p == null) {
			note("menu: nothing called '" + name + "' on this page");
			return false;
		}
		context.getInput().setCursorPos(p[0], p[1]);
		context.waitTicks(2);
		return true;
	}

	void copyLast(ClientGameTestContext context, String name) {
		copy(context.<File, RuntimeException>computeOnClient(mc -> PhotoCapture.lastSavedFile()).toPath(), name);
	}

	private void copy(Path from, String name) {
		try {
			Files.copy(from, outDir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
}
