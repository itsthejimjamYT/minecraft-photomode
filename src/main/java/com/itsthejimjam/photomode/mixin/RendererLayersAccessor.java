package com.itsthejimjam.photomode.mixin;

import java.util.List;

import net.minecraft.client.renderer.entity.LivingEntityRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** What a character's renderer draws on it (armor, held things ...). */
@Mixin(LivingEntityRenderer.class)
public interface RendererLayersAccessor {
	@Accessor("layers")
	List<?> photomode$layers();
}
