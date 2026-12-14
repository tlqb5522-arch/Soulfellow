package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.season.SeasonClimate;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Mùa: nhiệt độ quần xã đổi theo mùa (tuyết, đóng băng). Màu cỏ / lá theo mùa ở client (SeasonTint).
// Nước ruộng cũng đóng băng mùa Đông như vanilla: có mái che (không lộ trời) hoặc đèn đủ sáng (từ 10) cạnh nước thì không.
@Mixin(Biome.class)
public abstract class BiomeSeasonMixin {
    @Inject(method = "getTemperature", at = @At("RETURN"), cancellable = true)
    private void soulfellow$seasonTemperature(BlockPos pos, int seaLevel, CallbackInfoReturnable<Float> cir) {
        cir.setReturnValue(SeasonClimate.adjust(cir.getReturnValue()));
    }
}
