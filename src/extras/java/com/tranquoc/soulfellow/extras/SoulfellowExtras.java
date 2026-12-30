package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.api.SoulfellowAddons;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.Handbook;
import com.tranquoc.soulfellow.network.AmbientWeatherPayload;
import com.tranquoc.soulfellow.network.DrinkWaterPayload;
import com.tranquoc.soulfellow.network.ExtremeWeatherPayload;
import com.tranquoc.soulfellow.network.MeteorLandedPayload;
import com.tranquoc.soulfellow.network.MeteorPayload;
import com.tranquoc.soulfellow.network.OpenAlmanacScreenPayload;
import com.tranquoc.soulfellow.network.TemperatureSyncPayload;
import com.tranquoc.soulfellow.network.ThirstSyncPayload;
import com.tranquoc.soulfellow.registry.ExtrasItems;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonAnnouncer;
import com.tranquoc.soulfellow.season.SeasonClimate;
import com.tranquoc.soulfellow.season.SeasonManager;
import com.tranquoc.soulfellow.survival.Temperature;
import com.tranquoc.soulfellow.survival.Thirst;
import com.tranquoc.soulfellow.weather.AmbientWeather;
import com.tranquoc.soulfellow.weather.ExtremeWeather;
import java.util.List;
import net.fabricmc.api.ModInitializer;
import net.fabricmc.fabric.api.command.v2.CommandRegistrationCallback;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.PayloadTypeRegistry;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;

// Soulfellow Extras: phần thêm cho chơi cá nhân, cài cùng Soulfellow (mod này cần Soulfellow).
// Mùa vụ và Lịch Mùa Vụ, khát nước và thân nhiệt (người chơi lẫn bạn đồng hành), Nước bẩn, thời tiết cực đoan và
// thời tiết thường, bầu trời tự vẽ, gói Độ sáng, lò nung nhanh. Móc vào Soulfellow qua com.tranquoc.soulfellow.api.
public class SoulfellowExtras implements ModInitializer {
    private static final String[] SEASON_QUERY = {"day la mua gi", "bay gio la mua gi", "hom nay la mua gi",
            "mua gi hien tai", "hien tai la mua nao", "dang la mua nao", "mua hien tai", "what season is it",
            "what season", "which season", "current season"};
    private static final String[] CROP_QUERY = {"mua nay trong cay gi", "nen trong cay gi", "cay gi hop mua", "cay nao hop mua",
            "trong gi bay gio", "what should we plant", "what crops are in season", "what can we grow"};

    @Override
    public void onInitialize() {
        ExtrasConfig.load(); // config/soulfellow-extras.json
        ExtrasItems.init();
        com.tranquoc.soulfellow.survival.CanteenBoiling.register(); // đun Bi đông nước bẩn
        com.tranquoc.soulfellow.survival.CanteenUpgrade.register();
        registerNetworking();
        ExtrasRules.register(); // luật trò chơi bật/tắt từng thế giới
        Thirst.register(); // khát nước
        net.fabricmc.fabric.api.event.player.UseItemCallback.EVENT.register(com.tranquoc.soulfellow.survival.CanteenItem::shieldYields);
        com.tranquoc.soulfellow.survival.WildCrops.register(); // cây dại chỉ rơi đồ để trồng
        com.tranquoc.soulfellow.survival.Newcomer.init(); // hiệu ứng Bảo hộ người mới
        Temperature.register(); // thân nhiệt
        ExtremeWeather.register(); // thời tiết cực đoan
        AmbientWeather.register(); // thời tiết thường
        // Mùa vụ: báo khi sang mùa mới; khí hậu (nhiệt độ, mưa nắng) theo mùa của Thế giới chính.
        ServerTickEvents.END_SERVER_TICK.register(SeasonAnnouncer::tick);
        ServerTickEvents.END_SERVER_TICK.register(SeasonClimate::serverTick);
        CommandRegistrationCallback.EVENT.register((dispatcher, buildContext, selection) -> ExtrasCommands.register(dispatcher));

        // Móc vào bạn đồng hành.
        SoulfellowAddons.register(new ExtrasCompanion());
        SoulfellowAddons.setCropSeasons(new ExtrasCropSeasons());
        SoulfellowAddons.addChatTopic(SEASON_QUERY, SoulfellowExtras::replySeason);
        SoulfellowAddons.addChatTopic(CROP_QUERY, SoulfellowExtras::replyCrops);
        SoulfellowAddons.addHandbookSection(Handbook.Book.FARM, new Handbook.Section("seasons", 3));

        Soulfellow.LOGGER.info("Soulfellow Extras initialized");
    }

    private static void registerNetworking() {
        PayloadTypeRegistry.clientboundPlay().register(OpenAlmanacScreenPayload.TYPE, OpenAlmanacScreenPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ThirstSyncPayload.TYPE, ThirstSyncPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(com.tranquoc.soulfellow.network.ExtrasRulesPayload.TYPE, com.tranquoc.soulfellow.network.ExtrasRulesPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(TemperatureSyncPayload.TYPE, TemperatureSyncPayload.CODEC);
        PayloadTypeRegistry.serverboundPlay().register(DrinkWaterPayload.TYPE, DrinkWaterPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(ExtremeWeatherPayload.TYPE, ExtremeWeatherPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(AmbientWeatherPayload.TYPE, AmbientWeatherPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MeteorPayload.TYPE, MeteorPayload.CODEC);
        PayloadTypeRegistry.clientboundPlay().register(MeteorLandedPayload.TYPE, MeteorLandedPayload.CODEC);
        ServerPlayNetworking.registerGlobalReceiver(DrinkWaterPayload.TYPE,
                (payload, context) -> Thirst.drinkByHand(context.player()));
    }

    private static Component seasonName(Season season) {
        return Component.translatable("soulfellow.season." + season.name().toLowerCase(java.util.Locale.ROOT));
    }

    // "Bây giờ là mùa gì?"
    private static void replySeason(SoulfellowEntity companion) {
        Season season = SeasonManager.currentSeason(companion.level());
        companion.tellOwner(Component.translatable("soulfellow.chat.reply.season", seasonName(season)));
    }

    // "Mùa này trồng cây gì?" Lấy từ lịch mùa (tag), nên cây của mod khác thêm vào tag cũng được kể.
    private static void replyCrops(SoulfellowEntity companion) {
        Season season = SeasonManager.currentSeason(companion.level());
        MutableComponent crops = Component.empty();
        List<Block> list = CropSeasonRegistry.plantableIn(season);
        for (int i = 0; i < list.size(); i++) {
            if (i > 0) {
                crops.append(Component.literal(", "));
            }
            crops.append(new ItemStack(list.get(i).asItem()).getHoverName());
        }
        companion.tellOwner(Component.translatable("soulfellow.chat.reply.crops", seasonName(season), crops));
    }
}
