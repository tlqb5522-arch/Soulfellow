package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;

// Ưu tiên 2: đánh kẻ vừa tấn công Companion. Không dùng HurtByTargetGoal của game,
// vì nó sẽ đánh trả cả chủ khi chủ đánh trêu.
public class CompanionHurtByTargetGoal extends TargetGoal {
    private final SoulfellowEntity companion;
    private LivingEntity attacker;
    private int timestamp;

    public CompanionHurtByTargetGoal(SoulfellowEntity companion) {
        super(companion, true);
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        this.attacker = companion.getLastHurtByMob();
        return companion.getLastHurtByMobTimestamp() != this.timestamp
                && CompanionTargetRules.isValidTarget(companion, this.attacker)
                && this.canAttack(this.attacker, TargetingConditions.DEFAULT);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.mob.getTarget();
        return super.canContinueToUse() && CompanionTargetRules.isValidTarget(companion, target);
    }

    @Override
    public void start() {
        this.mob.setTarget(this.attacker);
        this.timestamp = companion.getLastHurtByMobTimestamp();
        this.unseenMemoryTicks = CombatStyle.unseenMemoryTicks(companion.getTraits());
        super.start();
    }
}
