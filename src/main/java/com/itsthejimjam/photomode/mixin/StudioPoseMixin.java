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
