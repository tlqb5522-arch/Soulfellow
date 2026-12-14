package com.tranquoc.soulfellow.extras.client.mixin;

import net.minecraft.client.multiplayer.ClientLevel;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Đọc thời gian chớp sáng khi sét đánh (game đặt 2 tick, đếm lùi) để lớp mây giông sáng theo (DramaticSky).
@Mixin(ClientLevel.class)
public interface ClientLevelFlashAccessor {
    @Accessor("skyFlashTime")
    int soulfellow$getSkyFlashTime();
}
