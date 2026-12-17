package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.Mc;
import java.util.List;
import java.util.Locale;

import com.itsthejimjam.photomode.Effects;
import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Framing;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Lights;
import com.itsthejimjam.photomode.Poses;
import com.itsthejimjam.photomode.SaveStates;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;
import com.itsthejimjam.photomode.Ui;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestSingleplayerContext;
import net.minecraft.world.entity.EquipmentSlot;

import org.lwjgl.glfw.GLFW;

/** Poses, items, the backdrop, effects, saved scenes and camera placements, the FPS box and Show Depth. */
final class SceneSteps {
	private SceneSteps() {
	}

	private static void click(ClientGameTestContext context) {
		context.getInput().pressMouse(com.itsthejimjam.photomode.Input.gameButton(GLFW.GLFW_MOUSE_BUTTON_LEFT));
		context.waitTicks(3);
	}

	private static String cam(ClientGameTestContext context) {
		return context.computeOnClient(mc -> {
			var c = Mc.camera();
			return String.format(Locale.ROOT, "%.2f %.2f %.2f yaw %.1f pitch %.1f, lens %s, focus %.2f %.2f", com.itsthejimjam.photomode.McWorld.camPos(c).x,
					com.itsthejimjam.photomode.McWorld.camPos(c).y, com.itsthejimjam.photomode.McWorld.camPos(c).z, com.itsthejimjam.photomode.McWorld.camYaw(c), com.itsthejimjam.photomode.McWorld.camPitch(c), FilterSession.FOCAL_OPTIONS[FilterSession.focalIndex()],
					FilterSession.getFocusU(), FilterSession.getFocusV());
		});
	}

