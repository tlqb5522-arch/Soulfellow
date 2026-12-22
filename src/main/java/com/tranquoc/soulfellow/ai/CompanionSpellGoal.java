package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.SpellCompat;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CombatClass;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import org.jspecify.annotations.Nullable;

// Beta 2 (RPG Series): niệm phép bằng vũ khí phép đang cầm.
// - Hồi máu: chủ, chính com hoặc com khác cùng chủ (trong 16 khối) còn dưới 60% máu và com có phép hồi máu.
// - Tấn công: có mục tiêu và có phép tấn công; đứng trong tầm phép (tối đa 12 khối), địch áp sát dưới 4 khối thì lùi.
// Chỉ niệm khi thấy mục tiêu; mất dấu thì đi lại gần. Không cài Spell Engine thì không chạy.
public class CompanionSpellGoal extends Goal {
    private static final double HEAL_RANGE = 16.0;
    private static final float HEAL_BELOW = 0.6F;

    private final SoulfellowEntity companion;
    private final SpellCompat.Caster caster;
    private @Nullable LivingEntity healTarget;
    private int healCheck;
    private float range;
    private boolean strafing;

    public CompanionSpellGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.caster = SpellCompat.caster(companion);
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean staying() {
        return companion.getCommand() == Command.STAY || companion.isFortified();
    }

    // Có phép tấn công trong tay và địch không sát người (sát quá thì để cận chiến lo, trừ Pháp sư).
    public static boolean shouldCast(SoulfellowEntity companion, @Nullable LivingEntity target) {
        if (!SpellCompat.available() || target == null) {
            return false;
        }
        double close = companion.getCombatClass() == CombatClass.MAGE ? 1.5 : 2.5;
        return companion.distanceTo(target) >= close && SpellCompat.hasHarmful(companion, companion.getMainHandItem());
    }

    private @Nullable LivingEntity findHurtAlly() {
        LivingEntity worst = null;
        // Thầy tu chữa khi còn dưới 60% máu; nghề khác có vũ khí hồi máu thì chữa khi dưới 40%.
        CombatClass cls = companion.getCombatClass();
        float worstRatio = cls == CombatClass.PRIEST ? HEAL_BELOW : cls == CombatClass.PALADIN ? 0.5F : 0.4F;
        for (LivingEntity e : companion.level().getEntitiesOfClass(LivingEntity.class,
                companion.getBoundingBox().inflate(HEAL_RANGE), this::ally)) {
            float ratio = e.getHealth() / Math.max(1.0F, e.getMaxHealth());
            if (e.isAlive() && ratio < worstRatio) {
                worst = e;
                worstRatio = ratio;
            }
        }
        return worst != null && healWeaponInHand() ? worst : null;
    }

    // Cầm vũ khí có phép hồi máu; Thầy tu lấy từ túi ra nếu đang cầm thứ khác (đồ làm việc, kiếm...).
    private boolean healWeaponInHand() {
        if (SpellCompat.hasHelpful(companion, companion.getMainHandItem())) {
            return true;
        }
        // Đang đánh sát địch thì không đổi vũ khí (trừ Thầy tu).
        LivingEntity enemy = companion.getTarget();
        if (companion.getCombatClass() != CombatClass.PRIEST && enemy != null && enemy.isAlive()
                && companion.distanceToSqr(enemy) < 16.0) {
            return false;
        }
        var bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (SpellCompat.hasHelpful(companion, bag.getItem(i))) {
                BlockBreaking.swap(companion, i);
                return true;
            }
        }
        return false;
    }

    private boolean ally(LivingEntity e) {
        if (e == companion) {
            return true;
        }
        if (e instanceof Player p) {
            return p.getUUID().equals(companion.getOwnerUuid()) && !p.isSpectator();
        }
        return e instanceof SoulfellowEntity other && companion.getOwnerUuid() != null
                && companion.getOwnerUuid().equals(other.getOwnerUuid());
    }

    @Override
    public boolean canUse() {
        if (!SpellCompat.available() || companion.isQuarantined()) {
            return false;
        }
        if (--healCheck <= 0) {
            healCheck = 10;
            healTarget = findHurtAlly();
            if (healTarget != null) {
                return true;
            }
        }
        LivingEntity target = companion.getTarget();
        return CompanionTargetRules.isValidTarget(companion, target) && shouldCast(companion, target)
                && (!staying() || companion.getSensing().hasLineOfSight(target));
    }

    @Override
    public boolean canContinueToUse() {
        if (caster.active()) {
            return true;
        }
        if (healTarget != null) {
            return false; // chữa xong một phát thì xét lại
        }
        LivingEntity target = companion.getTarget();
        return CompanionTargetRules.isValidTarget(companion, target) && shouldCast(companion, target);
    }

    @Override
    public void start() {
        companion.setAggressive(true);
        range = -1.0F;
    }

    @Override
    public void stop() {
        companion.setAggressive(false);
        caster.cancel();
        healTarget = null;
        endStrafe();
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        boolean heal = healTarget != null;
        LivingEntity target = heal ? healTarget : companion.getTarget();
        if (target == null || !target.isAlive()) {
            caster.cancel();
            healTarget = null;
            return;
        }
        if (!caster.active()) {
            range = caster.begin(target, !heal);
            if (range < 0.0F) {
                healTarget = null; // chưa có phép nào sẵn sàng (đang hồi chiêu)
                if (heal) {
                    return;
                }
                keepDistance(target, 8.0F);
                return;
            }
        }
        float reach = Math.min(range, heal ? 12.0F : 14.0F);
        boolean self = target == companion;
        boolean canSee = self || companion.getSensing().hasLineOfSight(target);
        double dist = self ? 0.0 : companion.distanceTo(target);
        boolean engaged = canSee && dist <= reach;
        if (!self) {
            companion.getLookControl().setLookAt(target, 30.0F, 30.0F);
            if (!staying()) {
                if (!canSee || dist > reach * 0.9) {
                    endStrafe();
                    companion.getNavigation().moveTo(target, 1.0);
                } else if (!heal) {
                    keepDistance(target, reach);
                } else {
                    companion.getNavigation().stop();
                }
            }
        }
        if (caster.tick(engaged) && heal) {
            healTarget = null;
        }
    }

    private void keepDistance(LivingEntity target, float reach) {
        double dist = companion.distanceTo(target);
        if (staying()) {
            return;
        }
        if (dist > reach * 0.9) {
            endStrafe();
            companion.getNavigation().moveTo(target, 1.0);
            return;
        }
        companion.getNavigation().stop();
        if (dist < 4.0) {
            strafing = true;
            CompanionFooting.strafe(companion, -0.5F, 0.0F); // địch áp sát: lùi
            companion.lookAt(target, 30.0F, 30.0F);
        } else {
            endStrafe();
        }
    }

    private void endStrafe() {
        if (strafing) {
            strafing = false;
            companion.xxa = 0.0F;
            companion.zza = 0.0F;
        }
    }
}
