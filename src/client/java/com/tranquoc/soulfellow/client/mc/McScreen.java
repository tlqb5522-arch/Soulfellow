package com.tranquoc.soulfellow.client.mc;

import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.social.EntityPortraitWidget;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.LivingEntity;

// [Tương thích - bản 26.4] Màn hình thường. 26.3: extractRenderState(graphics, mouseX, mouseY, a);
// 26.4: extractRenderState(graphics). Lớp con viết extractScreen(graphics), gọi extractDefault(graphics) để vẽ nút...
public abstract class McScreen extends Screen {
    protected McScreen(Component title) {
        super(title);
    }

    @Override
    public void extractRenderState(final GuiGraphicsExtractor graphics) {
        extractScreen(graphics);
    }

    protected void extractScreen(GuiGraphicsExtractor graphics) {
        extractDefault(graphics);
    }

    // Phần vẽ mặc định của Screen (nút, ô nhập...).
    protected final void extractDefault(GuiGraphicsExtractor graphics) {
        super.extractRenderState(graphics);
    }

    // Vẽ thực thể trong khung, mắt nhìn theo chuột (26.4: EntityPortraitWidget tự lấy vị trí chuột).
    protected void extractEntityFollowingMouse(GuiGraphicsExtractor graphics, int x0, int y0, int x1, int y1,
                                               int size, float yOffset, LivingEntity entity) {
        EntityPortraitWidget.extractEntityInInventoryFollowsMouse(graphics, x0, y0, x1, y1, size, yOffset, entity);
    }
}
