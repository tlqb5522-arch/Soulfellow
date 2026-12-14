package com.tranquoc.soulfellow.client.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.inventory.AbstractContainerMenu;

// [Tương thích - bản 26.3] Màn hình có ô đồ. 26.3: extractBackground(graphics, mouseX, mouseY, a);
// 26.4: extractBackground(graphics). Lớp con vẽ nền trong extractPanel(graphics).
public abstract class McContainerScreen<M extends AbstractContainerMenu> extends AbstractContainerScreen<M> {
    protected McContainerScreen(M menu, Inventory inventory, Component title) {
        super(menu, inventory, title);
    }

    protected McContainerScreen(M menu, Inventory inventory, Component title, int width, int height) {
        super(menu, inventory, title, width, height);
    }

    @Override
    public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        extractPanel(graphics);
    }

    // Vẽ nền khung đồ (sau phần nền mặc định).
    protected abstract void extractPanel(GuiGraphicsExtractor graphics);
}
