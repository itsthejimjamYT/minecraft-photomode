//? if <1.21.2 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.core.particles.ParticleOptions;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Gameplay takes, before 1.21.2: every particle of the level comes through here (from 1.21.2 on: ClientLevel's
 *  doAddParticle, see TakeLevelMixin). ^/
@Mixin(LevelRenderer.class)
public abstract class TakeParticleAddMixin {
	@Inject(method = "addParticle(Lnet/minecraft/core/particles/ParticleOptions;ZZDDDDDD)V", at = @At("HEAD"), cancellable = true)
	private void photomode$particle(ParticleOptions p, boolean overrideLimiter, boolean always, double x, double y, double z,
			double xd, double yd, double zd, CallbackInfo ci) {
		if (Takes.particle(p, overrideLimiter, always, x, y, z, xd, yd, zd)) {
			ci.cancel();
		}
	}
}
*///?}
