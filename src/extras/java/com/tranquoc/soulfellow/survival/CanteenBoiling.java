package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.AbstractCookingRecipe;
import net.minecraft.world.item.crafting.CampfireCookingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.item.crafting.SmeltingRecipe;
import net.minecraft.world.level.Level;

/** Đun Bi đông nước bẩn thành nước sạch (Lò nung, Lửa trại, Bếp). Chỉ nhận Bi đông còn nước bẩn; số ngụm giữ nguyên. */
public final class CanteenBoiling {
    private CanteenBoiling() {}

    public static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Soulfellow.id("canteen_smelting"), Smelting.SERIALIZER);
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Soulfellow.id("canteen_campfire_cooking"), Campfire.SERIALIZER);
    }

    static boolean boils(ItemStack stack) {
        return stack.getItem() instanceof CanteenItem && CanteenItem.dirty(stack) && CanteenItem.sips(stack) > 0;
    }

    static ItemStack boiled(ItemStack stack) {
        ItemStack clean = stack.copyWithCount(1); // giữ tên, phù phép...
        int used = clean.getDamageValue();
        CanteenItem.fill(clean, false);
        clean.setDamageValue(used);
        return clean;
    }

    public static final class Smelting extends SmeltingRecipe {
        public static final RecipeSerializer<SmeltingRecipe> SERIALIZER =
                new RecipeSerializer<>(cookingMapCodec(Smelting::new), cookingStreamCodec(Smelting::new));

        public Smelting(Recipe.CommonInfo info, AbstractCookingRecipe.CookingBookInfo book, Ingredient ingredient, ItemStackTemplate result,
                float experience, int time) {
            super(info, book, ingredient, result, experience, time);
        }

        @Override
        public boolean matches(SingleRecipeInput input, Level level) {
            return super.matches(input, level) && boils(input.item());
        }

        @Override
        public ItemStack assemble(SingleRecipeInput input) {
            return boiled(input.item());
        }

        @Override
        public RecipeSerializer<SmeltingRecipe> getSerializer() {
            return SERIALIZER;
        }
    }

    public static final class Campfire extends CampfireCookingRecipe {
        public static final RecipeSerializer<CampfireCookingRecipe> SERIALIZER =
                new RecipeSerializer<>(cookingMapCodec(Campfire::new), cookingStreamCodec(Campfire::new));

        public Campfire(Recipe.CommonInfo info, AbstractCookingRecipe.CookingBookInfo book, Ingredient ingredient, ItemStackTemplate result,
                float experience, int time) {
            super(info, book, ingredient, result, experience, time);
        }

        @Override
        public boolean matches(SingleRecipeInput input, Level level) {
            return super.matches(input, level) && boils(input.item());
        }

        @Override
        public ItemStack assemble(SingleRecipeInput input) {
            return boiled(input.item());
        }

        @Override
        public RecipeSerializer<CampfireCookingRecipe> getSerializer() {
            return SERIALIZER;
        }
    }
}
