package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;

// A5c: Companion chỉ nhặt đồ cần thiết (chủ chốt): khối để đặt, vũ khí, công cụ, giáp, thức ăn.
// Rác (hoa, hạt giống, đồ trang trí...) và đồ quý (elytra, ngọc Ender...) để lại cho chủ.
// A6a: phân loại chuyển sang ItemKnowledge; lớp này giữ tên hàm cũ cho các chỗ đang gọi.
// Thêm: đồ quái rơi (thẻ soulfellow:mob_loot: Xương, Tên, Tơ, Thuốc súng, Thịt thối...) cũng nhặt, như người chơi đi nhặt chiến lợi phẩm.
public final class CompanionPickup {
    public static final TagKey<Item> MOB_LOOT = TagKey.create(Registries.ITEM, Soulfellow.id("mob_loot"));

    private CompanionPickup() {
    }

    public static boolean isFillerBlock(ItemStack stack) {
        return ItemKnowledge.role(stack) == ItemKnowledge.Role.FILLER_BLOCK;
    }

    public static boolean wantsToPickUp(ItemStack stack) {
        return ItemKnowledge.isUseful(stack) || stack.is(MOB_LOOT);
    }

    public static boolean isWeapon(ItemStack stack) {
        return ItemKnowledge.isWeapon(stack);
    }

    public static boolean isTool(ItemStack stack) {
        return ItemKnowledge.role(stack) == ItemKnowledge.Role.TOOL;
    }

    // Giáp được tự mặc (autoEquip). Elytra không tính: Companion không tự mặc cánh.
    public static boolean isArmor(ItemStack stack) {
        return ItemKnowledge.mayAutoEquip(stack);
    }

    // Thức ăn không gây hại (gồm cả Táo vàng, Quả chorus để dành cấp cứu).
    public static boolean isFood(ItemStack stack) {
        ItemKnowledge.Role role = ItemKnowledge.role(stack);
        return role == ItemKnowledge.Role.FOOD || role == ItemKnowledge.Role.EMERGENCY_FOOD
                || role == ItemKnowledge.Role.REVIVAL_ITEM;
    }
}
