//? if >=1.21.2 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;

import net.minecraft.client.model.Model;
import net.minecraft.client.renderer.feature.ModelFeatureRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** Studio characters: joint edits go on right after the game sets a model up for drawing. */
@Mixin(ModelFeatureRenderer.class)
public abstract class StudioPoseMixin {
	@WrapOperation(method =
			//? if >=26.2 {
			"prepareModel",
			//?} else
			/*"renderModel",*/
			at = @At(value = "INVOKE", target = "Lnet/minecraft/client/model/Model;setupAnim(Ljava/lang/Object;)V"))
	private void photomode$pose(Model<?> model, Object state, Operation<Void> original) {
		original.call(model, state);
		Studio.applyPose(model, state, false);
	}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;

import net.minecraft.client.model.AgeableListModel;
import net.minecraft.client.model.HierarchicalModel;
import net.minecraft.client.model.ListModel;
import net.minecraft.client.model.Model;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^*
 * Studio characters, before 1.21.2: the models of a character's layers (armor, horse armor, a sheep's wool ...) are set
 * up inside each layer, so the joint edits go on when such a model is drawn while the character is (once per model).
 ^/
@Mixin({AgeableListModel.class, HierarchicalModel.class, ListModel.class})
public abstract class StudioPoseMixin {
	//? if >=1.21 {
	@Inject(method = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;III)V", at = @At("HEAD"))
	//?} else
	/^@Inject(method = "renderToBuffer(Lcom/mojang/blaze3d/vertex/PoseStack;Lcom/mojang/blaze3d/vertex/VertexConsumer;IIFFFF)V", at = @At("HEAD"))^/
	private void photomode$pose(CallbackInfo ci) {
		McWorld.layer((Model) (Object) this);
	}
}
*///?}
