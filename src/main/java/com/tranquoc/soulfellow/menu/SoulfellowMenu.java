package com.tranquoc.soulfellow.menu;

import com.tranquoc.soulfellow.mc.McSlot;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.inventory.CompanionEquipmentContainer;
import com.tranquoc.soulfellow.inventory.CompanionEquipmentSlot;
import com.tranquoc.soulfellow.registry.ModMenus;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;

public class SoulfellowMenu extends AbstractContainerMenu {

    // Chỉ số ô: 0-5 trang bị, 6-32 túi Companion, 33-68 túi + hotbar người chơi
    private static final int EQUIP_END = 6;
    private static final int BAG_END = 33;
    private static final int ROWS = 4;

    private final SoulfellowEntity mob; // null ở phía client
    private final Container bag;

    // Phía client: game tự gọi, đồ sẽ được server đồng bộ xuống.
    public SoulfellowMenu(final int containerId, final Inventory inventory) {
        this(containerId, inventory, null, new SimpleContainer(6), new SimpleContainer(27));
    }

    // Phía server: mở từ Companion thật.
    public SoulfellowMenu(final int containerId, final Inventory inventory, final SoulfellowEntity mob) {
        this(containerId, inventory, mob, new CompanionEquipmentContainer(mob), mob.getBag());
    }

    private SoulfellowMenu(final int containerId, final Inventory inventory, final SoulfellowEntity mob,
                           final Container equipment, final Container bag) {
        super(ModMenus.SOULFELLOW, containerId);
        this.mob = mob;
        this.bag = bag;
        bag.startOpen(inventory.player);

        // Hàng 1: 6 ô trang bị
        for (int i = 0; i < 6; i++) {
            this.addSlot(new CompanionEquipmentSlot(equipment, i, 8 + i * 18, 18,
                    CompanionEquipmentContainer.SLOTS[i]));
        }
        // Hàng 2-4: 27 ô túi Companion
        for (int y = 0; y < 3; y++) {
            for (int x = 0; x < 9; x++) {
                this.addSlot(new McSlot(bag, x + y * 9, 8 + x * 18, 36 + y * 18, McSlot.Kind.CONTAINER));
            }
        }
        // Túi + hotbar người chơi, dùng đúng hàm của game như ChestMenu
        int inventoryTop = 18 + ROWS * 18 + 13;
        this.addStandardInventorySlots(inventory, 8, inventoryTop);
    }

    // Shift-click: từ Companion sang người chơi;
    // từ người chơi sang ô giáp (nếu hợp) rồi túi Companion.
    @Override
    public ItemStack quickMoveStack(final Player player, final int slotIndex) {
        ItemStack clicked = ItemStack.EMPTY;
        Slot slot = this.slots.get(slotIndex);
        if (slot != null && slot.hasItem()) {
            ItemStack stack = slot.getItem();
            clicked = stack.copy();
            if (slotIndex < BAG_END) {
                if (!this.moveItemStackTo(stack, BAG_END, this.slots.size(), true)) {
                    return ItemStack.EMPTY;
                }
            } else {
                boolean movedToArmor = this.moveItemStackTo(stack, 0, 4, false);
                if (!movedToArmor && !this.moveItemStackTo(stack, EQUIP_END, BAG_END, false)) {
                    return ItemStack.EMPTY;
                }
            }

            if (stack.isEmpty()) {
                slot.setByPlayer(ItemStack.EMPTY);
            } else {
                slot.setChanged();
            }
        }
        return clicked;
    }

    // Server kiểm tra mỗi tick: Companion còn sống, đúng chủ, trong 8 block.
    @Override
    public boolean stillValid(final Player player) {
        if (mob == null) {
            return true;
        }
        return mob.isAlive() && !mob.isRemoved() && mob.isOwnedBy(player)
                && player.distanceToSqr(mob) <= 8.0 * 8.0;
    }

    @Override
    public void removed(final Player player) {
        super.removed(player);
        this.bag.stopOpen(player);
    }
}