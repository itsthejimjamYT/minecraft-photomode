package com.itsthejimjam.photomode.mixin;

import java.util.Map;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Photomode;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.renderer.PostChain;
import net.minecraft.client.renderer.PostPass;
import net.minecraft.resources.Identifier;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/**
 * Substitutes a photo-mode texture for a post pass's input at the point the sampler is
 * resolved (never for an output attachment): the shader pack's scene depth for a
 * {@code use_depth_buffer} input, and the long exposure's stacked image for the
 * {@code minecraft:main} colour input.
 */
@Mixin(PostPass.TargetInput.class)
public class PostPassInputMixin {

	@Shadow
	@Final
	private boolean depthBuffer;

	@Shadow
	@Final
	private Identifier targetId;

	@Shadow
	@Final
	private String samplerName;

	@Inject(method = "texture", at = @At("RETURN"), cancellable = true)
	private void photomode$overrideInput(Map<?, ?> targets, CallbackInfoReturnable<GpuTextureView> cir) {
		if ("Mask".equals(this.samplerName)) {
			// Lights > LIGHTS: the characters' depth (CharMask); else the picture's own (the shader is told it has none)
			GpuTextureView mask = com.itsthejimjam.photomode.CharMask.view();
			if (mask != null) {
				cir.setReturnValue(mask);
				return;
			}
		}
		if (this.depthBuffer) {
			GpuTextureView depth = FilterSession.depthViewOverride();
			if (depth != null) {
				if (!FilterSession.depthSwapLogged) {
					FilterSession.depthSwapLogged = true;
					Photomode.LOGGER.info("[Photomode] depth input -> shader-pack texture");
				}
				cir.setReturnValue(depth);
			}
			return;
		}
		GpuTextureView color = FilterSession.colorViewOverride();
		if (color != null && PostChain.MAIN_TARGET_ID.equals(this.targetId)) {
			cir.setReturnValue(color);
		}
	}
}
