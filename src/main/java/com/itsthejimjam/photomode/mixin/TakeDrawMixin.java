package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.ModifyVariable;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

import com.llamalad7.mixinextras.sugar.Local;

/** Gameplay takes: a stand-in is drawn at the take's own moment between two ticks. */
@Mixin(EntityRenderDispatcher.class)
public abstract class TakeDrawMixin {
	@Inject(method = "extractEntity", at = @At("HEAD"))
	private void photomode$gearIn(Entity entity, float part, CallbackInfoReturnable<?> cir) {
		com.itsthejimjam.photomode.Studio.reading(entity, true);
	}

	@Inject(method = "extractEntity", at = @At("RETURN"))
	private void photomode$gearOut(Entity entity, float part, CallbackInfoReturnable<?> cir) {
		com.itsthejimjam.photomode.Studio.reading(entity, false);
		if (com.itsthejimjam.photomode.Studio.hideTags()
				&& cir.getReturnValue() instanceof net.minecraft.client.renderer.entity.state.EntityRenderState s) {
			s.nameTag = null;
			//? if >=26.1 {
			s.scoreText = null;
			//?} else
			/*if (s instanceof net.minecraft.client.renderer.entity.state.AvatarRenderState a) {
				a.scoreText = null;
			}*/
		}
	}

	@ModifyVariable(method = "extractEntity", at = @At("HEAD"), argsOnly = true)
	private float photomode$part(float partialTicks, @Local(argsOnly = true) Entity entity) {
		return Takes.partial(entity, partialTicks);
	}
}
