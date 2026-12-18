package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

/**
 * PM_POSE=1 (James 2026-12-18): worn and held things follow joint edits and poses. A copy of yourself, a zombie, a
 * skeleton and an armor stand in full armor with a sword and a shield; elbows bent, then Sit, then knees and the
 * torso, then an elytra and a mob head. Pictures from the front and from the side.
 */
final class PoseSteps {
	private PoseSteps() {
	}

	/** Character 0 is you (the list starts with you); 1..4 are added here. */
	private static final int FIRST = 1, LAST = 4;

	private static void both(ClientGameTestContext context, PhotomodeClientTest t, String name) {
		context.runOnClient(mc -> FreeCam.goTo(0.5, 201.1, 1.2, 0.0f, 5.0f, 0.0f));
		context.waitTicks(4);
		t.photo(context, name + "_front");
		context.runOnClient(mc -> FreeCam.goTo(3.8, 201.1, 1.7, 45.0f, 5.0f, 0.0f));
		context.waitTicks(4);
		t.photo(context, name + "_side");
		context.runOnClient(mc -> FreeCam.goTo(0.5, 201.1, 7.8, 180.0f, 5.0f, 0.0f));
		context.waitTicks(4);
		t.photo(context, name + "_back");
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		for (String c : new String[] {"gamerule spawn_mobs false", "kill @e[type=!player]", "time set 1000",
				"fill -10 199 -10 10 199 20 minecraft:grass_block", "fill -10 200 -10 10 206 20 minecraft:air", "tp @a 0.5 200 -6 0 0"}) {
			server.runCommand(c);
		}
		context.waitTicks(10);
		context.runOnClient(mc -> {
			FilterSession.setApertureIndex(24);
			FilterSession.setFocalIndex(4);   // 24 mm
			FreeCam.start();
			SettingsPanelScreen.testOpenTab("Studio");
			Studio.addSelf();
			Studio.addById("zombie");
			Studio.addById("skeleton");
			Studio.addById("armor_stand");
			for (int i = FIRST; i <= LAST; i++) {
				var a = Studio.get(i);
				a.x = 0.5 + (i - 2.5) * 1.2;
				a.y = 200;
				a.z = 4.5;
				a.yaw = 180.0f;
			}
		});
		context.waitTicks(10);
		for (int who = FIRST; who <= LAST; who++) {
			int k = who;
			context.runOnClient(mc -> {
				for (String[] g : new String[][] {{"head", "minecraft:diamond_helmet"}, {"chest", "minecraft:golden_chestplate"},
						{"legs", "minecraft:iron_leggings"}, {"feet", "minecraft:netherite_boots"}, {"mainhand", "minecraft:iron_sword"},
						{"offhand", "minecraft:shield"}}) {
					Studio.testGear(k, g[0], g[1]);
				}
			});
		}
		context.waitTicks(10);
		for (int i = FIRST; i <= LAST; i++) {
			int k = i;
			t.note("pose: " + context.computeOnClient(mc -> Studio.testGear(k, null, null)));
		}
		both(context, t, "pose_0_gear");
		// elbows: Rotate X -70 on both (James's screenshot: Right Elbow, Rotate X -70)
		context.runOnClient(mc -> {
			for (int i = FIRST; i <= LAST; i++) {
				Studio.testJoint(i, "right_arm_lower", -70, 0, 0);
				Studio.testJoint(i, "left_arm_lower", -70, 0, 0);
			}
		});
		context.waitTicks(4);
		t.note("pose: elbows " + context.computeOnClient(mc -> {
			StringBuilder b = new StringBuilder();
			for (int i = FIRST; i <= LAST; i++) {
				b.append(Studio.jointIndex(i, "right_arm_lower")).append('/').append(Studio.jointIndex(i, "left_arm_lower")).append(' ');
			}
			return b.toString();
		}));
		both(context, t, "pose_1_elbows");
		// shoulders on top of the elbows
		context.runOnClient(mc -> {
			for (int i = FIRST; i <= LAST; i++) {
				Studio.testJoint(i, "right_arm", -40, 0, 20);
			}
		});
		both(context, t, "pose_2_shoulder");
		// the game's Sit pose (Pose Bank)
		for (int i = FIRST; i <= LAST; i++) {
			int k = i;
			t.note("pose: sit " + context.computeOnClient(mc -> Studio.testBankPose(k, "Sit", "Player")));
		}
		context.waitTicks(4);
		both(context, t, "pose_3_sit");
		// knees and the torso
		context.runOnClient(mc -> {
			for (int i = FIRST; i <= LAST; i++) {
				Studio.testJoint(i, "right_leg_lower", 70, 0, 0);
				Studio.testJoint(i, "left_leg_lower", 40, 0, 0);
				Studio.testJoint(i, "torso", 25, 30, 0);
				Studio.testJoint(i, "head", 0, -30, 0);
			}
		});
		both(context, t, "pose_4_knees_torso");
		// an elytra and a mob head instead of the chestplate and the helmet
		context.runOnClient(mc -> {
			for (int i = FIRST; i <= LAST; i++) {
				Studio.testGear(i, "chest", "minecraft:elytra");
				Studio.testGear(i, "head", "minecraft:creeper_head");
			}
		});
		context.waitTicks(6);
		both(context, t, "pose_5_elytra_head");
		context.runOnClient(mc -> Studio.clear());
		context.waitTicks(4);
	}
}
