package com.tranquoc.soulfellow;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModItems;
import com.tranquoc.soulfellow.registry.ModMenus;
import com.tranquoc.soulfellow.network.ModNetworking;
import com.tranquoc.soulfellow.command.CompanionCommands;
import com.tranquoc.soulfellow.ai.HostileTargeting;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Soulfellow implements ModInitializer {
	public static final String MOD_ID = "soulfellow";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModComponents.init();
		ModItems.init();
		ModEntities.init();
		ModMenus.init();
		ModNetworking.init();

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, buildContext, selection) -> CompanionCommands.register(dispatcher));

		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof SoulfellowEntity companion) {
				CompanionRegistry.get(level.getServer()).onEntityUnloaded(companion);
			}
		});
		ServerEntityEvents.ENTITY_LOAD.register((entity, level) -> HostileTargeting.onEntityLoad(entity));

		LOGGER.info("Soulfellow da khoi dong");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}