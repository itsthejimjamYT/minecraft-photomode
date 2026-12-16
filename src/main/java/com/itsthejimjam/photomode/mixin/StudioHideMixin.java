package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;

import net.minecraft.client.renderer.culling.Frustum;
import net.minecraft.client.renderer.entity.EntityRenderDispatcher;
import net.minecraft.world.entity.Entity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Studio's Hide Players / Monsters / Villagers / Animals: those are not drawn while photo mode is up. */
@Mixin(EntityRenderDispatcher.class)
public abstract class StudioHideMixin {
	@Inject(method = "shouldRender", at = @At("HEAD"), cancellable = true)
	private <E extends Entity> void photomode$hide(E entity, Frustum culler, double x, double y, double z,
			//? if >=26.3
			/*float partialTick,*/
			CallbackInfoReturnable<Boolean> cir) {
		if (com.itsthejimjam.photomode.Takes.hides(entity) || Studio.hiddenInPicture(entity)) {
			cir.setReturnValue(false);
			return;
		}
		Boolean own = Studio.ownCull(entity, culler);
		if (own != null) {
			cir.setReturnValue(own);
		}
	}
}
