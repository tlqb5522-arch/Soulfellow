package com.tranquoc.soulfellow.mc;

import net.minecraft.world.Container;
import net.minecraft.world.inventory.Slot;

// [Tương thích - bản 26.4] Ô đồ. 26.4 bắt buộc khai báo loại ô (Slot.Section); 26.3 không có.
public class McSlot extends Slot {
    public enum Kind { EQUIPMENT, CONTAINER, INPUT, SECOND_INPUT, FUEL, RESULT, INVENTORY, HOTBAR }

    public McSlot(Container container, int index, int x, int y, Kind kind) {
        super(container, index, x, y, Slot.Section.valueOf(kind.name()));
    }
}
