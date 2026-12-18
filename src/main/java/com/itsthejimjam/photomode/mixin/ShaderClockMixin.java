package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.Timeline;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Pseudo;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Freeze Time with a shader pack: the pack's own clock (frameTimeCounter: waving leaves, water, clouds) stands
 * still. Iris's timer still runs its frame (the time between frames, frameTime, stays real, so the pack's own
 * smoothing over frames and its exposure keep working); only the counter it adds that time to is put back.
 * (The first version skipped the whole frame: the next frame after unfreezing then added all the frozen time at once.)
 */
@Pseudo
// Iris / Oculus up to 1.6 (game 1.18.2, 1.19.2) keep the same class with the same fields under net.coderbot
@Mixin(targets = {"net.irisshaders.iris.uniforms.SystemTimeUniforms$Timer",
		"net.coderbot.iris.uniforms.SystemTimeUniforms$Timer"}, remap = false)
public class ShaderClockMixin {
	@Shadow(remap = false)
	private float frameTimeCounter;

	@Unique
	private float photomode$held = Float.NaN;
	@Unique
	private float photomode$before;

	@Inject(method = "beginFrame", at = @At("HEAD"), remap = false, require = 0)
	private void photomode$noteClock(long frameStartTime, CallbackInfo ci) {
		photomode$before = frameTimeCounter;
		photomode$held = FilterSession.isActive() && FreeCam.worldFrozen() ? frameTimeCounter : Float.NaN;
	}

	@Inject(method = "beginFrame", at = @At("RETURN"), remap = false, require = 0)
	private void photomode$holdClock(long frameStartTime, CallbackInfo ci) {
		if (!Float.isNaN(photomode$held)) {
			frameTimeCounter = photomode$held;
		} else if (Timeline.playing && Timeline.rate() != 1.0 && frameTimeCounter >= photomode$before) {
			// the Replay timeline's speed: the pack's clouds and water too (it starts over at an hour, as Iris does)
			frameTimeCounter = (float) ((photomode$before + (frameTimeCounter - photomode$before) * Timeline.rate()) % 3600.0);
		}
	}
}
