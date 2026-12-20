package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import io.netty.buffer.ByteBuf;
import net.minecraft.network.codec.ByteBufCodecs;
import net.minecraft.network.codec.StreamCodec;
import net.minecraft.network.protocol.common.custom.CustomPacketPayload;

// Server -> client: luật trò chơi của Soulfellow Extras trong thế giới đang chơi (cờ bit, xem ExtrasRules).
public record ExtrasRulesPayload(int flags) implements CustomPacketPayload {
    public static final CustomPacketPayload.Type<ExtrasRulesPayload> TYPE =
            new CustomPacketPayload.Type<>(Soulfellow.id("extras_rules"));

    public static final StreamCodec<ByteBuf, ExtrasRulesPayload> CODEC = StreamCodec.composite(
            ByteBufCodecs.VAR_INT, ExtrasRulesPayload::flags, ExtrasRulesPayload::new);

    @Override
    public CustomPacketPayload.Type<ExtrasRulesPayload> type() {
        return TYPE;
    }
}
