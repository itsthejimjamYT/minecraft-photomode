package com.itsthejimjam.photomode.test;

//? if fabric {
import net.fabricmc.api.ModInitializer;
//?} else if neoforge {
/*import net.neoforged.bus.api.IEventBus;
import net.neoforged.fml.common.Mod;
import net.neoforged.neoforge.registries.RegisterEvent;
*///?} else {
/*import net.minecraftforge.fml.common.Mod;
import net.minecraftforge.fml.javafmlmod.FMLJavaModLoadingContext;
import net.minecraftforge.registries.RegisterEvent;
*///?}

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
//? if fabric {
public class TestItems implements ModInitializer {
//?} else if neoforge {
/*@Mod("photomode_test")
public class TestItems {
*///?} else {
/*@Mod("photomode_test")
public class TestItems {
*///?}
	private static Item item(ResourceKey<Item> key, String model, Equippable worn) {
		var p = new Item.Properties().setId(key).component(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace(model));
		if (worn != null) {
			p = p.component(DataComponents.EQUIPPABLE, worn);
		}
		return new Item(p);
	}

	private static void addAll(java.util.function.BiConsumer<ResourceKey<Item>, java.util.function.Supplier<Item>> add) {
		var sword = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("othermod", "test_sword"));
		add.accept(sword, () -> item(sword, "golden_sword", null));
		var helmet = ResourceKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("othermod", "test_helmet"));
		add.accept(helmet, () -> item(helmet, "golden_helmet", Equippable.builder(EquipmentSlot.HEAD).setAsset(EquipmentAssets.GOLD).build()));
	}

	//? if fabric {
	@Override
	public void onInitialize() {
		addAll((key, item) -> Registry.register(BuiltInRegistries.ITEM, key, item.get()));
	}
	//?} else if neoforge {
	/*// the game's registries take new entries only in their RegisterEvent here
	public TestItems(IEventBus modBus) {
		modBus.addListener(RegisterEvent.class, e -> {
			if (e.getRegistryKey().equals(Registries.ITEM)) {
				addAll((key, item) -> e.register(Registries.ITEM, key.identifier(), item));
			}
		});
	}
	*///?} else {
	/*// the game's registries take new entries only in their RegisterEvent here
	public TestItems(FMLJavaModLoadingContext context) {
		RegisterEvent.getBus(context.getModBusGroup()).addListener(e -> {
			if (e.getRegistryKey().equals(Registries.ITEM)) {
				addAll((key, item) -> e.register(Registries.ITEM, key.identifier(), item));
			}
		});
	}
	*///?}
}
