package com.tranquoc.soulfellow;

import com.tranquoc.soulfellow.entity.CompanionBond;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModRecipes;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModItems;
import com.tranquoc.soulfellow.registry.ModSounds;
import com.tranquoc.soulfellow.registry.ModMenus;
import com.tranquoc.soulfellow.registry.ModBlocks;
import com.tranquoc.soulfellow.network.ModNetworking;
import com.tranquoc.soulfellow.command.ChatCommands;
import com.tranquoc.soulfellow.command.CompanionCommands;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import com.tranquoc.soulfellow.menu.FletchingMenu;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerEntityEvents;
import net.fabricmc.fabric.api.entity.event.v1.ServerLivingEntityEvents;
import net.minecraft.resources.Identifier;
import org.slf4j.Logger;
import org.slf4j.LoggerFactory;

public class Soulfellow implements ModInitializer {
	public static final String MOD_ID = "soulfellow";
	public static final Logger LOGGER = LoggerFactory.getLogger(MOD_ID);

	@Override
	public void onInitialize() {
		ModComponents.init();
		SoulfellowConfig.load(); // config/soulfellow.json
		ModItems.init();
		ModSounds.init();
		ModRecipes.init();
		ModBlocks.init();
		ModEntities.init();
		ModMenus.init();
		ModNetworking.init();
		com.tranquoc.soulfellow.survival.Thirst.register(); // khát nước
		com.tranquoc.soulfellow.survival.Temperature.register(); // thân nhiệt
		com.tranquoc.soulfellow.weather.ExtremeWeather.register(); // thời tiết cực đoan
		com.tranquoc.soulfellow.weather.AmbientWeather.register(); // thời tiết thường

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, buildContext, selection) -> CompanionCommands.register(dispatcher));
		ChatCommands.register();
		com.tranquoc.soulfellow.talk.CompanionTalk.register();
		UseBlockCallback.EVENT.register(FletchingMenu::onUseBlock); // Beta 1: giao diện Bàn làm tên
		com.tranquoc.soulfellow.compat.BetterCombatCompat.init(); // Beta 1: Better Combat (không bắt buộc)

		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof SoulfellowEntity companion) {
				CompanionRegistry.get(level.getServer()).onEntityUnloaded(companion);
			}
		});

		// Cổng Beta 1: com qua cổng cùng chủ (chunk chiều cũ ngừng tick nên com không tự đi vào cổng được).
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
				com.tranquoc.soulfellow.ai.PortalFollow::tick);
		// Mùa vụ: báo khi sang mùa mới.
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
				com.tranquoc.soulfellow.season.SeasonAnnouncer::tick);
		// Mùa: khí hậu (nhiệt độ, mưa nắng) theo mùa của Thế giới chính.
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
				com.tranquoc.soulfellow.season.SeasonClimate::serverTick);

		// Hảo cảm: cùng chủ hạ quái / trùm.
		ServerLivingEntityEvents.AFTER_DEATH.register(CompanionBond::onDeath);

		LOGGER.info("Soulfellow initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}