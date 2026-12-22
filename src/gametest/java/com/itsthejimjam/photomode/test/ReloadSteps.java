package com.itsthejimjam.photomode.test;

import java.util.concurrent.CompletableFuture;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Lights;
import com.itsthejimjam.photomode.Mc;
import com.itsthejimjam.photomode.SettingsPanelScreen;
import com.itsthejimjam.photomode.Studio;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
//? if >=26.2 {
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerConnection;
//?} else
/*import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerConnection;*/
import net.fabricmc.fabric.api.client.gametest.v1.context.TestDedicatedServerContext;

import org.lwjgl.glfw.GLFW;

/**
 * James 2026-12-22: changing resource packs in photo mode crashed the game (PM_RELOAD=1), leaving a server in photo mode
 * too (PM_LEAVE=1). A server's own pack is dropped on leaving, which reloads the resources at the title screen.
 */
final class ReloadSteps {
	private ReloadSteps() {
	}

	private static volatile CompletableFuture<Void> reload;

	/** What choosing other resource packs (or losing a server's) does. */
	private static void reload(ClientGameTestContext context, PhotomodeClientTest t, String what) {
		context.runOnClient(mc -> reload = mc.reloadResourcePacks());
		int n = 0;
		while (!reload.isDone() && n++ < 1200) {
			context.waitTick();
		}
		context.waitTicks(40);   // the loading picture fades out
		t.note("reload: " + what + ": done " + reload.isDone());
	}

	/** Everything that keeps something on the graphics card: blur, a light, a character, the menu. */
	private static void open(ClientGameTestContext context) {
		if (!context.computeOnClient(mc -> FilterSession.isActive())) {
			context.getInput().pressKey(com.itsthejimjam.photomode.Input.game(GLFW.GLFW_KEY_P));
			context.waitTicks(5);
		}
		context.runOnClient(mc -> {
			FilterSession.setApertureIndex(0);
			Lights.add();
			SettingsPanelScreen.testOpenTab("Studio");
			Studio.addById("zombie");
		});
		context.waitTicks(20);
	}

	/** PM_RELOAD=1 (in the main test's world). */
	static void packs(ClientGameTestContext context, PhotomodeClientTest t) {
		open(context);
		t.shot(context, "reload_0_before");
		for (int i = 1; i <= 2; i++) {
			reload(context, t, "packs changed in photo mode, " + i);
			t.shot(context, "reload_" + i + "_after");
			context.runOnClient(mc -> com.itsthejimjam.photomode.McWorld.setScreen(null));
			context.waitTicks(3);
			t.photo(context, "reload_" + i + "_photo");
			context.runOnClient(mc -> SettingsPanelScreen.testOpenTab("Studio"));
			context.waitTicks(3);
		}
		t.note("reload: photo mode still on " + context.computeOnClient(mc -> FilterSession.isActive()));
		t.note("reload: ALL RELOADS PASS");
	}

	private static void inServer(ClientGameTestContext context, TestDedicatedServerContext server, Runnable run) {
		//? if >=26.2 {
		try (TestDedicatedServerConnection c = server.connect()) {
			c.waitForChunksRender();
		//?} else if >=1.21.2 {
		/*try (TestServerConnection c = server.connect()) {
			c.getClientLevel().waitForChunksRender();
		*///?} else {
		/*try (TestServerConnection c = server.connect()) {
			c.waitForChunksRender();
		*///?}
			context.waitTicks(20);
			run.run();
		}
	}

	/** PM_LEAVE=1. */
	static void leave(ClientGameTestContext context, PhotomodeClientTest t) {
		boolean bad = false;
		try (TestDedicatedServerContext server = context.worldBuilder().createServer(LongSteps.localServer())) {
			// Forge / NeoForge: the server in this same process breaks the loader's own config sync on a second join
			//? if fabric {
			int joins = 2;
			//?} else
			/*int joins = 1;*/
			for (int i = 1; i <= joins; i++) {
				int k = i;
				inServer(context, server, () -> {
					open(context);
					t.shot(context, "leave_" + k + "_on_server");
				});
				context.waitTicks(5);   // photo mode closes at the next tick; Fabric's own runner comes back before it
				boolean on = context.computeOnClient(mc -> FilterSession.isActive() || FreeCam.floating());
				bad |= on;
				t.note("leave: " + i + ": left the server in photo mode; still on at the title screen " + on + (on ? " WRONG" : ""));
				reload(context, t, "the server's pack dropped, " + i);
				t.shot(context, "leave_" + i + "_title");
			}
		}
		// photo mode again after all that, in a single-player world
		try (var world = context.worldBuilder().create()) {
			context.waitTicks(40);
			open(context);
			t.shot(context, "leave_3_single_player");
			boolean on = context.computeOnClient(mc -> FilterSession.isActive());
			bad |= !on;
			t.note("leave: photo mode in a world after it " + on + (on ? "" : " WRONG"));
		}
		context.waitTicks(5);
		boolean on = context.computeOnClient(mc -> FilterSession.isActive());
		bad |= on;
		t.note("leave: left the world in photo mode; still on " + on + (on ? " WRONG" : ""));
		t.note("leave: " + (bad ? "FAILED" : "ALL LEAVES PASS"));
	}
}
