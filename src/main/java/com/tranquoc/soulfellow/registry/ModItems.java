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
import net.minecraft.world.item.Item;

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

    public static final ResourceKey<Item> BLUEPRINT_KEY =
            ResourceKey.create(Registries.ITEM, Soulfellow.id("blueprint"));

    // Beta 2: Bản vẽ — chọn mẫu công trình, đặt góc, đưa cho bạn đồng hành xây.
    public static final Item BLUEPRINT = Registry.register(
            BuiltInRegistries.ITEM,
            BLUEPRINT_KEY,
            new com.tranquoc.soulfellow.item.BlueprintItem(new Item.Properties().setId(BLUEPRINT_KEY).stacksTo(1))
    );

    // Beta 2: Huy hiệu nhân vật (chơi trò nhập vai): mỗi nghề chiến đấu một Huy hiệu.
    public static final java.util.Map<com.tranquoc.soulfellow.entity.CombatClass, Item> BADGES = badges();

    private static java.util.Map<com.tranquoc.soulfellow.entity.CombatClass, Item> badges() {
        java.util.Map<com.tranquoc.soulfellow.entity.CombatClass, Item> map =
                new java.util.EnumMap<>(com.tranquoc.soulfellow.entity.CombatClass.class);
        for (com.tranquoc.soulfellow.entity.CombatClass c : com.tranquoc.soulfellow.entity.CombatClass.values()) {
            if (c == com.tranquoc.soulfellow.entity.CombatClass.AUTO) {
                continue;
            }
            ResourceKey<Item> key = ResourceKey.create(Registries.ITEM,
                    Soulfellow.id("badge_" + c.name().toLowerCase(java.util.Locale.ROOT)));
            map.put(c, Registry.register(BuiltInRegistries.ITEM, key,
                    new com.tranquoc.soulfellow.item.ClassBadgeItem(c, new Item.Properties().setId(key).stacksTo(1))));
        }
        return java.util.Collections.unmodifiableMap(map);
    }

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
                    output.accept(BLUEPRINT);
                    BADGES.values().forEach(output::accept);
                });
    }
}