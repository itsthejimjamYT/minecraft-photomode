package com.itsthejimjam.photomode.test.harness.mixin;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

import net.minecraft.client.gui.components.CycleButton;
import net.minecraft.network.chat.Component;

@Mixin(CycleButton.class)
public interface CycleButtonAccess {
	@Accessor("name")
	Component pm$name();
}
