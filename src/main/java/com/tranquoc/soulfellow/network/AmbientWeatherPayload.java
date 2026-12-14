package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: các kiểu thời tiết thường đang có (cờ AmbientWeather).
public record AmbientWeatherPayload(int flags) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<AmbientWeatherPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("ambient_weather"));

    public static final StreamCodec<ByteBuf, AmbientWeatherPayload> CODEC =
            ByteBufCodecs.VAR_INT.map(AmbientWeatherPayload::new, AmbientWeatherPayload::flags);

    @Override
    public CustomPacketPayload.Type<AmbientWeatherPayload> type() {
        return TYPE;
    }
}
