package com.tranquoc.soulfellow.extras.client;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.client.AmbientWeatherClient;
import com.tranquoc.soulfellow.client.CropSeasonDisplay;
import com.tranquoc.soulfellow.client.ExtremeWeatherClient;
import com.tranquoc.soulfellow.client.SeasonRefresh;
import com.tranquoc.soulfellow.client.SeasonTint;
import com.tranquoc.soulfellow.client.ThirstHud;
import com.tranquoc.soulfellow.client.api.CompanionHudRows;
import com.tranquoc.soulfellow.client.mc.McGui;
import com.tranquoc.soulfellow.client.screen.AlmanacScreen;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.extras.ExtrasCompanion;
import com.tranquoc.soulfellow.network.OpenAlmanacScreenPayload;
import com.tranquoc.soulfellow.season.SeasonClimate;
import net.fabricmc.api.ClientModInitializer;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.fabricmc.fabric.api.resource.v1.ResourceLoader;
import net.fabricmc.fabric.api.resource.v1.pack.PackActivationType;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;

public class SoulfellowExtrasClient implements ClientModInitializer {
    private static ClientLevel seasonLevel;

    private static final int ICON = 9;
    private static final int STEP = 8;
    private static final Identifier THIRST_EMPTY = Soulfellow.id("hud/thirst_empty");
    private static final Identifier THIRST_HALF = Soulfellow.id("hud/thirst_half");
    private static final Identifier THIRST_FULL = Soulfellow.id("hud/thirst_full");
    private static final Identifier[] THERMO = {
            Soulfellow.id("hud/temperature_freezing"), Soulfellow.id("hud/temperature_cold"),
            Soulfellow.id("hud/temperature_neutral"), Soulfellow.id("hud/temperature_hot"),
            Soulfellow.id("hud/temperature_burning")};

    @Override
    public void onInitializeClient() {
        // Luật trò chơi của thế giới (khát nước, thân nhiệt, mùa vụ, thời tiết) do máy chủ gửi xuống.
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking.registerGlobalReceiver(
                com.tranquoc.soulfellow.network.ExtrasRulesPayload.TYPE,
                (payload, context) -> com.tranquoc.soulfellow.extras.ExtrasRules.receive(payload.flags()));
        net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents.DISCONNECT.register(
                (handler, client) -> com.tranquoc.soulfellow.extras.ExtrasRules.resetClient());
        // Gói tài nguyên đi kèm (menu Gói tài nguyên): kéo dài thanh Độ sáng như Fullslide nhưng vẫn thấy rõ nguồn sáng.
        // File trong src/extras/resources/resourcepacks/<tên>/ (shader lightmap.fsh của game, thêm phần nâng sáng).
        FabricLoader.getInstance().getModContainer("soulfellow_extras").ifPresent(mod -> {
            for (String pack : new String[] {"brighter", "brightest"}) {
                ResourceLoader.registerBuiltinPack(Soulfellow.id(pack), mod,
                        Component.translatable("soulfellow.pack." + pack), PackActivationType.NORMAL);
            }
        });
        ThirstHud.register(); // thanh nước, uống tay không
        ExtremeWeatherClient.register(); // bão cát, bão tuyết, mưa đá, gió lốc
        AmbientWeatherClient.register(); // sương mù, mưa phùn, nồm, gió, sương giá, cầu vồng, sao băng, cực quang
        CropSeasonDisplay.register();
        com.tranquoc.soulfellow.client.WarmthTooltip.register(); // món nào giữ ấm, chống nóng, giải nhiệt
        // Mùa: màu cỏ / lá theo mùa. Sang mùa mới thì báo vẽ lại (khối đã vẽ đổi màu khi được vẽ lại).
        ClientTickEvents.END_CLIENT_TICK.register(client -> {
            if (client.level != seasonLevel) {
                seasonLevel = client.level; // vào thế giới / chiều khác: quên thông tin cột cũ
                SeasonTint.clear();
            }
            if (client.level != null && SeasonClimate.clientTick(client.level)) {
                SeasonRefresh.refresh(client);
            }
        });
        // Bấm Lịch Mùa Vụ: mở màn hình lịch.
        ClientPlayNetworking.registerGlobalReceiver(OpenAlmanacScreenPayload.TYPE,
                (payload, context) -> context.client().gui.setScreen(new AlmanacScreen()));
        // HUD bạn đồng hành: giọt nước (khát) dưới đùi gà, nhiệt kế (thân nhiệt) bên trái hàng giọt nước.
        CompanionHudRows.register(new CompanionHudRows.Row() {
            @Override
            public boolean shown(SoulfellowEntity companion) {
                return companion.getAddonHud(ExtrasCompanion.HUD_THIRST) != Integer.MIN_VALUE
                        || companion.getAddonHud(ExtrasCompanion.HUD_BODY_TEMP) != Integer.MIN_VALUE;
            }

            @Override
            public void extract(GuiGraphicsExtractor graphics, SoulfellowEntity companion, int right, int y) {
                extractSurvivalRow(graphics, companion, right, y);
            }
        });
    }

    private static void extractSurvivalRow(GuiGraphicsExtractor graphics, SoulfellowEntity companion, int right, int y) {
        int thirst = companion.getAddonHud(ExtrasCompanion.HUD_THIRST);
        int body = companion.getAddonHud(ExtrasCompanion.HUD_BODY_TEMP);
        if (thirst != Integer.MIN_VALUE) {
            for (int i = 0; i < 10; i++) {
                int x = right - i * STEP - ICON;
                McGui.blitSprite(graphics, THIRST_EMPTY, x, y, ICON, ICON);
                if (i * 2 + 1 < thirst) {
                    McGui.blitSprite(graphics, THIRST_FULL, x, y, ICON, ICON);
                } else if (i * 2 + 1 == thirst) {
                    McGui.blitSprite(graphics, THIRST_HALF, x, y, ICON, ICON);
                }
            }
        }
        if (body != Integer.MIN_VALUE) {
            int index = body <= -90 ? 0 : body <= -50 ? 1 : body < 50 ? 2 : body < 90 ? 3 : 4;
            McGui.blitSprite(graphics, THERMO[index], right - 10 * STEP - ICON - 2, y, ICON, ICON);
        }
    }
}
