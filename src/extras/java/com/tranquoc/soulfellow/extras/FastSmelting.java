package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.ai.CompanionSmelting;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Lò nung nhanh: bạn đồng hành nung nhanh gấp 100 lần vanilla, người chơi gấp 50 (config furnace.companionSmeltSpeed,
// furnace.playerSmeltSpeed): Lò luyện kim / Lò hun khói 1 tick và 2 tick một món, Lò nung 2 tick và 4 tick.
// Lò nào là của bạn đồng hành thì Soulfellow ghi nhận (CompanionSmelting).
public final class FastSmelting {
    private FastSmelting() {
    }

    // Hệ số nung nhanh của lò ở `pos` (1 = như vanilla). Chỉ Lò nung, Lò luyện kim, Lò hun khói vanilla; lò của mod khác
    // để nguyên.
    public static double speed(Level level, BlockPos pos, AbstractFurnaceBlockEntity furnace) {
        BlockState state = furnace.getBlockState();
        if (!state.is(Blocks.FURNACE) && !state.is(Blocks.BLAST_FURNACE) && !state.is(Blocks.SMOKER)) {
            return 1.0;
        }
        ExtrasConfig.Furnace cfg = ExtrasConfig.get().furnace;
        return CompanionSmelting.isCompanionSmelting(level, pos, furnace) ? cfg.companionSmeltSpeed : cfg.playerSmeltSpeed;
    }
}
