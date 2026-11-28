package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Client -> server: lựa chọn ở màn hình Gọi Companion. Server kiểm tra lại toàn bộ.
public record SummonRequestPayload(boolean mainHand, String gender, String pronouns, String name, String skin)
        implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<SummonRequestPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("summon_request"));

    public static final StreamCodec<ByteBuf, SummonRequestPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, SummonRequestPayload::mainHand,
            ByteBufCodecs.stringUtf8(16), SummonRequestPayload::gender,
            ByteBufCodecs.stringUtf8(32), SummonRequestPayload::pronouns,
            ByteBufCodecs.stringUtf8(64), SummonRequestPayload::name,
            ByteBufCodecs.stringUtf8(16), SummonRequestPayload::skin,
            SummonRequestPayload::new);

    @Override
    public CustomPacketPayload.Type<SummonRequestPayload> type() {
        return TYPE;
    }
}