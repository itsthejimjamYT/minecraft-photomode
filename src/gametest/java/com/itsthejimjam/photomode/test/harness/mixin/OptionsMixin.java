package com.itsthejimjam.photomode.test.harness.mixin;

import com.itsthejimjam.photomode.test.harness.impl.Mcx;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Options;

@Mixin(Options.class)
public class OptionsMixin {
	@Inject(method = "<init>", at = @At("RETURN"))
	private void pm$testOptions(CallbackInfo ci) {
		Mcx.initOptions((Options) (Object) this);
	}
}
