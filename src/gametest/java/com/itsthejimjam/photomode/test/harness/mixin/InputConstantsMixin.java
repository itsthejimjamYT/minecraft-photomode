package com.itsthejimjam.photomode.test.harness.mixin;

import com.itsthejimjam.photomode.test.harness.impl.InputImpl;
import com.mojang.blaze3d.platform.InputConstants;
import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Keys and the mouse are what the test says: no OS callbacks, key state from the test's own table, no cursor grab. */
@Mixin(InputConstants.class)
public class InputConstantsMixin {
	@Inject(method = "isKeyDown", at = @At("HEAD"), cancellable = true)
	private static void pm$keyDown(Window window, int keyCode, CallbackInfoReturnable<Boolean> cir) {
		cir.setReturnValue(InputImpl.isKeyDown(keyCode));
	}

	@Inject(method = {"setupKeyboardCallbacks", "setupMouseCallbacks"}, at = @At("HEAD"), cancellable = true)
	private static void pm$noCallbacks(CallbackInfo ci) {
		ci.cancel();
	}

	@Inject(method = "grabOrReleaseMouse", at = @At("HEAD"), cancellable = true)
	private static void pm$noGrab(CallbackInfo ci) {
		ci.cancel();
	}
}
