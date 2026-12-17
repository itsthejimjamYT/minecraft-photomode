//? if <1.19.4 {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.legacy.PropItem;
import com.mojang.blaze3d.vertex.PoseStack;

import net.minecraft.client.renderer.MultiBufferSource;
import net.minecraft.client.renderer.entity.ItemEntityRenderer;
import net.minecraft.world.entity.item.ItemEntity;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

/^* Studio items before 1.19.4 (no display entities): our stand-in is drawn as a display draws an item (legacy/PropItem). ^/
@Mixin(ItemEntityRenderer.class)
public abstract class PropItemMixin {
	@Inject(method = "render(Lnet/minecraft/world/entity/item/ItemEntity;FFLcom/mojang/blaze3d/vertex/PoseStack;Lnet/minecraft/client/renderer/MultiBufferSource;I)V",
			at = @At("HEAD"), cancellable = true)
	private void photomode$prop(ItemEntity entity, float yaw, float delta, PoseStack pose, MultiBufferSource buffers, int light,
			CallbackInfo ci) {
		if (entity instanceof PropItem p) {
			p.draw(pose, buffers, light);
			ci.cancel();
		}
	}
}
*///?}
