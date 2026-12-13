package com.itsthejimjam.photomode.mixin;

import net.minecraft.world.entity.Display;
import net.minecraft.world.item.ItemStack;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Invoker;

/** Studio items: which item a placed item shows. */
@Mixin(Display.ItemDisplay.class)
public interface ItemDisplayInvoker {
	@Invoker("setItemStack")
	void photomode$setItemStack(ItemStack stack);
}
