package com.tranquoc.soulfellow.ai;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;

// Beta 2: đồ nấu được. Đồ ăn sống (Thịt bò, Thịt lợn, Thịt gà, Cá sống, Khoai tây...) có công thức nung ra món ăn
// thì nướng chín rồi mới ăn, không ăn sống (trừ khi đói lả mà không còn gì khác). Thịt thối: có mod thêm công thức
// nung ra Da (vd. Better Craftables) thì nung lấy Da làm Túi.
public final class Cookery {
    private static final Map<Item, ItemStack> RESULTS = new HashMap<>();

    private Cookery() {}

    private static ItemStack smeltResult(Level level, ItemStack stack) {
        if (!(level instanceof ServerLevel server) || stack.isEmpty()) {
            return ItemStack.EMPTY;
        }
        return RESULTS.computeIfAbsent(stack.getItem(), item -> {
            SingleRecipeInput input = new SingleRecipeInput(new ItemStack(item));
            return server.recipeAccess().getRecipeFor(RecipeType.SMELTING, input, server)
                    .map(holder -> holder.value().assemble(input)).orElse(ItemStack.EMPTY);
        });
    }

    // Đồ ăn sống: là đồ ăn, nung ra một món ăn khác.
    public static boolean isRawFood(Level level, ItemStack stack) {
        if (!stack.has(DataComponents.FOOD)) {
            return false;
        }
        ItemStack cooked = smeltResult(level, stack);
        return !cooked.isEmpty() && cooked.has(DataComponents.FOOD) && !cooked.is(stack.getItem());
    }

    // Thịt thối nung ra Da được không (có mod thêm công thức).
    public static boolean fleshToLeather(Level level) {
        return smeltResult(level, new ItemStack(Items.ROTTEN_FLESH)).is(Items.LEATHER);
    }

    // Đem nung: đồ ăn sống, hoặc Thịt thối khi còn cần Da làm Túi.
    public static boolean shouldCook(Level level, ItemStack stack, boolean wantsLeather) {
        return isRawFood(level, stack) || (wantsLeather && stack.is(Items.ROTTEN_FLESH) && fleshToLeather(level));
    }

    public static void clearCache() {
        RESULTS.clear();
    }
}
