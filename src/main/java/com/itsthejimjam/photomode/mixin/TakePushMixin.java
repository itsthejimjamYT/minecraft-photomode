package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Takes;

import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Gameplay takes: stand-ins push nobody and are pushed by nobody. */
@Mixin(LivingEntity.class)
public abstract class TakePushMixin {
	@Inject(method = "pushEntities", at = @At("HEAD"), cancellable = true)
	private void photomode$noPush(CallbackInfo ci) {
		LivingEntity e = (LivingEntity) (Object) this;
		if (Takes.shown() && com.itsthejimjam.photomode.McWorld.level(e).isClientSide()) {
			ci.cancel();
		}
	}
}
