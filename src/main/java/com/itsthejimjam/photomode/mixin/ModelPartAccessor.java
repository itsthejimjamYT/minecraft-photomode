package com.itsthejimjam.photomode.mixin;

import java.util.List;
import java.util.Map;

import net.minecraft.client.model.geom.ModelPart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** The named parts and the boxes of a model part: the Studio's joints, and what it splits for elbows and knees. */
@Mixin(ModelPart.class)
public interface ModelPartAccessor {
	@Accessor("children")
	Map<String, ModelPart> photomode$children();

	@Mutable
	@Accessor("children")
	void photomode$setChildren(Map<String, ModelPart> children);

	@Accessor("cubes")
	List<ModelPart.Cube> photomode$cubes();

	@Mutable
	@Accessor("cubes")
	void photomode$setCubes(List<ModelPart.Cube> cubes);
}
