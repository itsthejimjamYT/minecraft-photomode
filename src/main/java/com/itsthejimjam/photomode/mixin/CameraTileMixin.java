package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.PhotoCapture;

import net.minecraft.client.Camera;
import net.minecraft.client.renderer.state.level.CameraRenderState;

import org.joml.Matrix4f;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * A tiled photo draws one part of the picture a frame: the projection the frame is drawn with is narrowed to that
 * part here (the camera itself, and what the game culls for, stay those of the whole picture).
 */
@Mixin(Camera.class)
public class CameraTileMixin {

	@Inject(method = "extractRenderState(Lnet/minecraft/client/renderer/state/level/CameraRenderState;F)V", at = @At("TAIL"))
	private void photomode$tile(CameraRenderState state, float partialTick, CallbackInfo ci) {
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null && state.projectionMatrix != null) {
			state.projectionMatrix.mulLocal(t);
		}
	}
}
