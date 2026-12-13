package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.FilterSession;
import com.itsthejimjam.photomode.FreeCam;

import net.minecraft.client.renderer.texture.TextureManager;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/** Freeze Time: the game's moving textures (water, lava, fire) stand still too. */
@Mixin(TextureManager.class)
public class WorldFreezeMixin {
	@Inject(method = "tick", at = @At("HEAD"), cancellable = true)
	private void photomode$holdTextures(CallbackInfo ci) {
		if (FilterSession.isActive() && FreeCam.worldFrozen()) {
			ci.cancel();
		}
	}
}
