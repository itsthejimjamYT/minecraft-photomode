package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Gameplay takes: no name over your own recorded character. */
@Mixin(LivingEntityRenderer.class)
public abstract class TakeNameMixin {
	@Inject(method = "shouldShowName(Lnet/minecraft/world/entity/LivingEntity;D)Z", at = @At("HEAD"), cancellable = true)
	private void photomode$noName(LivingEntity entity, double distance, CallbackInfoReturnable<Boolean> cir) {
		if (Takes.nameless(entity)) {
			cir.setReturnValue(false);
		}
	}
}
