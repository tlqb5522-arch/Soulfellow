package com.tranquoc.soulfellow.recipe;

import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.item.BraceletStyle;
import com.tranquoc.soulfellow.registry.ModComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.ShapedRecipe;
import net.minecraft.world.item.crafting.ShapedRecipePattern;
import net.minecraft.world.level.Level;

// Chế Vòng liên kết: một công thức có hình như công thức thường (data/soulfellow/recipe/bond_bracelet.json,
// ô Ván nhận #minecraft:planks, ô đá nhận #soulfellow:bracelet_stones), thêm hai luật:
// mọi Ván phải cùng một loại, mọi đá cùng một loại; vòng ra mang kiểu "<gỗ>/<đá>" (BraceletStyle) theo đúng đồ đã dùng.
// Sách công thức chỉ có một ô, bấm vào thì lấy Ván / đá đang có trong túi.
public class BondBraceletRecipe extends ShapedRecipe {
    public static final MapCodec<BondBraceletRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(
            i -> i.group(
                            Recipe.CommonInfo.MAP_CODEC.forGetter(o -> o.commonInfo),
                            CraftingRecipe.CraftingBookInfo.MAP_CODEC.forGetter(o -> o.bookInfo),
                            ShapedRecipePattern.MAP_CODEC.forGetter(o -> o.ownPattern),
                            ItemStackTemplate.CODEC.fieldOf("result").forGetter(o -> o.ownResult)
                    )
                    .apply(i, BondBraceletRecipe::new)
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, BondBraceletRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, o -> o.commonInfo,
            CraftingRecipe.CraftingBookInfo.STREAM_CODEC, o -> o.bookInfo,
            ShapedRecipePattern.STREAM_CODEC, o -> o.ownPattern,
            ItemStackTemplate.STREAM_CODEC, o -> o.ownResult,
            BondBraceletRecipe::new
    );
    // ShapedRecipe.getSerializer() trả RecipeSerializer<ShapedRecipe>, nên ép kiểu (mọi bản ghi qua đây đều là BondBraceletRecipe).
    @SuppressWarnings({"unchecked", "rawtypes"})
    public static final RecipeSerializer<ShapedRecipe> SERIALIZER =
            (RecipeSerializer) new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    private final ShapedRecipePattern ownPattern;
    private final ItemStackTemplate ownResult;

    public BondBraceletRecipe(Recipe.CommonInfo commonInfo, CraftingRecipe.CraftingBookInfo bookInfo,
                              ShapedRecipePattern pattern, ItemStackTemplate result) {
        super(commonInfo, bookInfo, pattern, result);
        this.ownPattern = pattern;
        this.ownResult = result;
    }

    @Override
    public RecipeSerializer<ShapedRecipe> getSerializer() {
        return SERIALIZER;
    }

    @Override
    public boolean matches(final CraftingInput input, final Level level) {
        return super.matches(input, level) && style(input) != null;
    }

    @Override
    public ItemStack assemble(final CraftingInput input) {
        ItemStack result = super.assemble(input);
        String style = style(input);
        if (style != null) {
            result.set(ModComponents.BRACELET_STYLE, style);
        }
        return result;
    }

    // "<gỗ>/<đá>" nếu mọi Ván cùng loại và mọi đá cùng loại (và đều nằm trong danh sách kiểu vòng), không thì null.
    private static String style(CraftingInput input) {
        Item planks = null;
        Item stone = null;
        for (ItemStack stack : input.items()) {
            if (stack.isEmpty() || stack.is(net.minecraft.world.item.Items.STRING)) {
                continue;
            }
            Item item = stack.getItem();
            if (stack.is(ItemTags.PLANKS)) {
                if (planks != null && planks != item) {
                    return null;
                }
                planks = item;
            } else {
                if (stone != null && stone != item) {
                    return null;
                }
                stone = item;
            }
        }
        if (planks == null || stone == null) {
            return null;
        }
        String plankId = BuiltInRegistries.ITEM.getKey(planks).getPath();
        String wood = plankId.endsWith("_planks") ? plankId.substring(0, plankId.length() - "_planks".length()) : plankId;
        String style = wood + "/" + BuiltInRegistries.ITEM.getKey(stone).getPath();
        // Ván / đá của mod khác (không có ảnh riêng) thì vẫn chế được, vòng hiện kiểu mặc định.
        return BraceletStyle.valid(style).equals(style) ? style : BraceletStyle.DEFAULT;
    }
}