	static void run(ClientGameTestContext context, TestSingleplayerContext world, PhotomodeClientTest t) {
		world.getServer().runCommand("time set noon");
		context.runOnClient(mc -> {
			FilterSession.resetAll();
			Framing.setSizeIndex(0);
			Framing.setAspect("3:2");
			Studio.clear();
		});
		context.waitTicks(10);
		if (!context.computeOnClient(mc -> SettingsPanelScreen.isOpen())) {
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_TAB));
			context.waitTicks(5);
		}
		t.point(context, "Studio");
		click(context);

		// every shared pose on a copy of the player: one picture each, for a contact sheet
		// blur edges: the log close to the camera, sharp against a blurred background, then blurred against a
		// sharp one (its outline has to go soft)
		context.runOnClient(mc -> {
			FreeCam.goTo(1.1, 201.0, 2.6, 0.0f, 0.0f, 0.0f);
			int f = java.util.Arrays.asList(FilterSession.FOCAL_OPTIONS).indexOf("85mm");
			FilterSession.setFocalIndex(Math.max(f, 0));
			FilterSession.setApertureIndex(0);
			FilterSession.setFocus(0.2f, 0.5f);
		});
		context.waitTicks(15);
		t.shot(context, "dof1_subject_sharp");
		context.runOnClient(mc -> FilterSession.setFocus(0.8f, 0.5f));
		context.waitTicks(15);
		t.shot(context, "dof2_foreground_blurred");
		t.photo(context, "dof3_foreground_photo");
		context.runOnClient(mc -> FilterSession.setFocus(0.5f, 0.5f));

		// the player's own character posed (the one another mod's model can stand in for), a mob's joints, and an
		// effect added while time is frozen
		context.runOnClient(mc -> {
			FreeCam.goTo(0.5, 201.3, 4.0, 180.0f, 5.0f, 0.0f);
			FilterSession.setFocalIndex(5);
		});
		context.waitTicks(10);
		t.shot(context, "pl0_player");
		t.note("player: before a pose: " + context.computeOnClient(mc -> Studio.describe(0)));
		context.runOnClient(mc -> Studio.testPose(0, "Action: Victory"));
		context.waitTicks(10);
		t.shot(context, "pl1_player_pose");
		t.note("player: posed: " + context.computeOnClient(mc -> Studio.describe(0)));
		context.runOnClient(mc -> {
			Studio.addById("creeper");
			Studio.Actor c = Studio.get(1);
			c.x = 2.0;
			c.y = 200.0;
			c.z = 1.0;
			c.yaw = 180.0f;
			Studio.testJoint(1, "head", 0.0f, 40.0f, 0.0f);
		});
		context.waitTicks(10);
		t.shot(context, "pl2_creeper");
		t.note("mob: " + context.computeOnClient(mc -> Studio.describe(1)));
		// the creeper's body tipped forward 35 degrees: its head must go with it, its legs stay (seen from the side,
		// left of the player, clear of the menu)
		context.runOnClient(mc -> {
			Studio.Actor c = Studio.get(1);
			c.x = -2.2;
			c.z = 1.2;
			c.yaw = 90.0f;
			Studio.testJoint(1, "head", 0.0f, 0.0f, 0.0f);
			FreeCam.goTo(-1.6, 201.0, 4.6, 180.0f, 5.0f, 0.0f);
		});
		context.waitTicks(10);
		t.shot(context, "pl2a_creeper_side");
		context.runOnClient(mc -> Studio.testJoint(1, "body", 35.0f, 0.0f, 0.0f));
		context.waitTicks(10);
		t.shot(context, "pl2b_creeper_body");
		// Look at Camera on a creeper and a pig: two pictures 15 ticks apart must be the same (no shaking)
		context.runOnClient(mc -> {
			Studio.testJoint(1, "body", 0.0f, 0.0f, 0.0f);
			Studio.testJoint(1, "head", 0.0f, 0.0f, 0.0f);
			Studio.get(1).yaw = 140.0f;
			Studio.get(1).lookHead = true;
			Studio.addById("pig");
			Studio.Actor pig = Studio.get(2);
			pig.x = -3.0;
			pig.y = 200.0;
			pig.z = 2.6;
			pig.yaw = 230.0f;
			pig.lookHead = true;
		});
		context.waitTicks(40);
		t.shot(context, "pl2c_look_a");
		context.waitTicks(15);
		t.shot(context, "pl2c_look_b");
		t.note("curve: a point at 0, 0.2 gives " + context.computeOnClient(mc -> com.itsthejimjam.photomode.Editor.testCurveText()));
		// a drag of the pig by the mouse: 6 steps of 20 units up the screen, then 6 of 20 to the right
		String drag = context.computeOnClient(mc -> {
			com.itsthejimjam.photomode.View.update();
			Studio.Actor pig = Studio.get(2);
			float[] s0 = com.itsthejimjam.photomode.View.project(pig.x, pig.y + 0.4, pig.z);
			if (s0 == null) {
				return "pig not on screen";
			}
			double x0 = pig.x, z0 = pig.z;
			Studio.press(s0[0], s0[1]);
			float mx = s0[0], my = s0[1];
			StringBuilder out = new StringBuilder();
			for (int i = 0; i < 12; i++) {
				if (i < 6) {
					my -= 20.0f;
				} else {
					mx += 20.0f;
				}
				Studio.drag(mx, my, false, false);
				out.append(String.format(Locale.ROOT, " %.2f,%.2f", pig.x - x0, pig.z - z0));
			}
			Studio.release();
			float[] s1 = com.itsthejimjam.photomode.View.project(pig.x, pig.y + 0.4, pig.z);
			return "moved by" + out + "; pig on screen at " + (s1 == null ? "-" : Math.round(s1[0]) + "," + Math.round(s1[1]))
					+ ", mouse at " + Math.round(mx) + "," + Math.round(my);
		});
		t.note("drag: " + drag);
		context.runOnClient(mc -> {
			Studio.get(1).lookHead = false;
			Studio.remove(2);
		});
		context.runOnClient(mc -> FreeCam.setWorldFrozen(true));
		context.waitTicks(20);
		context.runOnClient(mc -> {
			FilterSession.setFocus(0.3f, 0.45f);
			Effects.add(0);
		});
		context.waitTicks(10);
		t.shot(context, "pl3_frozen_effect");
		t.note("frozen: " + context.computeOnClient(mc -> mc.particleEngine.countParticles()) + " particles with time frozen");
		context.runOnClient(mc -> {
			FreeCam.setWorldFrozen(false);
			Studio.clear();
		});
		context.waitTicks(10);
		context.runOnClient(mc -> {
			FreeCam.goTo(7.5, 201.25, 3.0, 0.0f, 3.0f, 0.0f);   // open floor, looking down the corridor
			FilterSession.setFocalIndex(5);
		});
		context.waitTicks(6);
		context.runOnClient(mc -> {
			Studio.addSelf();
			Studio.Actor a = Studio.get(1);
			a.x = 7.5;
			a.y = 200.0;
			a.z = 7.2;
			a.yaw = 180.0f;   // facing the camera
			Studio.setSection(0);
		});
		context.waitTicks(8);
		t.note("poses: lens " + context.computeOnClient(mc -> FilterSession.FOCAL_OPTIONS[FilterSession.focalIndex()]));
		float[] at = context.computeOnClient(mc -> Studio.screenPoint(1, -1));
		double k = context.computeOnClient(mc -> (double) Ui.toGui(1.0f) * mc.getWindow().getGuiScale());
		t.note("poses: the copy is at pixel " + (at == null ? "?" : Math.round(at[0] * k) + " " + Math.round(at[1] * k))
				+ ", " + context.computeOnClient(mc -> Studio.describe(1)));
		List<String> poses = context.computeOnClient(mc -> Poses.sharedNames());
		for (int i = 0; i < poses.size(); i++) {
			String label = poses.get(i);
			context.runOnClient(mc -> Studio.testPose(1, label));
			context.waitTicks(3);
			t.shot(context, String.format(Locale.ROOT, "pose_%02d", i));
		}
		t.note("poses: " + poses.size() + " shared poses drawn: " + poses);
		context.runOnClient(mc -> Studio.testPose(1, "Action: Point Ahead"));

		// items: a sword placed, then in the copy's right hand; a pumpkin on its head
		// (placed items are display entities: the game has them from 1.19.4, the Studio leaves the section out before)
		if (!com.itsthejimjam.photomode.McWorld.itemDisplays()) {
			t.note("items: CAN'T APPLY on this version (no display entities before 1.19.4)");
		} else {
			context.runOnClient(mc -> {
				Studio.addItem("minecraft:diamond_sword");
				Studio.setSection(0);
			});
			context.waitTicks(6);
			t.shot(context, "sc1_item_placed");
			context.runOnClient(mc -> {
				Studio.testHold(2, 1, EquipmentSlot.MAINHAND);
				Studio.addItem("minecraft:carved_pumpkin");
				Studio.testHold(3, 1, EquipmentSlot.HEAD);
				Studio.addItem("minecraft:lantern");
				Studio.setSection(0);
			});
			context.waitTicks(8);
			t.shot(context, "sc2_items_held");
			t.note("items: " + context.computeOnClient(mc -> Studio.describeScene()));
		}

		// backdrop: grey sweep behind the copy, then with a light on it
		context.runOnClient(mc -> Studio.testBackdrop(1, 3, 1));
		context.waitTicks(6);
		t.shot(context, "sc3_backdrop");
		context.runOnClient(mc -> {
			Studio.Actor a = Studio.get(1);
			Lights.addAt(a.x + 1.5, a.y + 2.2, a.z - 1.5, 0.0f, 0.0f).aimAt(a.x, a.y + 1.0, a.z);
		});
		context.waitTicks(6);
		t.shot(context, "sc4_backdrop_light");
		t.photo(context, "sc4_backdrop_photo");

		// effects: fire and smoke by the copy (time runs in the test world)
		context.runOnClient(mc -> {
			Effects.add(3);
			Effects.add(0);
		});
		context.waitTicks(60);
		t.shot(context, "sc5_effects");
		t.note("effects: " + context.computeOnClient(mc -> Studio.describeScene()));

		// save the scene and the camera placement, wreck both, load them back
		String sceneBefore = context.computeOnClient(mc -> Studio.describeScene());
		context.runOnClient(mc -> {
			FreeCam.goTo(com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).x + 1.0, com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).y + 0.8,
					com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).z - 1.0, com.itsthejimjam.photomode.McWorld.camYaw(Mc.camera()) + 12.0f, 8.0f, 4.0f);
			FilterSession.setFocalIndex(3);
			FilterSession.setFocus(0.4f, 0.55f);
		});
		context.waitTicks(6);
		String camBefore = cam(context);
		context.runOnClient(mc -> {
			SaveStates.saveScene();
			SaveStates.saveCamera();
		});
		context.waitTicks(3);
		t.shot(context, "sc6_saved");
		context.runOnClient(mc -> {
			Studio.clear();
			Lights.clear();
			FreeCam.goTo(com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).x - 3.0, com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).y + 2.0,
					com.itsthejimjam.photomode.McWorld.camPos(Mc.camera()).z, 90.0f, 30.0f, 0.0f);
			FilterSession.setFocalIndex(6);
			FilterSession.setFocus(0.5f, 0.5f);
		});
		context.waitTicks(6);
		t.note("save: after clearing: " + context.computeOnClient(mc -> Studio.describeScene()) + "; camera " + cam(context));
		t.point(context, "Save Scene");
		click(context);
		t.shot(context, "sc7_save_tab");
		// by the real mouse: Load Scene, Load Camera Placement
		boolean byMouse = t.point(context, "Load Scene");
		if (byMouse) {
			click(context);
		} else {
			context.runOnClient(mc -> SaveStates.loadScene());
		}
		if (t.point(context, "Load Camera Placement")) {
			click(context);
		} else {
			byMouse = false;
			context.runOnClient(mc -> SaveStates.loadCamera());
		}
		context.waitTicks(10);
		String sceneAfter = context.computeOnClient(mc -> Studio.describeScene());
		String camAfter = cam(context);
		t.note("save: loaded " + (byMouse ? "by the mouse" : "in code") + ": scene the same " + sceneBefore.equals(sceneAfter)
				+ " (" + sceneAfter + "); camera the same " + camBefore.equals(camAfter) + " (" + camAfter + ")");
		t.shot(context, "sc8_loaded");
		t.note("save: lists: scenes " + context.computeOnClient(mc -> SaveStates.sceneCount()) + ", camera placements "
				+ context.computeOnClient(mc -> SaveStates.cameraCount()));
		context.runOnClient(mc -> {
			SaveStates.deleteScene();
			SaveStates.deleteCamera();
		});
		t.note("save: after deleting: scenes " + context.computeOnClient(mc -> SaveStates.sceneCount())
				+ ", camera placements " + context.computeOnClient(mc -> SaveStates.cameraCount()));

		// focus follows a target; Show Depth
		context.runOnClient(mc -> {
			FilterSession.setFocus(0.5f, 0.5f);
			FilterSession.setFocusFollowsIndex(2);
		});
		context.waitTicks(4);
		t.note("focus: " + context.computeOnClient(mc -> FilterSession.focusFollowsLabel()));
		context.runOnClient(mc -> {
			FilterSession.setFocusFollowsIndex(0);
			FilterSession.showDepth = 1;
		});
		context.waitTicks(4);
		t.shot(context, "sc9_depth");
		context.runOnClient(mc -> FilterSession.showDepth = 2);
		context.waitTicks(4);
		t.shot(context, "sc10_focus");
		context.runOnClient(mc -> {
			FilterSession.showDepth = 0;
			Studio.clear();
			Lights.clear();
			FreeCam.stop();
		});
		context.waitTicks(5);
	}
}
