package com.itsthejimjam.photomode.mixin;

import net.minecraft.network.syncher.SynchedEntityData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gameplay takes: every synced value of an entity (the game only hands out the changed ones, once). Takes.syncedItems. */
@Mixin(SynchedEntityData.class)
public interface SyncedDataAccessor {
	//? if >=1.20.5 {
	@Accessor("itemsById")
	SynchedEntityData.DataItem<?>[] photomode$items();
	//?} else {
	/*// before 1.20.5 a map by id (1.20.1 / 1.20.4 read; an array in 1.20.6): Takes.syncedItems makes the array
	@Accessor("itemsById")
	it.unimi.dsi.fastutil.ints.Int2ObjectMap<SynchedEntityData.DataItem<?>> photomode$itemMap();
	*///?}
}
