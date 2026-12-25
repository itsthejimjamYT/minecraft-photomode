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

	//? if >=26.4 {
	/*/^ 26.4 compiles a pipeline for the kind of pass it is drawn in: the outline's has depth now (OutlineTargetMixin) ^/
	@org.spongepowered.asm.mixin.injection.ModifyArg(method = "<clinit>", index = 1, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/pipeline/RenderPipelines;precompiled(Lcom/mojang/blaze3d/pipeline/RenderPipeline;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;[Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;)Lcom/mojang/blaze3d/pipeline/RenderPipeline;"))
	private static com.mojang.renderpearl.api.pipeline.RenderPassLayout photomode$outlineLayout(RenderPipeline pipeline,
			com.mojang.renderpearl.api.pipeline.RenderPassLayout layout, com.mojang.renderpearl.api.pipeline.RenderPassLayout[] more) {
		String path = pipeline.getLocation().getPath();
		return path.equals("pipeline/outline_cull") || path.equals("pipeline/outline_no_cull")
				? net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH : layout;
	}
	*///?}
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

	/^ the outline type is made by a lambda of the class's static OUTLINE function (its name as the game files have it:
	   Fabric's intermediary name, NeoForge's / Forge's Mojang name). Forge 47 runs with SRG names and its refmap has no
	   entry for a lambda (the release jar failed: "could not find any targets matching lambda$static$0"), so both names
	   are given there: the Mojang one for the test run, SRG m_285705_ (read from Forge 47.4.29's client-srg jar:
	   (ResourceLocation, CullStateShard) -> RenderType, the OUTLINE function) for the game; on 1.18.2 and 1.19.2 the
	   same lambda is m_173271_ (read from their srg jars; without it the game crashed at start) ^/
	//? if fabric {
	@org.spongepowered.asm.mixin.injection.Redirect(method = "method_34844", at = @At(value = "FIELD",
	//?} else if forge && <1.20.2 {
	/^@org.spongepowered.asm.mixin.injection.Redirect(method = {"lambda$static$0", "m_285705_", "m_173271_"}, at = @At(value = "FIELD",^/
	//?} else
	/^@org.spongepowered.asm.mixin.injection.Redirect(method = "lambda$static$0", at = @At(value = "FIELD",^/
			target = "Lnet/minecraft/client/renderer/RenderType$CompositeRenderType;NO_DEPTH_TEST:Lnet/minecraft/client/renderer/RenderStateShard$DepthTestStateShard;"))
	private static net.minecraft.client.renderer.RenderStateShard.DepthTestStateShard photomode$outlineDepth() {
		return LEQUAL_DEPTH_TEST;
	}
}
*///?}
