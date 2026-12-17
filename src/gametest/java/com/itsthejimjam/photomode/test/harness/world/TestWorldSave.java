package com.itsthejimjam.photomode.test.harness.world;

import java.nio.file.Path;

import com.itsthejimjam.photomode.test.harness.context.TestSingleplayerContext;

public interface TestWorldSave {
	Path getSaveDirectory();
	TestSingleplayerContext open();
}
