package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.core.BlockPos;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: một thiên thạch đã tạo hố ở đây (để mod bản đồ đánh dấu). Cháy hết trên không thì không gửi.
public record MeteorLandedPayload(BlockPos pos) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<MeteorLandedPayload> TYPE = new CustomPacketPayload.Type<>(Soulfellow.id("meteor_landed"));

    public static final StreamCodec<ByteBuf, MeteorLandedPayload> CODEC =
            BlockPos.STREAM_CODEC.map(MeteorLandedPayload::new, MeteorLandedPayload::pos);

    @Override
    public CustomPacketPayload.Type<MeteorLandedPayload> type() {
        return TYPE;
    }
}
