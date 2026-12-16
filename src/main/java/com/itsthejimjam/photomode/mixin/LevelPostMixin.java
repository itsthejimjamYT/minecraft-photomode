package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Mc;
import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Photomode;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.ShaderPackCompat;
import com.llamalad7.mixinextras.sugar.Local;
import com.mojang.blaze3d.framegraph.FrameGraphBuilder;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.LevelRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Adds the filter's effect chain into the level render graph, right after the
 * transparency pass and before the "always on top" pass clears the depth buffer — the
 * only point where a post pass can still sample real scene depth. This is the same seam
 * the vanilla transparency and entity-outline chains use, so it also composes correctly
 * when a shader pack is driving the pipeline.
 */
@Mixin(LevelRenderer.class)
public class LevelPostMixin {

	@Shadow
	@Final
	private LevelTargetBundle targets;

	@Inject(
			method =
			//? if >=26.3 {
			/*"render",
			*///?} else if >=26.2 {
			"render(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lnet/minecraft/client/DeltaTracker;ZLnet/minecraft/client/renderer/state/level/CameraRenderState;Lorg/joml/Matrix4fc;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Vector4f;Z)V",
			//?} else
			/*"renderLevel",*/
			at = @At(
					value = "INVOKE",
					//? if >=26.3 {
					/*target = "Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;execute(Lcom/mojang/blaze3d/resource/GraphicsResourceAllocator;Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder$Inspector;)V"))
					*///?} else if >=26.2 {
					target = "Lnet/minecraft/client/renderer/LevelRenderer;addAlwaysOnTopPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/feature/FeatureRenderDispatcher$PreparedFrame;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
					//?} else if >=26.1 {
					/*target = "Lnet/minecraft/client/renderer/LevelRenderer;addLateDebugPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Matrix4fc;)V"))
					*///?} else
					/*target = "Lnet/minecraft/client/renderer/LevelRenderer;addLateDebugPass(Lcom/mojang/blaze3d/framegraph/FrameGraphBuilder;Lnet/minecraft/client/renderer/state/level/CameraRenderState;Lcom/mojang/blaze3d/buffers/GpuBufferSlice;Lorg/joml/Matrix4f;)V"))*/
	private void photomode$addEffectChain(CallbackInfo ci, @Local FrameGraphBuilder frame) {
		// With a shader pack active, the pack re-composites after this point and
		// discards writes here — that case is handled by ShaderPackEffectMixin instead.
		// While a long exposure is stacking raw sub-frames, the chain is held off too —
		// each sub-frame must be the raw scene; DoF/grade/grain run once, later, on the
		// developed (averaged) result (see PhotoCapture.developStack).
		if (!FilterSession.isActive()) {
			return;
		}
		if (ShaderPackCompat.shaderPackActive()) {
			// a shader pack: our effects run later, on its finished picture; the depth is copied here, where it
			// still holds everything drawn in the world (players too)
			com.mojang.blaze3d.framegraph.FramePass pass = frame.addPass("photomode_depth");
			this.targets.main = pass.readsAndWrites(this.targets.main);
			com.mojang.blaze3d.resource.ResourceHandle<com.mojang.blaze3d.pipeline.RenderTarget> main = this.targets.main;
			pass.executes(() -> ShaderPackCompat.captureDepth(main.get().getDepthTexture()));
			return;
		}
		if (PhotoCapture.tiling()) {
			// a tiled photo: no effects on the tile; its picture and depth are copied out here, where the depth is
			// still the scene's
			com.mojang.blaze3d.framegraph.FramePass pass = frame.addPass("photomode_tile");
			this.targets.main = pass.readsAndWrites(this.targets.main);
			com.mojang.blaze3d.resource.ResourceHandle<com.mojang.blaze3d.pipeline.RenderTarget> main = this.targets.main;
			pass.executes(() -> {
				com.mojang.blaze3d.pipeline.RenderTarget t = main.get();
				PhotoCapture.copyTile(t.getColorTexture(), t.getDepthTexture());
			});
			return;
		}
		if (PhotoCapture.holdsChain()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		PostChain chain;
		boolean sixteen = com.itsthejimjam.photomode.Photo16.wantedNow();
		try {
			chain = sixteen ? com.itsthejimjam.photomode.Photo16.chain("dof") : mc.getShaderManager()
					.getPostChain(Photomode.id("dof"), LevelTargetBundle.MAIN_TARGETS);
		} catch (Throwable t) {
			Photomode.LOGGER.error("[Photomode] dof post chain failed to load", t);
			return;
		}
		if (chain != null) {
			FilterSession.pushParams(chain);
			int w = Mc.main().width;
			int h = Mc.main().height;
			com.mojang.blaze3d.framegraph.FramePass t0 = frame.addPass("photomode_time0");
			this.targets.main = t0.readsAndWrites(this.targets.main);
			t0.executes(com.itsthejimjam.photomode.GpuTimer::begin);
			if (sixteen) {
				com.itsthejimjam.photomode.Photo16.addToFrame(chain, frame, w, h, this.targets);
			} else {
				chain.addToFrame(frame, w, h, this.targets);
			}
			if (com.itsthejimjam.photomode.AutoFocus.wantsProbe()) {
				com.itsthejimjam.photomode.AutoFocus.addToFrame(frame, w, h, this.targets);
			}
			com.mojang.blaze3d.framegraph.FramePass t1 = frame.addPass("photomode_time1");
			this.targets.main = t1.readsAndWrites(this.targets.main);
			t1.executes(com.itsthejimjam.photomode.GpuTimer::end);
			if (w == PhotoCapture.overrideWidth() && h == PhotoCapture.overrideHeight()) {
				PhotoCapture.markChainReady();
			}
		}
	}
}
