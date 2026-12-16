package com.itsthejimjam.photomode.test;

import net.fabricmc.api.ModInitializer;

import net.minecraft.core.Registry;
//? if >=1.21.2
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
//? if >=1.21.2 {
import net.minecraft.core.registries.Registries;
//?}
import net.minecraft.resources.Identifier;
//? if >=1.21.2 {
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.entity.EquipmentSlot;
//?}
import net.minecraft.world.item.Item;
//? if >=1.21.2 {
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
//?}

/** Another mod's sword and helmet, in no creative tab, for the Gear rows' test (drawn with the game's own looks). */
public class TestItems implements ModInitializer {
	//? if >=1.21.2 {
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
	//?} else {
	/*private static void add(String name, Item item) {
		Registry.register(BuiltInRegistries.ITEM, Identifier.fromNamespaceAndPath("othermod", name), item);
	}

	/^ Before 1.21.2 an item's looks come from its id (the models in assets/othermod/models/item, whose parents are the
	   golden sword's and helmet's), and only an ArmorItem is worn on the head and drawn there: one of gold's material. ^/
	@Override
	public void onInitialize() {
		add("test_sword", new Item(new Item.Properties()));
		add("test_helmet", new net.minecraft.world.item.ArmorItem(net.minecraft.world.item.ArmorMaterials.GOLD,
				net.minecraft.world.item.ArmorItem.Type.HELMET, new Item.Properties()));
	}
	*///?}
}
