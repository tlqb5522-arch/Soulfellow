package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;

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
            case EMERGENCY_FOOD -> 90;
            case WEAPON -> 80;
            case ARMOR -> 70;
            case FOOD -> 60;
            case TOOL -> 50;
            case FILLER_BLOCK -> 20;
            default -> stack.is(CompanionPickup.MOB_LOOT) ? 10 : 0;
        };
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
