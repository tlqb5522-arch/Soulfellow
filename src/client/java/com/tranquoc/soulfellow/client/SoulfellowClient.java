package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.mc.McClientRegistry;
import com.tranquoc.soulfellow.client.render.CapeTextures;
import com.tranquoc.soulfellow.client.render.SoulfellowModelLayers;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import com.tranquoc.soulfellow.client.render.SoulfellowRenderer;
import com.tranquoc.soulfellow.client.screen.FletchingScreen;
import com.tranquoc.soulfellow.client.screen.SoulfellowScreen;
import com.tranquoc.soulfellow.client.screen.SummonScreen;
import com.tranquoc.soulfellow.network.OpenSummonScreenPayload;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModMenus;
import com.tranquoc.soulfellow.client.CompanionHud;
import com.tranquoc.soulfellow.client.render.SoulBlocksClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;

public class SoulfellowClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		// Lớp mô hình có khớp khuỷu, gối (thân và giáp); đăng ký trước renderer.
		ModelLayerRegistry.registerModelLayer(SoulfellowModelLayers.BODY, SoulfellowModelLayers::createBodyLayer);
		ModelLayerRegistry.registerModelLayer(SoulfellowModelLayers.CAPE, SoulfellowModelLayers::createCapeLayer);
		// Áo choàng từ file: rời thế giới thì quên, lần sau vào đọc lại (đổi file áo không cần tắt game).
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CapeTextures.clear());
		ModelLayerRegistry.registerArmorModelLayers(SoulfellowModelLayers.ARMOR, SoulfellowModelLayers::createArmorLayers);
		McClientRegistry.entityRenderer(ModEntities.SOULFELLOW, SoulfellowRenderer::new);
		McClientRegistry.menuScreen(ModMenus.SOULFELLOW, SoulfellowScreen::new);
		McClientRegistry.menuScreen(ModMenus.FLETCHING, FletchingScreen::new);
		CompanionHud.register();
		BlueprintPreview.register(); // Beta 2: khung xem trước Bản vẽ
		SoulBlocksClient.register();
		PotionCauldronTint.register();

		// Server bảo mở màn hình Gọi Companion khi người chơi dùng vòng tay chưa gắn.
		ClientPlayNetworking.registerGlobalReceiver(OpenSummonScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new SummonScreen(payload.mainHand())));
	}
}