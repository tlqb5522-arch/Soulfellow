package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Objects;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;

// Sổ ruộng: mỗi Companion nhớ tâm các ruộng đã làm (có lưu khi thoát game).
// Lệnh làm ruộng/gieo hạt phát ra khi chủ đứng trong footprint của một ruộng
// đã có sẽ quay về đúng tâm cũ, thay vì lấy chỗ chủ đứng làm tâm ruộng mới.
//
// Footprint một ruộng theo bố cục đã chốt (tính từ tâm nước):
//   X: ruộng giữa ±4, lối đi ±5, đất cho quả ±6, thân bí/dưa ±7, hàng nước ±8, thêm mép ±9.
//   Z: ruộng giữa ±4, lối đi ±5.
public final class FarmPlots {
    public static final int HALF_X = 9;
    public static final int HALF_Z = 5;
    // Chênh cao tối đa giữa chỗ chủ đứng và tâm ruộng vẫn được coi là cùng ruộng.
    public static final int MAX_DY = 3;
    // Mỗi Companion nhớ tối đa chừng này ruộng; ruộng cũ nhất bị quên trước.
    public static final int MAX_PER_COMPANION = 16;
    // Bán kính tìm Companion cùng chủ để dùng chung sổ ruộng.
    private static final double SHARE_RANGE = 64.0;

    public enum Source { REGISTERED, SHARED, LEGACY_WATER, NEW }

    public record Match(BlockPos center, Source source) {}

    private FarmPlots() {}

    // pos nằm trong footprint ruộng có tâm center.
    public static boolean contains(BlockPos center, BlockPos pos) {
        return Math.abs(pos.getX() - center.getX()) <= HALF_X
                && Math.abs(pos.getZ() - center.getZ()) <= HALF_Z
                && Math.abs(pos.getY() - center.getY()) <= MAX_DY;
    }

    // Ruộng mới đặt tâm tại newCenter sẽ chồng lên footprint ruộng có tâm existing.
    public static boolean overlaps(BlockPos existing, BlockPos newCenter) {
        return Math.abs(newCenter.getX() - existing.getX()) <= 2 * HALF_X
                && Math.abs(newCenter.getZ() - existing.getZ()) <= 2 * HALF_Z
                && Math.abs(newCenter.getY() - existing.getY()) <= MAX_DY;
    }

    // Tìm ruộng đã đăng ký chứa pos: ưu tiên sổ của chính Companion,
    // sau đó sổ của các Companion khác cùng chủ ở gần.
    public static Match find(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        BlockPos own = nearestContaining(companion.getFarmPlots(), pos);
        if (own != null) {
            return new Match(own, Source.REGISTERED);
        }
        for (SoulfellowEntity mate : sameOwner(companion, level)) {
            BlockPos shared = nearestContaining(mate.getFarmPlots(), pos);
            if (shared != null) {
                return new Match(shared, Source.SHARED);
            }
        }
        return null;
    }

    // Ruộng đã đăng ký sẽ bị ruộng mới tại newCenter đè lên (để từ chối thay vì làm chồng).
    public static BlockPos overlapping(SoulfellowEntity companion, ServerLevel level, BlockPos newCenter) {
        for (BlockPos center : companion.getFarmPlots()) {
            if (overlaps(center, newCenter)) {
                return center;
            }
        }
        for (SoulfellowEntity mate : sameOwner(companion, level)) {
            for (BlockPos center : mate.getFarmPlots()) {
                if (overlaps(center, newCenter)) {
                    return center;
                }
            }
        }
        return null;
    }

    // Mọi ruộng trong sổ của Companion và của các Companion cùng chủ ở gần (không trùng).
    public static java.util.List<BlockPos> knownPlots(SoulfellowEntity companion, ServerLevel level) {
        java.util.LinkedHashSet<BlockPos> all = new java.util.LinkedHashSet<>(companion.getFarmPlots());
        for (SoulfellowEntity mate : sameOwner(companion, level)) {
            all.addAll(mate.getFarmPlots());
        }
        return new java.util.ArrayList<>(all);
    }

    private static BlockPos nearestContaining(Iterable<BlockPos> centers, BlockPos pos) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (BlockPos center : centers) {
            if (!contains(center, pos)) {
                continue;
            }
            double distance = center.distSqr(pos);
            if (distance < bestDistance) {
                best = center;
                bestDistance = distance;
            }
        }
        return best;
    }

    private static java.util.List<SoulfellowEntity> sameOwner(SoulfellowEntity companion, ServerLevel level) {
        if (companion.getOwnerUuid() == null) {
            return java.util.List.of();
        }
        return level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(SHARE_RANGE),
                other -> other != companion && Objects.equals(other.getOwnerUuid(), companion.getOwnerUuid()));
    }
}
