package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.client.renderer.blockentity.BlockEntityRendererProvider;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;
import net.minecraft.core.WritableRegistry;

// A4c1: đăng ký (bước 2: Bệ hiến tế dùng SoulPedestalRenderer để hiện tên và gợi ý) phần vẽ của Bàn tế / Bệ hiến tế. Gọi một lần trong onInitializeClient.
public final class SoulBlocksClient {
    private SoulBlocksClient() {
    }

    public static void register() {
        // 26.4: renderer khối nằm trong registry phía client.
        @SuppressWarnings("unchecked")
        WritableRegistry<BlockEntityRendererProvider<?, ?>> registry =
                (WritableRegistry<BlockEntityRendererProvider<?, ?>>) BuiltInClientRegistries.BLOCK_ENTITY_RENDERER;
        BlockEntityRenderers.register(registry, ModBlocks.SOUL_ALTAR_ENTITY, SoulAltarRenderer::new);
        BlockEntityRenderers.register(registry, ModBlocks.SOUL_PEDESTAL_ENTITY, SoulPedestalRenderer::new);
    }
}
