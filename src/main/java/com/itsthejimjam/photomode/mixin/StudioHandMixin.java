//? if >=1.21.9 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Rig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.client.renderer.entity.state.EntityRenderState;
import net.minecraft.world.entity.HumanoidArm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * A held thing follows a bent elbow: the game places it by the arm's own part only, so the lower half the Studio hangs
 * on the arm (Rig) is added on top.
 */
@Mixin(ItemInHandLayer.class)
public abstract class StudioHandMixin {
	@WrapOperation(method = "submitArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/client/renderer/entity/state/EntityRenderState;Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void photomode$hand(ArmedModel<?> model, EntityRenderState state, HumanoidArm arm, PoseStack poseStack,
			Operation<Void> original) {
		original.call(model, state, arm, poseStack);
		if (model instanceof Model<?> m) {
			Rig.handFollows(m.root(), arm == HumanoidArm.LEFT, poseStack);
		}
	}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Rig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.model.ArmedModel;
import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.entity.layers.ItemInHandLayer;
import net.minecraft.world.entity.HumanoidArm;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/^*
 * A held thing follows a bent elbow: the game places it by the arm's own part only, so the lower half the Studio hangs
 * on the arm (Rig) is added on top.
 ^/
@Mixin(ItemInHandLayer.class)
public abstract class StudioHandMixin {
	@WrapOperation(method = "renderArmWithItem", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/model/ArmedModel;translateToHand(Lnet/minecraft/world/entity/HumanoidArm;Lcom/mojang/blaze3d/vertex/PoseStack;)V"))
	private void photomode$hand(ArmedModel model, HumanoidArm arm, PoseStack poseStack, Operation<Void> original) {
		original.call(model, arm, poseStack);
		if (model instanceof Model m) {
			//? if >=1.21.2 {
			Rig.handFollows(m.root(), arm == HumanoidArm.LEFT, poseStack);
			//?} else
			/^Rig.handFollows(com.itsthejimjam.photomode.McWorld.root(m), arm == HumanoidArm.LEFT, poseStack);^/
		}
	}
}
*///?}
