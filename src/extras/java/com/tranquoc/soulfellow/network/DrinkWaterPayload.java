package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Client -> server: tay không bấm chuột phải vào mặt nước. Server kiểm tra lại (tay trống, đúng là nước, trong tầm).
public record DrinkWaterPayload() implements CustomPacketPayload {
    public static final DrinkWaterPayload INSTANCE = new DrinkWaterPayload();
    public static final CustomPacketPayload.Type<DrinkWaterPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("drink_water"));
    public static final StreamCodec<ByteBuf, DrinkWaterPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<DrinkWaterPayload> type() {
        return TYPE;
    }
}
