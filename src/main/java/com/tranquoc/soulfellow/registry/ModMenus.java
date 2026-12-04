package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.flag.FeatureFlags;
import net.minecraft.world.inventory.MenuType;

public final class ModMenus {

    public static final MenuType<SoulfellowMenu> SOULFELLOW = Registry.register(
            BuiltInRegistries.MENU,
            Soulfellow.id("soulfellow"),
            new MenuType<>(SoulfellowMenu::new, FeatureFlags.VANILLA_SET));

    private ModMenus() {}

    public static void init() {
        Soulfellow.LOGGER.debug("Registered Soulfellow menu");
    }
}