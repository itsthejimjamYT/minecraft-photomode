package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;

import net.minecraft.client.renderer.LevelRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Photo mode: no outline round the block the player looks at. */
@Mixin(LevelRenderer.class)
public class BlockOutlineMixin {
	//? if >=26.2 {
	@Inject(method = "submitBlockOutline", at = @At("HEAD"), cancellable = true)
	//?} else if >=1.21.2 {
	/*@Inject(method = "renderBlockOutline", at = @At("HEAD"), cancellable = true)
	*///?} else
	/*@Inject(method = "renderHitOutline", at = @At("HEAD"), cancellable = true)*/
	private void photomode$noOutline(CallbackInfo ci) {
		if (FilterSession.isActive()) {
			ci.cancel();
		}
	}
}
