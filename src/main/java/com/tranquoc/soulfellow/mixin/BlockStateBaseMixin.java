package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.BlockBehaviour;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Chặn tick ngẫu nhiên của khối trước khi cây tự lớn (cả lớp con tự viết randomTick).
// Áp cho mọi cây có trong lịch mùa: CropBlock, thân bí/dưa, Dâu ngọt, Ca cao, Mía, cây của mod khác.
@Mixin(BlockBehaviour.BlockStateBase.class)
public abstract class BlockStateBaseMixin {
    @Inject(method = "randomTick", at = @At("HEAD"), cancellable = true)
    private void soulfellow$seasonalGrowth(ServerLevel level, BlockPos pos,
                                           RandomSource random, CallbackInfo ci) {
        BlockState state = (BlockState) (Object) this;
        if (!CropSeasonRegistry.allowsTick(CropSeasonRegistry.growth(level, pos, state), random)) {
            ci.cancel();
        }
    }
}
