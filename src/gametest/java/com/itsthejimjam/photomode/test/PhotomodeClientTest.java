package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import com.itsthejimjam.photomode.Lights;
import java.io.File;
import java.nio.file.Files;
import java.nio.file.Path;
import java.nio.file.StandardCopyOption;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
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

		// the folder is kept in the mod's settings, so without this it depended on which part ran before
		context.runOnClient(mc -> PhotoCapture.setSaveDir(outDir.toFile()));
		// PM_OLDHIST=1: the histogram / meter read as before 2026-12-18, to compare a part's numbers
		if (System.getenv("PM_OLDHIST") != null) {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.Histogram.testOldWay = true;
				//? if <1.21.5
				/*com.mojang.blaze3d.textures.CommandEncoder.testAtOnce = true;*/
			});
		}

		if (System.getenv("PM_HUNTLEAVE") != null) {
			HuntSteps.leave(context, this);
			return;
		}
		// PM_LEAVE=1: leaving a server with photo mode open
		if (System.getenv("PM_LEAVE") != null) {
			ReloadSteps.leave(context, this);
			return;
		}
		// PM_MP=1: gameplay takes on a server
		if (System.getenv("PM_MP") != null) {
			LongSteps.multiplayer(context, this);
			return;
		}
		try (TestSingleplayerContext world = context.worldBuilder().create()) {
			TestServerContext server = world.getServer();
			buildScene(server);
			//? if >=26.2 {
			world.getConnection().waitForChunksRender();
			//?} else
			/*world.getClientLevel().waitForChunksRender();*/
			context.waitTicks(40);
			// The sky light of the freshly filled area can reach the client late (seen on 1.21.4 and 1.21.8: the wall
			// and the floor before it black in the game's own picture, so every photo of the part darker): wait for it.
			int unlit = 0;
			while (unlit < 600 && !context.computeOnClient(mc -> skyLit(mc))) {
				context.waitTick();
				unlit++;
			}
			if (unlit > 0) {
				LOG.info("[pmtest-setup] sky light in the scene after {} more ticks", unlit);
			}
			if (unlit >= 600) {
				note("scene: the sky light never reached the floor and the wall (pictures will be dark)");
			}

			String gpu = context.<String, RuntimeException>computeOnClient(mc -> {
				try {
					org.lwjgl.opengl.GL.getCapabilities();   // throws on Vulkan, where glGetString would end the game
					return org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_RENDERER) + " / "
							+ org.lwjgl.opengl.GL11.glGetString(org.lwjgl.opengl.GL11.GL_VERSION);
				} catch (Throwable e) {
					return "not read: " + e;
				}
			});
			LOG.info("[pmtest-setup] graphics card: " + gpu);
			note("shader pack active: " + context.computeOnClient(
					mc -> com.itsthejimjam.photomode.ShaderPackCompat.shaderPackActive()));

			// 1. the plain game picture, photo mode off
			shot(context, "0_plain");
			// PM_STUTTER=1: frame times and camera steps while flying and while a replay plays
			if (System.getenv("PM_STUTTER") != null) {
				StutterSteps.run(context, world, this);
				return;
			}

			// PM_RESIZE=plain: the window's size jumps 60 times, photo mode never opened; =photo: with photo mode
			// closed right before half of the jumps (a Vulkan device loss on 26.2 came at such a jump)
			if (System.getenv("PM_RESIZE") != null) {
				boolean photo = "photo".equals(System.getenv("PM_RESIZE"));
				for (int i = 0; i < 60; i++) {
					if (photo) {
						context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
						context.waitTicks(3);
					}
					context.getInput().resizeWindow(i % 2 == 0 ? 3840 : 854, i % 2 == 0 ? 2160 : 480);
					context.waitTicks(1 + i % 3);
					note("resize " + i + (photo ? " photo " : " plain ") + context.computeOnClient(mc -> FilterSession.isActive()));
				}
				return;
			}

			// 2. photo mode on with the real key
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
			context.waitTicks(5);
			boolean active = context.computeOnClient(mc -> FilterSession.isActive());
			note("photo mode opened by key P: " + active);
			context.runOnClient(mc -> com.itsthejimjam.photomode.Photo16.set(System.getenv("PM_PNG8") != null ? 0 : 1));
			if (!active) {
				throw new AssertionError("photo mode did not open on key P");
			}

			// 3. a lens that blurs: zoom to about 50 mm, f/1.4, focus on the centre (the near log)
			context.runOnClient(mc -> {
				FilterSession.resetAll();
				FilterSession.setRealisticIndex(1);   // the camera model the earlier checks were made with
				FilterSession.setShootModeIndex(1);   // A: the shutter follows the meter
				FilterSession.setApertureIndex(0);
				Framing.setSizeIndex(0);   // Screen
				Framing.setAspect("16:9");
			});
			note("lens: " + context.computeOnClient(mc -> FilterSession.focalLengthMm() + " mm f/"
					+ FilterSession.getAperture()));
			context.waitTicks(80);
			photo(context, "1_f1.4");

			// PM_FLAT=1 (PM_FLAT_N=n, 150): n new focus points, each with the camera moved, and the game's picture of every frame until the
			// probe has answered: a picture of one colour = the film passes drawn wrong in a probe frame (1.21.5 .. 1.21.9)
			if (System.getenv("PM_FLAT") != null) {
				int n = Integer.parseInt(System.getenv().getOrDefault("PM_FLAT_N", "150"));
				int frames = 0, flat = 0, answered = 0;
				double most = 0.0;
				for (int i = 0; i < n; i++) {
					double x = 0.5 + (i % 5) * 0.7, z = 0.5 - (i % 3) * 0.6;
					float yaw = (i % 7) * 4.0f - 12.0f;
					context.runOnClient(mc -> {
						com.itsthejimjam.photomode.FreeCam.goTo(x, 201.6, z, yaw, 2.0f, 0.0f);
						com.itsthejimjam.photomode.AutoFocus.newPoint();
					});
					for (int f = 0; f < 6; f++) {
						Path shot = context.takeScreenshot("flat_" + i + "_" + f);
						frames++;
						double sd = oneColour(shot);
						if (sd <= 0.6) {
							most = Math.max(most, sd);
						}
						if (sd > 0.6) {
							flat++;
							copy(shot, "flat_" + i + "_" + f + ".png");
							note("flat: point " + i + " frame " + f + ": one colour over " + String.format(java.util.Locale.ROOT, "%.2f", sd)
									+ ", focus " + context.computeOnClient(mc -> com.itsthejimjam.photomode.AutoFocus.lastMeasured));
						}
						try {
							Files.deleteIfExists(shot);
						} catch (java.io.IOException ignored) {
						}
						if (context.computeOnClient(mc -> com.itsthejimjam.photomode.AutoFocus.held() > 0.0f)) {
							answered++;
							break;
						}
					}
				}
				note("flat: " + n + " focus points, " + answered + " answered, " + frames + " frames looked at, " + flat + " of one colour (over 60 %; the most of one colour in the others "
						+ String.format(java.util.Locale.ROOT, "%.0f", most * 100) + " %)");
				return;
			}

			// 4. the same view stopped down: the sharp reference
			context.runOnClient(mc -> FilterSession.setApertureIndex(24));
			context.waitTicks(80);
			java.util.Set<String> shutters = new java.util.TreeSet<>();
			for (int i = 0; i < 20; i++) {
				shutters.add(context.computeOnClient(mc -> FilterSession.getShutterLabel()));
				context.waitTick();
			}
			note("auto exposure after 80 ticks: " + shutters + (shutters.size() == 1 ? " steady" : " SWINGS"));
			photo(context, "2_f22");

			// PM_CHAR=1: only the character checks (focus on a character, a light on a character), with both of a
			// shader pack's depth pictures
			if (System.getenv("PM_CHAR") != null) {
				context.runOnClient(mc -> {
					Framing.setAspect("Native");
					Framing.setSizeIndex(0);
					FilterSession.setApertureIndex(0);
					com.itsthejimjam.photomode.Studio.addSelf();
				});
				context.waitTicks(30);
				context.runOnClient(mc -> {
					var c = com.itsthejimjam.photomode.Studio.get(1);
					c.x = 1.3;   // in the gap left of the log
					c.z = 3.5;
				});
				context.waitTicks(10);
				float[] uv = context.computeOnClient(mc -> {
					float[] q = com.itsthejimjam.photomode.Studio.screenPoint(1, -1);
					return q == null ? null : new float[] {q[0] / com.itsthejimjam.photomode.Ui.w(),
							1.0f - q[1] / com.itsthejimjam.photomode.Ui.h()};
				});
				note("char: the copy is at picture uv " + (uv == null ? "none" : uv[0] + ", " + uv[1]) + "; "
						+ context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.describe(1)));
				for (String kind : new String[] {"FULL", "NO_TRANSLUCENTS"}) {
					context.runOnClient(mc -> {
						com.itsthejimjam.photomode.ShaderPackCompat.depthKind =
								com.itsthejimjam.photomode.ShaderPackCompat.DepthKind.valueOf(kind);
						com.itsthejimjam.photomode.Lights.clear();
						FilterSession.setFocus(0.22f, 0.40f);   // on the character's chest (read off the picture)
					});
					context.waitTicks(20);
					photo(context, "char_" + kind + "_focus");
					context.runOnClient(mc -> {
						var a = com.itsthejimjam.photomode.Studio.get(1);
						// a light 1 block to the camera's side of the character, at chest height, aimed at it
						com.itsthejimjam.photomode.Lights.addAt(0.9, 201.5, 0.6, (float) -Math.toDegrees(Math.atan2(a.x - 0.9, a.z - 0.6)), 5.0f).power = 8.0f;
					});
					context.waitTicks(60);
					photo(context, "char_" + kind + "_light");
				}
				return;
			}

			// PM_MATCH=1: the live picture against photos taken after 0 / 30 / 90 / 180 settle frames (a shader pack
			// starts its exposure and clouds again when the picture changes size for the photo)
			if (System.getenv("PM_MATCH") != null) {
				context.runOnClient(mc -> {
					Framing.setAspect("3:2");
					FilterSession.setApertureIndex(0);
					Framing.setSizeIndex(1);
					com.itsthejimjam.photomode.FreeCam.goTo(0.5, 203.0, -6.0, 0.0f, -12.0f, 0.0f);
				});
				context.waitTicks(200);
				shot(context, "mt_live");
				for (int f : new int[] {0, 30, 90, 180}) {
					context.runOnClient(mc -> PhotoCapture.packSettleFrames = f);
					photo(context, "mt_p" + f);
					note("match: settle " + f + ": " + context.computeOnClient(mc -> PhotoCapture.lastNote()));
					context.waitTicks(200);
				}
				shot(context, "mt_live2");
				return;
			}
			// PM_JOINTS=1: joint rings (Rotate) and arrows (Move)
			if (System.getenv("PM_JOINTS") != null) {
				world.getServer().runCommand("fill -12 199 -4 12 199 40 minecraft:grass_block");
				world.getServer().runCommand("time set 1000");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(-0.5, 201.2, 0.5, 0.0f, 5.0f, 0.0f);
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Studio");
					com.itsthejimjam.photomode.Studio.addById("zombie");
				});
				context.waitTicks(40);
				// the zombie lands at about (-2.4, 200, 5.5): look at it from 2.2 m, left of the menu window
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testFaceActor(com.itsthejimjam.photomode.Studio.count() - 1, 3.2));
				context.waitTicks(5);
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testShowHandles(com.itsthejimjam.photomode.Studio.count() - 1, "right_arm", 1));
				context.waitTicks(5);
				shot(context, "joint_rings");
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testShowHandles(com.itsthejimjam.photomode.Studio.count() - 1, "right_arm", 0));
				context.waitTicks(5);
				shot(context, "joint_arrows");
				for (int ax = 1; ax <= 3; ax++) {
					int axis = ax;
					note("joints: ring " + axis + " drag 30 right: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testHandle(
							com.itsthejimjam.photomode.Studio.count() - 1, "right_arm", 1, axis, 30, 0)));
					note("joints: ring " + axis + " drag 30 down: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testHandle(
							com.itsthejimjam.photomode.Studio.count() - 1, "right_arm", 1, axis, 0, 30)));
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testJoint(com.itsthejimjam.photomode.Studio.count() - 1, "right_arm", 0, 0, 0));
				for (int ax = 1; ax <= 3; ax++) {
					int axis = ax;
					note("joints: arrow " + axis + " drag along +20/+20: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testHandle(
							com.itsthejimjam.photomode.Studio.count() - 1, "head", 0, axis, 20, -20)));
				}
				context.waitTicks(5);
				shot(context, "joint_after");
				return;
			}
			// PM_GIZMO=1: backdrop / effect handles in the picture, Pattern / Tint, Delete
			if (System.getenv("PM_GIZMO") != null) {
				world.getServer().runCommand("fill -12 199 -4 12 199 40 minecraft:grass_block");
				world.getServer().runCommand("time set 1000");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(-0.5, 201.6, -1.5, 0.0f, 12.0f, 0.0f);
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Studio");
				});
				context.waitTicks(20);
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testBackdrop(-1, 3, 1));
				note("gizmo: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Effects.testGizmo("add")));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testSection(4));
				context.waitTicks(10);
				shot(context, "gizmo_backdrop");
				note("gizmo: backdrop ring right 60: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(4, 1, 0, 60, 0, false, false)));
				note("gizmo: backdrop X arrow +40 along: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(4, 1, 1, -40, 0, false, false)));
				note("gizmo: backdrop Shift right 30: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(4, 1, 0, 30, 0, true, false)));
				note("gizmo: backdrop Ctrl up 20: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(4, 1, 0, 0, -20, false, true)));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testSection(3));
				context.waitTicks(10);
				shot(context, "gizmo_effects");
				note("gizmo: effect Y arrow up 30: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(3, 2, 2, 0, -30, false, false)));
				note("gizmo: effect Shift right 50 (size): " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testGizmo(3, 2, 0, 50, 0, true, false)));
				shot(context, "gizmo_effects_moved");
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Camera");
					FreeCam.setWorldFrozen(true);
				});
				context.waitTicks(20);
				shot(context, "fx_p1_t32");
				context.runOnClient(mc -> com.itsthejimjam.photomode.Effects.testGizmo("tint200"));
				context.waitTicks(10);
				shot(context, "fx_p1_t200");
				context.runOnClient(mc -> com.itsthejimjam.photomode.Effects.testGizmo("pattern50"));
				context.waitTicks(10);
				shot(context, "fx_p50_t200");
				context.runOnClient(mc -> com.itsthejimjam.photomode.Effects.testGizmo("pattern1back"));
				context.runOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Studio"));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testSection(3));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testDelete());
				note("gizmo: after Delete: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Effects.testGizmo("show") + " toast "
						+ com.itsthejimjam.photomode.Toast.current()));
				return;
			}
			// PM_BANK=1: Build Pose Bank, its poses on the player's own character and on a zombie
			if (System.getenv("PM_BANK") != null) {
				world.getServer().runCommand("fill 30 199 -4 52 199 20 minecraft:stone");
				world.getServer().runCommand("fill 30 200 -4 52 210 20 minecraft:air");
				world.getServer().runCommand("time set 1000");
				world.getServer().runCommand("tp @p 39.5 200 8 180 0");
				context.waitTicks(20);
				context.runOnClient(mc -> {
					FilterSession.resetAll();
					com.itsthejimjam.photomode.Studio.clear();
				});
				note("bank: " + context.computeOnClient(mc -> {
					StringBuilder b = new StringBuilder();
					for (var e : com.itsthejimjam.photomode.PoseBank.entries()) {
						b.append(e.label()).append(" (").append(e.source()).append("), ");
					}
					return b.toString();
				}));
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Studio");
					com.itsthejimjam.photomode.Studio.addById("zombie");
					com.itsthejimjam.photomode.Studio.Actor z = com.itsthejimjam.photomode.Studio.get(1);
					z.x = 41.0;
					z.y = 200.0;
					z.z = 8.5;
					z.yaw = 180.0f;
					com.itsthejimjam.photomode.FreeCam.goTo(40.25, 201.0, 4.2, 0.0f, 0.0f, 0.0f);
					FilterSession.setFocalIndex(2);
				});
				context.waitTicks(20);
				shot(context, "bank_0_default");
				String[][] poses = {{"Aim Bow", "Player"}, {"Crouch", "Player"}, {"Block", "Player"}, {"Crossbow Aim", "Player"},
						{"Arms Out", "Zombie"}, {"Dance", "Piglin"}, {"Admire", "Piglin"}, {"Throw Trident", "Player"}};
				for (int k = 0; k < poses.length; k++) {
					String[] ps = poses[k];
					String names = context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testBankPose(0, ps[0], ps[1])
							+ " / " + com.itsthejimjam.photomode.Studio.testBankPose(1, ps[0], ps[1]));
					context.waitTicks(5);
					note("bank: posed " + names);
					shot(context, "bank_" + (k + 1) + "_" + ps[0].replace(' ', '_'));
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.clear());
				return;
			}
			// PM_READOUT=1: readout / summary lines, " · A" marker, FPS box with PM ms, menu pointer on open
			if (System.getenv("PM_READOUT") != null) {
				context.runOnClient(mc -> {
					FilterSession.resetAll();
					FilterSession.setShootModeIndex(2);   // S: the aperture is the mode's
					Framing.setSizeIndex(1);
				});
				context.waitTicks(20);
				note("readout: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsOverlay.readoutLine()));
				note("readout: summary " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.summaryLine()));
				note("readout: PM ms " + context.computeOnClient(mc -> com.itsthejimjam.photomode.GpuTimer.ms()));
				shot(context, "readout_closed");
				context.runOnClient(mc -> mc.mouseHandler.grabMouse());
				context.waitTicks(2);
				context.runOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Camera"));
				context.waitTicks(10);
				note("readout: pointer after opening " + context.computeOnClient(mc -> String.format(java.util.Locale.ROOT,
						"%.3f, %.3f of the window", com.itsthejimjam.photomode.Mc.mouseX() / mc.getWindow().getScreenWidth(),
						com.itsthejimjam.photomode.Mc.mouseY() / mc.getWindow().getScreenHeight())));
				shot(context, "readout_menu");
				context.runOnClient(mc -> {
					FilterSession.setShootModeIndex(3);
					Framing.setSizeIndex(0);
					//? if >=26.2 {
					mc.gui.setScreen(null);
					//?} else
					/*mc.setScreen(null);*/
				});
				return;
			}
			// PM_AF=1: autofocus measured once and held (spec 7b.6), its toasts and errors
			if (System.getenv("PM_AF") != null) {
				world.getServer().runCommand("fill 30 199 -4 52 199 20 minecraft:stone");
				world.getServer().runCommand("fill 30 200 -4 52 210 20 minecraft:air");
				world.getServer().runCommand("fill 34 200 10 46 205 10 minecraft:white_wool");
				world.getServer().runCommand("time set 1000");
				world.getServer().runCommand("summon minecraft:husk 40.5 200 8 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f],Tags:[\"afh\"]}");
				context.runOnClient(mc -> {
					FilterSession.resetAll();
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.2, 3.0, 0.0f, 0.0f, 0.0f);
				});
				context.waitTicks(40);
				java.util.function.Supplier<String> st = () -> context.computeOnClient(mc -> String.format(java.util.Locale.ROOT,
						"held %.2f, last %.2f, toast \"%s\"%s", com.itsthejimjam.photomode.AutoFocus.held(),
						com.itsthejimjam.photomode.AutoFocus.lastMeasured, com.itsthejimjam.photomode.Toast.current(),
						com.itsthejimjam.photomode.Toast.isError() ? " (error)" : ""));
				context.runOnClient(mc -> FilterSession.setFocus(0.5f, 0.5f));   // the + on the husk's body
				context.waitTicks(10);
				note("af: new point on the husk (expected about 4.5 m: its front 0.3 m before z 8, camera at z 3): " + st.get());
				note("af: check: " + context.computeOnClient(mc -> {
					com.itsthejimjam.photomode.View.update();
					com.itsthejimjam.photomode.Ui.measure();
					double[] h = com.itsthejimjam.photomode.View.hit(com.itsthejimjam.photomode.Ui.w() / 2, com.itsthejimjam.photomode.Ui.h() / 2, 60);
					var cam = Mc.camera();
					//? if >=1.21.11 {
					var husk = mc.level.getEntitiesOfClass(net.minecraft.world.entity.monster.zombie.Husk.class,
					//?} else
					/*var husk = mc.level.getEntitiesOfClass(net.minecraft.world.entity.monster.Husk.class,*/
							new net.minecraft.world.phys.AABB(30, 190, -10, 60, 220, 30)).stream().findFirst().orElse(null);
					return "camera " + com.itsthejimjam.photomode.McWorld.camPos(cam) + " yaw " + com.itsthejimjam.photomode.McWorld.camYaw(cam) + " pitch " + com.itsthejimjam.photomode.McWorld.camPitch(cam) + "; ray hit " + (h == null ? "none"
							: String.format(java.util.Locale.ROOT, "%.2f,%.2f,%.2f at %.2f", h[0], h[1], h[2], h[3]))
							+ "; husk " + (husk == null ? "none" : husk.position() + " box " + husk.getBoundingBox());
				}));
				shot(context, "af_view");
				context.runOnClient(mc -> FilterSession.setFocus(0.9f, 0.5f));   // the wall beside it
				context.waitTicks(10);
				note("af: new point on the wall (expected 7.0 m): " + st.get());
				context.runOnClient(mc -> FilterSession.setFocus(0.5f, 0.5f));
				context.waitTicks(10);
				context.runOnClient(mc -> FilterSession.setFocalIndex(5));
				context.waitTicks(10);
				note("af: after a zoom (kept): " + st.get());
				world.getServer().runCommand("tp @e[tag=afh] 44 200 8");   // not a Studio thing: the hold stays
				context.waitTicks(20);
				note("af: husk walked out, camera still (held, not measured again): " + st.get());
				context.runOnClient(mc -> com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.2, 3.4, 0.0f, 0.0f, 0.0f));
				context.waitTicks(1);
				note("af: camera moved 0.4 m (let go): " + st.get());
				context.waitTicks(20);
				note("af: still for 1 s (measured again: the wall now, about 6.6 m): " + st.get());
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.addById("husk"));
				context.waitTicks(1);
				note("af: a Studio character added (let go): " + st.get());
				context.waitTicks(30);
				note("af: 1.5 s later (measured again): " + st.get());
				// Target errors and the focus key over the strip
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.2, 3.0, 0.0f, -80.0f, 0.0f);   // the sky
				});
				context.waitTicks(20);
				context.runOnClient(mc -> FilterSession.setFocusFollowsIndex(2));
				note("af: Target picked at the sky: " + st.get() + "; mode now " + context.computeOnClient(mc -> FilterSession.focusFollowsLabel()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.2, 3.0, 0.0f, 0.0f, 0.0f));
				context.waitTicks(20);
				context.runOnClient(mc -> FilterSession.setFocusFollowsIndex(2));
				note("af: Target picked at the wall: " + st.get() + "; mode now " + context.computeOnClient(mc -> FilterSession.focusFollowsLabel()));
				context.runOnClient(mc -> FilterSession.setFocusFollowsIndex(0));
				context.runOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Camera"));
				context.waitTicks(5);
				note("af: pointer over picture? centre " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen
						.pointerOverPicture(com.itsthejimjam.photomode.Ui.w() / 2.0, com.itsthejimjam.photomode.Ui.h() / 2.0))
						+ ", strip " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen
						.pointerOverPicture(com.itsthejimjam.photomode.Ui.w() / 2.0, com.itsthejimjam.photomode.Ui.h() - 5.0)));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.clear());
				return;
			}
			// PM_SIDEWIN=1: Time / Weather section tabs; side-window place and size kept
			if (System.getenv("PM_SIDEWIN") != null) {
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time").testMoveResize(-1f, -1f, 270f, -1f);
					com.itsthejimjam.photomode.TimeWeather.setSection(0);
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Time / Weather");
				});
				context.waitTicks(20);
				shot(context, "sw_time");
				// a real click on the second tab: tabs start at the window's left edge + 10 on the tab row
				float[] c = context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time")
						.rowCentre("@sections"));
				note("sections row: " + (c == null ? "none" : c[0] + "," + c[1] + " value from " + c[2]));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setSection(1));
				context.waitTicks(5);
				shot(context, "sw_weather");
				context.runOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time")
						.testMoveResize(0.05f, 0.3f, 330f, 150f));
				context.waitTicks(5);
				note("after move: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time")
						.testLayout()));
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.JbsConfig.load();   // as at the next game start
					com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time").testReload();
				});
				context.waitTicks(5);
				shot(context, "sw_reloaded");
				note("after reload: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time")
						.testLayout()));
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.SettingsPanelScreen.testWin("time").testMoveResize(-1f, -1f, 270f, -1f);
					com.itsthejimjam.photomode.TimeWeather.setSection(0);
				});
				return;
			}
			// PM_AFFECT=1: Lights > LIGHTS (Characters + Scene / Characters Only / Scene Only)
			if (System.getenv("PM_AFFECT") != null) {
				world.getServer().runCommand("fill 30 199 -4 52 199 20 minecraft:stone");
				world.getServer().runCommand("fill 30 200 -4 52 210 20 minecraft:air");
				world.getServer().runCommand("fill 34 200 10 46 205 10 minecraft:white_wool");
				world.getServer().runCommand("time set 1000");
				world.getServer().runCommand("summon minecraft:husk 40 200 8 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
				context.runOnClient(mc -> {
					FilterSession.resetAll();
					FilterSession.setRealisticIndex(1);
					Framing.setSizeIndex(0);
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.2, 3.0, 0.0f, 0.0f, 0.0f);
					com.itsthejimjam.photomode.Lights.Light l = com.itsthejimjam.photomode.Lights.addAt(39.5, 202.0, 6.0, 0.0f, 0.0f);
					l.aimAt(40.5, 201.0, 8.5);
					l.coneDeg = 45.0f;
					l.power = 6.0f;
					l.radius = 4.0f;
					l.on = false;
					com.itsthejimjam.photomode.Lights.setAmbient(0.3f);
				});
				context.waitTicks(60);
				photo(context, "aff_off");
				String[] tags = {"aff_both", "aff_chars", "aff_scene"};
				for (int k = 0; k < 3; k++) {
					int kk = k;
					context.runOnClient(mc -> {
						com.itsthejimjam.photomode.Lights.Light l = com.itsthejimjam.photomode.Lights.get(0);
						l.on = true;
						l.affect = kk;
					});
					context.waitTicks(10);
					photo(context, tags[k]);
					shot(context, tags[k] + "_screen");
				}
				context.runOnClient(mc -> Framing.setSizeIndex(1));   // 2x: tiled
				context.waitTicks(10);
				context.runOnClient(mc -> com.itsthejimjam.photomode.Lights.get(0).affect = 1);
				photo(context, "aff_chars_2x");
				context.runOnClient(mc -> {
					Framing.setSizeIndex(0);
					com.itsthejimjam.photomode.Lights.clear();
					com.itsthejimjam.photomode.Lights.setAmbient(1.0f);
				});
				// a character in front of leaves, a spot on him, Scene Darken 95 % (James 2026-12-18: the leaves showed
				// through the lit character's edges)
				world.getServer().runCommand("fill 30 200 10 52 205 10 minecraft:air");
				world.getServer().runCommand("fill 30 199 -4 52 199 20 minecraft:grass_block");
				world.getServer().runCommand("fill 30 200 13 52 208 14 minecraft:oak_leaves[persistent=true]");
				world.getServer().runCommand("kill @e[type=minecraft:husk]");
				context.runOnClient(mc -> {
					FilterSession.setApertureIndex(0);
					com.itsthejimjam.photomode.Studio.addSelf();
				});
				context.waitTicks(30);
				context.runOnClient(mc -> {
					var c = com.itsthejimjam.photomode.Studio.get(com.itsthejimjam.photomode.Studio.count() - 1);
					c.x = 40.5;
					c.y = 200.0;
					c.z = 6.0;
					c.yaw = 180.0f;
					if (com.itsthejimjam.photomode.Studio.count() > 1) {   // your own character too (the real one, moved in the picture)
						var me = com.itsthejimjam.photomode.Studio.get(0);
						me.x = 42.3;
						me.y = 200.0;
						me.z = 7.0;
						me.yaw = 200.0f;
					}
					com.itsthejimjam.photomode.FreeCam.goTo(40.5, 201.3, 0.5, 0.0f, 0.0f, 0.0f);
					FilterSession.setFocus(0.5f, 0.5f);
				});
				context.waitTicks(40);
				context.runOnClient(mc -> FilterSession.setDofIndex(0));
				context.waitTicks(10);
				photo(context, "edge_plain");
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.Lights.Light l = com.itsthejimjam.photomode.Lights.addAt(39.0, 202.2, 3.5, 0.0f, 0.0f);
					l.aimAt(40.5, 201.0, 6.0);
					l.coneDeg = 40.0f;
					l.power = 6.0f;
					l.radius = 4.0f;
					com.itsthejimjam.photomode.Lights.setAmbient(0.05f);
				});
				context.waitTicks(10);
				String[] etags = {"edge_both", "edge_chars", "edge_scene"};
				for (int k = 0; k < 3; k++) {
					int kk = k;
					context.runOnClient(mc -> com.itsthejimjam.photomode.Lights.get(0).affect = kk);
					context.waitTicks(10);
					photo(context, etags[k]);
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.Lights.get(0).affect = 0);
				shot(context, "edge_both_screen");
				context.runOnClient(mc -> FilterSession.setDofIndex(1));
				context.waitTicks(10);
				photo(context, "edge_both_dof");
				shot(context, "edge_both_dof_screen");
				if (System.getenv("PM_LIGHTDBG") != null) {   // James's set-up: 3:2 frame, 85 mm
					context.runOnClient(mc -> {
						Framing.setAspect("3:2");
						FilterSession.setFocalOverride(85.0f);
					});
					context.waitTicks(30);
					shot(context, "edge_dbg_32_85_screen");
					photo(context, "edge_dbg_32_85");
					context.runOnClient(mc -> {
						Framing.setAspect("16:9");
						FilterSession.setFocalOverride(-1.0f);
					});
					context.waitTicks(10);
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.Lights.get(0).affect = 1);
				context.waitTicks(10);
				photo(context, "edge_chars_dof");
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.Lights.clear();
					com.itsthejimjam.photomode.Lights.setAmbient(1.0f);
				});
				return;
			}
			// PM_STUDIOX=1: hide switches, item Type, Idle Animation held
			if (System.getenv("PM_STUDIOX") != null) {
				world.getServer().runCommand("fill -12 199 -4 12 199 40 minecraft:grass_block");
				world.getServer().runCommand("time set 1000");
				world.getServer().runCommand("summon minecraft:husk -3 200 8 {NoAI:1b,PersistenceRequired:1b,Rotation:[180f,0f]}");
				world.getServer().runCommand("summon minecraft:villager -1 200 8 {NoAI:1b,Rotation:[180f,0f]}");
				world.getServer().runCommand("summon minecraft:cow -2 200 12 {NoAI:1b,Rotation:[90f,0f]}");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(-0.5, 201.6, -1.5, 0.0f, 8.0f, 0.0f);
				});
				context.waitTicks(60);
				shot(context, "hide_none");
				for (int h = 0; h < 4; h++) {
					int k = h;
					context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testHide(k, true));
					context.waitTicks(5);
					shot(context, "hide_" + h);
					context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testHide(k, false));
				}
				note("studiox: item types " + context.computeOnClient(mc -> String.join(" | ", com.itsthejimjam.photomode.Studio.itemTypes())));
				note("studiox: items in All / type 1 / type 7: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Studio.testItemsOfType(0)
						+ " / " + com.itsthejimjam.photomode.Studio.testItemsOfType(1) + " / " + com.itsthejimjam.photomode.Studio.testItemsOfType(7)));
				// a placed zombie: Idle Off (Held) = the same picture 30 ticks apart
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.addById("husk"));
				context.waitTicks(40);
				shot(context, "idle_held_a");
				context.waitTicks(17);
				shot(context, "idle_held_b");
				context.runOnClient(mc -> com.itsthejimjam.photomode.Studio.testIdle(true));
				context.waitTicks(5);
				shot(context, "idle_on_a");
				context.waitTicks(17);
				shot(context, "idle_on_b");
				return;
			}
			// PM_TIME=1: Hold Daytime, typing a time, Step Frame, Slow Motion
			if (System.getenv("PM_TIME") != null) {
				world.getServer().runCommand("gamerule advance_time true");
				context.runOnClient(mc -> {
					if (FreeCam.worldFrozen()) {
						FreeCam.setWorldFrozen(false);
					}
				});
				context.waitTicks(5);
				String t0 = context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour() + ":" + com.itsthejimjam.photomode.TimeWeather.minute()
						+ " game " + mc.level.getGameTime());
				context.waitTicks(100);
				String t1 = context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour() + ":" + com.itsthejimjam.photomode.TimeWeather.minute()
						+ " game " + mc.level.getGameTime());
				note("time: hold on, running: " + t0 + " -> " + t1);
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setHold(false));
				context.waitTicks(100);
				note("time: hold off after 100 ticks: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour() + ":"
						+ com.itsthejimjam.photomode.TimeWeather.minute()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setHold(true));
				for (String typed : new String[] {"0530", "1234", "7", "21:15", "2575"}) {
					note("time: typed " + typed + " -> " + context.computeOnClient(mc -> {
						boolean ok = com.itsthejimjam.photomode.TimeWeather.applyTyped(typed);
						return ok + " " + com.itsthejimjam.photomode.TimeWeather.hour() + ":" + com.itsthejimjam.photomode.TimeWeather.minute()
								+ " toast " + com.itsthejimjam.photomode.Toast.current();
					}));
				}
				// the keys: digits over DAY TIME start typing
				context.runOnClient(mc -> {
					for (int k : new int[] {org.lwjgl.glfw.GLFW.GLFW_KEY_0, org.lwjgl.glfw.GLFW.GLFW_KEY_6, org.lwjgl.glfw.GLFW.GLFW_KEY_4,
							org.lwjgl.glfw.GLFW.GLFW_KEY_5, org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER}) {
						com.itsthejimjam.photomode.TimeWeather.typeKey(k, false, true);
					}
				});
				note("time: keys 0645 Enter -> " + context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.hour() + ":"
						+ com.itsthejimjam.photomode.TimeWeather.minute()));
				context.runOnClient(mc -> FreeCam.setWorldFrozen(true));
				context.waitTicks(30);
				long g0 = context.computeOnClient(mc -> mc.level.getGameTime());
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.step());
				context.waitTicks(10);
				long g1 = context.computeOnClient(mc -> mc.level.getGameTime());
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.step());
				context.waitTicks(10);
				long g2 = context.computeOnClient(mc -> mc.level.getGameTime());
				context.waitTicks(10);
				long g3 = context.computeOnClient(mc -> mc.level.getGameTime());
				note("time: frozen, two steps: game time " + g0 + " -> " + g1 + " -> " + g2 + " -> (10 ticks later) " + g3);
				context.runOnClient(mc -> FreeCam.setWorldFrozen(false));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setSlowMotion(3));
				context.waitTicks(10);
				long s0 = context.computeOnClient(mc -> mc.level.getGameTime());
				long ms0 = System.currentTimeMillis();
				context.waitTicks(40);
				long s1 = context.computeOnClient(mc -> mc.level.getGameTime());
				long ms1 = System.currentTimeMillis();
				note("time: slow motion: " + (s1 - s0) + " game ticks in " + (ms1 - ms0) + " ms, rate "
						+ context.computeOnClient(mc -> mc.level.tickRateManager().tickrate()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setSlowMotion(0));
				context.waitTicks(10);
				note("time: slow motion off, rate " + context.computeOnClient(mc -> mc.level.tickRateManager().tickrate()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Time / Weather"));
				context.waitTicks(10);
				shot(context, "time_window");
				return;
			}
			// PM_WEATHER=1: the weather effects one at a time, then the game's snow
			if (System.getenv("PM_WEATHER") != null) {
				world.getServer().runCommand("fill -3 200 8 3 204 8 minecraft:red_wool");
				world.getServer().runCommand("fill 5 200 3 5 202 14 minecraft:blue_wool");
				world.getServer().runCommand("fill -12 199 -4 12 199 40 minecraft:grass_block");
				world.getServer().runCommand("time set 1000");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					com.itsthejimjam.photomode.FreeCam.goTo(-2.5, 202.6, -3.0, 25.0f, -2.0f, 0.0f);
				});
				context.waitTicks(60);
				String[] names = {"none", "fog", "fog_tint", "rain", "rain_w0", "rain_w0_frozen", "rain_50", "snow", "storm", "lightning", "bolt_m", "bolt_0", "bolt_p"};
				for (String n : names) {
					context.runOnClient(mc -> {
						com.itsthejimjam.photomode.TimeWeather.clearWeather();
						com.itsthejimjam.photomode.TimeWeather.fogSat = 0;
						switch (n) {
							case "fog" -> com.itsthejimjam.photomode.TimeWeather.fog = 0.6f;
							case "fog_tint" -> {
								com.itsthejimjam.photomode.TimeWeather.fog = 0.6f;
								com.itsthejimjam.photomode.TimeWeather.fogSat = 0.6f;
							}
							case "rain" -> {
								com.itsthejimjam.photomode.TimeWeather.rain = 1.0f;
								com.itsthejimjam.photomode.TimeWeather.wind = 0.4f;
							}
							case "rain_w0", "rain_w0_frozen" -> {   // 100 % with no wind, time running / frozen (James 2026-12-18: 100 % rain became static lines)
								com.itsthejimjam.photomode.TimeWeather.rain = 1.0f;
								com.itsthejimjam.photomode.FreeCam.setWorldFrozen(n.endsWith("frozen"));
							}
							case "rain_50" -> {
								com.itsthejimjam.photomode.TimeWeather.rain = 0.5f;
								com.itsthejimjam.photomode.FreeCam.setWorldFrozen(false);
							}
							case "snow" -> com.itsthejimjam.photomode.TimeWeather.snow = 1.0f;
							case "storm" -> com.itsthejimjam.photomode.TimeWeather.clouds = 0.8f;
							case "lightning" -> {
								com.itsthejimjam.photomode.TimeWeather.clouds = 0.8f;
								com.itsthejimjam.photomode.TimeWeather.lightning = 1.0f;
								var f = com.itsthejimjam.photomode.McWorld.camForward(Mc.camera());
								com.itsthejimjam.photomode.TimeWeather.boltAngle = (float) Math.atan2(f.z(), f.x()) + 0.30f;
							}
							case "bolt_m", "bolt_0", "bolt_p" -> {
								var f = com.itsthejimjam.photomode.McWorld.camForward(Mc.camera());
								com.itsthejimjam.photomode.TimeWeather.lightning = 1.0f;
								com.itsthejimjam.photomode.TimeWeather.boltAngle = (float) Math.atan2(f.z(), f.x())
										+ (n.equals("bolt_m") ? -0.3f : n.equals("bolt_p") ? 0.3f : 0.0f);
							}
							default -> {
							}
						}
					});
					context.waitTicks(10);
					if (n.startsWith("bolt")) {
						note("weather " + n + ": " + context.computeOnClient(mc -> {
							var f = com.itsthejimjam.photomode.McWorld.camForward(Mc.camera());
							return "forward " + f + " angle " + com.itsthejimjam.photomode.TimeWeather.boltAngle;
						}));
					}
					shot(context, "wx_" + n);
				}
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.TimeWeather.clearWeather();
					com.itsthejimjam.photomode.TimeWeather.setWeatherIndex(4);
				});
				context.waitTicks(80);
				shot(context, "wx_game_snow");
				note("weather: game weather " + context.computeOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.WEATHER[
						com.itsthejimjam.photomode.TimeWeather.weatherIndex()]) + ", rain level "
						+ context.computeOnClient(mc -> mc.level.getRainLevel(1.0f)));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setWeatherIndex(0));
				// Save Scene keeps the weather and the time of day
				note("weather: scene round trip " + context.computeOnClient(mc -> {
					com.itsthejimjam.photomode.TimeWeather.fog = 0.42f;
					com.itsthejimjam.photomode.TimeWeather.rain = 0.3f;
					com.itsthejimjam.photomode.TimeWeather.setHour(20);
					com.itsthejimjam.photomode.SaveStates.saveScene();
					com.itsthejimjam.photomode.TimeWeather.resetPage();
					String mid = com.itsthejimjam.photomode.TimeWeather.fog + "/" + com.itsthejimjam.photomode.TimeWeather.hour();
					com.itsthejimjam.photomode.SaveStates.loadLastScene();
					return "after reset " + mid + ", after load fog " + com.itsthejimjam.photomode.TimeWeather.fog + " rain "
							+ com.itsthejimjam.photomode.TimeWeather.rain + " hour " + com.itsthejimjam.photomode.TimeWeather.hour();
				}));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.resetPage());
				return;
			}
			// PM_REPLAY=1: the Replay tab's timeline: two camera keys, two zoom keys, saved / loaded, played, exported
			if (System.getenv("PM_REPLAY") != null) {
				world.getServer().runCommand("fill -3 200 6 3 203 6 minecraft:red_wool");
				world.getServer().runCommand("fill 6 200 0 6 203 3 minecraft:blue_wool");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					PhotoCapture.setSaveDir(outDir.toFile());
					com.itsthejimjam.photomode.FreeCam.goTo(0.5, 201.5, -3.0, 0.0f, 10.0f, 0.0f);
					com.itsthejimjam.photomode.SettingsPanelScreen.testOpenTab("Replay");
				});
				context.waitTicks(40);
				context.runOnClient(mc -> {
					var tl = com.itsthejimjam.photomode.Timeline.of(0).get(0);
					com.itsthejimjam.photomode.Timeline.head = 0;
					com.itsthejimjam.photomode.Timeline.addKey(tl);
					var z = com.itsthejimjam.photomode.Timeline.addTrack(1);
					FilterSession.setFocalIndex(2);
					com.itsthejimjam.photomode.Timeline.addKey(z);
					com.itsthejimjam.photomode.FreeCam.goTo(3.5, 202.5, -1.0, -60.0f, 15.0f, 0.0f);
					com.itsthejimjam.photomode.Timeline.head = 3;
					com.itsthejimjam.photomode.Timeline.addKey(tl);
					FilterSession.setFocalIndex(10);
					com.itsthejimjam.photomode.Timeline.addKey(z);
					com.itsthejimjam.photomode.Timeline.head = 1.5;
				});
				context.waitTicks(10);
				shot(context, "replay_menu");
				for (int k : new int[] {org.lwjgl.glfw.GLFW.GLFW_KEY_W, org.lwjgl.glfw.GLFW.GLFW_KEY_A, org.lwjgl.glfw.GLFW.GLFW_KEY_S,
						org.lwjgl.glfw.GLFW.GLFW_KEY_D, org.lwjgl.glfw.GLFW.GLFW_KEY_E, org.lwjgl.glfw.GLFW.GLFW_KEY_Q,
						org.lwjgl.glfw.GLFW.GLFW_KEY_LEFT_SHIFT, org.lwjgl.glfw.GLFW.GLFW_KEY_C, org.lwjgl.glfw.GLFW.GLFW_KEY_V,
						org.lwjgl.glfw.GLFW.GLFW_KEY_SPACE, org.lwjgl.glfw.GLFW.GLFW_KEY_Y}) {
					String a = context.computeOnClient(mc -> com.itsthejimjam.photomode.FreeCam.testPose());
					context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(k), 10);
					context.waitTicks(10);
					note("replay: key " + k + " held, no mouse: " + a + " -> " + context.computeOnClient(mc ->
							com.itsthejimjam.photomode.FreeCam.testPose() + " playing " + com.itsthejimjam.photomode.Timeline.playing));
					context.runOnClient(mc -> {
						if (com.itsthejimjam.photomode.Timeline.playing) {
							com.itsthejimjam.photomode.Timeline.togglePlay();
						}
					});
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.Timeline.head = 1.5);
				note("replay: " + context.computeOnClient(mc -> {
					double[] p = com.itsthejimjam.photomode.Timeline.cameraAt(1.5);
					String text = com.itsthejimjam.photomode.Timeline.serialize();
					com.itsthejimjam.photomode.Timeline.parse(text);
					boolean same = text.equals(com.itsthejimjam.photomode.Timeline.serialize());
					return String.format(java.util.Locale.ROOT, "at 1.5 s pos %.2f %.2f %.2f yaw %.1f pitch %.1f, zoom %.1f mm, round trip %s, len %.1f\n%s",
							p[0], p[1], p[2], p[4], p[3], com.itsthejimjam.photomode.Timeline.zoomAt(1.5), same,
							com.itsthejimjam.photomode.Timeline.length(), text);
				}));
				context.runOnClient(mc -> com.itsthejimjam.photomode.Timeline.export(30));
				context.waitTicks(50);
				shot(context, "replay_mid");
				for (int i = 0; i < 400 && context.computeOnClient(mc -> com.itsthejimjam.photomode.Timeline.busy()); i++) {
					context.waitTicks(2);
				}
				context.waitTicks(60);
				note("replay: export toast " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Toast.current()) + " file "
						+ context.computeOnClient(mc -> String.valueOf(com.itsthejimjam.photomode.VideoGrab.lastFile())));
				shot(context, "replay_after");
				return;
			}
			// PM_VIDEO=1: 4 s of video while the camera turns, with a note block playing (sound in the file)
			if (System.getenv("PM_VIDEO") != null) {
				world.getServer().runCommand("setblock 0 200 4 minecraft:note_block");
				context.runOnClient(mc -> {
					Framing.setAspect("16:9");
					PhotoCapture.setSaveDir(outDir.toFile());
					com.itsthejimjam.photomode.FreeCam.goTo(0.5, 202.0, -3.0, -12.0f, 20.0f, 0.0f);
				});
				context.waitTicks(40);
				shot(context, "vid_live");
				String err = context.computeOnClient(mc -> com.itsthejimjam.photomode.VideoGrab.start(60, "video"));
				note("video: start " + (err == null ? "ok" : err));
				for (int i = 0; i < 80; i++) {
					final float yaw = i * 1.5f;
					context.runOnClient(mc -> com.itsthejimjam.photomode.FreeCam.goTo(0.5, 202.0, -3.0, yaw * 0.3f - 12.0f, 20.0f, 0.0f));
					if (i % 10 == 0) {
						world.getServer().runCommand("playsound minecraft:block.note_block.harp master @a 0 200 4 1 1");
					}
					context.waitTicks(1);
				}
				context.runOnClient(mc -> com.itsthejimjam.photomode.VideoGrab.stop());
				context.waitTicks(60);
				note("video: toast " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Toast.current()) + " file "
						+ context.computeOnClient(mc -> String.valueOf(com.itsthejimjam.photomode.VideoGrab.lastFile())));
				return;
			}
			// PM_DOUBLE=1: a double exposure over water, and the same two views as plain photos
			if (System.getenv("PM_DOUBLE") != null) {
				note("blend table: " + context.computeOnClient(mc -> PhotoCapture.testBlendText()));
				world.getServer().runCommand("fill -5 199 5 5 199 13 minecraft:water");
				world.getServer().runCommand("fill -2 200 9 -2 202 9 minecraft:red_wool");
				context.runOnClient(mc -> {
					Framing.setAspect("3:2");
					Framing.setSizeIndex(0);
					FilterSession.setApertureIndex(6);
				});
				float[][] views = {{0.5f, 202.5f, 1.0f, 0.0f, 35.0f}, {0.5f, 201.2f, 1.0f, 25.0f, 2.0f}};
				for (int v = 0; v < 2; v++) {
					float[] w = views[v];
					context.runOnClient(mc -> FreeCam.goTo(w[0], w[1], w[2], w[3], w[4], 0.0f));
					context.waitTicks(120);
					photo(context, "dx_view" + v);
				}
				java.io.File parts = outDir.toFile();
				context.runOnClient(mc -> PhotoCapture.doublePartsDir = parts);
				for (int mode : new int[] {0, 1, 2, 3}) {
					context.runOnClient(mc -> {
						PhotoCapture.doubleBlend = mode;
						PhotoCapture.doubleBalance = 4;
						PhotoCapture.toggleDouble();
					});
					for (int v = 0; v < 2; v++) {
						float[] w = views[v];
						context.runOnClient(mc -> FreeCam.goTo(w[0], w[1], w[2], w[3], w[4], 0.0f));
						context.waitTicks(120);
						if (v == 0) {
							context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_F8));
							for (int i = 0; i < 600 && !"Second shot".equals(context.computeOnClient(mc -> PhotoCapture.doubleLabel())); i++) {
								context.waitTicks(2);
							}
							note("double " + mode + ": " + context.computeOnClient(mc -> PhotoCapture.doubleLabel()));
						} else {
							// the live view with the first shot blended in by this blend (James 2026-12-18), two shares
							context.waitTicks(60);   // the auto exposure settles before the live picture and the photo are compared
							shot(context, "dx_live" + mode + "_bal4");
							context.runOnClient(mc -> PhotoCapture.doubleBalance = 8);
							context.waitTicks(4);
							shot(context, "dx_live" + mode + "_bal8");
							context.runOnClient(mc -> PhotoCapture.doubleBalance = 4);
							context.waitTicks(4);
							photo(context, "dx_double" + mode);
							try {   // keep this mode's two shots (the parts files are overwritten by the next mode)
								for (String part : new String[] {"dx_part1", "dx_part2"}) {
									java.nio.file.Files.copy(outDir.resolve(part + ".png"), outDir.resolve(part + "_m" + mode + ".png"),
											java.nio.file.StandardCopyOption.REPLACE_EXISTING);
								}
							} catch (java.io.IOException e) {
								note("double parts not copied: " + e);
							}
						}
					}
				}
				return;
			}
			// PM_EDITOR=1: only the Editor tab (its Tone Curve section must be drawn when the tab opens)
			if (System.getenv("PM_EDITOR") != null) {
				EditorSteps.run(context, world, this);
				return;
			}
			// PM_MIDDLE=1: a middle click on every row of the side windows puts it back to its default (James 2026-12-18)
			if (System.getenv("PM_MIDDLE") != null) {
				String[] lightRows = {"STATE", "SHADOW", "HIGHLIGHTS", "LIGHTS", "SNAP TO CAMERA", "BRIGHTNESS", "OUTER ANGLE"};
				java.util.function.Supplier<String> lights = () -> {
					StringBuilder b = new StringBuilder();
					for (String n : lightRows) {
						b.append(n).append('=').append(com.itsthejimjam.photomode.SideWindow.testValue(Lights.rows(), n)).append(' ');
					}
					return b.toString();
				};
				context.runOnClient(mc -> {
					Lights.clear();
					Lights.add();
					for (String n : new String[] {"STATE", "SHADOW", "HIGHLIGHTS", "LIGHTS"}) {
						com.itsthejimjam.photomode.SideWindow.testStep(Lights.rows(), n);
					}
					Lights.snapToCamera();
					Lights.Light l = Lights.sel();
					l.power = 20.0f;
					l.coneDeg = 60.0f;
				});
				note("middle: lights changed: " + context.computeOnClient(mc -> lights.get()));
				note("middle: lights rows reset: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SideWindow.testMiddleAll(Lights.rows())));
				note("middle: lights after: " + context.computeOnClient(mc -> lights.get()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.TimeWeather.setHold(false));
				note("middle: hold daytime changed: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SideWindow.testValue(
						com.itsthejimjam.photomode.TimeWeather.rows(), "HOLD DAYTIME")));
				context.runOnClient(mc -> com.itsthejimjam.photomode.SideWindow.testMiddleAll(com.itsthejimjam.photomode.TimeWeather.rows()));
				note("middle: hold daytime after: " + context.computeOnClient(mc -> com.itsthejimjam.photomode.SideWindow.testValue(
						com.itsthejimjam.photomode.TimeWeather.rows(), "HOLD DAYTIME")));
				context.runOnClient(mc -> {
					com.itsthejimjam.photomode.Editor.addMask(0);
					com.itsthejimjam.photomode.SideWindow.testStep(com.itsthejimjam.photomode.Editor.rows(), "INVERT");
					com.itsthejimjam.photomode.SideWindow.testStep(com.itsthejimjam.photomode.Editor.rows(), "MASK");
					com.itsthejimjam.photomode.SideWindow.testStep(com.itsthejimjam.photomode.Editor.rows(), "MASK TYPE");
				});
				java.util.function.Supplier<String> mask = () -> "MASK=" + com.itsthejimjam.photomode.SideWindow.testValue(
						com.itsthejimjam.photomode.Editor.rows(), "MASK") + " INVERT=" + com.itsthejimjam.photomode.SideWindow.testValue(
						com.itsthejimjam.photomode.Editor.rows(), "INVERT") + " TYPE=" + com.itsthejimjam.photomode.SideWindow.testValue(
						com.itsthejimjam.photomode.Editor.rows(), "MASK TYPE");
				note("middle: mask changed: " + context.computeOnClient(mc -> mask.get()));
				context.runOnClient(mc -> com.itsthejimjam.photomode.SideWindow.testMiddleAll(com.itsthejimjam.photomode.Editor.rows()));
				note("middle: mask after: " + context.computeOnClient(mc -> mask.get()));
				return;
			}
			// PM_BIG=1: only the big-photo steps (growing photo sizes, to find where a shader pack runs out)
			if (System.getenv("PM_BIG") != null) {
				// size index, route (1 = one big frame, 2 = tiles)
				if ("sky".equals(System.getenv("PM_BIG_SCENE"))) {
					// a near subject against the sky, as in James's 2026-12-14 tiled photo
					world.getServer().runCommand("fill 0 200 5 0 202 5 minecraft:gold_block");
					context.runOnClient(mc -> FreeCam.goTo(0.5, 201.6, 1.0, 0.0f, -18.0f, 0.0f));
				}
				if ("tiles".equals(System.getenv("PM_BIG"))) {
					context.runOnClient(mc -> {
						Framing.setAspect("3:2");
						FilterSession.setApertureIndex(0);
					});
					context.waitTicks(200);
					shot(context, "big_live");
					note("focus point " + context.computeOnClient(mc -> FilterSession.getFocusU() + " " + FilterSession.getFocusV()));
				}
				int[][] sizes = "tiles".equals(System.getenv("PM_BIG")) ? new int[][] {{3, 2}, {1, 2}, {1, 1}}
						: new int[][] {{0, 1}, {1, 1}, {1, 3}, {1, 2}, {3, 2}, {3, 0}};
				for (int[] z : sizes) {
					context.runOnClient(mc -> {
						Framing.setAspect("3:2");
						FilterSession.setApertureIndex(0);   // f/1.4: a short shutter, so no long exposure
						Framing.setSizeIndex(z[0]);
						PhotoCapture.testRoute = z[1];
					});
					context.waitTicks(10);
					if (System.getenv("PM_BIG_CAP") != null) {
						context.runOnClient(mc -> PhotoCapture.PACK_MAX_EDGE = Integer.parseInt(System.getenv("PM_BIG_CAP")));
						context.waitTicks(25);
					}
					note("size row: " + context.computeOnClient(mc -> Framing.sizeLabel()));
					photo(context, "big_" + z[0] + "_" + z[1]);
					note("big: " + context.computeOnClient(mc -> PhotoCapture.lastNote()));
					context.waitTicks(20);
				}
				context.runOnClient(mc -> PhotoCapture.testRoute = 0);
				return;
			}
			// PM_LONG=1200: a busy recording of that many seconds
			if (System.getenv("PM_LONG") != null) {
				LongSteps.busy(context, server, this, Integer.parseInt(System.getenv("PM_LONG")));
				return;
			}
			// PM_FOCUS=1: focus and speed tracks, the timeline's menus and wheel
			if (System.getenv("PM_FOCUS") != null) {
				// auto exposure with Realistic Exposure off must hold the same shutter, not run to 30 s
				int stepOn = context.computeOnClient(mc -> FilterSession.shutterCellIndex());
				context.runOnClient(mc -> FilterSession.setRealisticIndex(0));
				context.waitTicks(80);
				java.util.Set<String> off = new java.util.TreeSet<>();
				for (int i = 0; i < 20; i++) {
					off.add(context.computeOnClient(mc -> FilterSession.getShutterLabel()));
					context.waitTick();
				}
				int stepOff = context.computeOnClient(mc -> FilterSession.shutterCellIndex());
				// one 1/3-stop step apart is fine: each stops at the first step past the target
				note("auto exposure, Realistic Exposure off: " + off + (Math.abs(stepOff - stepOn) <= 1 ? " the same" : " DIFFERENT"));
				context.runOnClient(mc -> FilterSession.setRealisticIndex(1));
				FocusSteps.run(context, server, this);
				return;
			}
			// PM_EXPO=1: where auto exposure settles, from both sides
			if (System.getenv("PM_EXPO") != null) {
				ExpoSteps.run(context, this);
				return;
			}
			// PM_SWING=1: your arm in a take while mining and placing
			if (System.getenv("PM_SWING") != null) {
				SwingSteps.run(context, server, this);
				return;
			}
			// PM_POSE=1: worn and held things follow joint edits and poses
			if (System.getenv("PM_POSE") != null) {
				PoseSteps.run(context, server, this);
				return;
			}
			// PM_RELOAD=1: resource packs changed with photo mode open
			if (System.getenv("PM_RELOAD") != null) {
				ReloadSteps.packs(context, this);
				return;
			}
			// PM_EDGE=1: lit blocks and mobs against the sky, lit out to their edges
			if (System.getenv("PM_EDGE") != null) {
				EdgeSteps.run(context, server, this);
				return;
			}
			if (System.getenv("PM_HUNTKEYS") != null || System.getenv("PM_HUNTDEL") != null) {
				HuntSteps.replay(context, server, this, System.getenv("PM_HUNTDEL") != null);
				return;
			}
			if (System.getenv("PM_HUNTFUZZ") != null) {
				FuzzSteps.run(context, server, this);
				return;
			}
			if (System.getenv("PM_HUNTB") != null) {
				HuntSteps.more(context, this);
				return;
			}
			if (System.getenv("PM_HUNTC") != null) {
				HuntSteps.shared(context, server, this);
				return;
			}
			if (System.getenv("PM_HUNT") != null) {
				HuntSteps.run(context, server, this);
				return;
			}
			// PM_GLOW=1: a glowing mob with photo mode closed
			if (System.getenv("PM_GLOW") != null) {
				GlowSteps.run(context, server, this);
				return;
			}
			// PM_TYPE=1: typing in the menu's search bars
			if (System.getenv("PM_TYPE") != null) {
				TypeSteps.run(context, this);
				return;
			}
			// PM_GEAR=1: armor and held things on scene characters
			if (System.getenv("PM_GEAR") != null) {
				GearSteps.run(context, server, this);
				return;
			}
			// PM_LOOK=1: a take against the live game, for every kind of entity
			if (System.getenv("PM_LOOK") != null) {
				LookSteps.run(context, server, this, "look_");
				return;
			}
			// PM_TAKE=1: gameplay takes, speed, rack focus
			if (System.getenv("PM_TAKE") != null) {
				TakeSteps.run(context, world, this);
				return;
			}
			// PM_FB=1: James's 2026-12-16 feedback fixes
			if (System.getenv("PM_FB") != null) {
				FeedbackSteps.run(context, world, this);
				return;
			}
			// PM_TILT=1: the tilt-shift lens, measured in the photos
			if (System.getenv("PM_TILT") != null) {
				TiltSteps.run(context, world, this);
				return;
			}
			// PM_SCENE=1: only the scene steps (poses, items, backdrop, effects, saved scenes)
			if (System.getenv("PM_SCENE") != null) {
				if (!context.computeOnClient(mc -> FilterSession.isActive())) {
					context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
					context.waitTicks(20);
				}
				SceneSteps.run(context, world, this);
				return;
			}
			ExtraSteps.run(context, world, this);
			MenuSteps.run(context, world, this);
			StudioSteps.run(context, world, this);
			EditorSteps.run(context, world, this);
			SceneSteps.run(context, world, this);
		FreeCamSteps.run(context, world, this);

			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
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
	/** Open sky over the floor in front of the brick wall and beside the pillars (buildScene's blocks). */
	private static boolean skyLit(net.minecraft.client.Minecraft mc) {
		if (mc.level == null) {
			return false;
		}
		int[][] at = {{-8, 200, 30}, {8, 200, 30}, {0, 200, 39}, {-8, 200, 8}, {8, 200, 8}, {0, 205, 39}};
		for (int[] a : at) {
			if (mc.level.getBrightness(net.minecraft.world.level.LightLayer.SKY, new net.minecraft.core.BlockPos(a[0], a[1], a[2])) < 15) {
				return false;
			}
		}
		return true;
	}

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

	void quiet(String line) {
		LOG.info("[fuzz] {}", line);
	}

	void note(String line) {
		LOG.info("[pmtest] {}", line);
		report.add(line);
	}

	/** The share of the picture (every 4th pixel) in its most common colour (each channel within 2 of it), 0..1. */
	static double oneColour(Path p) {
		try {
			java.awt.image.BufferedImage im = javax.imageio.ImageIO.read(p.toFile());
			java.util.Map<Integer, Integer> bins = new java.util.HashMap<>();
			int k = 0;
			for (int y = 0; y < im.getHeight(); y += 4) {
				for (int x = 0; x < im.getWidth(); x += 4) {
					int c = im.getRGB(x, y);
					bins.merge((((c >> 16) & 255) / 5) << 16 | (((c >> 8) & 255) / 5) << 8 | (c & 255) / 5, 1, Integer::sum);
					k++;
				}
			}
			return bins.values().stream().mapToInt(Integer::intValue).max().orElse(0) / (double) k;
		} catch (Exception e) {
			return -1.0;
		}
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
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_F8));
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

	void copy(Path from, String name) {
		try {
			Files.copy(from, outDir.resolve(name), StandardCopyOption.REPLACE_EXISTING);
		} catch (Exception e) {
			throw new RuntimeException(e);
		}
	}
}
