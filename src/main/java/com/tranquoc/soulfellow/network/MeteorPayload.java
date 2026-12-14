package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: một thiên thạch đang rơi từ (sx, sy, sz) xuống (ex, ey, ez) trong `ticks` tick (client vẽ vệt lửa).
public record MeteorPayload(float sx, float sy, float sz, float ex, float ey, float ez, int ticks) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<MeteorPayload> TYPE = new CustomPacketPayload.Type<>(Soulfellow.id("meteor"));

    public static final StreamCodec<ByteBuf, MeteorPayload> CODEC = StreamCodec.of(
            (buf, p) -> {
                buf.writeFloat(p.sx());
                buf.writeFloat(p.sy());
                buf.writeFloat(p.sz());
                buf.writeFloat(p.ex());
                buf.writeFloat(p.ey());
                buf.writeFloat(p.ez());
                buf.writeInt(p.ticks());
            },
            buf -> new MeteorPayload(buf.readFloat(), buf.readFloat(), buf.readFloat(),
                    buf.readFloat(), buf.readFloat(), buf.readFloat(), buf.readInt()));

    @Override
    public CustomPacketPayload.Type<MeteorPayload> type() {
        return TYPE;
    }
}
