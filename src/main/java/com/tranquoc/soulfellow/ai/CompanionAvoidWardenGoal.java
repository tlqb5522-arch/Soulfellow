package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

// A6c: gặp Warden thì không đánh, lùi ra xa và báo chủ (như người chơi biết sợ Warden).
// Ưu tiên ngang tránh creeper: chạy cả khi đang STAY. Tới đủ xa (ngoài 20 block) thì thôi.
public class CompanionAvoidWardenGoal extends Goal {
    private static final double NOTICE_RANGE = 16.0;
    private static final double SAFE_RANGE = 20.0;
    private static final double SPEED = 1.2;
    private static final int ESCAPE_SAMPLES = 10;
    private static final int REPLAN_TICKS = 20;
    private static final int WARN_COOLDOWN_TICKS = 1200;

    private final SoulfellowEntity companion;
    private Mob warden;
    private Path path;
    private int replanIn;
    private long lastWarned = Long.MIN_VALUE;

    public CompanionAvoidWardenGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (companion.isSheltered() || companion.isImmobilized()) {
            return false;
        }
        warden = findWarden(NOTICE_RANGE);
        if (warden == null) {
            return false;
        }
        path = findEscape(warden);
        return path != null;
    }

    private Mob findWarden(double range) {
        List<Mob> found = companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(range),
                m -> m.isAlive() && m.is(EntityTypes.WARDEN));
        Mob nearest = null;
        double best = Double.MAX_VALUE;
        for (Mob m : found) {
            double d = companion.distanceToSqr(m);
            if (d < best) {
                best = d;
                nearest = m;
            }
        }
        return nearest;
    }

    // Thử nhiều chỗ, lấy chỗ xa Warden nhất mà đi tới được.
    private Path findEscape(Mob from) {
        double bestDist = companion.distanceToSqr(from);
        Path best = null;
        for (int i = 0; i < ESCAPE_SAMPLES; i++) {
            Vec3 pos = DefaultRandomPos.getPosAway(companion, 16, 7, from.position());
            if (pos == null) {
                continue;
            }
            double dist = from.distanceToSqr(pos.x, pos.y, pos.z);
            if (dist <= bestDist) {
                continue;
            }
            Path candidate = companion.getNavigation().createPath(pos.x, pos.y, pos.z, 0);
            if (candidate == null || !candidate.canReach()) {
                continue;
            }
            best = candidate;
            bestDist = dist;
        }
        return best;
    }

    @Override
    public void start() {
        replanIn = REPLAN_TICKS;
        if (companion.getTarget() == warden) {
            companion.setTarget(null);
        }
        companion.getNavigation().moveTo(path, SPEED);
        warnOwner();
    }

    private void warnOwner() {
        long now = companion.level().getGameTime();
        if (now - lastWarned < WARN_COOLDOWN_TICKS) {
            return;
        }
        lastWarned = now;
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            owner.sendSystemMessage(Component.literal("<" + companion.getDisplayName().getString()
                    + "> Có Warden gần đây! Mình lùi ra xa, bạn cũng nên tránh đi."));
        }
    }

    @Override
    public boolean canContinueToUse() {
        return warden != null && warden.isAlive() && companion.distanceTo(warden) < SAFE_RANGE
                && !companion.isImmobilized();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (--replanIn <= 0 || companion.getNavigation().isDone()) {
            replanIn = REPLAN_TICKS;
            Path better = findEscape(warden);
            if (better != null) {
                path = better;
                companion.getNavigation().moveTo(path, SPEED);
            }
        }
    }

    @Override
    public void stop() {
        warden = null;
        path = null;
        companion.getNavigation().stop();
    }
}
