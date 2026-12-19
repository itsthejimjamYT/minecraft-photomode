package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.UUID;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Takes;
import com.itsthejimjam.photomode.Timeline;
import com.itsthejimjam.photomode.View;
import com.mojang.authlib.GameProfile;

import io.netty.channel.embedded.EmbeddedChannel;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
//? if >=26.2 {
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
//?} else
/*import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;*/
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

import net.minecraft.core.BlockPos;
import net.minecraft.network.Connection;
import net.minecraft.network.protocol.PacketFlow;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.level.block.Blocks;

import org.lwjgl.glfw.GLFW;

/** PM_MP=1: a take on a real (local) server with a second player. PM_LONG=seconds: a long, busy recording, played back. */
final class LongSteps {
	private LongSteps() {
	}

	private static void scene(TestServerContext server) {
		for (String c : new String[] {"gamerule spawn_mobs false", "gamerule advance_time false", "kill @e[type=!player]", "time set 1000",
				"gamemode creative @a", "fill -20 199 -10 20 199 30 minecraft:grass_block", "fill -20 200 -10 20 206 30 minecraft:air",
				"fill -21 200 -11 21 201 31 minecraft:barrier outline", "tp @a 0.5 200 0.5 0 0"}) {
			server.runCommand(c);
		}
	}

	private static double[] pos(ClientGameTestContext context, String kind, boolean other) {
		return context.computeOnClient(mc -> {
			for (Entity e : mc.level.entitiesForRendering()) {
				if (e.getId() >= 0 && e != mc.player && EntityType.getKey(e.getType()).getPath().equals(kind)) {
					return new double[] {e.getX(), e.getY(), e.getZ(), Takes.testTrack(e)};
				}
			}
			return null;
		});
	}

	private static double[] ghost(ClientGameTestContext context, int track) {
		return context.computeOnClient(mc -> {
			Entity g = Takes.testStandIn(track);
			return g == null ? null : new double[] {g.getX(), g.getY(), g.getZ()};
		});
	}

	private static String at(double[] p) {
		return p == null ? "none" : String.format(Locale.ROOT, "%.3f %.3f %.3f", p[0], p[1], p[2]);
	}

	/** The test server listens on this computer only (127.0.0.1) and on a free port: never on the network, never on a
	 *  port where another test game's server may still be closing (Fabric API's runner and our harness both take these). */
	private static java.util.Properties localServer() {
		java.util.Properties p = new java.util.Properties();
		p.setProperty("server-ip", "127.0.0.1");
		p.setProperty("white-list", "false");   // 26.3 turned the allow list on by default
		try (java.net.ServerSocket free = new java.net.ServerSocket(0, 1, java.net.InetAddress.getLoopbackAddress())) {
			p.setProperty("server-port", String.valueOf(free.getLocalPort()));
		} catch (java.io.IOException e) {
			throw new java.io.UncheckedIOException(e);
		}
		return p;
	}

