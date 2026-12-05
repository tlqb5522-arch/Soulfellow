package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.Optional;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.Path;

// A3i: như người chơi bị cháy thì tìm nước, rơi vào lava thì leo lên bờ gần nhất.
// - Đang cháy, không có Kháng lửa, chưa ở trong nước/mưa: chạy tới nước gần nhất (8 block ngang, 4 dọc).
// - Đang ở trong lava: chạy tới chỗ đứng được gần nhất không phải lava (6 block ngang, 3 dọc).
// Beta 1: không có nước gần mà có Xô nước thì đổ tại chân (CompanionClutch.douseSelf).
public class CompanionExtinguishGoal extends Goal {
    private static final int WATER_SEARCH_H = 8;
    private static final int WATER_SEARCH_V = 4;
    private static final int SHORE_SEARCH_H = 6;
    private static final int SHORE_SEARCH_V = 3;
    private static final int RETRY_TICKS = 20;
    private static final double SPEED = 1.4;

    private final SoulfellowEntity companion;
    private Path path;
    private int retryAt;

    public CompanionExtinguishGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    private boolean inLava() {
        return companion.isInLava();
    }

    private boolean burning() {
        return companion.isOnFire() && !companion.hasEffect(MobEffects.FIRE_RESISTANCE) && !companion.isInWaterOrRain();
    }

    @Override
    public boolean canUse() {
        if (companion.tickCount < retryAt || !(inLava() || burning())) {
            return false;
        }
        Optional<BlockPos> goal = inLava() ? findShore() : findWater();
        if (goal.isPresent()) {
            BlockPos pos = goal.get();
            path = companion.getNavigation().createPath(pos, 0);
            if (path != null) {
                return true;
            }
        }
        // Beta 1: không chạy tới nước được mà có Xô nước thì đổ nước tại chân, tắt lửa rồi múc lại.
        if (!inLava() && companion.level() instanceof net.minecraft.server.level.ServerLevel serverLevel) {
            companion.getClutch().douseSelf(serverLevel);
        }
        retryAt = companion.tickCount + RETRY_TICKS;
        return false;
    }

    private Optional<BlockPos> findWater() {
        Level level = companion.level();
        return findClosest(WATER_SEARCH_H, WATER_SEARCH_V, pos -> level.getFluidState(pos).is(FluidTags.WATER));
    }

    // Chỗ đứng được: không phải lava, có nền cứng bên dưới, đủ chỗ cho người (2 block trống).
    private Optional<BlockPos> findShore() {
        Level level = companion.level();
        return findClosest(SHORE_SEARCH_H, SHORE_SEARCH_V, pos -> !level.getFluidState(pos).is(FluidTags.LAVA)
                        && level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                        && level.getBlockState(pos.above()).getCollisionShape(level, pos.above()).isEmpty()
                        && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), net.minecraft.core.Direction.UP)
                        && !level.getFluidState(pos.below()).is(FluidTags.LAVA));
    }

    // Tìm ô gần nhất thỏa điều kiện trong hộp quanh mình (26.3 không còn BlockPos.findClosestMatch).
    private Optional<BlockPos> findClosest(int horizontal, int vertical, Predicate<BlockPos> test) {
        BlockPos center = companion.blockPosition();
        BlockPos.MutableBlockPos cursor = new BlockPos.MutableBlockPos();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dy = -vertical; dy <= vertical; dy++) {
            for (int dx = -horizontal; dx <= horizontal; dx++) {
                for (int dz = -horizontal; dz <= horizontal; dz++) {
                    cursor.set(center.getX() + dx, center.getY() + dy, center.getZ() + dz);
                    double dist = cursor.distSqr(center);
                    if (dist < bestDist && test.test(cursor)) {
                        bestDist = dist;
                        best = cursor.immutable();
                    }
                }
            }
        }
        return Optional.ofNullable(best);
    }

    @Override
    public boolean canContinueToUse() {
        return !companion.getNavigation().isDone() && (inLava() || burning());
    }

    @Override
    public void start() {
        companion.getNavigation().moveTo(path, SPEED);
    }

    @Override
    public void stop() {
        path = null;
    }
}
