package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: lượng nước của người chơi (0..20) để vẽ thanh nước; -1 = tắt khát nước (ẩn thanh).
public record ThirstSyncPayload(int level) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ThirstSyncPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("thirst_sync"));

    public static final StreamCodec<ByteBuf, ThirstSyncPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ThirstSyncPayload::level, ThirstSyncPayload::new);

    @Override
    public CustomPacketPayload.Type<ThirstSyncPayload> type() {
        return TYPE;
    }
}
