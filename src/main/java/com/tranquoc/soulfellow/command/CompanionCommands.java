package com.tranquoc.soulfellow.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import net.minecraft.commands.arguments.EntityArgument;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Lệnh /companion: list, info, recover, stance, debug, và nhóm admin (list, setowner, purge).
public final class CompanionCommands {

    // Người chơi đang bật debug. Không lưu xuống file; tắt game là mất.
    private static final Set<UUID> DEBUG_PLAYERS = ConcurrentHashMap.newKeySet();

    private CompanionCommands() {
    }

    public static boolean isDebugging(UUID player) {
        return DEBUG_PLAYERS.contains(player);
    }

    // Gợi ý mã Companion của chính người gõ lệnh.
    private static final SuggestionProvider<CommandSourceStack> OWN_IDS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        if (ctx.getSource().entity() instanceof ServerPlayer player) {
            for (CompanionRecord r : CompanionRegistry.get(server).allRecords()) {
                if (player.getUUID().equals(r.owner()) && r.state() != RecordState.DEAD) {
                    ids.add(shortId(r.companionId()));
                }
            }
        }
        return SuggestionContext.suggest(ids, builder);
    });

    // Gợi ý loại thời tiết cực đoan (clear = dừng).
    private static final SuggestionProvider<CommandSourceStack> WEATHER_KINDS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> kinds = new ArrayList<>();
        for (com.tranquoc.soulfellow.weather.ExtremeWeather.Kind k : com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.values()) {
            kinds.add(k == com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.NONE ? "clear" : k.id());
        }
        kinds.addAll(List.of(com.tranquoc.soulfellow.weather.AmbientWeather.NAMES));
        kinds.add("meteor");
        kinds.add("calm");
        kinds.add("flood_recede");
        return SuggestionContext.suggest(kinds, builder);
    });

    // Gợi ý mã của mọi Companion (cho admin).
    private static final SuggestionProvider<CommandSourceStack> ALL_IDS = SuggestionProviders.serverOnly((server, ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        for (CompanionRecord r : CompanionRegistry.get(server).allRecords()) {
            ids.add(shortId(r.companionId()));
        }
        return SuggestionContext.suggest(ids, builder);
    });

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("list")
                        .executes(ctx -> listOwn(ctx.getSource())))
                .then(Commands.literal("info")
                        .then(Commands.argument("id", StringArgument.word()).suggests(OWN_IDS)
                                .executes(ctx -> info(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("recover")
                        .then(Commands.argument("id", StringArgument.word()).suggests(OWN_IDS)
                                .executes(ctx -> recover(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("stance")
                        .then(Commands.argument("id", StringArgument.word()).suggests(OWN_IDS)
                                .then(Commands.literal("aggressive")
                                        .executes(ctx -> setStance(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"), Stance.AGGRESSIVE)))
                                .then(Commands.literal("defensive")
                                        .executes(ctx -> setStance(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"), Stance.DEFENSIVE)))))
                .then(Commands.literal("cape")
                        .then(Commands.argument("id", StringArgument.word()).suggests(OWN_IDS)
                                .executes(ctx -> setCape(ctx.getSource(), StringArgumentType.getString(ctx, "id"), null))
                                .then(Commands.literal("off")
                                        .executes(ctx -> setCape(ctx.getSource(), StringArgumentType.getString(ctx, "id"), "")))
                                .then(Commands.literal("owner")
                                        .executes(ctx -> setCape(ctx.getSource(), StringArgumentType.getString(ctx, "id"), "owner")))
                                .then(Commands.literal("file")
                                        .then(Commands.argument("name", StringArgument.word())
                                                .executes(ctx -> setCape(ctx.getSource(), StringArgumentType.getString(ctx, "id"),
                                                        "file:" + StringArgumentType.getString(ctx, "name")))))))
                .then(Commands.literal("role")
                        .then(Commands.argument("id", StringArgument.word()).suggests(OWN_IDS)
                                .then(Commands.literal("miner")
                                        .executes(ctx -> setRole(ctx.getSource(), StringArgumentType.getString(ctx, "id"),
                                                CompanionRole.MINER, true)))
                                .then(Commands.literal("builder")
                                        .executes(ctx -> setRole(ctx.getSource(), StringArgumentType.getString(ctx, "id"),
                                                CompanionRole.BUILDER, true)))
                                .then(Commands.literal("guard")
                                        .executes(ctx -> setRole(ctx.getSource(), StringArgumentType.getString(ctx, "id"),
                                                CompanionRole.GUARD, true)))
                                .then(Commands.literal("auto")
                                        .executes(ctx -> setRole(ctx.getSource(), StringArgumentType.getString(ctx, "id"),
                                                null, false)))))
                .then(Commands.literal("debug")
                        .executes(ctx -> toggleDebug(ctx.getSource())))
                .then(Commands.literal("admin")
                        .requires(Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER)))
                        .then(Commands.literal("list")
                                .executes(ctx -> listAll(ctx.getSource())))
                        .then(Commands.literal("setowner")
                                .then(Commands.argument("id", StringArgument.word()).suggests(ALL_IDS)
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> setOwner(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        EntityArgument.getPlayer(ctx, "player"))))))
                        .then(Commands.literal("purge")
                                .executes(ctx -> purge(ctx.getSource())))
                        .then(Commands.literal("reload")
                                .executes(ctx -> reloadConfig(ctx.getSource())))
                        .then(Commands.literal("temp")
                                .executes(ctx -> {
                                    var player = ctx.getSource().getPlayerOrException();
                                    String line = com.tranquoc.soulfellow.survival.Temperature.explain(player,
                                            com.tranquoc.soulfellow.survival.Temperature.of(player));
                                    ctx.getSource().sendSuccess(() -> Component.literal(line), false);
                                    return 1;
                                }))
                        .then(Commands.literal("weather")
                                .then(Commands.argument("kind", StringArgument.word()).suggests(WEATHER_KINDS)
                                        .executes(ctx -> extremeWeather(ctx.getSource(), StringArgumentType.getString(ctx, "kind")))))
                        .then(Commands.literal("bond")
                                .then(Commands.argument("id", StringArgument.word()).suggests(ALL_IDS)
                                        .then(Commands.argument("affinity", IntegerArgument.integer(0, SoulfellowEntity.MAX_AFFINITY))
                                                .executes(ctx -> setBond(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        IntegerArgumentType.getInteger(ctx, "affinity"))))))));
    }

    // ---------- Lệnh cho người chơi ----------

    private static int listOwn(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        int count = 0;
        for (CompanionRecord r : registry.allRecords()) {
            if (player.getUUID().equals(r.owner()) && r.state() != RecordState.DEAD) {
                String line = describeRecord(server, registry, r);
                source.sendSuccess(() -> Component.literal(line), false);
                count++;
            }
        }
        if (count == 0) {
            source.sendSuccess(() -> Component.translatable("soulfellow.command.no_companions"), false);
        }
        return count;
    }

    private static int info(CommandSourceStack source, String input) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, player.getUUID());
        if (record == null) {
            return 0;
        }
        source.sendSuccess(() -> Component.literal(describeRecord(server, registry, record)), false);
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion != null) {
            String detail = companion.describeIdentity()
                    + String.format(" | Command %s | Stance %s | HP %.0f/%.0f", companion.getCommand(), companion.getStance(),
                    companion.getHealth(), companion.getMaxHealth());
            source.sendSuccess(() -> Component.literal(detail), false);
        }
        return 1;
    }

    private static int recover(CommandSourceStack source, String input) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, player.getUUID());
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            BlockPos pos = record.lastPos();
            source.sendFailure(Component.translatable("soulfellow.command.not_loaded_last_seen",
                    pos.getX(), pos.getY(), pos.getZ(), record.dimension().identifier().toString()));
            return 0;
        }
        if (companion.level() != player.level()) {
            source.sendFailure(Component.translatable("soulfellow.command.other_dimension",
                    companion.level().dimension().identifier().toString()));
            return 0;
        }
        companion.getNavigation().stop();
        companion.teleportTo(player.getX(), player.getY(), player.getZ());
        source.sendSuccess(() -> Component.translatable("soulfellow.command.brought", companion.getDisplayName()), false);
        return 1;
    }

    private static int setStance(CommandSourceStack source, String input, Stance stance) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, player.getUUID());
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            source.sendFailure(Component.translatable("soulfellow.command.not_loaded"));
            return 0;
        }
        companion.setStance(stance);
        Component label = Component.translatable(stance == Stance.AGGRESSIVE
                ? "soulfellow.stance.aggressive" : "soulfellow.stance.defensive");
        source.sendSuccess(() -> Component.translatable("soulfellow.command.stance_set", companion.getDisplayName(), label), false);
        return 1;
    }

    // Vai trò (có tác dụng khi có từ 2 com đi theo): miner, builder, none (chỉ đi theo), auto (để tự chia).
    private static int setRole(CommandSourceStack source, String input, CompanionRole role, boolean manual)
            throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, player.getUUID());
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            source.sendFailure(Component.translatable("soulfellow.command.not_loaded"));
            return 0;
        }
        ChatCommands.assignRole(companion, role == null ? companion.getRole() : role, manual);
        return 1;
    }

    // Áo choàng: không ghi chế độ thì bật / tắt áo của chủ; "off"; "owner" (áo tài khoản của chủ);
    // "file <tên>" (config/soulfellow/capes/<tên>.png trên máy mỗi người xem).
    private static int setCape(CommandSourceStack source, String input, String mode) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, player.getUUID());
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            source.sendFailure(Component.translatable("soulfellow.command.not_loaded"));
            return 0;
        }
        if (mode == null) {
            mode = companion.isShowCape() ? "" : "owner";
        }
        if (mode.startsWith("file:") && !mode.substring(5).matches("[a-z0-9_.-]{1,40}")) {
            source.sendFailure(Component.translatable("soulfellow.command.cape_bad_name"));
            return 0;
        }
        companion.setCapeMode(mode);
        String key = mode.isEmpty() ? "soulfellow.command.cape_off"
                : mode.equals("owner") ? "soulfellow.command.cape_owner" : "soulfellow.command.cape_file";
        String file = mode.startsWith("file:") ? mode.substring(5) : "";
        source.sendSuccess(() -> Component.translatable(key, companion.getDisplayName(), file), false);
        return 1;
    }

    private static int toggleDebug(CommandSourceStack source) throws CommandSyntaxException {
        ServerPlayer player = source.getPlayerOrException();
        boolean on;
        if (DEBUG_PLAYERS.remove(player.getUUID())) {
            on = false;
        } else {
            DEBUG_PLAYERS.add(player.getUUID());
            on = true;
        }
        source.sendSuccess(() -> Component.translatable(on ? "soulfellow.command.debug_on" : "soulfellow.command.debug_off"), false);
        return 1;
    }

    // ---------- Lệnh admin ----------

    private static int listAll(CommandSourceStack source) {
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        List<CompanionRecord> all = registry.allRecords();
        for (CompanionRecord r : all) {
            String ownerName = ownerName(server, r.owner());
            String line = describeRecord(server, registry, r) + " | owner " + ownerName;
            source.sendSuccess(() -> Component.literal(line), false);
        }
        source.sendSuccess(() -> Component.translatable("soulfellow.command.record_count", all.size()), false);
        return all.size();
    }

    private static int setOwner(CommandSourceStack source, String input, ServerPlayer newOwner) {
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, null);
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            source.sendFailure(Component.translatable("soulfellow.command.owner_needs_loaded"));
            return 0;
        }
        companion.bindTo(newOwner);
        registry.touch(companion);
        source.sendSuccess(() -> Component.translatable("soulfellow.command.new_owner",
                companion.getDisplayName(), newOwner.getName()), true);
        return 1;
    }

    // Đọc lại config/soulfellow.json.
    private static int reloadConfig(CommandSourceStack source) {
        if (SoulfellowConfig.load()) {
            source.sendSuccess(() -> Component.translatable("soulfellow.command.reloaded"), true);
            return 1;
        }
        source.sendFailure(Component.translatable("soulfellow.command.reload_failed"));
        return 0;
    }

    // Đặt thẳng hảo cảm để thử lên bậc (bậc chỉ lên, không xuống).
    private static int setBond(CommandSourceStack source, String input, int value) {
        MinecraftServer server = source.getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        CompanionRecord record = resolve(source, registry, input, null);
        if (record == null) {
            return 0;
        }
        SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
        if (companion == null) {
            source.sendFailure(Component.translatable("soulfellow.command.not_loaded"));
            return 0;
        }
        companion.setAffinity(value);
        source.sendSuccess(() -> Component.translatable("soulfellow.command.bond_set",
                companion.getDisplayName(), companion.getAffinity(), companion.getBondTier()), true);
        return 1;
    }

    private static int purge(CommandSourceStack source) {
        int removed = CompanionRegistry.get(source.getServer()).removeDead();
        source.sendSuccess(() -> Component.translatable("soulfellow.command.removed_dead", removed), true);
        return removed;
    }

    // ---------- Tiện ích ----------

    // Tìm bản ghi theo mã rút gọn. owner != null thì chỉ tìm trong Companion của người đó.
    private static CompanionRecord resolve(CommandSourceStack source, CompanionRegistry registry, String input, UUID owner) {
        String prefix = input.toLowerCase();
        CompanionRecord found = null;
        int matches = 0;
        for (CompanionRecord r : registry.allRecords()) {
            if (owner != null && !owner.equals(r.owner())) {
                continue;
            }
            if (r.companionId().toString().startsWith(prefix)) {
                found = r;
                matches++;
            }
        }
        if (matches == 0) {
            source.sendFailure(Component.translatable("soulfellow.command.not_found", input));
            return null;
        }
        if (matches > 1) {
            source.sendFailure(Component.translatable("soulfellow.command.ambiguous", input));
            return null;
        }
        return found;
    }

    private static String describeRecord(MinecraftServer server, CompanionRegistry registry, CompanionRecord r) {
        SoulfellowEntity loaded = registry.findLoaded(server, r.companionId());
        String name = loaded != null ? loaded.getDisplayName().getString() : "(not loaded)";
        BlockPos pos = r.lastPos();
        return String.format("[%s] %s | %s | tier %d | %d, %d, %d (%s)",
                shortId(r.companionId()), name, r.state(), r.bondTier(),
                pos.getX(), pos.getY(), pos.getZ(), r.dimension().identifier());
    }

    private static String ownerName(MinecraftServer server, UUID owner) {
        if (owner == null) {
            return "none";
        }
        ServerPlayer online = server.getPlayerList().getPlayer(owner);
        return online != null ? online.getName().getString() : shortId(owner);
    }

    public static String shortId(UUID id) {
        return id.toString().substring(0, 8);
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
