package com.itsthejimjam.photomode.test.harness.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.screens.Screen;

/** The title screen's panorama stands still, so pictures of screens are the same each time. */
@Mixin(Screen.class)
public class ScreenMixin {
	@Inject(method = "extractPanorama", at = @At("HEAD"))
	private void pm$holdPanorama(CallbackInfo ci) {
		Minecraft.getInstance().gameRenderer.panorama().holdSpin();
	}
}
