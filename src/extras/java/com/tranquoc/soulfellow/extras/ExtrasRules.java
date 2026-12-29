package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.network.ExtrasRulesPayload;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.gamerule.v1.GameRuleBuilder;
import net.fabricmc.fabric.api.networking.v1.ServerPlayConnectionEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.resources.Identifier;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.level.gamerules.GameRule;
import net.minecraft.world.level.gamerules.GameRuleCategory;
import net.minecraft.world.level.gamerules.GameRules;

// Luật trò chơi riêng từng thế giới (màn Tạo thế giới > Luật trò chơi, hoặc /gamerule soulfellow_extras:...).
// Tính năng chỉ chạy khi cả cấu hình chung (config/soulfellow-extras.json) lẫn luật của thế giới đều bật.
public final class ExtrasRules {
    public static final String NS = "soulfellow_extras";
    public static final GameRuleCategory CATEGORY = GameRuleCategory.register(Identifier.fromNamespaceAndPath(NS, "survival"));

    public static final GameRule<Boolean> THIRST = rule("thirst");
    public static final GameRule<Boolean> TEMPERATURE = rule("body_temperature");
    public static final GameRule<Boolean> SEASONS = rule("seasons");
    public static final GameRule<Boolean> EXTREME_WEATHER = rule("extreme_weather");
    public static final GameRule<Boolean> AMBIENT_WEATHER = rule("ambient_weather");

    // Thế giới Siêu khó: khát, nóng lạnh nhẹ tay hơn (thế giới khác không ảnh hưởng). Đang chơi thì đổi bằng /companion gentle.
    public static final GameRule<Boolean> GENTLE_HARDCORE = rule("gentle_hardcore");

    public static final int F_THIRST = 1, F_TEMPERATURE = 2, F_SEASONS = 4, F_EXTREME = 8, F_AMBIENT = 16, F_GENTLE = 32;
    private static final int ALL = 31;

    // Ảnh chụp luật của Thế giới chính: phía máy chủ (cập nhật mỗi tick) và phía người chơi (máy chủ gửi xuống).
    private static volatile int serverFlags = ALL;
    private static volatile int clientFlags = ALL;
    private static volatile boolean serverRunning;

    private ExtrasRules() {}

    private static GameRule<Boolean> rule(String name) {
        return GameRuleBuilder.forBoolean(true).category(CATEGORY).buildAndRegister(Identifier.fromNamespaceAndPath(NS, name));
    }

    public static void register() {
        ServerLifecycleEvents.SERVER_STARTED.register(server -> {
            serverRunning = true;
            serverFlags = read(server);
        });
        ServerLifecycleEvents.SERVER_STOPPED.register(server -> {
            serverRunning = false;
            serverFlags = ALL;
        });
        ServerTickEvents.START_SERVER_TICK.register(ExtrasRules::tick);
        ServerPlayConnectionEvents.JOIN.register((handler, sender, server) ->
                ServerPlayNetworking.send(handler.getPlayer(), new ExtrasRulesPayload(serverFlags)));
    }

    private static int read(MinecraftServer server) {
        GameRules rules = server.getGameRules();
        int flags = 0;
        if (rules.get(THIRST)) flags |= F_THIRST;
        if (rules.get(TEMPERATURE)) flags |= F_TEMPERATURE;
        if (rules.get(SEASONS)) flags |= F_SEASONS;
        if (rules.get(EXTREME_WEATHER)) flags |= F_EXTREME;
        if (rules.get(AMBIENT_WEATHER)) flags |= F_AMBIENT;
        if (server.isHardcore() && rules.get(GENTLE_HARDCORE)) flags |= F_GENTLE;
        return flags;
    }

    private static void tick(MinecraftServer server) {
        int now = read(server);
        if (now != serverFlags) {
            serverFlags = now;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                ServerPlayNetworking.send(player, new ExtrasRulesPayload(now));
            }
        }
    }

    // Phía người chơi nhận luật từ máy chủ.
    public static void receive(int flags) {
        clientFlags = flags;
    }

    public static void resetClient() {
        clientFlags = ALL;
    }

    // Trên máy chủ (kể cả máy chủ trong game chơi đơn) đọc luật thật; người chơi vào máy chủ khác thì dùng bản được gửi.
    private static boolean on(int bit) {
        return ((serverRunning ? serverFlags : clientFlags) & bit) != 0;
    }

    public static boolean thirst() { return on(F_THIRST); }
    public static boolean temperature() { return on(F_TEMPERATURE); }
    public static boolean seasons() { return on(F_SEASONS); }
    public static boolean extremeWeather() { return on(F_EXTREME); }
    public static boolean ambientWeather() { return on(F_AMBIENT); }
    // Đang ở thế giới Siêu khó và luật nhẹ tay đang bật.
    public static boolean gentle() { return on(F_GENTLE); }
}
