package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.PhotoCapture;

import net.minecraft.client.Camera;
//? if >=26.1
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
//? if >=26.1 {
@Mixin(Camera.class)
//?} else
/*@Mixin(net.minecraft.client.renderer.GameRenderer.class)*/
public class CameraTileMixin {

	//? if >=26.1 {
	//? if >=26.3 {
	/*@Inject(method = "extractRenderState", at = @At("TAIL"))
	private void photomode$tile(CameraRenderState state, net.minecraft.client.DeltaTracker delta, CallbackInfo ci) {
	*///?} else {
	@Inject(method = "extractRenderState(Lnet/minecraft/client/renderer/state/level/CameraRenderState;F)V", at = @At("TAIL"))
	private void photomode$tile(CameraRenderState state, float partialTick, CallbackInfo ci) {
	//?}
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null && state.projectionMatrix != null) {
			state.projectionMatrix.mulLocal(t);
		}
	}
	//?} else if >=1.21.2 {
	/*@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(F)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$tile(Matrix4f projection) {
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null) {
			projection.mulLocal(t);
		}
		com.itsthejimjam.photomode.Mc.PROJECTION.set(projection);
		return projection;
	}
	*///?} else {
	/*@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$tile(Matrix4f projection) {
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null) {
			projection.mulLocal(t);
		}
		com.itsthejimjam.photomode.Mc.PROJECTION.set(projection);
		return projection;
	}
	*///?}
}
