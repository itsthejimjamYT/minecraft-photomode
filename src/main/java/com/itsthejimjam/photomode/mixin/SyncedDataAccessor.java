package com.itsthejimjam.photomode.mixin;

import net.minecraft.network.syncher.SynchedEntityData;

import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

/** Gameplay takes: every synced value of an entity (the game only hands out the changed ones, once). McWorld.dataItems. */
@Mixin(SynchedEntityData.class)
public interface SyncedDataAccessor {
	//? if >=1.20.5 {
	@Accessor("itemsById")
	SynchedEntityData.DataItem<?>[] photomode$items();
	//?} else {
	/*@Accessor("itemsById")
	it.unimi.dsi.fastutil.ints.Int2ObjectMap<SynchedEntityData.DataItem<?>> photomode$items();
	*///?}
}
