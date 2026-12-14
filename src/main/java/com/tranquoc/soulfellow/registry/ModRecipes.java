package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.recipe.BondBraceletRecipe;
import com.tranquoc.soulfellow.recipe.BondUpgradeRecipe;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

// Loại công thức riêng của mod.
public final class ModRecipes {
    private ModRecipes() {
    }

    public static void init() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Soulfellow.id("bond_upgrade"), BondUpgradeRecipe.SERIALIZER);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Soulfellow.id("bond_bracelet"), BondBraceletRecipe.SERIALIZER);
    }
}
