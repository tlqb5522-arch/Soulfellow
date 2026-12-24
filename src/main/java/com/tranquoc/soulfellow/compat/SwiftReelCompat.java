package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Swift Reel (mod câu cá nhanh của cùng tác giả, không bắt buộc): có cài thì com câu ra cá theo bảng loot câu cá của game
// (có cá của mod khác, Luck of the Sea của cần) và chờ cá cắn ngắn như người chơi dùng Swift Reel (companionMaxWaitTicks).
// Gọi qua reflection nên Soulfellow build và chạy được khi không có Swift Reel.
public final class SwiftReelCompat {
    private static boolean checked;
    private static @Nullable Method catchFor;
    private static @Nullable Method waitTicks;

    private SwiftReelCompat() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (FabricLoader.getInstance().isModLoaded("swiftreel")) {
                try {
                    Class<?> reel = Class.forName("com.tranquoc.swiftreel.SwiftReel");
                    catchFor = reel.getMethod("catchFor", ServerLevel.class, Entity.class, BlockPos.class, ItemStack.class, boolean.class);
                    waitTicks = reel.getMethod("waitTicks", ServerLevel.class, Entity.class, ItemStack.class);
                    Soulfellow.LOGGER.info("Swift Reel found: companions fish from the game's fishing loot");
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Soulfellow.LOGGER.warn("Swift Reel found but its API changed; companions fish the old way", e);
                    catchFor = null;
                }
            }
        }
        return catchFor != null;
    }

    // Mẻ cá (chỉ bảng cá, không rác và kho báu); null nếu không có Swift Reel hoặc gọi lỗi.
    @SuppressWarnings("unchecked")
    public static @Nullable List<ItemStack> catchFish(ServerLevel level, Entity fisher, BlockPos water, ItemStack rod) {
        if (!available()) {
            return null;
        }
        try {
            return (List<ItemStack>) catchFor.invoke(null, level, fisher, water, rod, true);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Swift Reel catchFor failed", e);
            catchFor = null;
            return null;
        }
    }

    // Thời gian chờ cá cắn (tick); -1 nếu không có Swift Reel.
    public static int waitTicks(ServerLevel level, Entity fisher, ItemStack rod) {
        if (!available() || waitTicks == null) {
            return -1;
        }
        try {
            return (int) waitTicks.invoke(null, level, fisher, rod);
        } catch (ReflectiveOperationException | RuntimeException e) {
            waitTicks = null;
            return -1;
        }
    }
}
