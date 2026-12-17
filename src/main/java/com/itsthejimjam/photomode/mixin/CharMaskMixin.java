package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.CharMask;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
//? if >=1.21.5
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;

import net.minecraft.client.renderer.LevelRenderer;
//? if >=1.21.5
import net.minecraft.client.renderer.PostChain;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Lights > LIGHTS: characters drawn into the outline picture for the mask show no outline on screen (CharMask). */
@Mixin(LevelRenderer.class)
public abstract class CharMaskMixin {
	//? if >=1.21.5 {
	@WrapOperation(
			method =
			//? if >=26.3 {
			/*"render",
			*///?} else if >=26.2 {
			"render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
			//?} else
			/*"renderLevel",*/
			at = @At(value = "INVOKE",
					target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V",
					ordinal = 0))
	private void photomode$outlineChain(PostChain chain, FrameGraphBuilder frame, int w, int h, PostChain.TargetBundle targets,
			Operation<Void> original) {
		if (!CharMask.hideOutline()) {
			original.call(chain, frame, w, h, targets);
		}
	}
	//?} else if >=1.21.2 {
	/*/^ 1.21.2 .. 1.21.4 (the mod's own post chain stands in for the game's there, so the game's is not named here): the
	   outline chain is told to add nothing (CharMaskChainMixin) ^/
	@Inject(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V",
			ordinal = 0))
	private void photomode$outlineChain(CallbackInfo ci) {
		CharMask.skipChain = CharMask.hideOutline();
	}

	@Inject(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/PostChain;addToFrame(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;IILnet/minecraft/client/renderer/PostChain$TargetBundle;)V",
			ordinal = 0, shift = At.Shift.AFTER))
	private void photomode$outlineChainDone(CallbackInfo ci) {
		CharMask.skipChain = false;
	}
	*///?} else {
	/*@WrapOperation(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/PostChain;process(F)V", ordinal = 0))
	private void photomode$outlineChain(net.minecraft.client.renderer.PostChain chain, float delta, Operation<Void> original) {
		if (!CharMask.hideOutline()) {
			original.call(chain, delta);
		}
	}
	*///?}

	//? if <26.3 {
	@Inject(method = "doEntityOutline", at = @At("HEAD"), cancellable = true)
	//?} else
	/*@Inject(method = "blitEntityOutline", at = @At("HEAD"), cancellable = true)*/
	private void photomode$outlineBlit(CallbackInfo ci) {
		boolean hide = CharMask.hideOutline();
		CharMask.endFrame();
		if (hide) {
			ci.cancel();
		}
	}
}
