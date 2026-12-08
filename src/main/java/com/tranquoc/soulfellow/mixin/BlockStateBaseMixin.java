package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.SeasonManager;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Intercepts the BlockState random-tick dispatch, before the concrete crop's
// implementation runs. This also covers crop subclasses that override randomTick.
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void soulfellow$slowOutOfSeasonCropGrowth(ServerLevel level, BlockPos pos,
                                                       RandomSource random, CallbackInfo ci) {
        BlockState state = (BlockState) (Object) this;
        if (state.getBlock() instanceof CropBlock
                && !CropSeasonRegistry.isInSeason(state, SeasonManager.currentSeason(level))
                && random.nextInt(4) != 0) {
            ci.cancel();
        }
    }
}
