package com.itsthejimjam.photomode.test.harness.mixin;

import com.itsthejimjam.photomode.test.harness.impl.WindowHooks;
import com.llamalad7.mixinextras.injector.ModifyExpressionValue;
import com.mojang.blaze3d.platform.MonitorManager;
import com.mojang.blaze3d.platform.Window;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/** The best monitor for a window is looked for with the window's real size, not the one the game is shown. */
@Mixin(MonitorManager.class)
public class MonitorManagerMixin {
	@ModifyExpressionValue(method = "findBestMonitor(Lcom/mojang/blaze3d/platform/Window;)Lcom/mojang/blaze3d/platform/Monitor;",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getScreenWidth()I"))
	private int pm$realWidth(int shown, Window window) {
		return ((WindowHooks) (Object) window).pm$realWidth();
	}

	@ModifyExpressionValue(method = "findBestMonitor(Lcom/mojang/blaze3d/platform/Window;)Lcom/mojang/blaze3d/platform/Monitor;",
			at = @At(value = "INVOKE", target = "Lcom/mojang/blaze3d/platform/Window;getScreenHeight()I"))
	private int pm$realHeight(int shown, Window window) {
		return ((WindowHooks) (Object) window).pm$realHeight();
	}
}
