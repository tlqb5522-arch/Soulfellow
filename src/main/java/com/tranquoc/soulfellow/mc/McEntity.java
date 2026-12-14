package com.tranquoc.soulfellow.mc;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;

// [Tương thích - bản 26.3] Thực thể và chất lỏng.
public final class McEntity {
    private McEntity() {
    }

    // Đang ở trong chất lỏng nổi được (nước) sâu hơn `depth`.
    public static boolean inFloatableFluidDeeperThan(LivingEntity entity, double depth) {
        return entity.isInFluidDeeperThan(depth, FluidTags.ENTITY_FLOATABLE);
    }
}