package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;

// Đi theo chủ, KHÔNG teleport. Bắt đầu đi khi xa hơn startDistance,
// dừng khi đã gần hơn stopDistance, chạy nhanh khi xa hơn 10 block.
public class CompanionFollowGoal extends Goal {

    private static final double SPRINT_DISTANCE_SQR = 10.0 * 10.0;

    private final SoulfellowEntity mob;
    private final double speed;
    private final float startDistance;
    private final float stopDistance;
    private Player owner;
    private int recalcTicks;

    public CompanionFollowGoal(SoulfellowEntity mob, double speed, float startDistance, float stopDistance) {
        this.mob = mob;
        this.speed = speed;
        this.startDistance = startDistance;
        this.stopDistance = stopDistance;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (mob.getCommand() != Command.FOLLOW) {
            return false;
        }
        Player found = mob.getOwnerPlayer();
        if (found == null || found.isSpectator()) {
            return false;
        }
        if (mob.distanceToSqr(found) < startDistance * startDistance) {
            return false;
        }
        this.owner = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        if (mob.getCommand() != Command.FOLLOW || owner == null || !owner.isAlive()) {
            return false;
        }
        return mob.distanceToSqr(owner) > stopDistance * stopDistance;
    }

    @Override
    public void start() {
        this.recalcTicks = 0;
    }

    @Override
    public void stop() {
        this.owner = null;
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        mob.getLookControl().setLookAt(owner, 10.0F, mob.getMaxHeadXRot());
        if (--recalcTicks <= 0) {
            recalcTicks = this.adjustedTickDelay(10);
            double moveSpeed = mob.distanceToSqr(owner) > SPRINT_DISTANCE_SQR ? speed * 1.4 : speed;
            mob.getNavigation().moveTo(owner, moveSpeed);
        }
    }
}
