package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: thân nhiệt (-100..100) để vẽ nhiệt kế; Integer.MIN_VALUE = tắt thân nhiệt (ẩn).
public record TemperatureSyncPayload(int body) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<TemperatureSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("temperature_sync"));

    public static final StreamCodec<ByteBuf, TemperatureSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.INT, TemperatureSyncPayload::body, TemperatureSyncPayload::new);

    @Override
    public CustomPacketPayload.Type<TemperatureSyncPayload> type() {
        return TYPE;
    }
}
