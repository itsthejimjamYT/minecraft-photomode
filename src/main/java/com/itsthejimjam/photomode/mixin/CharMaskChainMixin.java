package com.itsthejimjam.photomode.mixin;

import org.spongepowered.asm.mixin.Mixin;
//? if >=1.21.2 && <1.21.5 {
/*import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
*///?}

/**
 * Lights > LIGHTS, 1.21.2 .. 1.21.4 (CharMask): the game's outline chain adds no passes while the characters are only in
 * the outline picture for the mask (CharMaskMixin says when). Other versions: nothing here.
 */
//? if >=1.21.2 && <1.21.5 {
/*@Mixin(targets = "net.minecraft.client.renderer.PostChain")
public abstract class CharMaskChainMixin {
	@Inject(method = "addToFrame", at = @At("HEAD"), cancellable = true)
	private void photomode$skip(CallbackInfo ci) {
		if (com.itsthejimjam.photomode.CharMask.skipChain) {
			ci.cancel();
		}
	}
}
*///?} else {
@Mixin(net.minecraft.client.Minecraft.class)
public abstract class CharMaskChainMixin {
}
//?}
