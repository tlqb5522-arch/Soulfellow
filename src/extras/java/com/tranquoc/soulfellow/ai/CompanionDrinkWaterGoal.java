package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.survival.CompanionSurvival;
import com.tranquoc.soulfellow.survival.ThirstData;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.phys.Vec3;

// Khát mà trong túi không có gì uống: ra sông hồ gần đó (8 khối) uống tay không từng ngụm như người chơi.
// Không đánh nhau, không đang ngất; uống tới gần đầy (18) hoặc quá 15 giây thì thôi. Nước này là nước bẩn.
public class CompanionDrinkWaterGoal extends Goal {
    private static final int RADIUS = 8;
    private static final int SIP_TICKS = 16;
    private static final int MAX_TICKS = 300;

    private final SoulfellowEntity companion;
    private BlockPos water;
    private BlockPos bank;
    private int ticks;
    private int cooldown;

    public CompanionDrinkWaterGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        cooldown = 40;
        if (companion.isQuarantined() || companion.isDowned() || companion.isEating()
                || !(companion.level() instanceof ServerLevel level)
                || com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).level() > CompanionSurvival.SIP_AT
                || CompanionSurvival.drinkSlot(companion, true) >= 0) {
            return false;
        }
        LivingEntity target = companion.getTarget();
        if (target != null && target.isAlive()) {
            return false;
        }
        water = CompanionSurvival.findWater(level, companion.blockPosition(), RADIUS);
        bank = water == null ? null : CompanionSurvival.bank(level, water);
        return bank != null;
    }

    @Override
    public void start() {
        ticks = 0;
        companion.getNavigation().moveTo(bank.getX() + 0.5, bank.getY(), bank.getZ() + 0.5, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = companion.getTarget();
        return ticks < MAX_TICKS && com.tranquoc.soulfellow.survival.CompanionSurvival.thirst(companion).level() < ThirstData.MAX - 2
                && (target == null || !target.isAlive()) && !companion.isDowned();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        Vec3 center = Vec3.atCenterOf(water);
        companion.getLookControl().setLookAt(center.x, center.y, center.z);
        if (companion.distanceToSqr(center) > 2.5 * 2.5) {
            if (companion.getNavigation().isDone()) {
                companion.getNavigation().moveTo(bank.getX() + 0.5, bank.getY(), bank.getZ() + 0.5, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        if (ticks % SIP_TICKS == 0 && companion.level() instanceof ServerLevel level) {
            CompanionSurvival.sip(companion, level);
        }
    }

    @Override
    public void stop() {
        water = null;
        bank = null;
        cooldown = 100;
    }
}
