package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

// A3f: ưu tiên hạ creeper trước quái khác (ưu tiên cao nhất trong targetSelector).
// Bỏ dở mục tiêu hiện tại để quay sang creeper khi creeper:
// - gần mình hơn mục tiêu đang đánh, hoặc
// - nguy hiểm hơn: đang rít/chưa xẹp hẳn, đứng gần chủ (dưới 6 block), hoặc đang nhắm chủ/mình.
// Giới hạn:
// - Thế trận Phòng thủ: chỉ nhận creeper nguy hiểm.
// - Nhát gan: không chủ động nhận creeper chưa nguy hiểm (tính cách chỉ đổi độ liều).
// - Tay không (không bắn, không vũ khí): hạ sách cuối, chỉ nhận creeper nguy hiểm.
public class CompanionCreeperPriorityGoal extends TargetGoal {
    private static final double NEAR_OWNER = 6.0;
    private static final int SCAN_INTERVAL = 5;

    private final SoulfellowEntity companion;
    private Creeper candidate;

    public CompanionCreeperPriorityGoal(SoulfellowEntity companion) {
        super(companion, true);
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        if (companion.getTarget() instanceof Creeper || companion.tickCount % SCAN_INTERVAL != 0) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        this.candidate = findCandidate(owner);
        return this.candidate != null;
    }

    private Creeper findCandidate(Player owner) {
        double range = CombatStyle.huntRange(companion.getTraits());
        AABB box = owner.getBoundingBox().inflate(range, Math.max(4.0, range / 2.0), range);
        List<Creeper> creepers = companion.level().getEntitiesOfClass(Creeper.class, box, c ->
                CompanionTargetRules.isValidTarget(companion, c)
                        && companion.getSensing().hasLineOfSight(c)
                        && this.canAttack(c, TargetingConditions.DEFAULT));
        creepers.sort(Comparator.comparingDouble(c -> companion.distanceToSqr(c)));

        LivingEntity current = companion.getTarget();
        double currentDist = current != null && current.isAlive() ? companion.distanceTo(current) : Double.MAX_VALUE;
        boolean aggressive = companion.getStance() == Stance.AGGRESSIVE;
        boolean huntsCalm = CombatStyle.huntsCreepers(companion.getTraits());

        for (Creeper creeper : creepers) {
            boolean dangerous = CompanionAvoidCreeperGoal.isArmed(creeper)
                    || creeper.getSwelling(1.0F) > 0.0F
                    || owner.distanceTo(creeper) < NEAR_OWNER
                    || CreeperTactics.threatensUs(companion, creeper);
            boolean closer = companion.distanceTo(creeper) < currentDist;
            if (!dangerous && !closer) {
                continue;
            }
            if (!dangerous && (!aggressive || !huntsCalm || !CreeperTactics.hasAnswer(companion, creeper))) {
                continue;
            }
            return creeper;
        }
        return null;
    }

    @Override
    public boolean canContinueToUse() {
        return companion.getTarget() instanceof Creeper creeper
                && CompanionTargetRules.isValidTarget(companion, creeper)
                && super.canContinueToUse();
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
