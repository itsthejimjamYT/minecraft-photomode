package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.PhotoCapture;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * While the filter is active, left-click is the shutter — it takes a high-res capture
 * instead of swinging / mining. Matches Realistic Digital Camera's photo mode exactly
 * (its {@code ShutterMixin}), just without an item to be holding.
 */
@Mixin(Minecraft.class)
public class ShutterMixin {

	@Inject(method = "startAttack", at = @At("HEAD"), cancellable = true)
	private void photomode$shutter(CallbackInfoReturnable<Boolean> cir) {
		if (FilterSession.isActive()) {
			if (FilterSession.isFocusPicking()) {
				FilterSession.commitFocus();   // otherwise nothing: a photo is taken with the Shoot key
			}
			cir.setReturnValue(false);
		}
	}

	@Inject(method = "startUseItem", at = @At("HEAD"), cancellable = true)
	private void photomode$noUse(CallbackInfo ci) {
		if (FilterSession.isActive()) {
			ci.cancel();
		}
	}

	@Inject(method = "continueAttack", at = @At("HEAD"), cancellable = true)
	private void photomode$noContinuedMining(boolean leftClick, CallbackInfo ci) {
		if (FilterSession.isActive()) {
			ci.cancel();
		}
	}
}
