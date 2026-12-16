package com.itsthejimjam.photomode.test.mixin;

import com.mojang.blaze3d.platform.Window;

//? if <26.3
import org.lwjgl.glfw.GLFW;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Test runs must never take the foreground: the game window is created without focus
 * and far off-screen (it still renders: the game draws into its own targets).
 */
//? if >=26.3 {
/*@Mixin(targets = {"com.mojang.renderpearl.backend.opengl.GlBackend", "com.mojang.renderpearl.backend.vulkan.VulkanBackend"})
*///?} else
@Mixin(Window.class)
public class BackgroundWindowMixin {

	//? if >=26.3 {
	/*// 26.3 makes its window with SDL, visible at once: here it is made hidden (SDL_WINDOW_HIDDEN) and never shown
	@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "createWindow", at = @At(value = "INVOKE",
			target = "Lorg/lwjgl/sdl/SDLVideo;SDL_CreateWindow(Ljava/lang/CharSequence;IIJ)J"))
	private long photomodeTest$background(CharSequence title, int w, int h, long flags,
			com.llamalad7.mixinextras.injector.wrapoperation.Operation<Long> original) {
		return original.call(title, w, h, flags | org.lwjgl.sdl.SDLVideo.SDL_WINDOW_HIDDEN);
	}
	*///?} else if >=26.1 {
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
	//?} else {
	/*@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "<init>", at = @At(value = "INVOKE",
			target = "Lorg/lwjgl/glfw/GLFW;glfwCreateWindow(IILjava/lang/CharSequence;JJ)J"))
	private long photomodeTest$background(int w, int h, CharSequence title, long monitor, long share,
			com.llamalad7.mixinextras.injector.wrapoperation.Operation<Long> original) {
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUSED, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_FOCUS_ON_SHOW, GLFW.GLFW_FALSE);
		GLFW.glfwWindowHint(GLFW.GLFW_POSITION_X, -20000);
		GLFW.glfwWindowHint(GLFW.GLFW_POSITION_Y, -20000);
		return original.call(w, h, title, monitor, share);
	}
	*///?}
}
