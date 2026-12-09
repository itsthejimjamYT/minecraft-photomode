package com.itsthejimjam.photomode.test.mixin;

import com.mojang.blaze3d.platform.Window;

import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test runs must never take the foreground: the game window is created without focus
 * and far off-screen (it still renders: the game draws into its own targets).
 */
@Mixin(Window.class)
public class BackgroundWindowMixin {

	@Inject(
			method = "createGlfwWindow",
			at = @At(
					value = "INVOKE",
					target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
	private static void photomodeTest$background(CallbackInfoReturnable<Long> cir) {
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_POSITION_X, -20000);
		GLFW.glfwWindowHint(GLFW.GLFW_POSITION_Y, -20000);
	}
}
