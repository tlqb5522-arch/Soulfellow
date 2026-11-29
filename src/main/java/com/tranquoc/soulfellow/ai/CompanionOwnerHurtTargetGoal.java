package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

// Ưu tiên 3: đánh mục tiêu chủ vừa đánh.
public class CompanionOwnerHurtTargetGoal extends TargetGoal {
    private final SoulfellowEntity companion;
    private LivingEntity ownerLastHurt;
    private int timestamp;

    public CompanionOwnerHurtTargetGoal(SoulfellowEntity companion) {
        super(companion, false);
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        this.ownerLastHurt = owner.getLastHurtMob();
        return owner.getLastHurtMobTimestamp() != this.timestamp
                && CompanionTargetRules.isValidTarget(companion, this.ownerLastHurt)
                && this.canAttack(this.ownerLastHurt, TargetingConditions.DEFAULT);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.mob.getTarget();
        return super.canContinueToUse() && CompanionTargetRules.isValidTarget(companion, target);
    }

    @Override
    public void start() {
        this.mob.setTarget(this.ownerLastHurt);
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            this.timestamp = owner.getLastHurtMobTimestamp();
        }
        this.unseenMemoryTicks = CombatStyle.unseenMemoryTicks(companion.getTraits());
        super.start();
    }
}
