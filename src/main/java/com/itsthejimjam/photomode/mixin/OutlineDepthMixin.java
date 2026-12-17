package com.itsthejimjam.photomode.mixin;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//? if >=26.1
import com.mojang.blaze3d.pipeline.DepthStencilState;
//? if >=1.21.5
import com.mojang.blaze3d.pipeline.RenderPipeline;

//? if >=26.4 {
/*import net.minecraft.client.renderer.pipeline.RenderPipelines;
*///?} else if >=1.21.5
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
//?} else if >=1.21.5 {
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
*///?} else {
/*@Mixin(targets = "net.minecraft.client.renderer.RenderType$CompositeRenderType")
public abstract class OutlineDepthMixin extends net.minecraft.client.renderer.RenderType {
	private OutlineDepthMixin() {
		super(null, null, null, 0, false, false, null, null);
	}

	/^ the outline type is made by a lambda of the class's static OUTLINE function (its name as the game files have it) ^/
	@org.spongepowered.asm.mixin.injection.Redirect(
			// Fabric: intermediary name; NeoForge 21.1 / Forge 47: Mojang's (their dev jars; Forge's refmap maps it)
			//? if fabric {
			method = "method_34844",
			//?} else
			/^method = "lambda$static$0(Lnet/minecraft/resources/ResourceLocation;Lnet/minecraft/client/renderer/RenderStateShard$CullStateShard;)Lnet/minecraft/client/renderer/RenderType;",^/
			at = @At(value = "FIELD",
			target = "Lnet/minecraft/client/renderer/RenderType$CompositeRenderType;NO_DEPTH_TEST:Lnet/minecraft/client/renderer/RenderStateShard$DepthTestStateShard;"))
	private static net.minecraft.client.renderer.RenderStateShard.DepthTestStateShard photomode$outlineDepth() {
		return LEQUAL_DEPTH_TEST;
	}
}
*///?}
