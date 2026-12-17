package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Rig;
import com.llamalad7.mixinextras.injector.wrapoperation.Operation;
import com.llamalad7.mixinextras.injector.wrapoperation.WrapOperation;
import com.mojang.blaze3d.vertex.VertexConsumer;

import net.minecraft.client.model.geom.ModelPart;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Before 1.20 a box is always made with all six faces (and 1.18.2 keeps its face class private): Rig's cut boxes say
 * which faces are left out, and the box draws only the others. Faces are drawn in the order they were made, four
 * corners each (east, west, down, up, north, south: checked in 1.18.2's and 1.19.2's ModelPart$Cube).
 */
@Mixin(ModelPart.Cube.class)
public abstract class CubeFacesMixin implements Rig.Faces {
	@Unique
	private int photomode$skip;
	@Unique
	private int photomode$corner;

	@Override
	public void photomode$skipFaces(int mask) {
		photomode$skip = mask;
	}

	@Inject(method = "compile", at = @At("HEAD"))
	private void photomode$start(CallbackInfo ci) {
		photomode$corner = 0;
	}

	@WrapOperation(method = "compile", at = @At(value = "INVOKE",
			target = "Lcom/mojang/blaze3d/vertex/VertexConsumer;vertex(FFFFFFFFFIIFFF)V"))
	private void photomode$face(VertexConsumer c, float x, float y, float z, float r, float g, float b, float a, float u, float v,
			int overlay, int light, float nx, float ny, float nz, Operation<Void> original) {
		int face = photomode$corner++ / 4;
		if ((photomode$skip >> face & 1) == 0) {
			original.call(c, x, y, z, r, g, b, a, u, v, overlay, light, nx, ny, nz);
		}
	}
}
