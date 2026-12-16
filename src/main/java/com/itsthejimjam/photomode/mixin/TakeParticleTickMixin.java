package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.particle.ParticleEngine;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay takes: particles that make particles do so again when played. */
@Mixin(ParticleEngine.class)
public abstract class TakeParticleTickMixin {
	@Inject(method = "tick", at = @At("HEAD"))
	private void photomode$in(CallbackInfo ci) {
		Takes.ambient(true);
	}

	@Inject(method = "tick", at = @At("RETURN"))
	private void photomode$out(CallbackInfo ci) {
		Takes.ambient(false);
	}

	//? if <1.21.2 {
	/*/^ before 1.21.2 the cracks of a block being mined are made here ^/
	@Inject(method = "crack", at = @At("HEAD"))
	private void photomode$breaking(net.minecraft.core.BlockPos pos, net.minecraft.core.Direction dir, CallbackInfo ci) {
		Takes.breakingEffect(pos, dir);
	}
	*///?}
}
