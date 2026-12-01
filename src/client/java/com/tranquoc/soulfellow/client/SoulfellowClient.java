package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.render.SoulfellowRenderer;
import com.tranquoc.soulfellow.client.screen.SoulfellowScreen;
import com.tranquoc.soulfellow.client.screen.SummonScreen;
import com.tranquoc.soulfellow.network.OpenSummonScreenPayload;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModMenus;
import com.tranquoc.soulfellow.client.CompanionHud;
import com.tranquoc.soulfellow.client.render.SoulBlocksClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRenderers;

public class SoulfellowClient implements ClientModInitializer {

	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.SOULFELLOW, SoulfellowRenderer::new);
		MenuScreens.register(ModMenus.SOULFELLOW, SoulfellowScreen::new);
		CompanionHud.register();
		SoulBlocksClient.register();

		// Server bảo mở màn hình Gọi Companion khi người chơi dùng vòng tay chưa gắn.
		ClientPlayNetworking.registerGlobalReceiver(OpenSummonScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new SummonScreen(payload.mainHand())));
	}
}