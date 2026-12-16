package com.itsthejimjam.photomode.test.harness.world;

import java.util.Properties;
import java.util.function.Consumer;

import com.itsthejimjam.photomode.test.harness.context.TestDedicatedServerContext;
import com.itsthejimjam.photomode.test.harness.context.TestSingleplayerContext;

import net.minecraft.client.gui.screens.worldselection.WorldCreationUiState;

public interface TestWorldBuilder {
	/** Flat world, seed 1, no structures, no time / weather / mob spawning (default on). */
	TestWorldBuilder setUseConsistentSettings(boolean useConsistentSettings);
	TestWorldBuilder adjustSettings(Consumer<WorldCreationUiState> settingsAdjuster);
	TestSingleplayerContext create();

	default TestDedicatedServerContext createServer() {
		return createServer(new Properties());
	}

	TestDedicatedServerContext createServer(Properties serverProperties);
}
