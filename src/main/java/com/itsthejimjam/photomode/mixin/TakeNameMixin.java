//? if >=1.21.2 {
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
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;
import com.itsthejimjam.photomode.Takes;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.renderer.entity.EntityRenderer;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/^*
 * Names, before 1.21.2 (the game asks whether to show one while drawing): none over your own recorded character, none
 * over a placed Studio character, none at all with Hide Name Tags.
 ^/
@Mixin(EntityRenderer.class)
public abstract class TakeNameMixin {
	@WrapOperation(method = "render(Lnet/minecraft/world/entity/Entity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/EntityRenderer;shouldShowName(Lnet/minecraft/world/entity/Entity;)Z"))
	private boolean photomode$noName(EntityRenderer<Entity> renderer, Entity entity, Operation<Boolean> original) {
		return original.call(renderer, entity) && !Takes.nameless(entity) && McWorld.nameShown(entity);
	}
}
*///?}
