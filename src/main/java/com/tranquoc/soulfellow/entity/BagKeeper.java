package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;

// A9: giữ túi đồ gọn như người chơi. Túi đầy mà gặp đồ quý hơn thì bỏ món kém giá trị nhất ra (rơi tại chỗ),
// không bao giờ bỏ đồ sinh tồn / vũ khí để nhặt đồ rác. Món vừa bỏ được ghi nhớ để không nhặt lại.
public final class BagKeeper {
    private static final int SWAP_MARGIN = 10;      // đồ mới phải hơn món bỏ ít nhất bấy nhiêu điểm
    private static final int DROP_PICKUP_DELAY = 100;

    private BagKeeper() {
    }

    // Điểm giá trị của một món với Companion (cao = giữ lại).
    public static int value(ItemStack stack) {
        return switch (ItemKnowledge.role(stack)) {
            case REVIVAL_ITEM -> 100;
            case RESERVED -> 95; // Beta 1: Vật tổ, Cánh cứng, Ngọc Ender...: đồ quý, không bao giờ bỏ để nhặt đồ khác
            case EMERGENCY_FOOD -> 90;
            case WEAPON -> 80;
            case ARMOR -> 70;
            case FOOD -> 60;
            case TOOL -> 50;
            case FILLER_BLOCK -> 20;
            default -> stack.is(CompanionPickup.MOB_LOOT) ? 10 : 0;
        };
    }

    // ---------- Đồ thừa trả cho chủ (CompanionGiveLootGoal) ----------

    // Đồ thừa: chiến lợi phẩm từ quái mà com không dùng. Mũi tên giữ lại nếu com có cung / nỏ.
    public static boolean isSurplus(SoulfellowEntity companion, ItemStack stack) {
        if (stack.isEmpty() || !stack.is(CompanionPickup.MOB_LOOT) || ItemKnowledge.isUseful(stack)) {
            return false;
        }
        if (companion.wantsForWork(stack)) {
            return false; // Que, thỏi Đồng / Sắt đang dùng để chế đồ, tích trữ
        }
        if (stack.is(net.minecraft.world.item.Items.STRING)
                && com.tranquoc.soulfellow.ai.BeekeeperWork.nearbyKeeper(companion, 32.0) != null) {
            return false; // Chỉ: đưa cho Thợ nuôi ong làm Nến (CompanionPassStringGoal)
        }
        return !(stack.is(ItemTags.ARROWS) && hasRangedWeapon(companion));
    }

    public static int surplusCount(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        int count = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (isSurplus(companion, stack)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    // Ô đồ thừa đưa trước (chồng lớn nhất trước); -1 nếu hết.
    public static int findSurplusSlot(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        int best = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (isSurplus(companion, stack) && (best < 0 || stack.getCount() > bag.getItem(best).getCount())) {
                best = i;
            }
        }
        return best;
    }

    public static int freeSlots(SimpleContainer bag) {
        int free = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isEmpty()) {
                free++;
            }
        }
        return free;
    }

    private static boolean hasRangedWeapon(SoulfellowEntity companion) {
        if (companion.getMainHandItem().getItem() instanceof ProjectileWeaponItem
                || companion.getOffhandItem().getItem() instanceof ProjectileWeaponItem) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).getItem() instanceof ProjectileWeaponItem) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasRoom(SimpleContainer bag, ItemStack incoming) {
        return bag.canAddItem(incoming);
    }

    // Ô có món kém giá trị nhất mà đáng bỏ để nhường chỗ cho incoming; -1 nếu không có.
    public static int findSwapSlot(SimpleContainer bag, ItemStack incoming) {
        int incomingValue = value(incoming);
        int bestSlot = -1;
        int bestValue = Integer.MAX_VALUE;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            int v = value(stack);
            if (v + SWAP_MARGIN <= incomingValue && v < bestValue) {
                bestValue = v;
                bestSlot = i;
            }
        }
        return bestSlot;
    }

    // Đủ chỗ, hoặc bỏ được một món kém hơn để lấy chỗ.
    public static boolean canTake(SimpleContainer bag, ItemStack incoming) {
        return hasRoom(bag, incoming) || findSwapSlot(bag, incoming) >= 0;
    }

    // Nhường chỗ cho incoming nếu cần. Trả về true khi túi đã có chỗ.
    public static boolean makeRoom(SoulfellowEntity companion, ItemStack incoming) {
        SimpleContainer bag = companion.getBag();
        if (hasRoom(bag, incoming)) {
            return true;
        }
        int slot = findSwapSlot(bag, incoming);
        if (slot < 0 || !(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemStack victim = bag.removeItemNoUpdate(slot);
        ItemEntity dropped = companion.spawnAtLocation(level, victim);
        if (dropped != null) {
            dropped.setPickUpDelay(DROP_PICKUP_DELAY);
            companion.rememberDropped(dropped.getUUID());
        }
        return hasRoom(bag, incoming);
    }
}
