package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;

import net.minecraft.client.gui.components.toasts.ToastManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** The game's own pop-ups (recipes, advancements, server notes) were saved into photos: they wait until photo mode closes. */
@Mixin(ToastManager.class)
public abstract class GameToastMixin {
	//? if >=26.1 {
	@Inject(method = {"update", "extractRenderState"}, at = @At("HEAD"), cancellable = true)
	//?} else
	/*@Inject(method = {"update", "render"}, at = @At("HEAD"), cancellable = true)*/
	private void photomode$wait(CallbackInfo ci) {
		if (FilterSession.isActive()) {
			ci.cancel();
		}
	}
}
