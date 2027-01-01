package com.tranquoc.soulfellow;

import com.tranquoc.soulfellow.entity.CompanionBond;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModRecipes;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.ModItems;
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
		ModRecipes.init();
		ModBlocks.init();
		ModEntities.init();
		ModMenus.init();
		ModNetworking.init();

		CommandRegistrationCallback.EVENT.register(
				(dispatcher, buildContext, selection) -> CompanionCommands.register(dispatcher));
		ChatCommands.register();
		com.tranquoc.soulfellow.talk.CompanionTalk.register();
		UseBlockCallback.EVENT.register(com.tranquoc.soulfellow.block.PotionCauldronBlock::onUseEmptyCauldron); // Vạc thuốc
		UseBlockCallback.EVENT.register(FletchingMenu::onUseBlock); // Beta 1: giao diện Bàn làm tên
		com.tranquoc.soulfellow.compat.BetterCombatCompat.init(); // Beta 1: Better Combat (không bắt buộc)
		com.tranquoc.soulfellow.compat.ClaimCompat.init(); // đất người khác khoanh (claim): com theo quyền của chủ
		com.tranquoc.soulfellow.compat.TrimlightCompat.init(); // khả năng trang trí giáp của Trimlight (không bắt buộc)
		com.tranquoc.soulfellow.compat.SkewerGrill.init(); // Vỉ nướng của Barbeque's Delight (không bắt buộc)
		com.tranquoc.soulfellow.compat.SpellCompat.init(); // Beta 2: RPG Series / Spell Engine (không bắt buộc)

		ServerEntityEvents.ENTITY_UNLOAD.register((entity, level) -> {
			if (entity instanceof SoulfellowEntity companion) {
				CompanionRegistry.get(level.getServer()).onEntityUnloaded(companion);
			}
		});

		// Cổng Beta 1: com qua cổng cùng chủ (chunk chiều cũ ngừng tick nên com không tự đi vào cổng được).
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(
				com.tranquoc.soulfellow.ai.PortalFollow::tick);
		net.fabricmc.fabric.api.event.lifecycle.v1.CommonLifecycleEvents.TAGS_LOADED.register(
				(registries, client) -> com.tranquoc.soulfellow.item.CropAlmanac.forget());
		// Sổ Ký Ức Nhà Nông: có hạt mới trong túi thì sổ nhớ ra cây đó (mỗi giây); đủ mốc thì mở mảnh ký ức;
		// com Nông dân chăm cây quanh mình theo số mảnh ký ức (mỗi 5 giây).
		net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents.END_SERVER_TICK.register(server -> {
			int t = server.getTickCount();
			for (net.minecraft.server.level.ServerPlayer player : server.getPlayerList().getPlayers()) {
				if (t % 20 == 0) {
					com.tranquoc.soulfellow.item.AlmanacMemory.tick(player);
				}
				if (t % 200 == 0) {
					com.tranquoc.soulfellow.item.CropAlmanac.refresh(player);
				}
				if (t % 100 == 0 && player.level() instanceof net.minecraft.server.level.ServerLevel level) {
					for (var farmer : com.tranquoc.soulfellow.item.AlmanacMemory.farmersOf(player, 96)) {
						com.tranquoc.soulfellow.item.AlmanacMemory.tendCrops(farmer, level);
					}
				}
			}
		});
		// Vào thế giới lần đầu: nhận quyển sổ trắng.
		net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
				com.tranquoc.soulfellow.item.CropAlmanac.giveOnJoin(handler.player));

		// Hảo cảm: cùng chủ hạ quái / trùm.
		ServerLivingEntityEvents.AFTER_DEATH.register(CompanionBond::onDeath);

		LOGGER.info("Soulfellow initialized");
	}

	public static Identifier id(String path) {
		return Identifier.fromNamespaceAndPath(MOD_ID, path);
	}
}