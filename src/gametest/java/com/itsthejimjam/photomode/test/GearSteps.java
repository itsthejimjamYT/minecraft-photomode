package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

import net.minecraft.world.entity.EquipmentSlot;

/** PM_GEAR=1 (James 2026-12-16): the Gear rows on a scene character's page. */
final class GearSteps {
	private GearSteps() {
	}

	private static void set(ClientGameTestContext context, int i, String... g) {
		context.runOnClient(mc -> {
			for (int k = 0; k < g.length; k += 2) {
				Studio.testGear(i, g[k], g[k + 1]);
			}
		});
		context.waitTicks(6);
	}

	private static String really(ClientGameTestContext context, TestServerContext server) {
		return context.computeOnClient(mc -> "client " + mc.player.getItemBySlot(EquipmentSlot.HEAD) + " / " + mc.player.getMainHandItem()) + ", server "
				+ server.computeOnServer(sv -> sv.getPlayerList().getPlayers().get(0).getItemBySlot(EquipmentSlot.HEAD) + " / "
						+ sv.getPlayerList().getPlayers().get(0).getMainHandItem());
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		for (String c : new String[] {"gamerule spawn_mobs false", "kill @e[type=!player]", "time set 1000",
				"fill -10 199 -10 10 199 20 minecraft:grass_block", "fill -10 200 -10 10 206 20 minecraft:air", "tp @a 0.5 200 4.5 180 0",
				"item replace entity @a armor.head with minecraft:leather_helmet", "item replace entity @a weapon.mainhand with minecraft:torch"}) {
			server.runCommand(c);
		}
		context.waitTicks(10);
		context.runOnClient(mc -> {
			FilterSession.setApertureIndex(24);
			FreeCam.start();
			FreeCam.goTo(0.5, 201.6, 0.5, 0.0f, 8.0f, 0.0f);
			SettingsPanelScreen.testOpenTab("Studio");
			Studio.addSelf();
			Studio.addById("zombie");
			Studio.addById("horse");
			Studio.addById("cow");
			Studio.addById("villager");
			double[][] at = {{0, 0, 0, 0}, {2.0, 0, 5.5, 180}, {3.4, 0, 5.5, 180}, {-2.2, 0, 6.5, 150}, {-4.2, 0, 6.5, 180}, {4.8, 0, 6.5, 180}};
			for (int i = 1; i < at.length; i++) {
				var a = Studio.get(i);
				a.x = at[i][0] + 0.5;
				a.y = 200;
				a.z = at[i][2];
				a.yaw = (float) at[i][3];
			}
		});
		context.waitTicks(10);
		for (int i = 0; i < 6; i++) {
			int k = i;
			t.note("gear: " + context.computeOnClient(mc -> Studio.testGear(k, null, null)));
		}
		t.shot(context, "gear_0_default");
		for (int who : new int[] {0, 1, 2}) {
			set(context, who, "head", "minecraft:diamond_helmet", "chest", "minecraft:golden_chestplate", "legs", "minecraft:iron_leggings",
					"feet", "minecraft:netherite_boots", "mainhand", "minecraft:diamond_sword", "offhand", "minecraft:shield");
		}
		// before 1.21.5 a horse's saddle is in its own inventory (no saddle slot to dress; 1.21.4 read); before 1.20.5 its
		// armor is the chest slot (no body slot; 1.20.4 / 1.20.6 read)
		//? if >=1.21.5 {
		set(context, 3, "body", "minecraft:diamond_horse_armor", "saddle", "minecraft:saddle");
		//?} else if >=1.20.5 {
		/*set(context, 3, "body", "minecraft:diamond_horse_armor");
		*///?} else
		/*set(context, 3, "chest", "minecraft:diamond_horse_armor");*/
		t.shot(context, "gear_1_on");
		t.note("gear: you really have " + really(context, server));
		context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Studio"));
		context.waitTicks(3);
		context.runOnClient(mc -> Studio.testPage(1));
		context.waitTicks(4);
		t.shot(context, "gear_2_page");
		// Search narrows the lists (the item that is on stays); a middle click puts a row back to Default (2026-12-17)
		// the search bar is in the open list (James 2026-12-18): every item in the hands; typing narrows the open list
		t.note("gear: " + context.computeOnClient(mc -> Studio.testSearch(null)));
		t.note("gear: all items in the game " + context.computeOnClient(mc -> Studio.testItemCount()));
		for (String q : new String[] {"", "sword", "zzqq"}) {
			context.runOnClient(mc -> SettingsPanelScreen.testOpenStudioList("RIGHT HAND", q));
			context.waitTicks(4);
			t.note("gear: RIGHT HAND list open, typed '" + q + "': shows " + context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount())
					+ " rows (2 pinned)");
			if (q.equals("sword")) {
				t.shot(context, "gear_2b_list_search");
			}
			if (q.isEmpty()) {
				t.shot(context, "gear_2a_list_open");
			}
		}
		// Backspace edits the typed text, Esc closes the list, a click on a row picks it
		context.runOnClient(mc -> {
			SettingsPanelScreen.testOpenStudioList("HEAD", "helmet");
		});
		context.waitTicks(4);
		t.note("gear: HEAD list typed 'helmet': shows " + context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount()));
		t.shot(context, "gear_2c_head_search");
		context.runOnClient(mc -> SettingsPanelScreen.testStudioListKey(false, true, false));
		context.waitTicks(2);
		t.note("gear: after Backspace: shows " + context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount()));
		context.runOnClient(mc -> SettingsPanelScreen.testStudioListKey(true, false, false));
		context.waitTicks(2);
		t.note("gear: after Esc: " + context.computeOnClient(mc -> SettingsPanelScreen.testStudioListCount()) + " (-1 = closed)");
		// Enter on a typed text picks the first match
		context.runOnClient(mc -> SettingsPanelScreen.testOpenStudioList("RIGHT HAND", "iron sword"));
		context.waitTicks(3);
		context.runOnClient(mc -> SettingsPanelScreen.testStudioListKey(false, false, true));
		context.waitTicks(4);
		t.note("gear: Enter on 'iron sword': " + context.computeOnClient(mc -> Studio.testGear(1, null, null)));
		t.note("gear: " + context.computeOnClient(mc -> Studio.testSearch("HEAD")));
		t.note("gear: after the middle click: " + context.computeOnClient(mc -> Studio.testGear(1, null, null)));
		t.note("gear: " + context.computeOnClient(mc -> Studio.testAddItems("")));
		t.note("gear: " + context.computeOnClient(mc -> Studio.testAddItems("diamond")));
		t.photo(context, "gear_photo");
		set(context, 0, "head", "", "chest", "minecraft:elytra", "mainhand", "");
		set(context, 1, "offhand", "", "mainhand", "minecraft:bow");
		t.shot(context, "gear_3_changed");
		set(context, 0, "head", "othermod:test_helmet", "mainhand", "othermod:test_sword", "offhand", "");
		t.shot(context, "gear_6_othermod");
		t.note("gear: another mod's: offered " + context.computeOnClient(mc -> Studio.testOffers(0, "head", "othermod:test_helmet")
				+ " " + Studio.testOffers(0, "mainhand", "othermod:test_sword") + " (helmet in hand " + Studio.testOffers(0, "mainhand",
						"othermod:test_helmet") + "); ") + context.computeOnClient(mc -> Studio.testGear(0, null, null)));
		t.note("gear: scene saved and read: " + context.computeOnClient(mc -> Studio.testRoundTrip()));
		context.waitTicks(8);
		t.shot(context, "gear_4_read");
		context.runOnClient(mc -> Studio.undo(false));
		context.waitTicks(4);
		context.runOnClient(mc -> Studio.clear());
		context.waitTicks(8);
		t.note("gear: after Clear Scene: " + context.computeOnClient(mc -> Studio.testGear(0, null, null)));
		t.shot(context, "gear_5_cleared");
		t.note("gear: you really have " + really(context, server));
	}
}
