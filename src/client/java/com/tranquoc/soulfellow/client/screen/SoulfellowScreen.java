package com.tranquoc.soulfellow.client.screen;

import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

// Dùng nền rương 4 hàng của game; che 3 ô thừa ở cuối hàng trang bị.
public class SoulfellowScreen extends AbstractContainerScreen<SoulfellowMenu> {

    private static final Identifier BACKGROUND =
            Identifier.withDefaultNamespace("textures/gui/container/generic_54.png");
    private static final int ROWS = 4;
    private static final int PANEL_COLOR = 0xFFC6C6C6; // màu xám nền giao diện

    public SoulfellowScreen(SoulfellowMenu menu, Inventory inventory, Component title) {
        super(menu, inventory, title, 176, 114 + ROWS * 18);
        this.inventoryLabelY = this.imageHeight - 94;
    }

    @Override
    public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        int xo = (this.width - this.imageWidth) / 2;
        int yo = (this.height - this.imageHeight) / 2;
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, xo, yo, 0.0F, 0.0F,
                this.imageWidth, ROWS * 18 + 17, 256, 256);
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, xo, yo + ROWS * 18 + 17, 0.0F, 126.0F,
                this.imageWidth, 96, 256, 256);
        // Che 3 ô cuối hàng đầu (không dùng)
        graphics.fill(xo + 7 + 6 * 18, yo + 17, xo + 7 + 9 * 18, yo + 17 + 18, PANEL_COLOR);
    }
}