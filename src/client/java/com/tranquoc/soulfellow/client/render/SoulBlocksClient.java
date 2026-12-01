package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.client.renderer.blockentity.BlockEntityRenderers;

// A4c1: đăng ký phần vẽ của Bàn tế / Bệ hiến tế. Gọi một lần trong onInitializeClient.
public final class SoulBlocksClient {
    private SoulBlocksClient() {
    }

    public static void register() {
        BlockEntityRenderers.register(ModBlocks.SOUL_ALTAR_ENTITY, context -> new SoulItemHolderRenderer<>(context, 1.05F, 0.75F, true));
        BlockEntityRenderers.register(ModBlocks.SOUL_PEDESTAL_ENTITY, context -> new SoulItemHolderRenderer<>(context, 1.15F, 0.6F, false));
    }
}
