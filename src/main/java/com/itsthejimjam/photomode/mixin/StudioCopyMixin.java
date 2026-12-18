//? if >=1.21.2 && <1.21.9 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;

import net.minecraft.client.model.HumanoidModel;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Studio characters, 1.21.2 .. 1.21.8: the armour layer copies the character's model, which is posed by then
 *  (StudioTagMixin); the armour takes the game's own set-up instead and gets the joint edits once, as it is drawn
 *  (StudioPoseMixin). Before, the edits went on twice: boots, leggings and helmet left the posed legs and head. ^/
@Mixin(HumanoidModel.class)
public abstract class StudioCopyMixin {
	@Inject(method = "copyPropertiesTo(Lnet/minecraft/client/model/HumanoidModel;)V", at = @At("TAIL"))
	private void photomode$copied(HumanoidModel<?> to, CallbackInfo ci) {
		Studio.copied((HumanoidModel<?>) (Object) this, to);
	}
}
*///?} else if <1.21.2 {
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
