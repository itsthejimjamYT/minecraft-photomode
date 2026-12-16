package com.itsthejimjam.photomode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//? if >=26.1
import com.mojang.blaze3d.pipeline.DepthStencilState;
import com.mojang.blaze3d.pipeline.RenderPipeline;

//? if >=26.4 {
/*import net.minecraft.client.renderer.pipeline.RenderPipelines;
*///?} else
import net.minecraft.client.renderer.RenderPipelines;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;

/**
 * Lights > LIGHTS (CharMask): the outline pipeline gets the usual depth test and depth write, so the outline picture
 * also holds the depth of what was drawn into it. That picture has its own depth (cleared each frame), so outlined
 * entities only meet each other there: the Glowing effect looks the same.
 */
//? if >=26.1 {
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
//?} else {
/*@Mixin(RenderPipeline.Builder.class)
public abstract class OutlineDepthMixin {
	@org.spongepowered.asm.mixin.Shadow
	private java.util.Optional<net.minecraft.resources.Identifier> fragmentShader;

	@org.spongepowered.asm.mixin.Shadow
	private java.util.Optional<com.mojang.blaze3d.platform.DepthTestFunction> depthTestFunction;

	@org.spongepowered.asm.mixin.Shadow
	private java.util.Optional<Boolean> writeDepth;

	@org.spongepowered.asm.mixin.injection.Inject(method = "build", at = @At("HEAD"))
	private void photomode$outlineDepth(org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable<RenderPipeline> cir) {
		if (fragmentShader.isPresent() && "core/rendertype_outline".equals(fragmentShader.get().getPath())) {
			depthTestFunction = java.util.Optional.of(com.mojang.blaze3d.platform.DepthTestFunction.LEQUAL_DEPTH_TEST);
			writeDepth = java.util.Optional.of(true);
		}
	}
}
*///?}
