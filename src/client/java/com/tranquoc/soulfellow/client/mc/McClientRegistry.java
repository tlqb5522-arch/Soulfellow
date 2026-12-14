package com.tranquoc.soulfellow.client.mc;

import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.gui.screens.inventory.MenuAccess;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.client.renderer.entity.EntityRendererProvider;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.inventory.AbstractContainerMenu;
import net.minecraft.world.inventory.MenuType;
import net.minecraft.world.level.block.entity.BlockEntityType;

// [Tương thích - bản 26.3] Đăng ký renderer và màn hình. 26.4 đăng ký thẳng vào registry phía client.
public final class McClientRegistry {
    private McClientRegistry() {
    }

    public static <T extends Entity> void entityRenderer(EntityType<? extends T> type, EntityRendererProvider<T> provider) {
        EntityRenderers.register(type, provider);
    }

    public static <M extends AbstractContainerMenu, U extends Screen & MenuAccess<M>> void menuScreen(
            MenuType<? extends M> type, MenuScreens.ScreenConstructor<M, U> constructor) {
        MenuScreens.register(type, constructor);
    }

    @SuppressWarnings({"rawtypes", "unchecked"})
    public static void blockEntityRenderer(BlockEntityType type, BlockEntityRendererProvider provider) {
        BlockEntityRenderers.register(type, provider);
    }
}
