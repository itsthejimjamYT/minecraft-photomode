//? if <1.21.2 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;

import net.minecraft.client.model.geom.ModelPart;
import net.minecraft.client.model.geom.builders.LayerDefinition;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Before 1.21.2 most models keep no root part (the Studio's joints start at it): every model the game builds notes
 *  which root its parts belong to. ^/
@Mixin(LayerDefinition.class)
public abstract class ModelBakeMixin {
	@Inject(method = "bakeRoot", at = @At("RETURN"))
	private void photomode$baked(CallbackInfoReturnable<ModelPart> cir) {
		McWorld.baked(cir.getReturnValue());
	}
}
*///?}
