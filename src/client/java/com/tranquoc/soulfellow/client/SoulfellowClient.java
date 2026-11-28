package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.render.SoulfellowRenderer;
import com.tranquoc.soulfellow.client.screen.SoulfellowScreen;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModMenus;
import net.fabricmc.api.ClientModInitializer;
import net.minecraft.client.gui.screens.MenuScreens;
import net.minecraft.client.renderer.entity.EntityRenderers;

public class SoulfellowClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRenderers.register(ModEntities.SOULFELLOW, SoulfellowRenderer::new);
		MenuScreens.register(ModMenus.SOULFELLOW, SoulfellowScreen::new);
	}
}