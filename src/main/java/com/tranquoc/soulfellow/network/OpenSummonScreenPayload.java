package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: mở màn hình Gọi Companion. mainHand cho biết vòng tay ở tay nào.
public record OpenSummonScreenPayload(boolean mainHand) implements CustomPacketPayload {

    public static final CustomPacketPayload.Type<OpenSummonScreenPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("open_summon_screen"));

    public static final StreamCodec<ByteBuf, OpenSummonScreenPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.BOOL, OpenSummonScreenPayload::mainHand,
            OpenSummonScreenPayload::new);

    @Override
    public CustomPacketPayload.Type<OpenSummonScreenPayload> type() {
        return TYPE;
    }
}