package com.itsthejimjam.photomode.test.harness.impl;

import java.util.ArrayList;
import java.util.List;

import com.itsthejimjam.photomode.test.harness.FabricClientGameTest;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.TitleScreen;

/**
 * Starts the tests on their own thread. The classes come from the system property {@code pm.harness.tests}
 * (comma separated, default the mod's own test).
 */
public final class Runner {
	public static final String TESTS_PROPERTY = "pm.harness.tests";
	public static final String DEFAULT_TEST = "com.itsthejimjam.photomode.test.PhotomodeClientTest";

	private Runner() {
	}

	public static void start() {
		((WindowHooks) (Object) Minecraft.getInstance().getWindow()).pm$focus();
		List<FabricClientGameTest> tests = new ArrayList<>();
		for (String name : System.getProperty(TESTS_PROPERTY, DEFAULT_TEST).split(",")) {
			try {
				tests.add((FabricClientGameTest) Class.forName(name.trim()).getDeclaredConstructor().newInstance());
			} catch (ReflectiveOperationException e) {
				throw new RuntimeException("test class " + name, e);
			}
		}
		Lockstep.startTestThread(() -> {
			ClientContextImpl context = new ClientContextImpl();
			for (FabricClientGameTest test : tests) {
				context.restoreDefaultGameOptions();
				test.runTest(context);
				finish(context, test);
			}
		});
	}

	private static void finish(ClientContextImpl context, FabricClientGameTest test) {
		context.input().clearKeysDown();
		context.runOnClient(mc -> ((WindowHooks) (Object) mc.getWindow()).pm$resetSize());
		context.getInput().setCursorPos(Mcx_screenWidth(context) * 0.5, Mcx_screenHeight(context) * 0.5);
		if (Lockstep.serverRunning) {
			throw new AssertionError("Client test " + test.getClass().getName() + " finished while a server is still running");
		}
		context.runOnClient(mc -> {
			if (Mcx.inWorld(mc)) {
				throw new AssertionError("Client test " + test.getClass().getName() + " finished while still connected to a server");
			}
			if (!(Mcx.screen(mc) instanceof TitleScreen)) {
				throw new AssertionError("Client test " + test.getClass().getName() + " did not finish on the title screen");
			}
		});
	}

	private static int Mcx_screenWidth(ClientContextImpl c) {
		return c.computeOnClient(Mcx::screenWidth);
	}

	private static int Mcx_screenHeight(ClientContextImpl c) {
		return c.computeOnClient(Mcx::screenHeight);
	}
}
