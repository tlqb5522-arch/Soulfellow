package com.tranquoc.soulfellow.client.screen;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.menu.FletchingMenu;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.inventory.AbstractContainerScreen;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.player.Inventory;

// Beta 1: màn hình Bàn làm tên (3 ô nguyên liệu → 1 ô kết quả), nền vẽ theo kiểu giao diện của game.
public class FletchingScreen extends AbstractContainerScreen<FletchingMenu> {

    private static final Identifier BACKGROUND = Soulfellow.id("textures/gui/container/fletching_table.png");

    public FletchingScreen(final FletchingMenu menu, final Inventory inventory, final Component title) {
        super(menu, inventory, title);
    }

    @Override
    public void extractBackground(final GuiGraphicsExtractor graphics, final int mouseX, final int mouseY, final float a) {
        super.extractBackground(graphics, mouseX, mouseY, a);
        graphics.blit(RenderPipelines.GUI_TEXTURED, BACKGROUND, this.leftPos, this.topPos, 0.0F, 0.0F,
                this.imageWidth, this.imageHeight, 256, 256);
    }
}
