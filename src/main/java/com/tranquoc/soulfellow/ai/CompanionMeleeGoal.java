package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;

// Cận chiến kiểu người chơi. Dựa trên MeleeAttackGoal của game, thêm:
// - hồi chiêu theo tốc độ đánh của vũ khí (chỉ đánh khi đòn gần nạp đầy),
// - lệnh STAY thì không rời chỗ, chỉ đánh kẻ trong tầm tay,
// - không đuổi xa chủ quá 24 block.
public class CompanionMeleeGoal extends Goal {
    private final SoulfellowEntity companion;
    private final double speedModifier;
    private int ticksUntilNextPathRecalculation;
    private int ticksUntilNextAttack;

    public CompanionMeleeGoal(SoulfellowEntity companion, double speedModifier) {
        this.companion = companion;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean staying() {
        return companion.getCommand() == Command.STAY;
    }

    @Override
    public boolean canUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target)) {
            return false;
        }
        if (staying()) {
            return companion.isWithinMeleeAttackRange(target);
        }
        return companion.getNavigation().createPath(target, 0) != null || companion.isWithinMeleeAttackRange(target);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target)) {
            return false;
        }
        if (staying()) {
            // Đứng yên: mục tiêu ra khỏi tầm tay (cộng chút dư) thì thôi.
            return companion.distanceToSqr(target) <= 9.0;
        }
        return true;
    }

    @Override
    public void start() {
        companion.setAggressive(true);
        this.ticksUntilNextPathRecalculation = 0;
        // Thời gian phản ứng với mục tiêu mới; A1b sẽ chỉnh theo tính cách.
        this.ticksUntilNextAttack = 5;
    }

    @Override
    public void stop() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target)) {
            companion.setTarget(null);
        }
        companion.setAggressive(false);
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = companion.getTarget();
        if (target == null) {
            return;
        }
        companion.getLookControl().setLookAt(target, 30.0F, 30.0F);

        if (!staying()) {
            this.ticksUntilNextPathRecalculation = Math.max(this.ticksUntilNextPathRecalculation - 1, 0);
            if (this.ticksUntilNextPathRecalculation <= 0) {
                this.ticksUntilNextPathRecalculation = 4 + companion.getRandom().nextInt(7);
                if (!companion.getNavigation().moveTo(target, 0, this.speedModifier)) {
                    this.ticksUntilNextPathRecalculation += 15;
                }
            }
        }

        this.ticksUntilNextAttack = Math.max(this.ticksUntilNextAttack - 1, 0);
        if (this.ticksUntilNextAttack <= 0
                && companion.isWithinMeleeAttackRange(target)
                && companion.getSensing().hasLineOfSight(target)) {
            this.ticksUntilNextAttack = attackIntervalTicks();
            companion.swingForAttack(InteractionHand.MAIN_HAND);
            companion.doHurtTarget(getServerLevel(companion), target);
        }
    }

    // Như người chơi: một đòn nạp đầy mất 20 / tốc độ đánh tick. Đánh khi đã nạp 95%.
    private int attackIntervalTicks() {
        double attackSpeed = companion.getAttributeValue(Attributes.ATTACK_SPEED);
        if (attackSpeed <= 0.0) {
            return 20;
        }
        return Math.max(4, (int) Math.ceil(19.0 / attackSpeed));
    }
}
