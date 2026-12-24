package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Timeline;
import com.llamalad7.mixinextras.injector.ModifyReturnValue;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The Replay timeline above 1x: this client ticks as fast too (the game itself never goes over 20 a second here). */
@Mixin(Minecraft.class)
public abstract class FastTickMixin {
	@ModifyReturnValue(method = "getTickTargetMillis", at = @At("RETURN"))
	private float photomode$fast(float ms) {
		if (com.itsthejimjam.photomode.Takes.testTickMillis > 0) {
			return com.itsthejimjam.photomode.Takes.testTickMillis;
		}
		// (on a server only a take: its world can't be sped up, and this client's own player would run too fast)
		return Timeline.playing && Timeline.rate() > 1.0 && Timeline.mayRush() ? (float) (50.0 / Timeline.rate()) : ms;
	}
}
