package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.LandRandomPos;
import net.minecraft.world.item.component.KineticWeapon;
import net.minecraft.world.phys.Vec3;

// A2d: giáo — lao lấy đà như người chơi (dựa trên SpearUseGoal của game).
// Khi địch cách 5–10 block: hạ giáo (giữ dùng) và lao thẳng vào; game tự tính sát thương theo tốc độ
// (KineticWeapon.damageEntities chạy mỗi tick khi đang giữ giáo). Hết thời gian giữ hoặc đã tới sát:
// thu giáo, lùi ra lấy đà; nghỉ một lúc rồi mới lao lần nữa. Đâm thường ở tầm gần do cận chiến lo.
public class CompanionSpearChargeGoal extends Goal {
    private static final double MIN_CHARGE_DIST = 5.0;
    private static final double MAX_CHARGE_DIST = 10.0;
    private static final double HIT_DIST = 2.0;
    private static final int MAX_FLEE_TICKS = 100;

    private final SoulfellowEntity companion;
    private final double chargeSpeed;
    private int engageTicks;
    private int fleeTicks;
    private Vec3 awayPos;
    private boolean done;
    private int cooldown;

    public CompanionSpearChargeGoal(SoulfellowEntity companion, double chargeSpeed) {
        this.companion = companion;
        this.chargeSpeed = chargeSpeed;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean holdingSpear() {
        return companion.getMainHandItem().has(DataComponents.KINETIC_WEAPON);
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        LivingEntity target = companion.getTarget();
        if (!holdingSpear() || companion.isUsingItem() || companion.getCommand() == Command.STAY
                || !CompanionTargetRules.isValidTarget(companion, target)) {
            return false;
        }
        // A3d: không lao giáo vào creeper (lao tới sát là nó rít); chọc từ xa trong CompanionMeleeGoal.
        if (target instanceof Creeper) {
            return false;
        }
        double dist = companion.distanceTo(target);
        return dist >= MIN_CHARGE_DIST && dist <= MAX_CHARGE_DIST
                && companion.getSensing().hasLineOfSight(target)
                && RangedCombat.isLineOfFireClear(companion, target);
    }

    @Override
    public boolean canContinueToUse() {
        return !done && holdingSpear() && CompanionTargetRules.isValidTarget(companion, companion.getTarget());
    }

    @Override
    public void start() {
        companion.setAggressive(true);
        KineticWeapon kinetic = companion.getMainHandItem().get(DataComponents.KINETIC_WEAPON);
        engageTicks = kinetic != null ? Math.max(10, kinetic.computeDamageUseDuration()) : 20;
        fleeTicks = 0;
        awayPos = null;
        done = false;
        companion.startUsingItem(InteractionHand.MAIN_HAND);
    }

    @Override
    public void stop() {
        companion.setAggressive(false);
        companion.getNavigation().stop();
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        cooldown = CombatStyle.spearChargeCooldown(companion.getTraits());
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        LivingEntity target = companion.getTarget();
        if (target == null) {
            done = true;
            return;
        }
        companion.getLookControl().setLookAt(target, 30.0F, 30.0F);

        // Đang lao.
        if (engageTicks > 0) {
            engageTicks--;
            companion.getNavigation().moveTo(target, chargeSpeed);
            if (engageTicks == 0 || companion.distanceTo(target) <= HIT_DIST) {
                companion.stopUsingItem();
                engageTicks = 0;
                double dist = companion.distanceTo(target);
                awayPos = LandRandomPos.getPosAway(companion, Math.max(0.0, 9.0 - dist), Math.max(1.0, 11.0 - dist), 7, target.position());
                fleeTicks = 1;
            }
            return;
        }

        // Lùi ra lấy đà.
        fleeTicks++;
        if (awayPos == null || fleeTicks > MAX_FLEE_TICKS) {
            done = true;
            return;
        }
        companion.getNavigation().moveTo(awayPos.x, awayPos.y, awayPos.z, 1.0);
        if (companion.getNavigation().isDone()) {
            done = true;
        }
    }
}
