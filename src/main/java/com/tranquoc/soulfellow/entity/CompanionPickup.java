package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.ai.CompanionEatGoal;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.Equippable;

// A5c: Companion chỉ nhặt đồ cần thiết (chủ chốt): khối để đặt, vũ khí, công cụ, giáp, thức ăn.
// Rác (hoa, hạt giống, đồ trang trí...) để lại cho chủ.
public final class CompanionPickup {

    // Khối "đồ bỏ" dùng để xây hộp, bắc cầu, chặn đường (A5b3). Ván gỗ cũng tính.
    private static final List<Item> FILLER = List.of(
            Items.DIRT, Items.COARSE_DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.NETHERRACK,
            Items.STONE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.DEEPSLATE,
            Items.BLACKSTONE, Items.END_STONE);

    private CompanionPickup() {
    }

    public static boolean isFillerBlock(ItemStack stack) {
        return !stack.isEmpty() && (FILLER.contains(stack.getItem()) || stack.is(ItemTags.PLANKS));
    }

    public static boolean wantsToPickUp(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        return isFillerBlock(stack) || isWeapon(stack) || isTool(stack) || isArmor(stack) || isFood(stack);
    }

    // Vũ khí và đồ chiến đấu: kiếm/rìu/chùy/đinh ba/giáo, cung/nỏ và tên, khiên, đồ ném dùng trong trận (A2e).
    public static boolean isWeapon(ItemStack stack) {
        return stack.has(DataComponents.WEAPON)
                || stack.has(DataComponents.KINETIC_WEAPON)
                || stack.has(DataComponents.BLOCKS_ATTACKS)
                || stack.getItem() instanceof ProjectileWeaponItem
                || stack.is(ItemTags.ARROWS)
                || stack.is(Items.TRIDENT) || stack.is(Items.MACE)
                || stack.is(Items.SNOWBALL) || stack.is(Items.WIND_CHARGE);
    }

    // Công cụ: cuốc, xẻng, rìu, cuốc đất, kéo... cộng mấy món có công năng.
    public static boolean isTool(ItemStack stack) {
        return stack.has(DataComponents.TOOL)
                || stack.is(Items.FISHING_ROD) || stack.is(Items.FLINT_AND_STEEL);
    }

    // Giáp mặc người (thật sự cộng điểm giáp / độ cứng ở ô đó) và cánh cứng; không nhặt bí ngô khắc, đầu mob.
    // Mọi vật phẩm đều có thành phần ATTRIBUTE_MODIFIERS (rỗng) nên phải tính ra số, như Mob.compareArmor.
    public static boolean isArmor(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR) {
            return false;
        }
        if (stack.has(DataComponents.GLIDER)) {
            return true;
        }
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        EquipmentSlot slot = equippable.slot();
        return modifiers.compute(Attributes.ARMOR, 0.0, slot) > 0.0
                || modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot) > 0.0;
    }

    // Thức ăn không gây hại (gồm cả Táo vàng, Quả chorus để dành cấp cứu).
    public static boolean isFood(ItemStack stack) {
        return stack.has(DataComponents.FOOD) && !CompanionEatGoal.isHarmful(stack);
    }
}
