package com.tranquoc.soulfellow.season;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;

// Báo cho mọi người chơi khi sang mùa mới (đọc lịch Overworld mỗi giây).
// Lần đầu thấy server (vào thế giới) chỉ ghi nhớ mùa hiện tại, không báo.
public final class SeasonAnnouncer {
    private static MinecraftServer seenServer;
    private static Season lastSeason;

    private SeasonAnnouncer() {
    }

    public static void tick(MinecraftServer server) {
        if (server.getTickCount() % 20 != 0) {
            return;
        }
        ServerLevel overworld = server.overworld();
        if (overworld == null || !com.tranquoc.soulfellow.extras.ExtrasRules.seasons()) { // tắt luật mùa vụ: không báo sang mùa
            return;
        }
        Season now = SeasonManager.currentSeason(overworld);
        if (server != seenServer) {
            seenServer = server;
            lastSeason = now;
            return;
        }
        if (now == lastSeason) {
            return;
        }
        lastSeason = now;
        Soulfellow.LOGGER.info("[Season] Season changed to {} (year {})", now, SeasonManager.year(overworld));
        server.getPlayerList().broadcastSystemMessage(changedMessage(now), false);
    }

    public static Component changedMessage(Season season) {
        Component message = Component.translatable("soulfellow.season.changed", seasonName(season))
                .withStyle(ChatFormatting.GREEN);
        if (season == Season.WINTER) {
            message = message.copy().append(Component.literal(" "))
                    .append(Component.translatable("soulfellow.season.changed.winter").withStyle(ChatFormatting.GRAY));
        }
        return message;
    }

    public static Component seasonName(Season season) {
        ChatFormatting color = switch (season) {
            case SPRING -> ChatFormatting.GREEN;
            case SUMMER -> ChatFormatting.YELLOW;
            case AUTUMN -> ChatFormatting.GOLD;
            case WINTER -> ChatFormatting.AQUA;
        };
        return Component.translatable("soulfellow.season." + season.name().toLowerCase(java.util.Locale.ROOT)).withStyle(color);
    }
}
