package com.tranquoc.soulfellow.client.mc;

import java.util.function.Consumer;
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.GuiPipeline;
import net.minecraft.resources.Identifier;

// [Tương thích - bản 26.4] Vẽ giao diện. 26.3: RenderPipelines.GUI_TEXTURED, HUD có DeltaTracker;
// 26.4: GuiPipeline.TEXTURED, HUD không có DeltaTracker.
public final class McGui {
    private McGui() {
    }

    public static void blitSprite(GuiGraphicsExtractor graphics, Identifier sprite, int x, int y, int width, int height) {
        graphics.blitSprite(GuiPipeline.TEXTURED, sprite, x, y, width, height);
    }

    public static void blit(GuiGraphicsExtractor graphics, Identifier texture, int x, int y, float u, float v,
                            int width, int height, int textureWidth, int textureHeight) {
        graphics.blit(GuiPipeline.TEXTURED, texture, x, y, u, v, width, height, textureWidth, textureHeight);
    }

    // Thêm một phần HUD vẽ sau cùng.
    public static void addHud(Identifier id, Consumer<GuiGraphicsExtractor> draw) {
        HudElementRegistry.addLast(id, draw::accept);
    }
}
