package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: mở màn hình Lịch Mùa Vụ. Client tự đọc lịch từ đồng hồ thế giới nên gói tin không mang dữ liệu.
public record OpenAlmanacScreenPayload() implements CustomPacketPayload {

    public static final OpenAlmanacScreenPayload INSTANCE = new OpenAlmanacScreenPayload();

    public static final CustomPacketPayload.Type<OpenAlmanacScreenPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("open_almanac_screen"));

    public static final StreamCodec<ByteBuf, OpenAlmanacScreenPayload> CODEC = StreamCodec.unit(INSTANCE);

    @Override
    public CustomPacketPayload.Type<OpenAlmanacScreenPayload> type() {
        return TYPE;
    }
}
