//? if >=1.21.2 {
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
		//? if >=1.21.9
		com.itsthejimjam.photomode.CharMask.tag(entity, state);
	}

	//? if >=1.21.9 {
	@WrapOperation(method = "submit(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/SubmitNodeCollector;Lnet/minecraft/client/renderer/state/level/CameraRenderState;)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Ljava/lang/Object;)V"))
	private void photomode$pose(EntityModel<?> model, Object state, Operation<Void> original) {
		original.call(model, state);
		Studio.applyPose(model, state, true);
	}
	//?} else {
	/*/^ 1.21.2 .. 1.21.8: the character is drawn straight away; its layers' models are posed as they are drawn
	   (StudioPoseMixin), so which character is being drawn is told for the whole of render ^/
	@WrapOperation(method = "render(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;)V"))
	private void photomode$pose(EntityModel<?> model, net.minecraft.client.renderer.entity.state.EntityRenderState state, Operation<Void> original) {
		original.call(model, state);
		Studio.drawing(state, model);   // first: it notes the game's own set-up for the armour (Studio.copied)
		Studio.applyPose(model, state, true);
	}

	@Inject(method = "render(Lnet/minecraft/client/renderer/entity/state/LivingEntityRenderState;Lcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("RETURN"))
	private void photomode$drawn(CallbackInfo ci) {
		Studio.drawing(null, null);
	}
	*///?}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.model.EntityModel;
import net.minecraft.client.renderer.entity.LivingEntityRenderer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/^*
 * Studio characters, before 1.21.2 (no render states: the game draws straight from the entity). Which character is
 * drawn and how it is turned is told in TakeDrawMixin; here the model the layers read is posed right after the game set
 * it up, and the clock of a character with IDLE ANIMATION Off (Held) stands still.
 ^/
@Mixin(LivingEntityRenderer.class)
public abstract class StudioTagMixin {
	@WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/EntityModel;setupAnim(Lnet/minecraft/world/entity/Entity;FFFFF)V"))
	private void photomode$pose(EntityModel<Entity> model, Entity entity, float pos, float speed, float age, float head, float pitch,
			Operation<Void> original) {
		original.call(model, entity, pos, speed, age, head, pitch);
		McWorld.posed(model, entity);
	}

	@WrapOperation(method = "render(Lnet/minecraft/world/entity/LivingEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/renderer/entity/LivingEntityRenderer;getBob(Lnet/minecraft/world/entity/LivingEntity;F)F"))
	private float photomode$age(LivingEntityRenderer<LivingEntity, ?> renderer, LivingEntity entity, float part, Operation<Float> original) {
		return McWorld.age(entity, original.call(renderer, entity, part));
	}
}
*///?}
