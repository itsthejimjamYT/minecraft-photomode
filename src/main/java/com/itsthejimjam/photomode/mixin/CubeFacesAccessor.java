package com.itsthejimjam.photomode.mixin;

import net.minecraft.client.model.geom.ModelPart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Mutable;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Before 1.20 a box is always made with all six faces: Rig keeps only the ones it wants (only used there). */
@Mixin(ModelPart.Cube.class)
public interface CubeFacesAccessor {
	@Accessor("polygons")
	ModelPart.Polygon[] photomode$polygons();

	@Mutable
	@Accessor("polygons")
	void photomode$setPolygons(ModelPart.Polygon[] polygons);
}
