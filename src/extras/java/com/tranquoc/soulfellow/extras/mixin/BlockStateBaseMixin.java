package com.tranquoc.soulfellow.extras.mixin;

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
        // Lá cây đã rời thân (sắp rụng): để tick chạy cho lá rụng như thường.
        if (state.getBlock() instanceof net.minecraft.world.level.block.LeavesBlock && state.hasProperty(net.minecraft.world.level.block.LeavesBlock.DISTANCE)
                && state.getValue(net.minecraft.world.level.block.LeavesBlock.DISTANCE) >= net.minecraft.world.level.block.LeavesBlock.DECAY_DISTANCE && !state.getValue(net.minecraft.world.level.block.LeavesBlock.PERSISTENT)) {
            return;
        }
        if (!CropSeasonRegistry.allowsTick(CropSeasonRegistry.growth(level, pos, state), random)) {
            ci.cancel();
            return;
        }
        if (CropSeasonRegistry.isKnown(state) && random.nextBoolean()
                && com.tranquoc.soulfellow.weather.AmbientWeather.frostSlows(level, pos)) {
            ci.cancel(); // sương giá: chậm lớn một nửa
        }
        if (com.tranquoc.soulfellow.weather.ExtremeWeather.blocksGrowth(level, pos, state, random)) {
            ci.cancel(); // rét đậm: ngừng lớn; hạn hán: chậm lớn
        }
    }

    // Mưa phùn: cây ngoài trời đang được mưa có thêm một lượt lớn (1/4 số lần).
    @Inject(method = "randomTick", at = @At("TAIL"))
    private void soulfellow$drizzleGrowth(ServerLevel level, BlockPos pos, RandomSource random, CallbackInfo ci) {
        if (soulfellow$extraTick || random.nextInt(4) != 0) {
            return;
        }
        BlockState now = level.getBlockState(pos);
        if (CropSeasonRegistry.isKnown(now) && com.tranquoc.soulfellow.weather.AmbientWeather.drizzleHelps(level, pos)) {
            soulfellow$extraTick = true;
            try {
                now.randomTick(level, pos, random);
            } finally {
                soulfellow$extraTick = false;
            }
        }
    }

    @org.spongepowered.asm.mixin.Unique
    private static boolean soulfellow$extraTick;
}
