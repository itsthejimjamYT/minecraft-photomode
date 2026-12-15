package com.itsthejimjam.photomode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;

import net.minecraft.client.renderer.RenderPipelines;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lights > LIGHTS (CharMask): the outline pipeline gets the usual depth test and depth write, so the outline picture
 * also holds the depth of what was drawn into it. That picture has its own depth (cleared each frame), so outlined
 * entities only meet each other there: the Glowing effect looks the same.
 */
@Mixin(RenderPipelines.class)
public abstract class OutlineDepthMixin {
	@WrapOperation(method = "<clinit>", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;withFragmentShader(Ljava/lang/String;)Lcom/mojang/blaze3d/pipeline/RenderPipeline$Builder;"))
	private static RenderPipeline.Builder photomode$outlineDepth(RenderPipeline.Builder builder, String shader,
			Operation<RenderPipeline.Builder> original) {
		RenderPipeline.Builder b = original.call(builder, shader);
		return "core/rendertype_outline".equals(shader) ? b.withDepthStencilState(DepthStencilState.DEFAULT) : b;
	}
}
