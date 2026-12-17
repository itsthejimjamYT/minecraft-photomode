//? if >=1.21.2 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.player.ClientInput;
import net.minecraft.client.player.KeyboardInput;
import net.minecraft.world.entity.player.Input;
import net.minecraft.world.phys.Vec2;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** While the camera floats the movement keys fly the camera: the player gets none of them. */
@Mixin(KeyboardInput.class)
public abstract class FreeCamInputMixin extends ClientInput {
	@Inject(method = "tick()V", at = @At("TAIL"))
	private void photomode$noPlayerMovement(CallbackInfo ci) {
		if (FreeCam.floating()) {
			this.keyPresses = Input.EMPTY;
			//? if >=1.21.5 {
			this.moveVector = Vec2.ZERO;
			//?} else {
			/*this.leftImpulse = 0.0f;
			this.forwardImpulse = 0.0f;
			*///?}
		}
	}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.player.Input;
import net.minecraft.client.player.KeyboardInput;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* While the camera floats the movement keys fly the camera: the player gets none of them. ^/
@Mixin(KeyboardInput.class)
public abstract class FreeCamInputMixin extends Input {
	//? if >=1.19 {
	@Inject(method = "tick(ZF)V", at = @At("TAIL"))
	//?} else
	/^@Inject(method = "tick(Z)V", at = @At("TAIL"))^/
	private void photomode$noPlayerMovement(CallbackInfo ci) {
		if (FreeCam.floating()) {
			this.up = false;
			this.down = false;
			this.left = false;
			this.right = false;
			this.jumping = false;
			this.shiftKeyDown = false;
			this.forwardImpulse = 0.0f;
			this.leftImpulse = 0.0f;
		}
	}
}
*///?}
