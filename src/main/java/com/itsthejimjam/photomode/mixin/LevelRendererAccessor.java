//? if >=26.3 || (>=1.21.2 && <1.21.5) {
/*package com.itsthejimjam.photomode.mixin;

import com.mojang.blaze3d.pipeline.RenderTarget;

import net.minecraft.client.renderer.LevelRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

@Mixin(LevelRenderer.class)
public interface LevelRendererAccessor {
	@Accessor("entityOutlineTarget")
	RenderTarget photomode$outlineTarget();
}
*///?}
