package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.weather.ExtremeWeather;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.block.FarmlandBlock;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Hạn hán: nước chỉ tưới được Đất canh tác trong ±1 ô (vanilla ±4). Chỉ ở Thế giới chính, lúc đang hạn.
@Mixin(FarmlandBlock.class)
public abstract class FarmlandDroughtMixin {
    @Inject(method = "isNearWater", at = @At("HEAD"), cancellable = true)
    private static void soulfellow$drought(LevelReader level, BlockPos pos, CallbackInfoReturnable<Boolean> cir) {
        if (ExtremeWeather.active() != ExtremeWeather.Kind.DROUGHT
                || !(level instanceof Level world) || world.dimension() != Level.OVERWORLD) {
            return;
        }
        cir.setReturnValue(ExtremeWeather.nearWater(level, pos, ExtremeWeather.irrigationRadius()));
    }
}
