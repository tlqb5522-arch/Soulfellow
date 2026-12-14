package com.tranquoc.soulfellow.extras.client.mixin;

import com.tranquoc.soulfellow.client.SeasonTint;
import net.minecraft.client.color.block.BlockColors;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Mùa: bọc nguồn màu lá, cỏ vanilla để đổi màu theo mùa (SeasonTint).
@Mixin(BlockColors.class)
public abstract class BlockColorsSeasonMixin {
    @Inject(method = "createDefault", at = @At("RETURN"))
    private static void soulfellow$seasonColors(CallbackInfoReturnable<BlockColors> cir) {
        SeasonTint.wrap(cir.getReturnValue());
    }
}
