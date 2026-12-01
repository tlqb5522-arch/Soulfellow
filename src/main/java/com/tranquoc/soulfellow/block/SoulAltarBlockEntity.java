package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

// Bàn tế linh hồn: giữa bàn đặt Vòng liên kết.
public class SoulAltarBlockEntity extends SoulItemHolderBlockEntity {
    public SoulAltarBlockEntity(final BlockPos pos, final BlockState state) {
        super(ModBlocks.SOUL_ALTAR_ENTITY, pos, state);
    }
}
