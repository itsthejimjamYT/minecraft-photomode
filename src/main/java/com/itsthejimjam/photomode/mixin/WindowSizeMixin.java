package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.PhotoCapture;
import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * During a capture frame, report the chosen output resolution as the window size. The
 * game then resizes its main framebuffer and sets up the projection to match, so the
 * scene renders at full resolution regardless of the real window. {@code getScreenWidth}
 * / {@code getScreenHeight} stay truthful, so the capture can tell when the real OS
 * window has actually caught up.
 */
@Mixin(Window.class)
public class WindowSizeMixin {

	@Inject(method = "getWidth", at = @At("HEAD"), cancellable = true)
	private void photomode$captureWidth(CallbackInfoReturnable<Integer> cir) {
		if (PhotoCapture.wantsBigFrame()) {
			cir.setReturnValue(PhotoCapture.overrideWidth());
		}
	}

	@Inject(method = "getHeight", at = @At("HEAD"), cancellable = true)
	private void photomode$captureHeight(CallbackInfoReturnable<Integer> cir) {
		if (PhotoCapture.wantsBigFrame()) {
			cir.setReturnValue(PhotoCapture.overrideHeight());
		}
	}
}
