package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.players.NameAndId;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Mod khoanh đất (claim): chủ không được phá / đặt khối ở đâu thì com cũng không.
// - Common Protection API (Flan, Get Off My Lawn...): hỏi thẳng, không gây tác dụng phụ. Gọi qua reflection.
// - Sự kiện "người chơi phá khối" của Fabric: chỉ hỏi khi có mod khoanh đất (work.claimModBreakEvents), hoặc khi bật
//   work.playerBreakEvents; bình thường không hỏi, vì mod gameplay (đổ cây...) sẽ tưởng chủ đang phá.
public final class ClaimCompat {
    private static final List<String> CLAIM_MODS = List.of("openpartiesandclaims", "flan", "goml", "ftbchunks", "chunkclaims");
    private static @Nullable Method canBreak;
    private static @Nullable Method canPlace;
    private static boolean claimMod;

    private ClaimCompat() {}

    public static void init() {
        claimMod = CLAIM_MODS.stream().anyMatch(FabricLoader.getInstance()::isModLoaded);
        try {
            Class<?> api = Class.forName("eu.pb4.common.protection.api.CommonProtection");
            Method b = api.getMethod("canBreakBlock", Level.class, BlockPos.class, NameAndId.class, Player.class);
            Method p = api.getMethod("canPlaceBlock", Level.class, BlockPos.class, NameAndId.class, Player.class);
            canBreak = b;
            canPlace = p;
        } catch (ClassNotFoundException e) {
            // không cài: thôi
        } catch (ReflectiveOperationException | LinkageError e) {
            Soulfellow.LOGGER.warn("Common Protection API found but its API changed", e);
        }
        if (claimMod || canBreak != null) {
            Soulfellow.LOGGER.info("Claims: companions follow their owner's permissions (claim mod: {}, protection API: {})",
                    claimMod, canBreak != null);
        }
    }

    public static boolean protectionApi() {
        return canBreak != null;
    }

    public static boolean mayBreak(ServerLevel level, ServerPlayer owner, BlockPos pos, BlockState state) {
        return ask(canBreak, level, owner, pos) && event(level, owner, pos, state);
    }

    // Đặt khối: sự kiện của Fabric không có loại "đặt", nên hỏi "có được phá ở ô này không" (đất của người khác thì cấm cả hai).
    public static boolean mayPlace(ServerLevel level, ServerPlayer owner, BlockPos pos, BlockState here) {
        return ask(canPlace, level, owner, pos) && event(level, owner, pos, here);
    }

    private static boolean ask(@Nullable Method method, ServerLevel level, ServerPlayer owner, BlockPos pos) {
        if (method == null) {
            return true;
        }
        try {
            return (boolean) method.invoke(null, level, pos, owner.nameAndId(), owner);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Common Protection API failed at {}", pos, e);
            return false; // hỏi không được thì coi như đất có chủ, không đụng vào
        }
    }

    private static boolean event(ServerLevel level, ServerPlayer owner, BlockPos pos, BlockState state) {
        SoulfellowConfig.Work config = SoulfellowConfig.get().work;
        if (!config.playerBreakEvents && !(claimMod && config.claimModBreakEvents)) {
            return true;
        }
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        return PlayerBlockBreakEvents.BEFORE.invoker().beforeBlockBreak(level, owner, pos, state, blockEntity);
    }
}
