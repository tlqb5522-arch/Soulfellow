package com.tranquoc.soulfellow.command;

import com.mojang.brigadier.CommandDispatcher;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.exceptions.CommandSyntaxException;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import com.tranquoc.soulfellow.control.Stance;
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
import net.minecraft.commands.SharedSuggestionProvider;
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
    private static final SuggestionProvider<CommandSourceStack> OWN_IDS = (ctx, builder) -> {
        ServerPlayer player = ctx.getSource().getPlayer();
        List<String> ids = new ArrayList<>();
        if (player != null) {
            for (CompanionRecord r : CompanionRegistry.get(ctx.getSource().getServer()).allRecords()) {
                if (player.getUUID().equals(r.owner()) && r.state() != RecordState.DEAD) {
                    ids.add(shortId(r.companionId()));
                }
            }
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    // Gợi ý mã của mọi Companion (cho admin).
    private static final SuggestionProvider<CommandSourceStack> ALL_IDS = (ctx, builder) -> {
        List<String> ids = new ArrayList<>();
        for (CompanionRecord r : CompanionRegistry.get(ctx.getSource().getServer()).allRecords()) {
            ids.add(shortId(r.companionId()));
        }
        return SharedSuggestionProvider.suggest(ids, builder);
    };

    public static void register(CommandDispatcher<CommandSourceStack> dispatcher) {
        dispatcher.register(Commands.literal("companion")
                .then(Commands.literal("list")
                        .executes(ctx -> listOwn(ctx.getSource())))
                .then(Commands.literal("info")
                        .then(Commands.argument("id", StringArgumentType.word()).suggests(OWN_IDS)
                                .executes(ctx -> info(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("recover")
                        .then(Commands.argument("id", StringArgumentType.word()).suggests(OWN_IDS)
                                .executes(ctx -> recover(ctx.getSource(), StringArgumentType.getString(ctx, "id")))))
                .then(Commands.literal("stance")
                        .then(Commands.argument("id", StringArgumentType.word()).suggests(OWN_IDS)
                                .then(Commands.literal("aggressive")
                                        .executes(ctx -> setStance(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"), Stance.AGGRESSIVE)))
                                .then(Commands.literal("defensive")
                                        .executes(ctx -> setStance(ctx.getSource(),
                                                StringArgumentType.getString(ctx, "id"), Stance.DEFENSIVE)))))
                .then(Commands.literal("debug")
                        .executes(ctx -> toggleDebug(ctx.getSource())))
                .then(Commands.literal("admin")
                        .requires(Commands.hasPermission(Commands.LEVEL_GAMEMASTERS))
                        .then(Commands.literal("list")
                                .executes(ctx -> listAll(ctx.getSource())))
                        .then(Commands.literal("setowner")
                                .then(Commands.argument("id", StringArgumentType.word()).suggests(ALL_IDS)
                                        .then(Commands.argument("player", EntityArgument.player())
                                                .executes(ctx -> setOwner(ctx.getSource(),
                                                        StringArgumentType.getString(ctx, "id"),
                                                        EntityArgument.getPlayer(ctx, "player"))))))
                        .then(Commands.literal("purge")
                                .executes(ctx -> purge(ctx.getSource())))));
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
            source.sendSuccess(() -> Component.literal("You have no companions."), false);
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
            source.sendFailure(Component.literal(String.format(
                    "That companion is not loaded. Last seen at %d, %d, %d (%s). Go near it, then try again.",
                    pos.getX(), pos.getY(), pos.getZ(), record.dimension().identifier())));
            return 0;
        }
        if (companion.level() != player.level()) {
            source.sendFailure(Component.literal("That companion is in another dimension ("
                    + companion.level().dimension().identifier() + ")."));
            return 0;
        }
        companion.getNavigation().stop();
        companion.teleportTo(player.getX(), player.getY(), player.getZ());
        source.sendSuccess(() -> Component.literal(companion.getDisplayName().getString() + " was brought to you."), false);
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
            source.sendFailure(Component.literal("That companion is not loaded. Go closer and try again."));
            return 0;
        }
        companion.setStance(stance);
        String label = stance == Stance.AGGRESSIVE ? "aggressive" : "defensive";
        source.sendSuccess(() -> Component.literal(companion.getDisplayName().getString() + " is now " + label + "."), false);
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
        source.sendSuccess(() -> Component.literal("Companion debug " + (on ? "on." : "off.")), false);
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
        source.sendSuccess(() -> Component.literal(all.size() + " record(s)."), false);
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
            source.sendFailure(Component.literal("That companion must be loaded to change its owner."));
            return 0;
        }
        companion.bindTo(newOwner);
        registry.touch(companion);
        source.sendSuccess(() -> Component.literal(companion.getDisplayName().getString()
                + " now belongs to " + newOwner.getName().getString()
                + ". They can link a bracelet by right-clicking it with an unbound Bond Bracelet."), true);
        return 1;
    }

    private static int purge(CommandSourceStack source) {
        int removed = CompanionRegistry.get(source.getServer()).removeDead();
        source.sendSuccess(() -> Component.literal("Removed " + removed + " dead record(s)."), true);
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
            source.sendFailure(Component.literal("No companion found with id " + input + "."));
            return null;
        }
        if (matches > 1) {
            source.sendFailure(Component.literal("More than one companion matches " + input + ". Type more characters."));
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
}
