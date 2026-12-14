package com.tranquoc.soulfellow.client.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.InventoryScreen;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

// [Tương thích - bản 26.3] Màn hình thường. 26.3: extractRenderState(graphics, mouseX, mouseY, a);
// 26.4: extractRenderState(graphics). Lớp con viết extractScreen(graphics), gọi extractDefault(graphics) để vẽ nút...
public abstract class McScreen extends Screen {
    private int mouseX;
    private int mouseY;
    private float partialTick;

    protected McScreen(Component title) {
        super(title);
    }

    @Override
    public void extractRenderState(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        this.mouseX = mouseX;
        this.mouseY = mouseY;
        this.partialTick = a;
        extractScreen(graphics);
    }

    protected void extractScreen(GuiGraphicsExtractor graphics) {
        extractDefault(graphics);
    }

    // Phần vẽ mặc định của Screen (nút, ô nhập...).
    protected final void extractDefault(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics, this.mouseX, this.mouseY, this.partialTick);
    }

    // Vẽ thực thể trong khung, mắt nhìn theo chuột (như ô nhân vật trong túi đồ).
    protected void extractEntityFollowingMouse(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
                                               int size, float yOffset, LivingEntity entity) {
        InventoryScreen.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x1, y1, size, yOffset,
                this.mouseX, this.mouseY, entity);
    }
}
