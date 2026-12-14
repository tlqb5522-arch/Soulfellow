package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.client.mc.McClientRegistry;
import com.tranquoc.soulfellow.registry.ModBlocks;

// A4c1: đăng ký (bước 2: Bệ hiến tế dùng SoulPedestalRenderer để hiện tên và gợi ý) phần vẽ của Bàn tế / Bệ hiến tế. Gọi một lần trong onInitializeClient.
public final class SoulBlocksClient {
    private SoulBlocksClient() {
    }

    public static void register() {
        McClientRegistry.blockEntityRenderer(ModBlocks.SOUL_ALTAR_ENTITY, SoulAltarRenderer::new);
        McClientRegistry.blockEntityRenderer(ModBlocks.SOUL_PEDESTAL_ENTITY, SoulPedestalRenderer::new);
    }
}
