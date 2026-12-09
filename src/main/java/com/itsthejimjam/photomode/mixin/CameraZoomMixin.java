package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;

import net.minecraft.client.Camera;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Applies photo mode's zoom by shrinking the FOV the camera computes each frame.
 * {@code calculateFov} feeds both the projection matrix and {@code Camera.getFov()}, so
 * hooking its return keeps everything consistent.
 */
@Mixin(Camera.class)
public class CameraZoomMixin {

	@Inject(method = "calculateFov(F)F", at = @At("RETURN"), cancellable = true)
	private void photomode$zoomFov(float partialTicks, CallbackInfoReturnable<Float> cir) {
		if (FilterSession.isActive()) {
			cir.setReturnValue(FilterSession.applyZoomToFov(cir.getReturnValueF()));
		}
	}
}
