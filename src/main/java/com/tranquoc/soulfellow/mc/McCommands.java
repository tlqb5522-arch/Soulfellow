package com.tranquoc.soulfellow.mc;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Collection;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.arguments.IntegerArgument;
import net.minecraft.commands.arguments.StringArgument;
import net.minecraft.commands.suggestions.SuggestionContext;
import net.minecraft.commands.suggestions.SuggestionProviders;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.permissions.PermissionCheck;
import net.minecraft.server.permissions.Permissions;
import org.jspecify.annotations.Nullable;

// [Tương thích - bản 26.4] Tham số lệnh, quyền, gợi ý. Đọc giá trị vẫn dùng StringArgumentType.getString /
// IntegerArgumentType.getInteger (giống nhau ở hai bản).
public final class McCommands {
    private McCommands() {
    }

    public static ArgumentType<String> word() {
        return StringArgument.word();
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        return IntegerArgument.integer(min, max);
    }

    // Quyền quản trị (như /gamemode).
    public static Predicate<CommandSourceStack> gamemaster() {
        return Commands.hasPermission(new PermissionCheck.Require(Permissions.COMMANDS_GAMEMASTER));
    }

    // Gợi ý: hàm nhận server và người chơi gõ lệnh (null nếu là console).
    public static SuggestionProvider<CommandSourceStack> suggest(
            BiFunction<MinecraftServer, @Nullable ServerPlayer, Collection<String>> values) {
        return SuggestionProviders.serverOnly((server, ctx, builder) -> SuggestionContext.suggest(
                values.apply(server, ctx.getSource().entity() instanceof ServerPlayer player ? player : null), builder));
    }
}
