package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;
import com.itsthejimjam.photomode.PhotoCapture;

import net.minecraft.client.Minecraft;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/**
 * Photo mode's mouse-look takeover for the local player, trimmed from the camera's own
 * {@code PlayerFreezeMixin} (no drone, so only the capture-freeze and focus-pick
 * branches apply): aim is frozen for the duration of a capture (a high-res grab spans
 * several frames, and mouse motion mid-shutter must not shift the framing), and while
 * picking a focus point the mouse drives the reticle instead of the view.
 */
@Mixin(Entity.class)
public class PlayerFreezeMixin {

	@Inject(method = "turn(DD)V", at = @At("HEAD"), cancellable = true)
	private void photomode$redirectTurn(double yaw, double pitch, CallbackInfo ci) {
		if (!photomode$isPhotoPlayer()) {
			return;
		}
		if (PhotoCapture.wantsBigFrame()) {
			ci.cancel();
			return;
		}
		if (FilterSession.isFocusPicking()) {
			FilterSession.moveCursor(yaw, pitch);
			ci.cancel();
			return;
		}
		if (FreeCam.floating()) {
			FreeCam.look(yaw, pitch);
			ci.cancel();
		}
		// Otherwise fall through — the player turns their head normally.
	}

	private boolean photomode$isPhotoPlayer() {
		return FilterSession.isActive() && (Entity) (Object) this == Minecraft.getInstance().player;
	}
}
