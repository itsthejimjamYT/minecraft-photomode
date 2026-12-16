package com.itsthejimjam.photomode.test.harness.mixin;

import com.itsthejimjam.photomode.test.harness.impl.WindowHooks;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.textures.GpuTextureView;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

import net.minecraft.client.Minecraft;

/** The picture shown in the window is blitted to the real window's size (the game believes in the faked size). */
@Mixin(targets = "com.mojang.blaze3d.opengl.GlCommandEncoder")
public class GlEncoderMixin {
	@WrapOperation(method = "presentTexture", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/opengl/DirectStateAccess;blitFrameBuffers(IIIIIIIIIIII)V"))
	private void pm$blit(Object access, int read, int draw, int sx0, int sy0, int sx1, int sy1, int dx0, int dy0, int dx1, int dy1,
			int mask, int filter, Operation<Void> original, @Local(argsOnly = true) GpuTextureView view) {
		Minecraft mc = Minecraft.getInstance();
		if (view.texture() == mc.gameRenderer.mainRenderTarget().getColorTexture()) {
			WindowHooks window = (WindowHooks) (Object) mc.getWindow();
			dy0 = 0;
			dx1 = window.pm$realFramebufferWidth();
			dy1 = window.pm$realFramebufferHeight();
		}
		original.call(access, read, draw, sx0, sy0, sx1, sy1, dx0, dy0, dx1, dy1, mask, filter);
	}
}
