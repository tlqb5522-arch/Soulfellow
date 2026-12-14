package com.tranquoc.soulfellow.mc;

import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.LivingEntity;

// [Tương thích - bản 26.4] Thực thể và chất lỏng. 26.4 bỏ isInFluidDeeperThan.
public final class McEntity {
    private McEntity() {
    }

    // Đang ở trong chất lỏng nổi được (nước) sâu hơn `depth`.
    public static boolean inFloatableFluidDeeperThan(LivingEntity entity, double depth) {
        return entity.isInFloatableFluid() && entity.getFluidHeight(FluidTags.ENTITY_FLOATABLE) > depth;
    }
}