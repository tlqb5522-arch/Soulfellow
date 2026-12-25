package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.block.PotionCauldronBlockEntity;
import com.tranquoc.soulfellow.registry.ModBlocks;
import java.util.List;
import net.fabricmc.fabric.api.client.rendering.v1.BlockColorRegistry;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.state.BlockState;

// Màu nước trong Vạc thuốc = màu của thuốc đang đựng.
public final class PotionCauldronTint implements BlockTintSource {
    private PotionCauldronTint() {
    }

    public static void register() {
        BlockColorRegistry.register(List.of(new PotionCauldronTint()), ModBlocks.POTION_CAULDRON);
    }

    @Override
    public int color(BlockState state) {
        return PotionContents.BASE_POTION_COLOR;
    }

    @Override
    public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
        return level.getBlockEntity(pos) instanceof PotionCauldronBlockEntity cauldron
                ? 0xFF000000 | cauldron.getContents().getColor() : color(state);
    }
}
