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
        PayloadTypeRegistry.clientboundPlay().register(ThirstSyncPayload.TYPE, ThirstSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TemperatureSyncPayload.TYPE, TemperatureSyncPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DrinkWaterPayload.TYPE, DrinkWaterPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExtremeWeatherPayload.TYPE, ExtremeWeatherPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AmbientWeatherPayload.TYPE, AmbientWeatherPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MeteorPayload.TYPE, MeteorPayload.CODEC);

        ServerPlayNetworking.registerGlobalReceiver(SummonRequestPayload.TYPE,
                (payload, context) -> BondBraceletItem.handleSummonRequest(context.player(), payload));
        ServerPlayNetworking.registerGlobalReceiver(DrinkWaterPayload.TYPE,
                (payload, context) -> com.tranquoc.soulfellow.survival.Thirst.drinkByHand(context.player()));

        Soulfellow.LOGGER.debug("Registered Soulfellow packets");
    }
}