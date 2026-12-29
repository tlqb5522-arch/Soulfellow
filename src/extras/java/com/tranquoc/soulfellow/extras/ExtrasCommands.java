package com.tranquoc.soulfellow.extras;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.tranquoc.soulfellow.mc.McCommands;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;

// Lệnh quản trị của Soulfellow Extras, gắn thêm vào /companion admin (Brigadier gộp với cây lệnh của Soulfellow):
// /companion admin temp (giải thích thân nhiệt), /companion admin weather <loại|clear|flood_recede...>.
public final class ExtrasCommands {
    private ExtrasCommands() {
    }

    // Gợi ý loại thời tiết cực đoan (clear = dừng).
    private static final SuggestionProvider<CommandSourceStack> WEATHER_KINDS = McCommands.suggest((server, player) -> {
        List<String> kinds = new ArrayList<>();
        for (com.tranquoc.soulfellow.weather.ExtremeWeather.Kind k : com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.values()) {
            kinds.add(k == com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.NONE ? "clear" : k.id());
        }
        kinds.addAll(List.of(com.tranquoc.soulfellow.weather.AmbientWeather.NAMES));
        kinds.add("meteor");
        kinds.add("calm");
        kinds.add("flood_recede");
        return kinds;
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        // Siêu khó khóa nút Luật trò chơi và lệnh gian lận, nên chủ thế giới có lệnh riêng để bật tắt luật nhẹ tay lúc đang chơi.
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("gentle") // quyền xét lúc chạy: 26.4 không nhận điều kiện tự viết ở requires
                        .executes(ctx -> gentle(ctx.getSource(), null))
                        .then(Commands.literal("on").executes(ctx -> gentle(ctx.getSource(), true)))
                        .then(Commands.literal("off").executes(ctx -> gentle(ctx.getSource(), false)))));
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("admin").requires(McCommands.gamemaster())
                        .then(Commands.literal("temp")
                                .executes(ctx -> {
                                    var player = ctx.getSource().getPlayerOrException();
                                    String line = com.tranquoc.soulfellow.survival.Temperature.explain(player,
                                            com.tranquoc.soulfellow.survival.Temperature.of(player));
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                    return 1;
                                }))
                        .then(Commands.literal("newcomer") // cấp lại Bảo hộ người mới cho mình
                                .executes(ctx -> com.tranquoc.soulfellow.survival.Newcomer.grant(ctx.getSource().getPlayerOrException()) ? 1 : 0))
                        .then(Commands.literal("crops")
                                .executes(ctx -> listCrops(ctx.getSource())))
                        .then(Commands.literal("weather")
                                .then(Commands.argument("kind", McCommands.word()).suggests(WEATHER_KINDS)
                                        .executes(ctx -> extremeWeather(ctx.getSource(), StringArgumentType.getString(ctx, "kind")))))));
    }

    private static boolean ownsWorld(CommandSourceStack source) {
        return McCommands.gamemaster().test(source) || source.getPlayer() != null
                && source.getServer().isSingleplayerOwner(source.getPlayer().nameAndId());
    }

    // /companion gentle [on|off]: xem hoặc đổi luật gentle_hardcore của thế giới này.
    private static int gentle(CommandSourceStack source, Boolean wanted) {
        var server = source.getServer();
        if (wanted != null) {
            if (!ownsWorld(source)) {
                source.sendFailure(Component.translatable("soulfellow.gentle.not_owner"));
                return 0;
            }
            server.getGameRules().set(ExtrasRules.GENTLE_HARDCORE, wanted, server);
        }
        boolean on = server.getGameRules().get(ExtrasRules.GENTLE_HARDCORE);
        source.sendSuccess(() -> Component.translatable(on ? "soulfellow.gentle.on" : "soulfellow.gentle.off"), false);
        if (!server.isHardcore()) {
            source.sendSuccess(() -> Component.translatable("soulfellow.gentle.not_hardcore"), false);
        }
        return on ? 1 : 0;
    }

    // /companion admin crops: liệt kê mọi cây của mod và mùa (theo tag / đoán theo tên / chưa có),
    // ghi đủ ra soulfellow-crops.txt trong thư mục game; trong khung chat chỉ hiện các cây chưa có lịch.
    private static int listCrops(CommandSourceStack source) {
        List<String> lines = com.tranquoc.soulfellow.season.CropCalendar.describeModdedCrops();
        java.nio.file.Path file = net.fabricmc.loader.api.FabricLoader.getInstance().getGameDir().resolve("soulfellow-crops.txt");
        try {
            java.nio.file.Files.write(file, lines, java.nio.charset.StandardCharsets.UTF_8);
        } catch (java.io.IOException e) {
            source.sendFailure(Component.literal(e.toString()));
            return 0;
        }
        source.sendSuccess(() -> Component.translatable("soulfellow.cmd.crops.header", lines.size(), file.getFileName().toString()), false);
        for (String line : lines) {
            if (line.contains(" [?] ")) {
                source.sendSuccess(() -> Component.literal(" - " + line), false);
            }
        }
        return lines.size();
    }

    // /companion admin weather <loại|clear>: bắt đầu ngay một đợt thời tiết cực đoan ở chỗ người gõ, hoặc dừng.
    private static int extremeWeather(CommandSourceStack source, String name) {
        net.minecraft.server.level.ServerLevel world = source.getServer().overworld();
        if (name.equals("flood_recede")) { // rút hết nước lũ ngay
            int removed = com.tranquoc.soulfellow.weather.ExtremeWeather.recedeNow(world);
            source.sendSuccess(() -> Component.translatable("soulfellow.storm.cmd.receded", removed), false);
            return 1;
        }
        if (List.of(com.tranquoc.soulfellow.weather.AmbientWeather.NAMES).contains(name) || name.equals("meteor") || name.equals("calm")) {
            Component ambientError = com.tranquoc.soulfellow.weather.AmbientWeather.command(world, name,
                    source.getEntity() instanceof net.minecraft.world.entity.player.Player p ? p : null);
            if (ambientError != null) {
                source.sendFailure(ambientError);
                return 0;
            }
            String hint = com.tranquoc.soulfellow.weather.AmbientWeather.needsTime(name);
            if (hint != null) {
                source.sendSuccess(() -> Component.translatable(hint), false);
            }
            return 1;
        }
        com.tranquoc.soulfellow.weather.ExtremeWeather.Kind kind = null;
        for (com.tranquoc.soulfellow.weather.ExtremeWeather.Kind k : com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.values()) {
            if (k.id().equals(name)) {
                kind = k;
            }
        }
        if (kind == null && !name.equals("clear")) {
            source.sendFailure(Component.translatable("soulfellow.storm.cmd.unknown", name));
            return 0;
        }
        net.minecraft.server.level.ServerLevel overworld = source.getServer().overworld();
        BlockPos near = BlockPos.containing(source.getPosition());
        Component error = com.tranquoc.soulfellow.weather.ExtremeWeather.command(overworld, kind, near);
        if (error != null) {
            source.sendFailure(error);
            return 0;
        }
        return 1;
    }
}
