package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import it.unimi.dsi.fastutil.longs.Long2LongOpenHashMap;
import it.unimi.dsi.fastutil.longs.Long2ObjectOpenHashMap;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.world.item.Item;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;

// Lò nung nhanh: bạn đồng hành nung nhanh gấp 100 lần vanilla, người chơi gấp 50 (config work.companionSmeltSpeed,
// work.playerSmeltSpeed): Lò luyện kim / Lò hun khói 1 tick và 2 tick một món, Lò nung 2 tick và 4 tick. Nhiên liệu
// mỗi món vẫn như vanilla. Chỉ tính là bạn đồng hành nung khi:
//   - lò bạn đồng hành đặt tạm lúc làm việc: bạn ấy đánh dấu mỗi giây (quá 3 giây không đánh dấu thì về tốc độ thường);
//   - khối nghề ở nhà (Lò hun khói, Lò luyện kim): chỉ mẻ bạn ấy bỏ vào; lò hết mẻ đó hoặc trong lò là thứ khác
//     (người chơi tự bỏ đồ của mình) thì về tốc độ thường.
public final class CompanionSmelting {
    private static final long MARK_TICKS = 60L;
    private static final Map<Level, Long2LongOpenHashMap> MARKED = new WeakHashMap<>();
    private static final Map<Level, Long2ObjectOpenHashMap<Item>> BATCHES = new WeakHashMap<>();

    private CompanionSmelting() {}

    // Lò bạn đồng hành đặt tạm (gọi mỗi giây).
    public static void mark(Level level, BlockPos pos) {
        mark(level, pos, level.getGameTime() + MARK_TICKS);
    }

    public static void mark(Level level, BlockPos pos, long until) {
        MARKED.computeIfAbsent(level, l -> new Long2LongOpenHashMap()).put(pos.asLong(), until);
    }

    // Khối nghề: bạn đồng hành vừa bỏ một mẻ `input` vào.
    public static void markBatch(Level level, BlockPos pos, Item input) {
        BATCHES.computeIfAbsent(level, l -> new Long2ObjectOpenHashMap<>()).put(pos.asLong(), input);
    }

    // Hệ số nung nhanh của lò ở `pos` (1 = như vanilla). Chỉ Lò nung, Lò luyện kim, Lò hun khói vanilla; lò của mod khác
    // để nguyên. Bạn đồng hành nung thì work.companionSmeltSpeed, lò khác (người chơi) thì work.playerSmeltSpeed.
    public static double speed(Level level, BlockPos pos, AbstractFurnaceBlockEntity furnace) {
        BlockState state = furnace.getBlockState();
        if (!state.is(Blocks.FURNACE) && !state.is(Blocks.BLAST_FURNACE) && !state.is(Blocks.SMOKER)) {
            return 1.0;
        }
        SoulfellowConfig.Work work = SoulfellowConfig.get().work;
        return isCompanionSmelting(level, pos, furnace) ? work.companionSmeltSpeed : work.playerSmeltSpeed;
    }

    public static boolean isCompanionSmelting(Level level, BlockPos pos, AbstractFurnaceBlockEntity furnace) {
        long key = pos.asLong();
        Long2LongOpenHashMap marks = MARKED.get(level);
        if (marks != null && marks.containsKey(key)) {
            if (marks.get(key) >= level.getGameTime()) {
                return true;
            }
            marks.remove(key);
        }
        Long2ObjectOpenHashMap<Item> batches = BATCHES.get(level);
        Item batch = batches == null ? null : batches.get(key);
        if (batch == null) {
            return false;
        }
        if (furnace.getItem(0).isEmpty() || !furnace.getItem(0).is(batch)) {
            batches.remove(key); // nung xong mẻ của bạn đồng hành, hoặc người chơi đã đổi đồ trong lò
            return false;
        }
        return true;
    }
}
