package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.HeldFrame;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** While a photo is taken at another size, the window shows the frame kept when the shutter was pressed. */
//? if >=26.2 {
@Mixin(Minecraft.class)
//?} else
/*@Mixin(com.mojang.blaze3d.pipeline.RenderTarget.class)*/
public class HeldFrameMixin {
	//? if >=26.2 {
	@ModifyArg(method = "renderFrame(Z)V", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"),
			index = 1)
	//?} else {
	/*@ModifyArg(method = "blitToScreen", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/CommandEncoder;presentTexture(Lcom/mojang/blaze3d/textures/GpuTextureView;)V"))
	*///?}
	private GpuTextureView photomode$heldFrame(GpuTextureView shown) {
		GpuTextureView held = HeldFrame.shown();
		return held != null ? held : shown;
	}
}
