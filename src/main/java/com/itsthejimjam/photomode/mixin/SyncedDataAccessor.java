package com.itsthejimjam.photomode.mixin;

import net.minecraft.network.syncher.SynchedEntityData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gameplay takes: every synced value of an entity (the game only hands out the changed ones, once). */
@Mixin(SynchedEntityData.class)
public interface SyncedDataAccessor {
	@Accessor("itemsById")
	SynchedEntityData.DataItem<?>[] photomode$items();
}
