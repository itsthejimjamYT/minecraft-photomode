package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.Camera;
import net.minecraft.world.phys.Vec3;

import org.joml.Quaternionf;
import org.joml.Vector3f;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Puts the game's camera where the floating camera is, right after the game placed it on
 * the player, so culling, sound and everything drawn follow the new view. Marks the
 * camera as detached so the player's own body is drawn.
 */
@Mixin(Camera.class)
public abstract class FreeCamCameraMixin {
	@Shadow private Vec3 position;
	@Shadow private float xRot;
	@Shadow private float yRot;
	@Shadow private boolean detached;
	//? if >=26.1 {
	@Shadow private int matrixPropertiesDirty;
	//?}
	//? if >=1.19.3 {
	@Shadow @Final private Quaternionf rotation;
	@Shadow @Final private Vector3f up;
	@Shadow @Final private Vector3f left;
	//?} else {
	/*@Shadow @Final private com.mojang.math.Quaternion rotation;   /^ the game's own maths before 1.19.3 ^/
	@Shadow @Final private com.mojang.math.Vector3f up;
	@Shadow @Final private com.mojang.math.Vector3f left;
	*///?}

	@Shadow protected abstract void setRotation(float yRot, float xRot);

	@Shadow protected abstract void setPosition(double x, double y, double z);

	//? if >=26.1 {
	@Inject(method = "alignWithEntity(F)V", at = @At("TAIL"))
	private void photomode$floatCamera(float partialTicks, CallbackInfo ci) {
	//?} else
	/*@Inject(method = "setup", at = @At("TAIL"))
	private void photomode$floatCamera(CallbackInfo ci) {*/
		if (!FreeCam.floating()) {
			com.itsthejimjam.photomode.Takes.frame();
			double[] test = com.itsthejimjam.photomode.Takes.testCam;
			if (test != null) {
				this.setPosition(test[0], test[1], test[2]);
				this.setRotation((float) test[3], (float) test[4]);
				this.detached = true;
			}
			com.itsthejimjam.photomode.FreeCam.testStamp(this.position.x, this.position.y, this.position.z);
			return;
		}
		Vec3 eye = this.position;
		FreeCam.frame(this.position, this.yRot, this.xRot);
		com.itsthejimjam.photomode.Takes.frame();
		this.setPosition(FreeCam.x(), FreeCam.y(), FreeCam.z());
		this.setRotation(FreeCam.yaw(), FreeCam.pitch());
		float roll = FreeCam.roll();
		if (roll != 0.0f) {
			// the camera's own axes: forward -z, left -x from 1.21; before that forward +z, left +x (1.18.2 / 1.19.2 /
			// 1.20.4 / 1.20.6 / 1.21.1 read), so the same roll is the other way round about its z there
			//? if >=1.21 {
			this.rotation.rotateZ((float) Math.toRadians(roll));
			this.rotation.transform(0.0f, 1.0f, 0.0f, this.up);
			this.rotation.transform(-1.0f, 0.0f, 0.0f, this.left);
			//?} else if >=1.19.3 {
			/*this.rotation.rotateZ((float) Math.toRadians(-roll));
			this.rotation.transform(0.0f, 1.0f, 0.0f, this.up);
			this.rotation.transform(1.0f, 0.0f, 0.0f, this.left);
			*///?} else {
			/*this.rotation.mul(com.mojang.math.Vector3f.ZP.rotationDegrees(-roll));
			this.up.set(0.0f, 1.0f, 0.0f);
			this.up.transform(this.rotation);
			this.left.set(1.0f, 0.0f, 0.0f);
			this.left.transform(this.rotation);
			*///?}
			//? if >=26.1
			this.matrixPropertiesDirty |= 3;
		}
		// Starting in first person the camera sits inside the player's head: the body is drawn
		// only once the camera has left it (0.75 block from the eyes; the head is 0.5 wide).
		// (the head as it stands in the picture: the Studio can have moved your character away from the camera)
		double[] head = com.itsthejimjam.photomode.Takes.shown() ? null : com.itsthejimjam.photomode.Studio.ownHead();
		double hx = head != null ? head[0] : eye.x, hy = head != null ? head[1] : eye.y, hz = head != null ? head[2] : eye.z;
		double dx = FreeCam.x() - hx, dy = FreeCam.y() - hy, dz = FreeCam.z() - hz;
		this.detached = this.detached || dx * dx + dy * dy + dz * dz > 0.75 * 0.75;
		FreeCam.testStamp(FreeCam.x(), FreeCam.y(), FreeCam.z());
	}
}
