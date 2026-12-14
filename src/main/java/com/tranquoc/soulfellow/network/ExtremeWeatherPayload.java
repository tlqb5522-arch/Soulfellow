package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: thời tiết cực đoan đang có (ExtremeWeather.Kind, 0 = không) và tâm gió lốc (x, z).
public record ExtremeWeatherPayload(int kind, float x, float z) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ExtremeWeatherPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("extreme_weather"));

    public static final StreamCodec<ByteBuf, ExtremeWeatherPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ExtremeWeatherPayload::kind,
            ByteBufCodecs.FLOAT, ExtremeWeatherPayload::x,
            ByteBufCodecs.FLOAT, ExtremeWeatherPayload::z,
            ExtremeWeatherPayload::new);

    @Override
    public CustomPacketPayload.Type<ExtremeWeatherPayload> type() {
        return TYPE;
    }
}
