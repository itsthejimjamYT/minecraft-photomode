package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyVariable;

import com.llamalad7.mixinextras.sugar.Local;

/** Gameplay takes: a stand-in is drawn at the take's own moment between two ticks. */
@Mixin(EntityRenderDispatcher.class)
public abstract class TakeDrawMixin {
	@ModifyVariable(method = "extractEntity", at = @At("HEAD"), argsOnly = true)
	private float photomode$part(float partialTicks, @Local(argsOnly = true) Entity entity) {
		return Takes.partial(entity, partialTicks);
	}
}
