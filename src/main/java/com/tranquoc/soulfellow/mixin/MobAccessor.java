package com.tranquoc.soulfellow.mixin;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Cho phép đọc targetSelector (protected trong Mob) để gắn thêm mục tiêu Companion.
@Mixin(Mob.class)
public interface MobAccessor {
    @Accessor("targetSelector")
    GoalSelector soulfellow$getTargetSelector();
}
