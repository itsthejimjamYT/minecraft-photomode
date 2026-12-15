package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.client.renderer.entity.state.LivingEntityRenderState;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Studio characters: remember which render state is whose, and pose the model the layers read. */
@Mixin(LivingEntityRenderer.class)
public abstract class StudioTagMixin {
	@Inject(method = "extractRenderState(Lnet/minecraft/world/entity/LivingEntity;Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;F)V",
			at = @At("TAIL"))
	private void photomode$tag(LivingEntity entity, LivingEntityRenderState state, float partialTick, CallbackInfo ci) {
		Studio.tag(entity, state);
		com.itsthejimjam.photomode.CharMask.tag(entity, state);
	}

	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V"))
	private void photomode$pose(EntityModel<?> model, Object state, Operation<Void> original) {
		original.call(model, state);
		Studio.applyPose(model, state, true);
	}
}
