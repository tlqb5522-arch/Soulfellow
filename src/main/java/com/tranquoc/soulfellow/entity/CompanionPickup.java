package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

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

    // Beta 2: đá khác Đá cuội (Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu...): chỉ nhặt khi đang xây cần đến.
    public static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> PICKY_STONES = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, com.tranquoc.soulfellow.Soulfellow.id("picky_stones"));

    // Thứ tự ô túi khi lấy khối lót: đá kén chọn trước (dùng hết cho xong), rồi các khối lót khác.
    public static int[] fillerOrder(net.minecraft.world.SimpleContainer bag) {
        int n = bag.getContainerSize();
        int[] order = new int[n];
        int k = 0;
        for (int i = 0; i < n; i++) {
            if (bag.getItem(i).is(PICKY_STONES)) {
                order[k++] = i;
            }
        }
        for (int i = 0; i < n; i++) {
            if (!bag.getItem(i).is(PICKY_STONES)) {
                order[k++] = i;
            }
        }
        return order;
    }

    public static boolean wantsToPickUp(ItemStack stack) {
        if (stack.is(PICKY_STONES)) {
            return false;
        }
        return ItemKnowledge.isUseful(stack) || stack.is(MOB_LOOT);
    }

    // Đá kén chọn: chỉ cầm khi việc xây đang dùng loại khối đó.
    public static boolean wantsPickyStone(SoulfellowEntity companion, ItemStack stack) {
        if (!stack.is(PICKY_STONES)) {
            return false;
        }
        if (companion.keepingPickyStones()) {
            return true; // chính mình vừa đào ra: nhặt về, không bỏ lại
        }
        if (companion.getBuildId() == null) {
            return false;
        }
        return com.tranquoc.soulfellow.ai.CompanionBuildGoal.wantsForBuild(companion, stack);
    }

    private static final net.minecraft.tags.TagKey<net.minecraft.world.item.Item> C_CROPS = net.minecraft.tags.TagKey.create(
            net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.fromNamespaceAndPath("c", "crops"));

    // Hạt giống và nông sản thu hoạch (kể cả hạt cây của mod khác: khối cây / thân / "budding_").
    // Nông dân, hoặc com đang làm ruộng, nhặt những thứ này.
    public static boolean isFarmItem(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (com.tranquoc.soulfellow.ai.CompanionStoreGoal.category(stack) == com.tranquoc.soulfellow.ai.CompanionStoreGoal.Category.FARM) {
            return true;
        }
        if (stack.getItem() instanceof net.minecraft.world.item.BlockItem item) {
            net.minecraft.world.level.block.Block block = item.getBlock();
            return com.tranquoc.soulfellow.ai.SpecialCrops.isSpecial(block)
                    || block instanceof net.minecraft.world.level.block.CropBlock
                    || block instanceof net.minecraft.world.level.block.StemBlock
                    || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(block).getPath().startsWith("budding_");
        }
        // Nông sản không ăn sống được của mod khác (Hoa quỳnh, Lựu...).
        return stack.is(C_CROPS) && !stack.has(net.minecraft.core.component.DataComponents.FOOD);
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

    // A9: đồ nằm trong dung nham, lửa, xương rồng, khối magma, bụi dâu, hoa hồng héo, nhũ đá, lửa trại thì không đi nhặt
    // (người chơi cũng không lao vào lấy; đồ trong lửa / dung nham sẽ cháy mất).
    public static boolean isInHazard(ItemEntity entity) {
        return isInHazard(entity, false);
    }

    // allowCampfire: đồ nằm trên Lửa trại vẫn nhặt được khi đứng cạnh (như người chơi: đồ chín còn kẹt trên mặt lửa,
    // đứng sát lửa là hút được, không cần bước lên lửa).
    public static boolean isInHazard(ItemEntity entity, boolean allowCampfire) {
        Level level = entity.level();
        BlockPos pos = entity.blockPosition();
        if (entity.isInLava()) {
            return true;
        }
        for (BlockPos p : new BlockPos[] {pos, pos.below()}) {
            BlockState state = level.getBlockState(p);
            if (state.is(BlockTags.FIRE) || (!allowCampfire && state.is(BlockTags.CAMPFIRES)) || state.is(Blocks.CACTUS)
                    || state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.SWEET_BERRY_BUSH) || state.is(Blocks.WITHER_ROSE)
                    || state.is(Blocks.POINTED_DRIPSTONE) || level.getFluidState(p).is(FluidTags.LAVA)) {
                return true;
            }
        }
        return false;
    }
}
