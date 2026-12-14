package com.tranquoc.soulfellow.client.mc;

import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;

// [Tương thích - bản 26.3] Hạt. 26.4 bỏ ParticleTypes.ITEM_SNOWBALL (dùng ItemParticleOption của Quả cầu tuyết).
public final class McParticles {
    private McParticles() {
    }

    // Hạt vụn tuyết (mưa đá, bão tuyết).
    public static ParticleOptions snowball() {
        return ParticleTypes.ITEM_SNOWBALL;
    }
}
