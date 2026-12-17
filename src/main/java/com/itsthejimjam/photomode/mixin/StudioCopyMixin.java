//? if <1.21.2 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.McWorld;

import net.minecraft.client.model.HumanoidModel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Studio characters, before 1.21.2: armour copies the character's model as it stands; it takes the game's own set-up
 *  instead, and gets the joint edits of its own when drawn (StudioPoseMixin), so they are not added twice. ^/
@Mixin(HumanoidModel.class)
public abstract class StudioCopyMixin {
	@Inject(method = "copyPropertiesTo(Lnet/minecraft/client/model/HumanoidModel;)V", at = @At("TAIL"))
	private void photomode$copied(HumanoidModel<?> to, CallbackInfo ci) {
		McWorld.copied((HumanoidModel<?>) (Object) this, to);
	}
}
*///?}
