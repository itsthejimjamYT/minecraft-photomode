package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Mc;
import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.Photomode;
import com.itsthejimjam.photomode.PhotoCapture;
import com.itsthejimjam.photomode.ShaderPackCompat;
import com.mojang.blaze3d.resource.CrossFrameResourcePool;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.GameRenderer;
import net.minecraft.client.renderer.LevelTargetBundle;
import net.minecraft.client.renderer.PostChain;

import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Runs the filter's effect chain for the shader-pack path, injected at the end of
 * {@code GameRenderer.render} just before the GUI is drawn (before 1.21.6: at the depth clear that starts the GUI) — so the DoF / grade / grain
 * land on the composited level but never on the HUD.
 */
@Mixin(GameRenderer.class)
public class ShaderPackEffectMixin {

	//? if >=1.21.5 {
	@Shadow
	@Final
	private CrossFrameResourcePool resourcePool;
	//?} else
	/*private final CrossFrameResourcePool resourcePool = CrossFrameResourcePool.SHARED;*/

	@Inject(
			//? if >=26.3 {
			/*method = "render",
			*///?} else
			method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
			at = @At(
					value = "INVOKE",
					//? if >=26.2 {
					target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
					//?} else if >=1.21.6 {
					/*target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
					*///?} else if >=1.21.2 {
					/*target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(I)V", ordinal = 0))
					*///?} else
					/*target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", ordinal = 0))*/
	private void photomode$afterLevel(CallbackInfo ci) {
		if (Minecraft.getInstance().level == null) {
			return;   // this also runs for the title screen
		}
		if (FilterSession.isActive() && PhotoCapture.tiling()) {
			Minecraft client = Minecraft.getInstance();
			boolean withPack = ShaderPackCompat.shaderPackActive();
			if (withPack) {
				PhotoCapture.copyTile(Mc.colorTexture(Mc.main()),
						ShaderPackCompat.sceneDepthTexture());
			}
			if (PhotoCapture.wantsFinal()) {
				PostChain all = null;
				try {
					all = com.itsthejimjam.photomode.Photo16.wantedNow()
							? com.itsthejimjam.photomode.Photo16.chain(withPack ? ShaderPackCompat.chainName() : "dof")
							: Mc.postChain(Photomode.id(withPack ? ShaderPackCompat.chainName() : "dof"),
									LevelTargetBundle.MAIN_TARGETS);
				} catch (Throwable t) {
					Photomode.LOGGER.error("[Photomode] effect chain failed to load for the tiled photo", t);
				}
				PhotoCapture.runFinal(all);
			}
			return;
		}
		if (!FilterSession.isActive() || PhotoCapture.holdsChain()) {
			return;
		}
		if (!FilterSession.afterLevelLogged) {
			FilterSession.afterLevelLogged = true;
			Photomode.LOGGER.info("[Photomode] ShaderPackEffectMixin.afterLevel is running");
		}
		if (!ShaderPackCompat.shaderPackActive()) {
			return;
		}
		Minecraft mc = Minecraft.getInstance();
		PostChain chain;
		boolean sixteen = com.itsthejimjam.photomode.Photo16.wantedNow();
		try {
			chain = sixteen ? com.itsthejimjam.photomode.Photo16.chain(ShaderPackCompat.chainName()) : Mc.postChain(Photomode.id(ShaderPackCompat.chainName()), LevelTargetBundle.MAIN_TARGETS);
		} catch (Throwable t) {
			if (!FilterSession.shaderPathLogged) {
				FilterSession.shaderPathLogged = true;
				Photomode.LOGGER.error("[Photomode] dof_shaderpack post chain failed to load", t);
			}
			return;
		}
		GpuTextureView sceneDepth = ShaderPackCompat.sceneDepthView();
		if (!FilterSession.shaderPathLogged) {
			FilterSession.shaderPathLogged = true;
			Photomode.LOGGER.info("[Photomode] shader-pack path: chain={} sceneDepth={}",
					chain != null, sceneDepth != null);
		}

		if (chain != null && sceneDepth != null) {
			FilterSession.pushParams(chain);
			FilterSession.setDepthViewOverride(sceneDepth);
			com.itsthejimjam.photomode.GpuTimer.begin();
			try {
				if (com.itsthejimjam.photomode.AutoFocus.wantsProbe()) {
					com.itsthejimjam.photomode.AutoFocus.process(Mc.main(), this.resourcePool);
				}
				if (sixteen) {
					com.itsthejimjam.photomode.Photo16.process(chain, Mc.main(), this.resourcePool);
				} else {
					chain.process(Mc.main(), this.resourcePool);
				}
			} finally {
				com.itsthejimjam.photomode.GpuTimer.end();
				FilterSession.setDepthViewOverride(null);
			}
			// Only let a capture grab once the picture and the depth have both reached the target size, otherwise the blur
			// samples a stale-sized depth. (The real window is never resized: up to 1.0.2 it grew to the photo's size.)
			int mw = Mc.main().width;
			int mh = Mc.main().height;
			var depthTex = ShaderPackCompat.sceneDepthTexture();
			if (mw == PhotoCapture.overrideWidth() && mh == PhotoCapture.overrideHeight()
					&& (depthTex == null || depthTex.getWidth(0) == mw && depthTex.getHeight(0) == mh)) {
				PhotoCapture.markChainReady();
			}
		}
	}

	/**
	 * Video frames (spec 7b.2, "menus hidden in the file"): the finished picture, our effects included, right before the
	 * menus and HUD are drawn into it. Declared after afterLevel, so it runs after the shader-pack effect chain.
	 */
	@Inject(
			//? if >=26.3 {
			/*method = "render",
			*///?} else
			method = "render(Lnet/minecraft/client/DeltaTracker;Z)V",
			at = @At(
					value = "INVOKE",
					//? if >=26.2 {
					target = "Lnet/minecraft/client/gui/render/GuiRenderer;render()V"))
					//?} else if >=1.21.6 {
					/*target = "Lnet/minecraft/client/gui/render/GuiRenderer;render(Lcom/mojang/blaze3d/buffers/GpuBufferSlice;)V"))
					*///?} else if >=1.21.2 {
					/*target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(I)V", ordinal = 0))
					*///?} else
					/*target = "Lcom/mojang/blaze3d/systems/RenderSystem;clear(IZ)V", ordinal = 0))*/
	private void photomode$videoFrame(CallbackInfo ci) {
		com.itsthejimjam.photomode.VideoGrab.onFrameEnd(Mc.main());
		// the light meter and histogram look at the picture alone (up to 1.0.2 at the finished frame: an open menu, dark,
		// made the auto exposure brighter)
		if (FilterSession.isActive() && !PhotoCapture.wantsBigFrame()) {
			com.itsthejimjam.photomode.Histogram.maybeSample(Mc.main());
		}
	}
}
