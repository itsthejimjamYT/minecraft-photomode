package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.level.block.state.BlockState;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Gameplay takes: what happens in this client's world is noted while recording; while a take is shown the live entities
 * stand still and the stand-ins are moved by the take alone.
 */
@Mixin(ClientLevel.class)
public abstract class TakeLevelMixin {
	@Inject(method = "tickNonPassenger", at = @At("HEAD"), cancellable = true)
	private void photomode$takeTick(Entity entity, CallbackInfo ci) {
		if (Takes.hides(entity) || Takes.standIn(entity)) {
			ci.cancel();
		}
	}

	//? if >=1.19 {
	@Inject(method = "setServerVerifiedBlockState", at = @At("HEAD"), cancellable = true)
	private void photomode$liveBlock(BlockPos pos, BlockState state, int flags, CallbackInfo ci) {
	//?} else {
	/*// before 1.19 the server's block changes come in here
	@Inject(method = "setKnownState", at = @At("HEAD"), cancellable = true)
	private void photomode$liveBlock(BlockPos pos, BlockState state, CallbackInfo ci) {
	*///?}
		if (Takes.liveBlock((ClientLevel) (Object) this, pos, state)) {
			ci.cancel();
		}
	}

	//? if >=1.21.9 {
	@Inject(method = "doAddParticle", at = @At("HEAD"), cancellable = true)
	private void photomode$particle(ParticleOptions p, boolean overrideLimiter, boolean always, double x, double y, double z,
			double xd, double yd, double zd, CallbackInfo ci) {
		if (Takes.particle(p, overrideLimiter, always, x, y, z, xd, yd, zd)) {
			ci.cancel();
		}
	}
	//?}

	//? if >=1.19 {
	@Inject(method = "playSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZJ)V", at = @At("HEAD"),
			cancellable = true)
	private void photomode$sound(double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch,
			boolean distanceDelay, long seed, CallbackInfo ci) {
	//?} else {
	/*// before 1.19 every sound at a place comes through here (no seed)
	@Inject(method = "playLocalSound(DDDLnet/minecraft/sounds/SoundEvent;Lnet/minecraft/sounds/SoundSource;FFZ)V", at = @At("HEAD"),
			cancellable = true)
	private void photomode$sound(double x, double y, double z, SoundEvent sound, SoundSource source, float volume, float pitch,
			boolean distanceDelay, CallbackInfo ci) {
	*///?}
		if (Takes.sound(x, y, z, sound, source, volume, pitch)) {
			ci.cancel();
		}
	}

	@Inject(method = "addDestroyBlockEffect", at = @At("HEAD"))
	private void photomode$broken(BlockPos pos, BlockState state, CallbackInfo ci) {
		Takes.destroyEffect(pos, state);
	}

	//? if >=1.21.9 {
	// Named with the descriptor: NeoForge and Forge add overloads. NeoForge's game calls its (pos, direction, hit)
	// one, which the two-argument one only forwards to; Forge's calls (pos, hit), which ends in the two-argument one.
	//? if <26.3 && neoforge {
	/*@Inject(method = "addBreakingBlockEffect(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;Lnet/minecraft/world/phys/HitResult;)V", at = @At("HEAD"))
	private void photomode$breaking(BlockPos pos, Direction dir, net.minecraft.world.phys.HitResult hit, CallbackInfo ci) {
	*///?} else if <26.3 {
	@Inject(method = "addBreakingBlockEffect(Lnet/minecraft/core/BlockPos;Lnet/minecraft/core/Direction;)V", at = @At("HEAD"))
	private void photomode$breaking(BlockPos pos, Direction dir, CallbackInfo ci) {
	//?} else
	/*@Inject(method = "addBreakingBlockEffects", at = @At("HEAD"))
	private void photomode$breaking(BlockPos pos, Direction dir, boolean sound, CallbackInfo ci) {*/
		Takes.breakingEffect(pos, dir);
	}
	//?}

	@Inject(method = "destroyBlockProgress", at = @At("HEAD"))
	private void photomode$crack(int id, BlockPos pos, int progress, CallbackInfo ci) {
		Takes.crack(id, pos, progress);
	}

	@Inject(method = "setSkyFlashTime", at = @At("HEAD"))
	private void photomode$flash(int ticks, CallbackInfo ci) {
		Takes.flash(ticks);
	}

	@Inject(method = "animateTick", at = @At("HEAD"))
	private void photomode$ambienceIn(int x, int y, int z, CallbackInfo ci) {
		Takes.ambient(true);
	}

	@Inject(method = "animateTick", at = @At("RETURN"))
	private void photomode$ambienceOut(int x, int y, int z, CallbackInfo ci) {
		Takes.ambient(false);
	}
}
