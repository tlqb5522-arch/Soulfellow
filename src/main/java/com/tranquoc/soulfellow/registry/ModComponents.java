package com.tranquoc.soulfellow.registry;

import com.tranquoc.soulfellow.Soulfellow;
import java.util.UUID;
import net.minecraft.core.Registry;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponentType;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.util.ExtraCodecs;

public final class ModComponents {
    public static final int MIN_TIER = 1;
    public static final int MAX_TIER = 7;

    // Companion mà vòng tay đang gắn. Không có component này nghĩa là vòng tay chưa gắn.
    public static final DataComponentType<UUID> BOND_COMPANION = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_companion"),
            DataComponentType.<UUID>builder()
                    .persistent(UUIDUtil.CODEC)
                    .networkSynchronized(UUIDUtil.STREAM_CODEC)
                    .build()
    );

    // Bậc vòng tay: 1 Gỗ, 2 Đồng, 3 Sắt, 4 Vàng, 5 Ngọc lục bảo, 6 Kim cương, 7 Netherite.
    public static final DataComponentType<Integer> BOND_TIER = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_tier"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.intRange(MIN_TIER, MAX_TIER))
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    private ModComponents() {
    }

    public static void init() {
        Soulfellow.LOGGER.info("Da dang ky component vong tay");
    }
}