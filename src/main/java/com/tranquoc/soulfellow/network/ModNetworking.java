package com.tranquoc.soulfellow.network;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;

public final class ModNetworking {
    private ModNetworking() {
    }

    public static void init() {
        // Phải đăng ký kiểu gói tin trước khi đăng ký bộ nhận.
        PayloadTypeRegistry.clientboundPlay().register(OpenSummonScreenPayload.TYPE, OpenSummonScreenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(OpenAlmanacScreenPayload.TYPE, OpenAlmanacScreenPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(SummonRequestPayload.TYPE, SummonRequestPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SummonRequestPayload.TYPE,
                (payload, context) -> BondBraceletItem.handleSummonRequest(context.player(), payload));

        Soulfellow.LOGGER.debug("Registered Soulfellow packets");
    }
}