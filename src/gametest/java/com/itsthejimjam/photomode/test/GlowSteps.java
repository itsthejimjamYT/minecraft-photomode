package com.itsthejimjam.photomode.test;

import com.itsthejimjam.photomode.FilterSession;

import net.fabricmc.fabric.api.client.gametest.v1.context.ClientGameTestContext;
import net.fabricmc.fabric.api.client.gametest.v1.context.TestServerContext;

/** PM_GLOW=1: a mob with the game's own Glowing outline, photo mode closed: the mod changes the outline pipeline always. */
final class GlowSteps {
	private GlowSteps() {
	}

	static void run(ClientGameTestContext context, TestServerContext server, PhotomodeClientTest t) {
		context.runOnClient(mc -> {
			if (FilterSession.isActive()) {
				FilterSession.exit();
			}
		});
		context.waitTicks(20);
		t.note("glow: photo mode open: " + context.computeOnClient(mc -> FilterSession.isActive()));
		t.shot(context, "glow_0_before");
		server.runCommand("execute at @p run summon minecraft:husk ^ ^ ^4 {Glowing:1b,NoAI:1b}");
		t.note("glow: glowing mob placed");
		context.waitTicks(60);
		t.shot(context, "glow_1_glowing");
		t.note("glow: STILL RUNNING");
	}
}
