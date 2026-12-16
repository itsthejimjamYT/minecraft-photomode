package com.itsthejimjam.photomode.test.harness.impl;

/**
 * What the window mixin adds: while tests run the game sees a window of exactly the size the test asked for, whatever
 * the real window (hidden, off screen, a monitor of another size) is.
 */
public interface WindowHooks {
	int pm$realWidth();
	int pm$realHeight();
	int pm$realFramebufferWidth();
	int pm$realFramebufferHeight();
	void pm$resetSize();
	void pm$resize(int width, int height);
	/** Makes the game believe the window is focused (nothing is ever really focused). */
	void pm$focus();
}
