package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freeze Time with a shader pack: the pack's own clock (frameTimeCounter: waving leaves, water, clouds) stands
 * still. The frame counter is left running, so the pack's smoothing over frames keeps working.
 */
@Pseudo
@Mixin(targets = "net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer", remap = false)
public class ShaderClockMixin {
	@Inject(method = "beginFrame", at = @At("HEAD"), cancellable = true, remap = false, require = 0)
	private void photomode$holdClock(long frameStartTime, CallbackInfo ci) {
		if (FilterSession.isActive() && FreeCam.worldFrozen()) {
			ci.cancel();
		}
	}
}
