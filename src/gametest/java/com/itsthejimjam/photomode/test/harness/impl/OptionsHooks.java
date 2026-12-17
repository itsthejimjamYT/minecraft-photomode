package com.itsthejimjam.photomode.test.harness.impl;

/** Added to the game's Options by OptionsMixin. */
public interface OptionsHooks {
	/** Every option back to its value right after the Options were made (before the game applied its graphics preset). */
	void pm$restoreDefaults();
}
