package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.item.BondTemplateItem;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.core.component.DataComponents;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;

public final class ModItems {
    public static final ResourceKey<Item> BOND_BRACELET_KEY =
            ResourceKey.create(Registries.ITEM, Soulfellow.id("bond_bracelet"));

    public static final Item BOND_BRACELET = Registry.register(
            BuiltInRegistries.ITEM,
            BOND_BRACELET_KEY,
            new BondBraceletItem(new Item.Properties()
                    .setId(BOND_BRACELET_KEY)
                    .stacksTo(1)
                    .component(ModComponents.BOND_TIER, ModComponents.MIN_TIER))
    );

    public static final ResourceKey<Item> BOND_TEMPLATE_KEY =
            ResourceKey.create(Registries.ITEM, Soulfellow.id("bond_template"));

    // Khuôn gắn kết: ô khuôn của Bàn rèn khi nâng bậc vòng.
    public static final Item BOND_TEMPLATE = Registry.register(
            BuiltInRegistries.ITEM,
            BOND_TEMPLATE_KEY,
            new BondTemplateItem(new Item.Properties().setId(BOND_TEMPLATE_KEY))
    );

    public static final ResourceKey<Item> DIRTY_WATER_KEY =
            ResourceKey.create(Registries.ITEM, Soulfellow.id("dirty_water"));

    // Chai nước bẩn: Chai thủy tinh múc ở sông hồ. Uống được nhưng dễ Buồn nôn; nung trong Lò / đun trên Lửa trại
    // thành Chai nước sạch.
    public static final Item DIRTY_WATER = Registry.register(
            BuiltInRegistries.ITEM,
            DIRTY_WATER_KEY,
            new Item(new Item.Properties()
                    .setId(DIRTY_WATER_KEY)
                    .stacksTo(16)
                    .component(DataComponents.CONSUMABLE, Consumable.builder()
                            .animation(ItemUseAnimation.DRINK)
                            .sound(SoundEvents.GENERIC_DRINK)
                            .hasConsumeParticles(false)
                            .build())
                    .usingConvertsTo(Items.GLASS_BOTTLE))
    );

    private ModItems() {
    }

    public static void init() {
        Soulfellow.LOGGER.debug("Registered item {} (in registry: {})",
                BuiltInRegistries.ITEM.getKey(BOND_BRACELET),
                BuiltInRegistries.ITEM.containsKey(BOND_BRACELET_KEY));
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.TOOLS_AND_UTILITIES)
                .register(output -> {
                    output.accept(BOND_BRACELET);
                    output.accept(BOND_TEMPLATE);
                });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS)
                .register(output -> output.accept(DIRTY_WATER));
    }
}