package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

// Bệ hiến tế: bày một món đồ hiến tế.
public class SoulPedestalBlockEntity extends SoulItemHolderBlockEntity {
    public SoulPedestalBlockEntity(final BlockPos pos, final BlockState state) {
        super(ModBlocks.SOUL_PEDESTAL_ENTITY, pos, state);
    }
}
