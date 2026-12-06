package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 1: né tia laser Guardian như người chơi.
// Guardian khóa mục tiêu là com (đang nạp tia, 4 giây) mà còn nhìn thấy com thì:
//   - gần (trong 6 khối) và là Guardian thường: lao vào đánh (Guardian thường bỏ tia khi mục tiêu trong 3 khối);
//   - xa, hoặc Guardian Cổ: bơi ra sau khối gần nhất cho đứt tầm nhìn (Guardian mất mục tiêu khi không thấy).
public class CompanionLaserDodgeGoal extends Goal {
    private static final double SCAN = 24.0;
    private static final double RUSH = 6.0;
    private static final int COVER_RADIUS = 6;
    private static final int MAX_TICKS = 120;

    private final SoulfellowEntity companion;
    private @Nullable Guardian guardian;
    private @Nullable BlockPos cover;
    private int ticks;

    public CompanionLaserDodgeGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (companion.tickCount % 5 != 0 || companion.isDowned() || !companion.isInWater()) {
            return false;
        }
        guardian = aimingAtMe();
        if (guardian == null) {
            return false;
        }
        if (!(guardian instanceof ElderGuardian) && companion.distanceTo(guardian) <= RUSH
                && CompanionTargetRules.isValidTarget(companion, guardian)) {
            companion.setTarget(guardian); // lao vào đánh: phần cận chiến lo
            return false;
        }
        cover = findCover(guardian);
        return cover != null;
    }

    private @Nullable Guardian aimingAtMe() {
        Guardian best = null;
        double bestDist = Double.MAX_VALUE;
        for (Guardian g : companion.level().getEntitiesOfClass(Guardian.class, companion.getBoundingBox().inflate(SCAN))) {
            if (!g.isAlive() || g.getTarget() != companion || !g.hasActiveAttackTarget() || !g.hasLineOfSight(companion)) {
                continue;
            }
            double d = companion.distanceToSqr(g);
            if (d < bestDist) {
                bestDist = d;
                best = g;
            }
        }
        return best;
    }

    // Ô gần nhất bơi tới được mà từ mắt Guardian nhìn tới bị khối chắn.
    private @Nullable BlockPos findCover(Guardian g) {
        BlockPos base = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        int checked = 0;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-COVER_RADIUS, -2, -COVER_RADIUS), base.offset(COVER_RADIUS, 2, COVER_RADIUS))) {
            double d = p.distSqr(base);
            if (d >= bestDist || !passable(p) || !passable(p.above()) || !hidden(g, p)) {
                continue;
            }
            if (++checked > 24) {
                break;
            }
            var path = companion.getNavigation().createPath(p, 0);
            if (path != null && path.canReach()) {
                best = p.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private boolean passable(BlockPos p) {
        return companion.level().getBlockState(p).getCollisionShape(companion.level(), p).isEmpty();
    }

    private boolean hidden(Guardian g, BlockPos p) {
        Vec3 eye = Vec3.atBottomCenterOf(p).add(0.0, companion.getEyeHeight(), 0.0);
        return companion.level().clip(new ClipContext(g.getEyePosition(), eye, ClipContext.Block.COLLIDER,
                ClipContext.Fluid.NONE, companion)).getType() != HitResult.Type.MISS;
    }

    @Override
    public void start() {
        ticks = 0;
        companion.getNavigation().moveTo(cover.getX() + 0.5, cover.getY(), cover.getZ() + 0.5, 1.4);
    }

    @Override
    public boolean canContinueToUse() {
        return guardian != null && guardian.isAlive() && cover != null && ticks < MAX_TICKS
                && guardian.getTarget() == companion && guardian.hasActiveAttackTarget();
    }

    @Override
    public void tick() {
        ticks++;
        if (companion.getNavigation().isDone() && cover != null
                && companion.distanceToSqr(Vec3.atBottomCenterOf(cover)) > 1.0) {
            companion.getNavigation().moveTo(cover.getX() + 0.5, cover.getY(), cover.getZ() + 0.5, 1.4);
        }
    }

    @Override
    public void stop() {
        guardian = null;
        cover = null;
        companion.getNavigation().stop();
    }
}
