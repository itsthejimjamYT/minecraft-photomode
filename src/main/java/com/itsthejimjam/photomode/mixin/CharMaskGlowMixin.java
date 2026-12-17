package com.itsthejimjam.photomode.mixin;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Before 1.21.9 (no outline colour in the entity render states): Lights > LIGHTS draws every living thing into the outline picture by
 * answering yes to the game's "does this entity glow" question while the character mask is wanted (CharMask).
 */
@Mixin(Minecraft.class)
public abstract class CharMaskGlowMixin {
	//? if <1.21.9 {
	/*@Inject(method = "shouldEntityAppearGlowing", at = @At("RETURN"), cancellable = true)
	private void photomode$maskGlow(Entity entity, CallbackInfoReturnable<Boolean> cir) {
		boolean glows = cir.getReturnValueZ();
		boolean now = com.itsthejimjam.photomode.CharMask.glowing(entity, glows);
		if (now != glows) {
			cir.setReturnValue(now);
		}
	}
	*///?}
}
