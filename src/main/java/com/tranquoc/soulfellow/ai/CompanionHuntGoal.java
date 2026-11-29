package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

// A1d: thế trận Chủ động — tự tìm quái thù địch quanh chủ để đánh, như người chơi.
// Ưu tiên thấp nhất trong targetSelector: bảo vệ chủ / đánh theo chủ / tự vệ luôn được làm trước.
public class CompanionHuntGoal extends TargetGoal {
    // Lệnh STAY: chỉ đánh quái đã tới sát bên.
    private static final double STAY_RANGE = 3.5;

    private final SoulfellowEntity companion;
    private LivingEntity candidate;

    public CompanionHuntGoal(SoulfellowEntity companion) {
        super(companion, true);
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (companion.getStance() != Stance.AGGRESSIVE || companion.getTarget() != null) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        int interval = reducedTickDelay(CombatStyle.huntIntervalTicks(companion.getTraits()));
        if (interval > 0 && companion.getRandom().nextInt(interval) != 0) {
            return false;
        }
        this.candidate = findCandidate(owner);
        return this.candidate != null;
    }

    private LivingEntity findCandidate(Player owner) {
        boolean staying = companion.getCommand() == Command.STAY;
        Entity center = staying ? companion : owner;
        double range = staying ? STAY_RANGE : CombatStyle.huntRange(companion.getTraits());
        double rangeSqr = range * range;
        AABB box = center.getBoundingBox().inflate(range, Math.max(4.0, range / 2.0), range);

        List<Mob> found = companion.level().getEntitiesOfClass(Mob.class, box, mob ->
                mob instanceof Enemy
                        && !(mob instanceof NeutralMob)
                        && center.distanceToSqr(mob) <= rangeSqr
                        && CompanionTargetRules.isValidTarget(companion, mob)
                        && companion.getSensing().hasLineOfSight(mob)
                        && this.canAttack(mob, TargetingConditions.DEFAULT));
        found.sort(Comparator.comparingDouble(mob -> companion.distanceToSqr(mob)));

        for (Mob mob : found) {
            // Bỏ qua quái không đi tới được (đang bay, bên kia tường...). Đánh xa làm ở A2.
            if (companion.isWithinMeleeAttackRange(mob) || companion.getNavigation().createPath(mob, 0) != null) {
                return mob;
            }
        }
        return null;
    }

    @Override
    public boolean canContinueToUse() {
        return companion.getStance() == Stance.AGGRESSIVE && super.canContinueToUse();
    }

    @Override
    public void start() {
        companion.setTarget(this.candidate);
        this.unseenMemoryTicks = CombatStyle.unseenMemoryTicks(companion.getTraits());
        super.start();
    }

    @Override
    public void stop() {
        super.stop();
        this.candidate = null;
    }
}
