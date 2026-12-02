package com.tranquoc.soulfellow.knowledge;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

// A7c: khẩu vị theo tính cách.
// - Kén ăn: không ăn đồ sống / đồ kém (thẻ poor_food) trừ khi đói tới mức 6 (như người chơi hết chạy được).
//   Ăn đồ ngon (thẻ fine_food: đồ nấu chín, bánh, súp) thì được thêm bão hòa.
// - Phàm ăn: đói tới mức 6 thì ăn cả Thịt thối, Thịt gà sống (thẻ starving_food, chỉ gây Đói), chịu hiệu ứng như người chơi.
//   Đói nhanh hơn (SurvivalStyle) và không đợi đói hẳn mới ăn (CompanionEatGoal).
public final class FoodTaste {
    public static final TagKey<Item> POOR_FOOD = TagKey.create(Registries.ITEM, Soulfellow.id("poor_food"));
    public static final TagKey<Item> FINE_FOOD = TagKey.create(Registries.ITEM, Soulfellow.id("fine_food"));
    public static final TagKey<Item> STARVING_FOOD = TagKey.create(Registries.ITEM, Soulfellow.id("starving_food"));

    // Độ đói từ mức này trở xuống thì coi là đói lả.
    public static final int STARVING_LEVEL = 6;

    private FoodTaste() {
    }

    // Có chịu ăn món này (bữa thường, không phải cấp cứu) không.
    public static boolean willEat(ItemStack stack, TraitView view, int foodLevel) {
        boolean starving = foodLevel <= STARVING_LEVEL;
        ItemKnowledge.Role role = ItemKnowledge.role(stack);
        if (role == ItemKnowledge.Role.FOOD) {
            return !(view.hasTrait(Trait.PICKY) && stack.is(POOR_FOOD) && !starving);
        }
        if (role == ItemKnowledge.Role.HARMFUL_FOOD) {
            return starving && view.hasTrait(Trait.GLUTTONOUS) && stack.is(STARVING_FOOD);
        }
        return false;
    }

    // Điểm cộng khi chọn món: Kén ăn ưu tiên đồ ngon, mọi người né đồ có hại nếu còn món khác.
    public static float preference(ItemStack stack, TraitView view) {
        float score = 0.0F;
        if (stack.is(FINE_FOOD)) score += 3.0F * view.strength(Trait.PICKY);
        if (ItemKnowledge.role(stack) == ItemKnowledge.Role.HARMFUL_FOOD) score -= 20.0F;
        return score;
    }

    // Bão hòa cộng thêm khi ăn xong (Kén ăn ăn đồ ngon: +2 nhân theo mức).
    public static float saturationBonus(boolean fineFood, TraitView view) {
        return fineFood ? 2.0F * view.strength(Trait.PICKY) : 0.0F;
    }

    // Phàm ăn không đợi đói hẳn: còn chỗ trong thanh đói là ăn (chấp nhận phí).
    public static boolean eatsEarly(TraitView view) {
        return view.hasTrait(Trait.GLUTTONOUS);
    }
}
