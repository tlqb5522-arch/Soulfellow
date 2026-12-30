package com.tranquoc.soulfellow.survival;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;

/** Nâng cấp Bi đông ở Bàn chế tạo: giữ đúng số ngụm đang có, nước sạch hay bẩn, tên riêng, phù phép. */
public final class CanteenUpgrade extends ShapedRecipe {
    private static final MapCodec<ShapedRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(i -> i.group(
            Recipe.CommonInfo.MAP_CODEC.forGetter(r -> ((CanteenUpgrade) r).commonInfo),
            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(r -> ((CanteenUpgrade) r).bookInfo),
            ShapedRecipePattern.MAP_CODEC.forGetter(r -> ((CanteenUpgrade) r).shape),
            ItemStackTemplate.CODEC.fieldOf("result").forGetter(r -> ((CanteenUpgrade) r).upgraded)
    ).apply(i, CanteenUpgrade::new));
    private static final StreamCodec<RegistryFriendlyByteBuf, ShapedRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, r -> ((CanteenUpgrade) r).commonInfo,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, r -> ((CanteenUpgrade) r).bookInfo,
            ShapedRecipePattern.STREAM_CODEC, r -> ((CanteenUpgrade) r).shape,
            ItemStackTemplate.STREAM_CODEC, r -> ((CanteenUpgrade) r).upgraded,
            CanteenUpgrade::new);
    public static final RecipeSerializer<ShapedRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    private final ShapedRecipePattern shape;
    private final ItemStackTemplate upgraded;

    public CanteenUpgrade(Recipe.CommonInfo info, CraftingRecipe.CraftingBookInfo book, ShapedRecipePattern shape, ItemStackTemplate upgraded) {
        super(info, book, shape, upgraded);
        this.shape = shape;
        this.upgraded = upgraded;
    }

    public static void register() {
        Registry.register(BuiltInRegistries.RECIPE_SERIALIZER, Soulfellow.id("canteen_upgrade"), SERIALIZER);
    }

    @Override
    public ItemStack assemble(CraftingInput input) {
        ItemStack result = super.assemble(input);
        for (ItemStack old : input.items()) {
            if (old.getItem() instanceof CanteenItem) {
                ItemStack bigger = old.transmuteCopy(result.getItem(), 1);
                CanteenItem.setSips(bigger, CanteenItem.sips(old));
                return bigger;
            }
        }
        return result;
    }

    @Override
    public RecipeSerializer<ShapedRecipe> getSerializer() {
        return SERIALIZER;
    }
}
