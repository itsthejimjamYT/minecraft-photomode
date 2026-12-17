package com.itsthejimjam.photomode.mixin;

//? if forge {
/*import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.renderer.GameRenderer;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.ModifyArg;

/^* Forge only (left out of the other loaders' mixin list): after the camera is placed, Forge's GameRenderer sets its
 rotation again from ViewportEvent.ComputeCameraAngles, whose roll starts at 0, so the roll FreeCamCameraMixin gave the
 floating camera was lost for the world (the light pass and backdrop still used it). The roll goes into that call. ^/
@Mixin(GameRenderer.class)
public class ForgeCameraRollMixin {
	//? if >=26.3 {
	/^@ModifyArg(method = {"update", "extractCamera"}, at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FFF)V"), index = 2)^/
	//?} else
	@ModifyArg(method = "renderLevel", at = @At(value = "INVOKE", target = "Lnet/minecraft/client/Camera;setRotation(FFF)V"), index = 2)
	private float photomode$keepRoll(float roll) {
		return FreeCam.floating() ? roll + FreeCam.roll() : roll;
	}
}
*///?}
