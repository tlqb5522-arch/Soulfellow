package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;

// 26.4: ưu tiên hạ Frostbite (ném Quả cầu băng từ xa, đánh gần thì gây Đóng băng) trước quái khác, sau Creeper.
// Nhận Frostbite đang nhắm chủ / mình, hoặc ở gần chủ (dưới 16 khối) và nhìn thấy. Ở 26.3 không có Frostbite: goal không chạy.
public class CompanionFrostbitePriorityGoal extends TargetGoal {
    private static final double NEAR_OWNER = 16.0;
    private static final int SCAN_INTERVAL = 10;

    private final SoulfellowEntity companion;
    private LivingEntity candidate;

    public CompanionFrostbitePriorityGoal(SoulfellowEntity companion) {
        super(companion, true);
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.TARGET));
    }

    @Override
    public boolean canUse() {
        LivingEntity current = companion.getTarget();
        if (current instanceof Creeper || DeepFreeze.isFrostbite(current) || companion.tickCount % SCAN_INTERVAL != 0
                || DeepFreeze.iceBallEntity() == null) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        AABB box = owner.getBoundingBox().inflate(NEAR_OWNER, 8.0, NEAR_OWNER);
        List<LivingEntity> found = companion.level().getEntitiesOfClass(LivingEntity.class, box, e ->
                DeepFreeze.isFrostbite(e) && e.isAlive()
                        && CompanionTargetRules.isValidTarget(companion, e)
                        && companion.getSensing().hasLineOfSight(e)
                        && this.canAttack(e, TargetingConditions.DEFAULT));
        if (found.isEmpty()) {
            return false;
        }
        found.sort(Comparator.comparingDouble(e -> {
            boolean threat = e instanceof Mob mob && (mob.getTarget() == owner || mob.getTarget() == companion);
            return (threat ? 0.0 : 10000.0) + companion.distanceToSqr(e);
        }));
        this.candidate = found.getFirst();
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return DeepFreeze.isFrostbite(companion.getTarget())
                && CompanionTargetRules.isValidTarget(companion, companion.getTarget())
                && super.canContinueToUse();
    }

    @Override
    public void start() {
        companion.setTarget(this.candidate);
        this.unseenMemoryTicks = CombatStyle.unseenMemoryTicks(companion);
        super.start();
    }

    @Override
    public void stop() {
        super.stop();
        this.candidate = null;
    }
}
