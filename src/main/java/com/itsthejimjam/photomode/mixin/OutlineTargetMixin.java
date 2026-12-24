//? if >=26.3 {
/*package com.itsthejimjam.photomode.mixin;

import java.util.Optional;
import java.util.OptionalDouble;
import java.util.function.Supplier;

import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.pipeline.RenderTarget;
import com.mojang.renderpearl.api.GpuFormat;
import com.mojang.renderpearl.api.commands.CommandEncoder;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.GpuTextureView;

import net.minecraft.client.renderer.LevelRenderer;

import org.joml.Vector4fc;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/^*
 * Lights > LIGHTS (CharMask), 26.3 and later: the game's outline picture has no depth there any more and is drawn
 * without one. It gets its depth back, as in 26.2 and before, cleared each time (0 = far). The outline pipelines test
 * and write depth (OutlineDepthMixin), and a pipeline that does in a pass without depth crashes the game on Vulkan:
 * the two mixins belong together.
 ^/
@Mixin(LevelRenderer.class)
public abstract class OutlineTargetMixin {
	@Shadow
	@Final
	private RenderTarget entityOutlineTarget;

	@ModifyArg(method = "<init>", index = 4, at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/pipeline/TextureTarget;<init>(Ljava/lang/String;IILcom/mojang/renderpearl/api/GpuFormat;Lcom/mojang/renderpearl/api/GpuFormat;)V"))
	private GpuFormat photomode$outlineHasDepth(GpuFormat none) {
		return GpuFormat.D32_FLOAT;
	}

	//? if >=26.4 {
	/^@WrapOperation(method = "executeOutline", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/pipeline/RenderPassLayout;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
	private RenderPass photomode$outlinePass(CommandEncoder encoder, Supplier<String> label,
			com.mojang.renderpearl.api.pipeline.RenderPassLayout layout, GpuTextureView color, Optional<Vector4fc> clear,
			Operation<RenderPass> original) {
		return encoder.createRenderPass(label, net.minecraft.client.renderer.RenderPassLayouts.COLOR_DEPTH, color, clear,
				this.entityOutlineTarget.getDepthTextureView(), OptionalDouble.of(0.0));
	}
	^///?} else {
	@WrapOperation(method = "executeOutline", at = @At(value = "INVOKE",
			target = "Lcom/mojang/renderpearl/api/commands/CommandEncoder;createRenderPass(Ljava/util/function/Supplier;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/Optional;Lcom/mojang/renderpearl/api/textures/GpuTextureView;Ljava/util/OptionalDouble;)Lcom/mojang/renderpearl/api/commands/RenderPass;"))
	private RenderPass photomode$outlinePass(CommandEncoder encoder, Supplier<String> label, GpuTextureView color,
			Optional<Vector4fc> clear, GpuTextureView depth, OptionalDouble clearDepth, Operation<RenderPass> original) {
		return original.call(encoder, label, color, clear, this.entityOutlineTarget.getDepthTextureView(), OptionalDouble.of(0.0));
	}
	//?}
}
*///?}