	static void multiplayer(ClientGameTestContext context, PhotomodeClientTest t) {
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(localServer());
				//? if >=26.2 {
				TestDedicatedServerConnection c = server.connect()) {
			c.waitForChunksRender();
				//?} else if >=1.21.2 {
				/*TestServerConnection c = server.connect()) {
			c.getClientLevel().waitForChunksRender();
				*///?} else {
				/*TestServerConnection c = server.connect()) {
			c.waitForChunksRender();
				*///?}
			scene(server);
			context.waitTicks(30);
			// the second player: a real one to the server, with nobody at the other end
			server.runOnServer(sv -> {
				var profile = new GameProfile(UUID.nameUUIDFromBytes("PMTest2".getBytes()), "PMTest2");
				Connection con = new Connection(PacketFlow.SERVERBOUND);
				EmbeddedChannel channel = new EmbeddedChannel(con);
				//? if forge && <1.19 {
				/*// Forge 40 (1.18.2) reads the connection's Forge network version from the channel (a real connection sets it in
				// the handshake) and fails on none: the second player counts as a Forge client, as a real one on this server
				channel.attr(io.netty.util.AttributeKey.<String>valueOf("fml:netversion")).set(net.minecraftforge.network.NetworkConstants.NETVERSION);
				*///?}
				//? if >=1.20.5 {
				sv.getPlayerList().placeNewPlayer(con, new ServerPlayer(sv, sv.overworld(), profile,
						net.minecraft.server.level.ClientInformation.createDefault()),
						net.minecraft.server.network.CommonListenerCookie.createInitial(profile, false));
				//?} else if >=1.20.2 {
				/*// 1.20.2 .. 1.20.4: Connection reads the protocol of each packet it sends from the channel's attributes,
				// which only a real connection sets (1.20.4 read: ATTRIBUTE_SERVERBOUND / CLIENTBOUND_PROTOCOL)
				channel.attr(Connection.ATTRIBUTE_SERVERBOUND_PROTOCOL).set(net.minecraft.network.ConnectionProtocol.PLAY.codec(PacketFlow.SERVERBOUND));
				channel.attr(Connection.ATTRIBUTE_CLIENTBOUND_PROTOCOL).set(net.minecraft.network.ConnectionProtocol.PLAY.codec(PacketFlow.CLIENTBOUND));
				sv.getPlayerList().placeNewPlayer(con, new ServerPlayer(sv, sv.overworld(), profile,
						net.minecraft.server.level.ClientInformation.createDefault()),
						net.minecraft.server.network.CommonListenerCookie.createInitial(profile));
				*///?} else if >=1.19.3 || <1.19 {
				/*sv.getPlayerList().placeNewPlayer(con, new ServerPlayer(sv, sv.overworld(), profile));
				*///?} else
				/*sv.getPlayerList().placeNewPlayer(con, new ServerPlayer(sv, sv.overworld(), profile, null));*/
			});
			server.runCommand("gamemode creative PMTest2");
			server.runCommand("tp PMTest2 -3.5 200 6.5 0 0");
			server.runCommand("tp @a[name=!PMTest2] 0.5 200 0.5 0 0");
			server.runCommand("summon minecraft:sheep 3.5 200 8.5");
			server.runCommand("summon minecraft:zombie 5.5 200 12.5 {equipment:{head:{id:\"minecraft:iron_helmet\",count:1}}}");
			context.waitTicks(20);
			t.note("mp: single player " + context.computeOnClient(mc -> mc.hasSingleplayerServer()) + ", players seen "
					+ context.computeOnClient(mc -> mc.level.players().size()));
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
			context.waitTicks(5);
			List<double[]> other = new ArrayList<>(), sheep = new ArrayList<>(), me = new ArrayList<>();
			List<Integer> when = new ArrayList<>();
			context.getInput().holdKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_A));
			for (int i = 0; i < 60; i++) {
				int k = i;
				server.runOnServer(sv -> {
					ServerPlayer p = sv.getPlayerList().getPlayerByName("PMTest2");
					p.teleportTo(-3.5 + k * 0.1, 200, 6.5);
					p.setYRot(-90);
					p.setYHeadRot(-90);
					if (k % 15 == 0) {
						//? if >=26.3 {
						/*p.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, true);
						*///?} else
						p.swing(InteractionHand.MAIN_HAND, true);
						com.itsthejimjam.photomode.McWorld.level(p).setBlockAndUpdate(new BlockPos(-3 + k / 15, 200, 9), Blocks.GOLD_BLOCK.defaultBlockState());
					}
				});
				context.waitTick();
				if (i == 8) {
					context.getInput().releaseKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_A));
				}
				if (i % 10 == 9) {
					other.add(pos(context, "player", true));
					sheep.add(pos(context, "sheep", false));
					me.add(context.computeOnClient(mc -> new double[] {mc.player.getX(), mc.player.getY(), mc.player.getZ(), Takes.testTrack(mc.player)}));
					when.add(context.computeOnClient(mc -> (int) Math.round(Takes.recordedSeconds() * 20) - 1));
				}
			}
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
			context.waitTicks(10);
			context.runOnClient(mc -> Takes.testPickLast());
			t.note("mp: " + context.computeOnClient(mc -> Takes.describe()));
			t.note("mp: from its file: " + context.computeOnClient(mc -> Takes.testReload()));
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
			context.waitTicks(10);
			t.note("mp: P: photo mode " + context.computeOnClient(mc -> FilterSession.isActive()) + ", screen "
					+ context.computeOnClient(mc -> Mc.screen() == null ? "none" : Mc.screen().getClass().getSimpleName()));
			t.shot(context, "mp_p");
			// the other player on the Studio's list, in the live world
			server.runCommand("item replace entity PMTest2 armor.head with minecraft:diamond_helmet");
			server.runCommand("item replace entity PMTest2 weapon.mainhand with minecraft:iron_axe");
			server.runOnServer(sv -> {   // nobody plays this one, so the server does not send its gear by itself
				ServerPlayer p = sv.getPlayerList().getPlayerByName("PMTest2");
				sv.getPlayerList().broadcastAll(new net.minecraft.network.protocol.game.ClientboundSetEquipmentPacket(p.getId(), List.of(
						com.mojang.datafixers.util.Pair.of(net.minecraft.world.entity.EquipmentSlot.HEAD, p.getItemBySlot(net.minecraft.world.entity.EquipmentSlot.HEAD)),
						com.mojang.datafixers.util.Pair.of(net.minecraft.world.entity.EquipmentSlot.MAINHAND, p.getMainHandItem()))));
			});
			context.waitTicks(5);
			context.runOnClient(mc -> {
				FreeCam.start();
				FreeCam.goTo(2.5, 202.0, 1.5, 0.0f, 10.0f, 0.0f);
				SettingsPanelScreen.testOpenTab("Studio");
				Studio.setSection(1);
			});
			context.waitTicks(6);
			t.shot(context, "mp_players_list");
			t.note("mp: players to add: " + context.computeOnClient(mc -> Studio.testAddPlayer("PMTest2")));
			context.waitTicks(6);
			t.note("mp: copy: " + context.computeOnClient(mc -> Studio.testGear(1, null, null) + " at " + at(new double[] {Studio.get(1).x,
					Studio.get(1).y, Studio.get(1).z}) + ", real one hidden " + mc.level.players().stream().filter(p -> p.getId() >= 0 && p != mc.player)
							.map(Studio::hiddenInPicture).toList()));
			context.runOnClient(mc -> {
				Studio.testPose(1, "Action: Point Ahead");
				Studio.testGear(1, "chest", "minecraft:golden_chestplate");
			});
			context.waitTicks(6);
			t.shot(context, "mp_player_posed");
			t.note("mp: scene saved and read: " + context.computeOnClient(mc -> Studio.testRoundTrip()));
			context.waitTicks(8);
			t.shot(context, "mp_player_read");
			context.runOnClient(mc -> {
				Studio.clear();
				com.itsthejimjam.photomode.McWorld.setScreen(null);
			});
			context.waitTicks(6);
			t.note("mp: after Clear Scene, real one hidden " + context.computeOnClient(mc -> mc.level.players().stream().filter(p -> p.getId() >= 0
					&& p != mc.player).map(Studio::hiddenInPicture).toList()));
			// name tags, and players by username (asks Minecraft's own servers)
			context.runOnClient(mc -> {
				FreeCam.start();
				FreeCam.goTo(2.5, 202.0, 0.5, 0.0f, 5.0f, 0.0f);
				SettingsPanelScreen.testOpenTab("Studio");
				Studio.setSection(0);
			});
			context.waitTicks(6);
			t.shot(context, "name_1_tags");
			context.runOnClient(mc -> Studio.testHide(4, true));
			context.waitTicks(4);
			t.shot(context, "name_2_hidden");
			context.runOnClient(mc -> {
				Studio.testHide(4, false);
				Studio.setSection(1);
			});
			context.waitTicks(4);
			for (String n : new String[] {"jeb_", "Notch", "zz_nosuch_9x7q"}) {
				double[] p = context.computeOnClient(mc -> SettingsPanelScreen.testPoint("#Add Player"));
				double g = context.computeOnClient(mc -> (double) mc.getWindow().getGuiScale());
				context.getInput().setCursorPos(p[2] * g + 12, p[1] * g);
				context.waitTick();
				context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(org.lwjgl.glfw.GLFW.GLFW_MOUSE_BUTTON_LEFT));
				context.waitTick();
				String was = context.computeOnClient(mc -> at(new double[] {View.px, View.py, View.pz}));
				context.getInput().holdKeyFor(com.itsthejimjam.photomode.Input.game(org.lwjgl.glfw.GLFW.GLFW_KEY_D), 8);
				context.getInput().typeChars(n + " !");
				context.waitTicks(2);
				t.shot(context, "name_3_typed_" + n);
				String now = context.computeOnClient(mc -> at(new double[] {View.px, View.py, View.pz}));
				context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(org.lwjgl.glfw.GLFW.GLFW_KEY_ENTER));
				context.waitTicks(100);
				t.note("mp: username " + n + ": camera " + was + " -> " + now + "; "
						+ context.computeOnClient(mc -> Studio.testAddPlayer("-") + " " + Studio.testNamed()));
				t.shot(context, "name_4_" + n);
				context.runOnClient(mc -> Studio.setSection(1));
				context.waitTicks(3);
			}
			context.runOnClient(mc -> {   // both side by side, seen from the front
				for (int i = 1; i <= 2; i++) {
					var a = Studio.get(i);
					a.x = 1.6 + i * 1.1;
					a.y = 200;
					a.z = 4.6;
					a.yaw = 180;
				}
				FreeCam.goTo(3.6, 201.4, 1.4, 0.0f, 5.0f, 0.0f);
				Studio.testGear(1, "mainhand", "minecraft:diamond_sword");
				Studio.setSection(0);
			});
			context.waitTicks(10);
			t.shot(context, "name_6_both");
			t.note("mp: scene with them saved and read: " + context.computeOnClient(mc -> Studio.testRoundTrip()));
			context.waitTicks(40);
			t.shot(context, "name_5_read");
			t.photo(context, "name_photo");
			context.runOnClient(mc -> {
				Studio.clear();
				com.itsthejimjam.photomode.McWorld.setScreen(null);
			});
			context.waitTicks(6);
			server.runCommand("say a chat line");
			context.waitTicks(3);
			t.photo(context, "mp_photo");
			context.runOnClient(mc -> {
				FilterSession.setApertureIndex(24);
				FreeCam.start();
				FreeCam.goTo(-5.5, 204.5, -5.0, -20.0f, 22.0f, 0.0f);
				SettingsPanelScreen.testOpenTab("Replay");
			});
			context.waitTicks(10);
			double worst = 0;
			int none = 0;
			for (int i = 0; i < when.size(); i++) {
				int n = when.get(i) - 1;
				context.runOnClient(mc -> {
					Timeline.scrub(n / 20.0 + 0.001, false);
					Takes.frame();
				});
				context.waitTicks(3);
				for (List<double[]> l : List.of(other, sheep, me)) {
					double[] a = l.get(i), b = a == null ? null : ghost(context, (int) a[3]);
					if (b == null) {
						none++;
					} else {
						worst = Math.max(worst, Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2)));
					}
				}
			}
			t.note(String.format(Locale.ROOT, "mp: other player, sheep and you at %d moments: worst difference %.4f blocks, missing %d (other player last at %s)",
					when.size(), worst, none, at(other.get(other.size() - 1))));
			t.shot(context, "mp_replay");
			// the same from the take
			context.runOnClient(mc -> {
				Timeline.scrub(1.0, false);
				Takes.frame();
			});
			context.waitTicks(3);
			t.note("mp: from the take: " + context.computeOnClient(mc -> Studio.testAddPlayer("PMTest2")));
			context.waitTicks(6);
			t.note("mp: copy at " + context.computeOnClient(mc -> at(new double[] {Studio.get(1).x, Studio.get(1).y, Studio.get(1).z}))
					+ ", stand-in at " + at(ghost(context, (int) other.get(0)[3])) + " hidden "
					+ context.computeOnClient(mc -> Studio.hiddenInPicture(Takes.testStandIn((int) other.get(0)[3]))));
			t.shot(context, "mp_player_take");
			context.runOnClient(mc -> {
				Studio.remove(1);
				SettingsPanelScreen.testOpenTab("Replay");
			});
			context.waitTicks(5);
			// the server goes on meanwhile: a recorded block changes for real, the other player walks off, the sheep dies
			context.runOnClient(mc -> Timeline.scrub(0.3, false));
			server.runCommand("setblock -3 200 9 minecraft:diamond_block");
			server.runCommand("setblock 6 200 4 minecraft:emerald_block");
			server.runCommand("tp PMTest2 8.5 200 3.5");
			server.runCommand("kill @e[type=sheep]");
			context.waitTicks(40);
			String during = context.computeOnClient(mc -> "take's block " + mc.level.getBlockState(new BlockPos(-3, 200, 9)).getBlock()
					+ ", untouched spot " + mc.level.getBlockState(new BlockPos(6, 200, 4)).getBlock());
			t.note("mp: while shown: " + during + ", other player's stand-in " + at(ghost(context, (int) other.get(0)[3])) + ", sheep "
					+ at(ghost(context, (int) sheep.get(0)[3])));
			t.shot(context, "mp_meanwhile");
			context.runOnClient(mc -> {
				Timeline.head = 0;
				Timeline.play(false);
			});
			context.waitTicks(30);
			t.note("mp: plays: " + context.computeOnClient(mc -> Timeline.playing + " at " + Timeline.head));
			context.runOnClient(mc -> {
				if (Timeline.playing) {
					Timeline.stop(false);
				}
				com.itsthejimjam.photomode.McWorld.setScreen(null);
				FilterSession.exit();
			});
			context.waitTicks(20);
			t.note("mp: left: block " + context.computeOnClient(mc -> mc.level.getBlockState(new BlockPos(-3, 200, 9)).getBlock().toString())
					+ ", other player " + at(pos(context, "player", true)) + ", sheep " + at(pos(context, "sheep", false)) + ", still connected "
					+ context.computeOnClient(mc -> mc.getConnection() != null && mc.level != null) + ", rate "
					+ context.computeOnClient(mc -> mc.level.tickRateManager().tickrate() + " frozen " + mc.level.tickRateManager().isFrozen()));
			server.runCommand("tp @a[name=!PMTest2] 2.5 200 2.5 0 0");
			context.waitTicks(5);
			t.note("mp: you can be moved again: " + context.computeOnClient(mc -> mc.player.position().toString()));
			t.shot(context, "mp_left");
			server.runOnServer(sv -> sv.getPlayerList().remove(sv.getPlayerList().getPlayerByName("PMTest2")));
		}
	}

	static void busy(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t, int seconds) {
		if (context.computeOnClient(mc -> FilterSession.isActive())) {
			context.runOnClient(mc -> {
				com.itsthejimjam.photomode.McWorld.setScreen(null);
				FilterSession.exit();
			});
		}
		scene(server);
		context.waitTicks(20);
		String[] kinds = {"cow", "sheep", "pig", "chicken", "villager", "horse", "wolf", "zombie", "skeleton", "creeper"};
		for (int i = 0; i < 60; i++) {
			server.runCommand(String.format("summon minecraft:%s %d.5 200 %d.5 {equipment:{head:{id:\"minecraft:iron_helmet\",count:1}}}",
					kinds[i % kinds.length], -18 + i * 7 % 36, 4 + i * 5 % 24));
		}
		server.runCommand("effect give @e[type=!player] minecraft:resistance infinite 10 true");
		server.runOnServer(sv -> sv.tickRateManager().setTickRate(400.0f));
		context.runOnClient(mc -> {
			Takes.testAutosaves = 0;
			Takes.testTickMillis = 5;
			// else the game goes down to 10 frames a second after 10 minutes without a key (1.21.1 has no such limit)
			//? if >=1.21.2
			mc.options.inactivityFpsLimit().set(net.minecraft.client.InactivityFpsLimit.MINIMIZED);
		});
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.waitTicks(3);
		long t0 = System.nanoTime();
		int ticks = seconds * 20;
		java.util.Random r = new java.util.Random(7);
		long slowest = 0;
		for (int i = 0; i < ticks; i += 5) {
			// a build going up: a block every quarter second, some broken again
			int x = r.nextInt(30) - 15, y = 203 + i * 12 / ticks, z = r.nextInt(12) + 12;
			boolean dig = r.nextInt(6) == 0;
			server.runOnServer(sv -> {
				BlockPos p = new BlockPos(x, y, z);
				if (dig) {
					sv.overworld().destroyBlock(p, false);
				} else {
					sv.overworld().setBlockAndUpdate(p, Blocks.STONE_BRICKS.defaultBlockState());
				}
			});
			long a = System.nanoTime();
			context.waitTicks(5);
			slowest = Math.max(slowest, System.nanoTime() - a);
			if (i % (ticks / 4) == 0) {
				int at = i;
				t.note("long: " + at / 20 + " s in, " + (System.nanoTime() - t0) / 1000000000 + " s real, recorded "
						+ context.computeOnClient(mc -> Math.round(Takes.recordedSeconds()) + " s, memory in use "
								+ (Runtime.getRuntime().totalMemory() - Runtime.getRuntime().freeMemory()) / 1000000 + " MB"));
			}
		}
		double recorded = context.computeOnClient(mc -> Takes.recordedSeconds());
		List<double[]> last = new ArrayList<>();
		context.runOnClient(mc -> {
			for (Entity e : mc.level.entitiesForRendering()) {
				if (Takes.testTrack(e) >= 0) {
					last.add(new double[] {e.getX(), e.getY(), e.getZ(), Takes.testTrack(e)});
				}
			}
		});
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_J));
		context.runOnClient(mc -> Takes.testTickMillis = 0);
		long s0 = System.nanoTime();
		context.waitTicks(2);
		t.note(String.format(Locale.ROOT, "long: recorded %.0f s, slowest 5 ticks %d ms, saved on the way %s times, stop took %d ms", recorded, slowest / 1000000,
				context.<Integer, RuntimeException>computeOnClient(mc -> Takes.testAutosaves), (System.nanoTime() - s0) / 1000000));
		server.runOnServer(sv -> sv.tickRateManager().setTickRate(20.0f));
		context.waitTicks(60);
		context.runOnClient(mc -> Takes.testPickLast());
		t.note("long: " + context.computeOnClient(mc -> Takes.describe()));
		t.note("long: from its file: " + context.computeOnClient(mc -> {
			long a = System.nanoTime();
			String x = Takes.testReload();
			java.io.File[] f = new java.io.File(mc.gameDirectory, "photomode/takes").listFiles();
			long size = 0;
			if (f != null) {
				for (java.io.File q : f) {
					size = Math.max(size, q.length());
				}
			}
			return x + " in " + (System.nanoTime() - a) / 1000000 + " ms, biggest take file " + size / 1000 + " KB";
		}));
		context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
		context.waitTicks(10);
		context.runOnClient(mc -> {
			FilterSession.setApertureIndex(24);
			FreeCam.start();
			FreeCam.goTo(-16.5, 212.5, -9.0, -35.0f, 22.0f, 0.0f);
			SettingsPanelScreen.testOpenTab("Replay");
		});
		context.waitTicks(10);
		double end = context.computeOnClient(mc -> Timeline.take().seconds());
		for (double h : new double[] {end, 0, end / 2, end - 0.1}) {
			long[] ms = context.computeOnClient(mc -> {
				Timeline.scrub(h, false);
				long a = System.nanoTime();
				Takes.frame();
				long b = System.nanoTime();
				Takes.frame();
				return new long[] {(b - a) / 1000, (System.nanoTime() - b) / 1000};
			});
			t.note(String.format(Locale.ROOT, "long: to %.0f s: jump %.1f ms, settling %.1f ms", h, ms[0] / 1000.0, ms[1] / 1000.0));
			context.waitTicks(3);
			t.shot(context, String.format(Locale.ROOT, "long_%.0f", h));
		}
		context.runOnClient(mc -> {
			Timeline.scrub(end, false);
			Takes.frame();
		});
		double worst = 0;
		int none = 0;
		for (double[] a : last) {
			double[] b = ghost(context, (int) a[3]);
			if (b == null) {
				none++;
			} else {
				worst = Math.max(worst, Math.sqrt(Math.pow(a[0] - b[0], 2) + Math.pow(a[1] - b[1], 2) + Math.pow(a[2] - b[2], 2)));
			}
		}
		t.note(String.format(Locale.ROOT, "long: %d entities at the end: worst difference %.4f blocks, missing %d", last.size(), worst, none));
		server.runOnServer(sv -> sv.tickRateManager().setTickRate(100.0f));
		for (double len : new double[] {0, 60, 10}) {
			context.runOnClient(mc -> {
				Timeline.testSpeed(1, len);
				Timeline.head = 0;
				Timeline.play(false);
			});
			context.waitTicks(5);
			context.runOnClient(mc -> {
				Takes.testFrames = 0;
				Takes.testLongest = 0;
				Takes.testLast = System.nanoTime();
			});
			double[] a = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			context.waitTicks(200);
			double[] b = context.computeOnClient(mc -> new double[] {System.nanoTime() * 1e-9, Timeline.head});
			t.note(String.format(Locale.ROOT, "long: %s: %.1f timeline seconds a second (wanted %.1f), %s", len == 0 ? "1x" : "in " + len + " s",
					(b[1] - a[1]) / (b[0] - a[0]), context.<Double, RuntimeException>computeOnClient(mc -> Timeline.rate()), context.computeOnClient(
							mc -> Takes.testFrames + " frames, longest " + Takes.testLongest / 1000000 + " ms")));
			context.runOnClient(mc -> {
				if (Timeline.playing) {
					Timeline.stop(false);
				}
			});
		}
		server.runOnServer(sv -> sv.tickRateManager().setTickRate(20.0f));
	}
}
