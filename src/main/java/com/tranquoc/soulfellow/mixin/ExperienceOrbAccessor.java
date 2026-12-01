package com.tranquoc.soulfellow.mixin;

import net.minecraft.world.entity.ExperienceOrb;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// A5c: một cục kinh nghiệm có thể gộp nhiều cục (count, private). Companion nhặt từng cục như người chơi
// nên cần đọc / trừ count giống ExperienceOrb.playerTouch.
@Mixin(ExperienceOrb.class)
public interface ExperienceOrbAccessor {
    @Accessor("count")
    int soulfellow$getCount();

    @Accessor("count")
    void soulfellow$setCount(int count);
}
