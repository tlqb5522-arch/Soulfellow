package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.concurrent.ConcurrentHashMap;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.phys.Vec3;

// Beta 2: khối làm việc đặt sẵn ở nhà (Bàn chế tạo, Bàn rèn, Lò nung, Lò luyện kim).
// Ở nhà: có sẵn thì dùng cái của nhà, không lấy cái trong túi ra đặt. Chưa có thì làm rồi đặt ở nhà và để luôn đó
// (không đập mang theo như lúc đi xa).
// Quét quanh giường nhà (tối đa 24 khối ngang, ±8 khối cao), nhớ kết quả 10 giây cho mọi bạn đồng hành cùng nhà.
public final class HomeStations {
    private static final int RADIUS = 24;
    private static final int HEIGHT = 8;
    private static final int REFRESH_TICKS = 200;

    private record Key(GlobalPos home, Block block) {}

    private record Entry(long time, List<BlockPos> found) {}

    private static final Map<Key, Entry> CACHE = new ConcurrentHashMap<>();

    private HomeStations() {
    }

    // Mọi khối loại này trong nhà (đã kiểm lại là còn đó).
    public static List<BlockPos> all(SoulfellowEntity companion, ServerLevel level, Block block) {
        GlobalPos home = companion.getHome();
        if (home == null || home.dimension() != level.dimension() || !companion.isAtHome()) {
            return List.of();
        }
        Key key = new Key(home, block);
        long now = level.getGameTime();
        Entry entry = CACHE.get(key);
        if (entry == null || now - entry.time() > REFRESH_TICKS) {
            entry = new Entry(now, scan(level, home.pos(), block));
            CACHE.put(key, entry);
        }
        List<BlockPos> out = new ArrayList<>();
        for (BlockPos pos : entry.found()) {
            if (level.isLoaded(pos) && level.getBlockState(pos).is(block)) {
                out.add(pos);
            }
        }
        return out;
    }

    private static List<BlockPos> scan(ServerLevel level, BlockPos center, Block block) {
        int r = Math.min(RADIUS, SoulfellowConfig.get().base.radius);
        List<BlockPos> found = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-r, -HEIGHT, -r), center.offset(r, HEIGHT, r))) {
            if (level.isLoaded(pos) && level.getBlockState(pos).is(block)) {
                found.add(pos.immutable());
            }
        }
        return found;
    }

    // Khối gần nhất trong nhà thỏa điều kiện (null nếu không có).
    public static BlockPos nearest(SoulfellowEntity companion, ServerLevel level, Block block, Predicate<BlockPos> ok) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : all(companion, level, block)) {
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < bestDist && ok.test(pos)) {
                best = pos;
                bestDist = d;
            }
        }
        return best;
    }

    public static boolean has(SoulfellowEntity companion, ServerLevel level, Block block) {
        return !all(companion, level, block).isEmpty();
    }

    // Vừa đặt một khối ở nhà: ghi vào danh sách ngay, khỏi chờ lần quét sau.
    public static void remember(SoulfellowEntity companion, Block block, BlockPos pos) {
        GlobalPos home = companion.getHome();
        if (home == null) {
            return;
        }
        Key key = new Key(home, block);
        Entry entry = CACHE.get(key);
        if (entry != null) {
            List<BlockPos> found = new ArrayList<>(entry.found());
            found.add(pos.immutable());
            CACHE.put(key, new Entry(entry.time(), found));
        }
    }

    // Lò có đang được bạn đồng hành khác dùng không (khối nghề, lò đang nung).
    public static boolean claimedByOther(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        return !level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(64.0),
                m -> pos.equals(m.getJobSite()) || (m != companion && pos.equals(m.getWorkFurnace()))).isEmpty();
    }
}
