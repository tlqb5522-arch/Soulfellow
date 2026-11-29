package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.player.Player;

// Ưu tiên 1: đánh kẻ vừa tấn công chủ. Chép từ OwnerHurtByTargetGoal (chỉ dành cho TamableAnimal).
public class CompanionOwnerHurtByTargetGoal extends TargetGoal {
    private final SoulfellowEntity companion;
    private LivingEntity ownerLastHurtBy;
    private int timestamp;

    public CompanionOwnerHurtByTargetGoal(SoulfellowEntity companion) {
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
        DamageSource lastDamage = owner.getLastDamageSource(100);
        if (lastDamage == null || lastDamage.is(DamageTypeTags.NO_WOLF_RETALIATION)) {
            return false;
        }
        this.ownerLastHurtBy = owner.getLastHurtByMob();
        return owner.getLastHurtByMobTimestamp() != this.timestamp
                && CompanionTargetRules.isValidTarget(companion, this.ownerLastHurtBy)
                && this.canAttack(this.ownerLastHurtBy, TargetingConditions.DEFAULT);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = this.mob.getTarget();
        return super.canContinueToUse() && CompanionTargetRules.isValidTarget(companion, target);
    }

    @Override
    public void start() {
        this.mob.setTarget(this.ownerLastHurtBy);
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            this.timestamp = owner.getLastHurtByMobTimestamp();
        }
        this.unseenMemoryTicks = CombatStyle.unseenMemoryTicks(companion.getTraits());
        super.start();
    }
}
