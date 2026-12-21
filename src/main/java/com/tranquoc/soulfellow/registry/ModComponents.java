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

    // Kiểu vòng: "<gỗ>/<đá>" theo Ván và đá dùng khi chế tạo (vd. "spruce/andesite"). Xem item/BraceletStyle.
    public static final DataComponentType<String> BRACELET_STYLE = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bracelet_style"),
            DataComponentType.<String>builder()
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8)
                    .build()
    );

    // Bậc mà hảo cảm đã cho phép nâng tới (Companion ghi lên vòng của chủ). Bàn rèn chỉ cho nâng tới bậc này.
    public static final DataComponentType<Integer> BOND_UNLOCKED = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_unlocked"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.intRange(MIN_TIER, MAX_TIER))
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    // A4c3: linh hồn đang nghỉ sau nghi lễ. Số giây còn lại và tổng số giây nghỉ (để vẽ thanh như độ bền).
    // Server cập nhật mỗi giây khi vòng nằm trong túi; hết giờ thì bỏ cả hai.
    public static final DataComponentType<Integer> REST_LEFT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("rest_left"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    public static final DataComponentType<Integer> REST_TOTAL = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("rest_total"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );


    // Hảo cảm của Companion với chủ (0–1000) và mốc bậc đang đi: từ BOND_FROM tới BOND_NEXT (bằng nhau là đã tối đa).
    // Server ghi mỗi giây khi vòng nằm trong túi chủ và com đang có mặt; vòng vẽ thanh như độ bền và dòng mô tả.
    public static final DataComponentType<Integer> BOND_AFFINITY = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_affinity"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    // Beta 2: Bản vẽ — mẫu đang chọn, góc đặt công trình, hướng xoay (0..3 = Rotation).
    public static final DataComponentType<String> BLUEPRINT_ID = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("blueprint_id"),
            DataComponentType.<String>builder()
                    .persistent(com.mojang.serialization.Codec.STRING)
                    .networkSynchronized(ByteBufCodecs.STRING_UTF8)
                    .build()
    );

    public static final DataComponentType<net.minecraft.core.BlockPos> BLUEPRINT_ANCHOR = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("blueprint_anchor"),
            DataComponentType.<net.minecraft.core.BlockPos>builder()
                    .persistent(net.minecraft.core.BlockPos.CODEC)
                    .networkSynchronized(net.minecraft.core.BlockPos.STREAM_CODEC)
                    .build()
    );

    public static final DataComponentType<Integer> BLUEPRINT_ROTATION = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("blueprint_rotation"),
            DataComponentType.<Integer>builder()
                    .persistent(com.mojang.serialization.Codec.INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    public static final DataComponentType<Integer> BOND_FROM = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_from"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    public static final DataComponentType<Integer> BOND_NEXT = Registry.register(
            BuiltInRegistries.DATA_COMPONENT_TYPE,
            Soulfellow.id("bond_next"),
            DataComponentType.<Integer>builder()
                    .persistent(ExtraCodecs.NON_NEGATIVE_INT)
                    .networkSynchronized(ByteBufCodecs.VAR_INT)
                    .build()
    );

    private ModComponents() {
    }

    public static void init() {
        Soulfellow.LOGGER.debug("Registered bracelet components");
    }
}