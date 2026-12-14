package com.tranquoc.soulfellow.inventory;

import com.tranquoc.soulfellow.mc.McSlot;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.Container;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.inventory.Slot;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.equipment.Equippable;

// Ô giáp chỉ nhận đồ mặc đúng vị trí; ô tay nhận mọi thứ.
public class CompanionEquipmentSlot extends McSlot {

    private final EquipmentSlot equipmentSlot;

    public CompanionEquipmentSlot(Container container, int index, int x, int y, EquipmentSlot equipmentSlot) {
        super(container, index, x, y, McSlot.Kind.EQUIPMENT);
        this.equipmentSlot = equipmentSlot;
    }

    private boolean isArmorSlot() {
        return equipmentSlot != EquipmentSlot.MAINHAND && equipmentSlot != EquipmentSlot.OFFHAND;
    }

    @Override
    public boolean mayPlace(ItemStack stack) {
        if (!isArmorSlot()) {
            return true;
        }
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        return equippable != null && equippable.slot() == equipmentSlot;
    }

    @Override
    public int getMaxStackSize() {
        return isArmorSlot() ? 1 : super.getMaxStackSize();
    }
}