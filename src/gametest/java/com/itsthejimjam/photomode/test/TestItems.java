package com.itsthejimjam.photomode.test;

import net.fabricmc.api.ModInitializer;

import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;

/** Another mod's sword and helmet, in no creative tab, for the Gear rows' test (drawn with the game's own looks). */
public class TestItems implements ModInitializer {
	private static void add(String name, String model, Equippable worn) {
		var key = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("othermod", name));
		var p = new Item.Properties().setId(key).component(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace(model));
		if (worn != null) {
			p = p.component(DataComponents.EQUIPPABLE, worn);
		}
		Registry.register(BuiltInRegistries.ITEM, key, new Item(p));
	}

	@Override
	public void onInitialize() {
		add("test_sword", "golden_sword", null);
		add("test_helmet", "golden_helmet", Equippable.builder(EquipmentSlot.HEAD).setAsset(EquipmentAssets.GOLD).build());
	}
}
