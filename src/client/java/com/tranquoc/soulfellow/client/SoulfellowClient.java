package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.render.SoulfellowRenderer;
import com.tranquoc.soulfellow.registry.ModEntities;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.rendering.v1.EntityRendererRegistry;

public class SoulfellowClient implements ClientModInitializer {
	@Override
	public void onInitializeClient() {
		EntityRendererRegistry.register(ModEntities.SOULFELLOW, SoulfellowRenderer::new);
	}
}