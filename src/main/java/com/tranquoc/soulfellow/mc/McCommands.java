package com.tranquoc.soulfellow.mc;

import com.mojang.brigadier.arguments.ArgumentType;
import com.mojang.brigadier.arguments.IntegerArgumentType;
import com.mojang.brigadier.arguments.StringArgumentType;
import com.mojang.brigadier.suggestion.SuggestionProvider;
import java.util.Collection;
import java.util.function.BiFunction;
import java.util.function.Predicate;
import net.minecraft.commands.CommandSourceStack;
import net.minecraft.commands.Commands;
import net.minecraft.commands.SharedSuggestionProvider;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;
import org.jspecify.annotations.Nullable;

// [Tương thích - bản 26.3] Tham số lệnh, quyền, gợi ý. Đọc giá trị vẫn dùng StringArgumentType.getString /
// IntegerArgumentType.getInteger (giống nhau ở hai bản).
public final class McCommands {
    private McCommands() {
    }

    public static ArgumentType<String> word() {
        return StringArgumentType.word();
    }

    public static ArgumentType<Integer> integer(int min, int max) {
        return IntegerArgumentType.integer(min, max);
    }

    // Quyền quản trị (như /gamemode).
    public static Predicate<CommandSourceStack> gamemaster() {
        return Commands.hasPermission(Commands.LEVEL_GAMEMASTERS);
    }

    // Gợi ý: hàm nhận server và người chơi gõ lệnh (null nếu là console).
    public static SuggestionProvider<CommandSourceStack> suggest(
            BiFunction<MinecraftServer, @Nullable ServerPlayer, Collection<String>> values) {
        return (ctx, builder) -> SharedSuggestionProvider.suggest(
                values.apply(ctx.getSource().getServer(), ctx.getSource().getPlayer()), builder);
    }
}
