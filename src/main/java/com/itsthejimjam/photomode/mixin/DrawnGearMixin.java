//? if >=1.21.5 {
package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/** Studio's Gear rows on your own character: only the picture is told, what you wear is not touched. */
@Mixin(LivingEntity.class)
public abstract class DrawnGearMixin {
	@Inject(method = "getItemBySlot", at = @At("HEAD"), cancellable = true)
	private void photomode$drawn(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack s = Studio.drawnGear((LivingEntity) (Object) this, slot);
		if (s != null) {
			cir.setReturnValue(s);
		}
	}
}
//?} else {
/*package com.itsthejimjam.photomode.mixin;

import com.itsthejimjam.photomode.Studio;

import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

/^* Studio's Gear rows on your own character: only the picture is told, what you wear is not touched. (Before 1.21.5
 *  LivingEntity's getItemBySlot has no body: the player's own one is asked.) ^/
@Mixin(Player.class)
public abstract class DrawnGearMixin {
	@Inject(method = "getItemBySlot", at = @At("HEAD"), cancellable = true)
	private void photomode$drawn(EquipmentSlot slot, CallbackInfoReturnable<ItemStack> cir) {
		ItemStack s = Studio.drawnGear((Player) (Object) this, slot);
		if (s != null) {
			cir.setReturnValue(s);
		}
	}
}
*///?}
