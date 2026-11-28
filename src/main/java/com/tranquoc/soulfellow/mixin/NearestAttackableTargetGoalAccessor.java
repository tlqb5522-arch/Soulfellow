package com.tranquoc.soulfellow.mixin;

import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.gen.Accessor;

// Cho phép đọc targetType (protected) để biết goal này nhắm người chơi hay không.
@Mixin(NearestAttackableTargetGoal.class)
public interface NearestAttackableTargetGoalAccessor {
    @Accessor("targetType")
    Class<?> soulfellow$getTargetType();
}
