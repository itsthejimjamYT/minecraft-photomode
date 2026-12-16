package com.itsthejimjam.photomode.test.mixin;

import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;

/** Since 26.4 the game makes its window hidden and shows it later: never in a test run (see BackgroundWindowMixin). */
@Mixin(Window.class)
public class HiddenWindowMixin {
	//? if >=26.4 {
	/*@com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation(method = "*", at = @org.spongepowered.asm.mixin.injection.At(value = "INVOKE",
			target = "Lorg/lwjgl/sdl/SDLVideo;SDL_ShowWindow(J)Z"))
	private boolean photomodeTest$stayHidden(long window, com.llamalad7.mixinextras.injector.wrapoperation.Operation<Boolean> original) {
		return true;
	}
	*///?}
}
