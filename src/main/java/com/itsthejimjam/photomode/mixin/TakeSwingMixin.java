package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

/**
 * Gameplay takes: a stand-in's arm is asked for at the take's own moment, whoever asks. Entity Model Features asks with
 * the game's fraction of a tick, and the Fresh Animations player only swings where that gives exactly the body turn
 * the game's model has (James 2026-12-16: no arm movement when breaking and placing blocks in a take).
 */
@Mixin(LivingEntity.class)
public abstract class TakeSwingMixin {
	//? if <26.3 {
	@ModifyVariable(method = "getAttackAnim", at = @At("HEAD"), argsOnly = true)
	//?} else
	/*@ModifyVariable(method = "getSwingAnimation", at = @At("HEAD"), argsOnly = true)*/
	private float photomode$part(float partialTicks) {
		return Takes.partial((Entity) (Object) this, partialTicks);
	}
}
