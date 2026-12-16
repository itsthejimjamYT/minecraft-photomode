package com.itsthejimjam.photomode.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.particles.ParticleOptions;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Gameplay takes: a recorded particle shown again exactly as the game asked for it. */
@Mixin(ClientLevel.class)
public interface LevelParticleInvoker {
	@Invoker("doAddParticle")
	void photomode$addParticle(ParticleOptions p, boolean overrideLimiter, boolean always, double x, double y, double z, double xd,
			double yd, double zd);
}
