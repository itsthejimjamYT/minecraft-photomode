package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.HeldFrame;
import com.mojang.blaze3d.systems.GpuSurface;
import com.mojang.blaze3d.textures.GpuTextureView;

import net.minecraft.client.Minecraft;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/** While a photo is taken at another size, the window shows the frame kept when the shutter was pressed. */
@Mixin(Minecraft.class)
public class HeldFrameMixin {
	@ModifyArg(method = "renderFrame(Z)V", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/systems/GpuSurface;blitFromTexture(Lcom/mojang/blaze3d/systems/CommandEncoder;Lcom/mojang/blaze3d/textures/GpuTextureView;)V"),
			index = 1)
	private GpuTextureView photomode$heldFrame(GpuTextureView shown) {
		GpuTextureView held = HeldFrame.shown();
		return held != null ? held : shown;
	}
}
