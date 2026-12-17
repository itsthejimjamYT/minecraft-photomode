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
//? if >=1.19
import net.minecraftforge.registries.RegisterEvent;
*///?}

import net.minecraft.core.Registry;
//? if >=1.21.2
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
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
//? if fabric {
public class TestItems implements ModInitializer {
//?} else if neoforge {
/*@Mod("photomode_test")
public class TestItems {
*///?} else {
/*@Mod("photomode_test")
public class TestItems {
*///?}
	//? if >=1.21.2 {
	private static Item item(ResourceKey<Item> key, String model, Equippable worn) {
		var p = new Item.Properties().setId(key).component(DataComponents.ITEM_MODEL, Identifier.withDefaultNamespace(model));
		if (worn != null) {
			p = p.component(DataComponents.EQUIPPABLE, worn);
		}
		return new Item(p);
	}
	//?}

	private static void addAll(java.util.function.BiConsumer<Identifier, java.util.function.Supplier<Item>> add) {
		var sword = Identifier.fromNamespaceAndPath("othermod", "test_sword");
		var helmet = Identifier.fromNamespaceAndPath("othermod", "test_helmet");
		//? if >=1.21.2 {
		add.accept(sword, () -> item(ResourceKey.create(Registries.ITEM, sword), "golden_sword", null));
		add.accept(helmet, () -> item(ResourceKey.create(Registries.ITEM, helmet), "golden_helmet",
				Equippable.builder(EquipmentSlot.HEAD).setAsset(EquipmentAssets.GOLD).build()));
		//?} else {
		/*// Before 1.21.2 an item's looks come from its id (the models in assets/othermod/models/item, whose parents are the
		// golden sword's and helmet's), and only an ArmorItem is worn on the head and drawn there: one of gold's material.
		add.accept(sword, () -> new Item(new Item.Properties()));
		//? if >=1.19.4 {
		add.accept(helmet, () -> new net.minecraft.world.item.ArmorItem(net.minecraft.world.item.ArmorMaterials.GOLD,
				net.minecraft.world.item.ArmorItem.Type.HELMET, new Item.Properties()));
		//?} else
		/^add.accept(helmet, () -> new net.minecraft.world.item.ArmorItem(net.minecraft.world.item.ArmorMaterials.GOLD, net.minecraft.world.entity.EquipmentSlot.HEAD, new Item.Properties()));^/
		*///?}
	}

	//? if fabric {
	@Override
	public void onInitialize() {
		addAll((id, item) -> Registry.register(BuiltInRegistries.ITEM, id, item.get()));
	}
	//?} else if neoforge {
	/*// the game's registries take new entries only in their RegisterEvent here
	public TestItems(IEventBus modBus) {
		modBus.addListener(RegisterEvent.class, e -> {
			if (e.getRegistryKey().equals(Registries.ITEM)) {
				addAll((id, item) -> e.register(Registries.ITEM, id, item));
			}
		});
	}
	*///?} else {
	/*// the game's registries take new entries only in their RegisterEvent here
	//? if >=1.21.6 {
	public TestItems(FMLJavaModLoadingContext context) {
		RegisterEvent.getBus(context.getModBusGroup()).addListener(e -> {
			if (e.getRegistryKey().equals(Registries.ITEM)) {
				addAll((id, item) -> e.register(Registries.ITEM, id, item));
			}
		});
	}
	//?} else if >=1.19 {
	/^public TestItems() {   // Forge 47: no-argument constructor, the mod's own event bus from the loading context
		FMLJavaModLoadingContext.get().getModEventBus().addListener((RegisterEvent e) -> {
			if (e.getRegistryKey().equals(Registries.ITEM)) {
				addAll((id, item) -> e.register(Registries.ITEM, id, item));
			}
		});
	}
	^///?} else {
	/^public TestItems() {   // Forge 40 (1.18.2): RegistryEvent.Register of the item registry; an entry carries its own name
		FMLJavaModLoadingContext.get().getModEventBus().addGenericListener(Item.class,
				(net.minecraftforge.event.RegistryEvent.Register<Item> e) -> addAll((id, item) -> e.getRegistry().register(item.get().setRegistryName(id))));
	}
	^///?}
	*///?}
}
