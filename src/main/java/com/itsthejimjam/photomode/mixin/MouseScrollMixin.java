package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Mc;
import com.itsthejimjam.photomode.FilterSession;

import net.minecraft.client.Minecraft;
import net.minecraft.client.MouseHandler;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * While photo mode is active and no screen is open, the scroll wheel controls zoom
 * instead of the hotbar. With the settings panel open, scroll is left alone — vanilla's
 * own {@code onScroll} already forwards it to the open {@code Screen}, which
 * {@code SettingsPanelScreen} handles itself (stepping the hovered control).
 */
@Mixin(MouseHandler.class)
public class MouseScrollMixin {

	@Inject(method = "onScroll(JDD)V", at = @At("HEAD"), cancellable = true)
	private void photomode$scrollToZoom(long handle, double xOffset, double yOffset, CallbackInfo ci) {
		if (!FilterSession.isActive() || Mc.screen() != null) {
			return;
		}
		if (!com.itsthejimjam.photomode.FreeCam.modifierWheel(yOffset)) {
			FilterSession.adjustZoom(yOffset);
		}
		ci.cancel();
	}
}
