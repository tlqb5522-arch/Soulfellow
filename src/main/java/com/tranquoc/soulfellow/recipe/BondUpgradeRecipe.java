package com.tranquoc.soulfellow.recipe;

import com.mojang.serialization.Codec;
import com.mojang.serialization.MapCodec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModItems;
import java.util.List;
import java.util.Optional;
import java.util.UUID;
import net.minecraft.network.RegistryFriendlyByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeSerializer;
import net.minecraft.world.item.crafting.SimpleSmithingRecipe;
import net.minecraft.world.item.crafting.SmithingRecipeInput;
import net.minecraft.world.item.crafting.display.RecipeDisplay;
import net.minecraft.world.item.crafting.display.SlotDisplay;
import net.minecraft.world.item.crafting.display.SmithingRecipeDisplay;
import net.minecraft.world.level.Level;

// Nâng Vòng liên kết ở Bàn rèn: Khuôn gắn kết (ô trái) + vòng (ô giữa) + kim loại của bậc (ô phải).
// Chỉ khớp khi vòng đang đúng bậc ngay dưới "tier" và hảo cảm đã mở tới bậc đó (BOND_UNLOCKED trên vòng,
// hoặc đọc thẳng từ Companion nếu đang được tải). Kết quả giữ nguyên mọi dữ liệu của vòng, chỉ đổi bậc;
// Companion lên bậc theo vòng ở lần đồng bộ kế tiếp (BondBraceletItem.inventoryTick).
// Công thức nằm trong data/soulfellow/recipe/bond_upgrade_*.json, sửa được bằng data pack.
public class BondUpgradeRecipe extends SimpleSmithingRecipe {
    public static final MapCodec<BondUpgradeRecipe> MAP_CODEC = RecordCodecBuilder.mapCodec(
            i -> i.group(
                            Recipe.CommonInfo.MAP_CODEC.forGetter(o -> o.commonInfo),
                            Ingredient.CODEC.fieldOf("template").forGetter(o -> o.template),
                            Ingredient.CODEC.fieldOf("base").forGetter(o -> o.base),
                            Ingredient.CODEC.fieldOf("addition").forGetter(o -> o.addition),
                            Codec.intRange(ModComponents.MIN_TIER + 1, ModComponents.MAX_TIER).fieldOf("tier").forGetter(o -> o.tier)
                    )
                    .apply(i, BondUpgradeRecipe::new)
    );
    public static final StreamCodec<RegistryFriendlyByteBuf, BondUpgradeRecipe> STREAM_CODEC = StreamCodec.composite(
            Recipe.CommonInfo.STREAM_CODEC, o -> o.commonInfo,
            Ingredient.CONTENTS_STREAM_CODEC, o -> o.template,
            Ingredient.CONTENTS_STREAM_CODEC, o -> o.base,
            Ingredient.CONTENTS_STREAM_CODEC, o -> o.addition,
            ByteBufCodecs.VAR_INT, o -> o.tier,
            BondUpgradeRecipe::new
    );
    public static final RecipeSerializer<BondUpgradeRecipe> SERIALIZER = new RecipeSerializer<>(MAP_CODEC, STREAM_CODEC);

    private final Ingredient template;
    private final Ingredient base;
    private final Ingredient addition;
    private final int tier;

    public BondUpgradeRecipe(Recipe.CommonInfo commonInfo, Ingredient template, Ingredient base, Ingredient addition, int tier) {
        super(commonInfo);
        this.template = template;
        this.base = base;
        this.addition = addition;
        this.tier = tier;
    }

    @Override
    public boolean matches(SmithingRecipeInput input, Level level) {
        ItemStack bracelet = input.base();
        if (!template.test(input.template()) || !base.test(bracelet) || !addition.test(input.addition())
                || BondBraceletItem.getBoundCompanion(bracelet) == null
                || BondBraceletItem.getTier(bracelet) != tier - 1) {
            return false;
        }
        return unlockedTier(bracelet, level) >= tier;
    }

    // Bậc hảo cảm đã mở: lấy từ Companion nếu đang được tải (mới nhất), không thì từ vòng.
    private static int unlockedTier(ItemStack bracelet, Level level) {
        int unlocked = BondBraceletItem.getUnlocked(bracelet);
        UUID id = BondBraceletItem.getBoundCompanion(bracelet);
        if (id != null && level instanceof ServerLevel serverLevel) {
            SoulfellowEntity companion = CompanionRegistry.get(serverLevel.getServer()).findLoaded(serverLevel.getServer(), id);
            if (companion != null) {
                unlocked = Math.max(unlocked, companion.getUnlockedTier());
            }
        }
        return unlocked;
    }

    @Override
    public ItemStack assemble(SmithingRecipeInput input) {
        ItemStack result = input.base().copyWithCount(1);
        result.set(ModComponents.BOND_TIER, tier);
        return result;
    }

    @Override
    public Optional<Ingredient> templateIngredient() {
        return Optional.of(template);
    }

    @Override
    public Ingredient baseIngredient() {
        return base;
    }

    @Override
    public Optional<Ingredient> additionIngredient() {
        return Optional.of(addition);
    }

    @Override
    public RecipeSerializer<BondUpgradeRecipe> getSerializer() {
        return SERIALIZER;
    }

    @Override
    protected PlacementInfo createPlacementInfo() {
        return PlacementInfo.createFromOptionals(List.of(Optional.of(template), Optional.of(base), Optional.of(addition)));
    }

    @Override
    public List<RecipeDisplay> display() {
        return List.of(new SmithingRecipeDisplay(
                template.display(),
                base.display(),
                addition.display(),
                new SlotDisplay.ItemSlotDisplay(ModItems.BOND_BRACELET),
                new SlotDisplay.ItemSlotDisplay(Items.SMITHING_TABLE)));
    }
}
