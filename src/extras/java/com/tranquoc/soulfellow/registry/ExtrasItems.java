package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.block.SeasonalAlmanacBlock;
import com.tranquoc.soulfellow.mc.McSounds;
import net.fabricmc.fabric.api.creativetab.v1.CreativeModeTabEvents;
import net.minecraft.core.Registry;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.CreativeModeTabs;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemUseAnimation;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.equipment.ArmorType;
import net.minecraft.world.item.equipment.EquipmentAssets;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.material.MapColor;

// Vật phẩm, khối của Soulfellow Extras. Giữ tên soulfellow:... như trước khi tách, để thế giới cũ không mất đồ.
public final class ExtrasItems {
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

    // Bi đông: cả chồng chai trong một ô túi (múc ở sông hồ / vạc nước đang đun). Bậc này là đồng, mỗi bậc sau thêm 8 ngụm.
    public static final Item CANTEEN = canteen("canteen", com.tranquoc.soulfellow.survival.CanteenItem.SIPS, new Item.Properties());
    public static final Item IRON_CANTEEN = canteen("iron_canteen", 16, new Item.Properties());
    public static final Item GOLDEN_CANTEEN = canteen("golden_canteen", 24, new Item.Properties());
    public static final Item AMETHYST_CANTEEN = canteen("amethyst_canteen", 32, new Item.Properties());
    public static final Item EMERALD_CANTEEN = canteen("emerald_canteen", 40, new Item.Properties());
    public static final Item LAPIS_CANTEEN = canteen("lapis_canteen", 48, new Item.Properties());
    public static final Item REDSTONE_CANTEEN = canteen("redstone_canteen", 56, new Item.Properties());
    public static final Item DIAMOND_CANTEEN = canteen("diamond_canteen", 64, new Item.Properties());
    public static final Item NETHERITE_CANTEEN = canteen("netherite_canteen", 72, new Item.Properties().fireResistant());

    private static Item canteen(String name, int sips, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Soulfellow.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new com.tranquoc.soulfellow.survival.CanteenItem(properties.setId(key), sips));
    }

    // Đồ chống nóng (Temperature). Đồ vải: mỏng, thoáng, nhuộm màu được, gần như không đỡ đòn.
    private static final net.minecraft.world.item.equipment.ArmorMaterial CLOTH = new net.minecraft.world.item.equipment.ArmorMaterial(6,
            java.util.Map.of(ArmorType.BOOTS, 1, ArmorType.LEGGINGS, 1, ArmorType.CHESTPLATE, 1, ArmorType.HELMET, 1, ArmorType.BODY, 1), 15,
            SoundEvents.ARMOR_EQUIP_LEATHER, 0.0F, 0.0F, net.minecraft.tags.TagKey.create(Registries.ITEM, Soulfellow.id("repairs_cloth")),
            ResourceKey.create(EquipmentAssets.ROOT_ID, Soulfellow.id("cloth")));
    public static final Item CLOTH_SHIRT = item("cloth_shirt", new Item.Properties().humanoidArmor(CLOTH, ArmorType.CHESTPLATE));
    public static final Item CLOTH_TROUSERS = item("cloth_trousers", new Item.Properties().humanoidArmor(CLOTH, ArmorType.LEGGINGS));
    public static final Item CLOTH_SHOES = item("cloth_shoes", new Item.Properties().humanoidArmor(CLOTH, ArmorType.BOOTS));
    // Nón lá: không có hình giáp nên game vẽ luôn mô hình vật phẩm trên đầu.
    public static final Item CONICAL_HAT = item("conical_hat", new Item.Properties().durability(120).enchantable(10)
            .repairable(net.minecraft.tags.TagKey.create(Registries.ITEM, Soulfellow.id("hat_straw")))
            .component(DataComponents.EQUIPPABLE, Equippable.builder(EquipmentSlot.HEAD).setEquipSound(SoundEvents.ARMOR_EQUIP_LEATHER).build()));

    private static Item item(String name, Item.Properties properties) {
        ResourceKey<Item> key = ResourceKey.create(Registries.ITEM, Soulfellow.id(name));
        return Registry.register(BuiltInRegistries.ITEM, key, new Item(properties.setId(key)));
    }

    public static final ResourceKey<Block> SEASONAL_ALMANAC_KEY = ResourceKey.create(Registries.BLOCK, Soulfellow.id("seasonal_almanac"));

    public static final Block SEASONAL_ALMANAC = new SeasonalAlmanacBlock(McSounds.sound(BlockBehaviour.Properties.of()
            .setId(SEASONAL_ALMANAC_KEY)
            .mapColor(MapColor.WOOD)
            .strength(1.0F)
            .noOcclusion(), McSounds.SetName.WOOD));

    private ExtrasItems() {
    }

    public static void init() {
        ModBlocks.register(SEASONAL_ALMANAC_KEY, SEASONAL_ALMANAC);
        ModSounds.init();
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FOOD_AND_DRINKS)
                .register(output -> {
                    output.accept(DIRTY_WATER);
                    output.accept(CANTEEN);
                    output.accept(IRON_CANTEEN);
                    output.accept(GOLDEN_CANTEEN);
                    output.accept(AMETHYST_CANTEEN);
                    output.accept(EMERALD_CANTEEN);
                    output.accept(LAPIS_CANTEEN);
                    output.accept(REDSTONE_CANTEEN);
                    output.accept(DIAMOND_CANTEEN);
                    output.accept(NETHERITE_CANTEEN);
                });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.COMBAT)
                .register(output -> {
                    output.accept(CONICAL_HAT);
                    output.accept(CLOTH_SHIRT);
                    output.accept(CLOTH_TROUSERS);
                    output.accept(CLOTH_SHOES);
                });
        CreativeModeTabEvents.modifyOutputEvent(CreativeModeTabs.FUNCTIONAL_BLOCKS)
                .register(output -> output.accept(SEASONAL_ALMANAC));
    }
}
