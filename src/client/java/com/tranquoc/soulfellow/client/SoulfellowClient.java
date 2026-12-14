package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.render.CapeTextures;
import com.tranquoc.soulfellow.client.render.SoulfellowModelLayers;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import com.tranquoc.soulfellow.client.render.SoulfellowRenderer;
import com.tranquoc.soulfellow.client.screen.FletchingScreen;
import com.tranquoc.soulfellow.client.screen.SoulfellowScreen;
import com.tranquoc.soulfellow.client.screen.SummonScreen;
import com.tranquoc.soulfellow.network.OpenAlmanacScreenPayload;
import com.tranquoc.soulfellow.network.OpenSummonScreenPayload;
import com.tranquoc.soulfellow.client.screen.AlmanacScreen;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModMenus;
import com.tranquoc.soulfellow.client.CompanionHud;
import com.tranquoc.soulfellow.client.render.SoulBlocksClient;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.client.rendering.v1.ModelLayerRegistry;
import net.minecraft.client.gui.screens.MenuScreens;
import com.tranquoc.soulfellow.menu.FletchingMenu;
import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import net.minecraft.client.renderer.entity.EntityRenderers;
import net.minecraft.client.core.registries.BuiltInClientRegistries;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;

public class SoulfellowClient implements ClientModInitializer {
	private static net.minecraft.client.multiplayer.ClientLevel seasonLevel;

	@Override
	public void onInitializeClient() {
		// Gói tài nguyên đi kèm (menu Gói tài nguyên): kéo dài thanh Độ sáng như Fullslide nhưng vẫn thấy rõ nguồn sáng.
		// File trong src/main/resources/resourcepacks/<tên>/ (shader lightmap.fsh của 26.3, chỉ thêm phần nâng sáng).
		net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(com.tranquoc.soulfellow.Soulfellow.MOD_ID).ifPresent(mod -> {
			for (String pack : new String[] {"brighter", "brightest"}) {
				net.fabricmc.fabric.api.resource.v1.ResourceLoader.registerBuiltinPack(com.tranquoc.soulfellow.Soulfellow.id(pack), mod,
						net.minecraft.network.chat.Component.translatable("soulfellow.pack." + pack),
						net.fabricmc.fabric.api.resource.v1.pack.PackActivationType.NORMAL);
			}
		});
		// Lớp mô hình có khớp khuỷu, gối (thân và giáp); đăng ký trước renderer.
		ModelLayerRegistry.registerModelLayer(SoulfellowModelLayers.BODY, SoulfellowModelLayers::createBodyLayer);
		ModelLayerRegistry.registerModelLayer(SoulfellowModelLayers.CAPE, SoulfellowModelLayers::createCapeLayer);
		// Áo choàng từ file: rời thế giới thì quên, lần sau vào đọc lại (đổi file áo không cần tắt game).
		ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> CapeTextures.clear());
		ModelLayerRegistry.registerArmorModelLayers(SoulfellowModelLayers.ARMOR, SoulfellowModelLayers::createArmorLayers);
		// 26.4: renderer và màn hình nằm trong registry phía client.
		EntityRenderers.register(BuiltInClientRegistries.ENTITY_RENDERER, ModEntities.SOULFELLOW, SoulfellowRenderer::new);
		MenuScreens.ScreenConstructor<SoulfellowMenu, SoulfellowScreen> soulfellowScreen = SoulfellowScreen::new;
		Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(ModMenus.SOULFELLOW), soulfellowScreen);
		MenuScreens.ScreenConstructor<FletchingMenu, FletchingScreen> fletchingScreen = FletchingScreen::new;
		Registry.register(BuiltInClientRegistries.MENU_SCREEN, BuiltInRegistries.MENU.getKey(ModMenus.FLETCHING), fletchingScreen);
		CompanionHud.register();
		ThirstHud.register(); // thanh nước, uống tay không
		ExtremeWeatherClient.register(); // bão cát, bão tuyết, mưa đá, gió lốc
		AmbientWeatherClient.register(); // sương mù, mưa phùn, nồm, gió, sương giá, cầu vồng, sao băng, cực quang
		CropSeasonDisplay.register();
		// Mùa: màu cỏ / lá theo mùa. Sang mùa mới thì báo vẽ lại (khối đã vẽ đổi màu khi được vẽ lại).
		net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents.END_CLIENT_TICK.register(client -> {
			if (client.level != seasonLevel) {
				seasonLevel = client.level; // vào thế giới / chiều khác: quên thông tin cột cũ
				SeasonTint.clear();
			}
			if (client.level != null && com.tranquoc.soulfellow.season.SeasonClimate.clientTick(client.level)) {
				SeasonRefresh.refresh(client);
			}
		});
		SoulBlocksClient.register();

		// Server bảo mở màn hình Gọi Companion khi người chơi dùng vòng tay chưa gắn.
		ClientPlayNetworking.registerGlobalReceiver(OpenSummonScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new SummonScreen(payload.mainHand())));
		// Bấm Lịch Mùa Vụ: mở màn hình lịch.
		ClientPlayNetworking.registerGlobalReceiver(OpenAlmanacScreenPayload.TYPE,
				(payload, context) -> context.client().gui.setScreen(new AlmanacScreen()));
	}
}