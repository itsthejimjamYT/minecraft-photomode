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
 * The shift lens (Lens) moves the drawn projection off centre, and the culling projection the same way.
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
		if (state.projectionMatrix != null) {
			com.itsthejimjam.photomode.Lens.shift(state.projectionMatrix);
		}
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null && state.projectionMatrix != null) {
			state.projectionMatrix.mulLocal(t);
		}
	}

	//? if >=26.4 {
	/*@org.spongepowered.asm.mixin.injection.ModifyArg(method = "createCullFrustum", index = 1, at = @At(value = "INVOKE",
			target = "Lnet/minecraft/client/renderer/culling/Frustum;<init>(Lorg/joml/Matrix4fc;Lorg/joml/Matrix4f;)V"))
	private Matrix4f photomode$shiftCulling(Matrix4f projection) {
		return com.itsthejimjam.photomode.Lens.shiftCulling(projection);
	}
	*///?} else {
	@com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "createProjectionMatrixForCulling", at = @At("RETURN"))
	private Matrix4f photomode$shiftCulling(Matrix4f projection) {
		return com.itsthejimjam.photomode.Lens.shiftCulling(projection);
	}
	//?}
	//?} else if >=1.21.2 {
	/*@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(F)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$tile(Matrix4f projection) {
		com.itsthejimjam.photomode.Lens.shift(projection);
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null) {
			projection.mulLocal(t);
		}
		com.itsthejimjam.photomode.Mc.PROJECTION.set(projection);
		return projection;
	}

	/^ the culling projection: its own method from 1.21.10, before that the second getProjectionMatrix in renderLevel
	   (handed to LevelRenderer.prepareCullFrustum; read in 1.21.4 and 1.21.8) ^/
	//? if >=1.21.10 {
	/^@com.llamalad7.mixinextras.injector.ModifyReturnValue(method = "getProjectionMatrixForCulling", at = @At("RETURN"))
	private Matrix4f photomode$shiftCulling(Matrix4f projection) {
		return com.itsthejimjam.photomode.Lens.shiftCulling(projection);
	}
	^///?} else {
	/^@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(F)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$shiftCulling(Matrix4f projection) {
		return com.itsthejimjam.photomode.Lens.shiftCulling(projection);
	}
	^///?}
	*///?} else {
	/*/^ before 1.21.2 renderLevel asks for the projection twice: first the one drawn with, then (wider) the one culled with ^/
	//? if >=1.19.3 {
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$tile(Matrix4f projection) {
		com.itsthejimjam.photomode.Lens.shift(projection);
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null) {
			projection.mulLocal(t);
		}
		com.itsthejimjam.photomode.Mc.PROJECTION.set(projection);
		return projection;
	}

	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$shiftCulling(Matrix4f projection) {
		return com.itsthejimjam.photomode.Lens.shiftCulling(projection);
	}
	//?} else {
	/^// before 1.19.3 the game's matrices are its own (com.mojang.math): worked on as JOML and put back
	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 0,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lcom/mojang/math/Matrix4f;"))
	private com.mojang.math.Matrix4f photomode$tile(com.mojang.math.Matrix4f game) {
		Matrix4f projection = PmJoml.of(game);
		com.itsthejimjam.photomode.Lens.shift(projection);
		Matrix4f t = PhotoCapture.tileMatrix();
		if (t != null) {
			projection.mulLocal(t);
		}
		com.itsthejimjam.photomode.Mc.PROJECTION.set(projection);
		return PmJoml.mc(projection);
	}

	@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE", ordinal = 1,
			target = "Lnet/minecraft/client/renderer/GameRenderer;getProjectionMatrix(D)Lcom/mojang/math/Matrix4f;"))
	private com.mojang.math.Matrix4f photomode$shiftCulling(com.mojang.math.Matrix4f game) {
		return PmJoml.mc(com.itsthejimjam.photomode.Lens.shiftCulling(PmJoml.of(game)));
	}
	^///?}

	/^ the free camera's roll (1.21 and 1.21.1: in the camera's rotation already, FreeCamCameraMixin): before 1.21 the view is built from the camera's two angles, not its rotation, so the roll
	   (which FreeCamCameraMixin puts into that rotation) is added here, about the view's own z (1.18.2 / 1.19.2 / 1.20.4 / 1.20.6 read) ^/
	//? if >=1.20.5 && <1.21 {
	/^@com.llamalad7.mixinextras.injector.ModifyExpressionValue(method = "renderLevel", at = @At(value = "INVOKE",
			target = "Lorg/joml/Matrix4f;rotationXYZ(FFF)Lorg/joml/Matrix4f;"))
	private Matrix4f photomode$roll(Matrix4f view) {
		float roll = com.itsthejimjam.photomode.FreeCam.floating() ? com.itsthejimjam.photomode.FreeCam.roll() : 0.0f;
		return roll == 0.0f ? view : view.rotateLocalZ((float) Math.toRadians(-roll));
	}
	^///?} else if >=1.19.3 && <1.20.5 {
	/^@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getXRot()F"))
	private void photomode$roll(float partialTicks, long nanos, com.mojang.blaze3d.vertex.PoseStack pose, CallbackInfo ci) {
		float roll = com.itsthejimjam.photomode.FreeCam.floating() ? com.itsthejimjam.photomode.FreeCam.roll() : 0.0f;
		if (roll != 0.0f) {
			pose.mulPose(com.mojang.math.Axis.ZP.rotationDegrees(-roll));
		}
	}
	^///?} else if <1.19.3 {
	/^@Inject(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;getXRot()F"))
	private void photomode$roll(float partialTicks, long nanos, com.mojang.blaze3d.vertex.PoseStack pose, CallbackInfo ci) {
		float roll = com.itsthejimjam.photomode.FreeCam.floating() ? com.itsthejimjam.photomode.FreeCam.roll() : 0.0f;
		if (roll != 0.0f) {
			pose.mulPose(com.mojang.math.Vector3f.ZP.rotationDegrees(-roll));
		}
	}
	^///?}
	*///?}
}
