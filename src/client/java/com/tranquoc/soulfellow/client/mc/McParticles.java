package com.tranquoc.soulfellow.client.mc;

import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.world.item.Items;

// [Tương thích - bản 26.4] Hạt. 26.4 bỏ ParticleTypes.ITEM_SNOWBALL (dùng ItemParticleOption của Quả cầu tuyết).
public final class McParticles {
    private static ItemParticleOption snowball;

    private McParticles() {
    }

    // Hạt vụn tuyết (mưa đá, bão tuyết).
    public static ParticleOptions snowball() {
        if (snowball == null) {
            snowball = new ItemParticleOption(ParticleTypes.ITEM, Items.SNOWBALL);
        }
        return snowball;
    }
}
