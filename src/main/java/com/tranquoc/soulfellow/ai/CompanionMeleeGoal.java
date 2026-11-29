package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.component.AttackRange;

// Cận chiến kiểu người chơi. Dựa trên MeleeAttackGoal của game, thêm:
// - hồi chiêu theo tốc độ đánh của vũ khí (chỉ đánh khi đòn gần nạp đầy),
// - lệnh STAY thì không rời chỗ, chỉ đánh kẻ trong tầm tay,
// - không đuổi xa chủ quá 24 block,
// - A1b: nhảy chém chí mạng (x1.5), lùi/né ngang khi chờ hồi chiêu, thời gian phản ứng theo tính cách,
// - A2c: lao Riptide áp sát khi ở trong nước hoặc dưới mưa (có kiểm tra chỗ đáp).
public class CompanionMeleeGoal extends Goal {
    private static final Identifier CRIT_BONUS_ID = Soulfellow.id("crit_bonus");
    private static final AttributeModifier CRIT_BONUS =
            new AttributeModifier(CRIT_BONUS_ID, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    // Đang nhảy chờ rơi xuống để chém, quá số tick này thì đánh thường.
    private static final int MAX_CRIT_WAIT = 12;

    private final SoulfellowEntity companion;
    private final double speedModifier;
    private int ticksUntilNextPathRecalculation;
    private int ticksUntilNextAttack;
    private LivingEntity lastTarget;

    private boolean critPending;
    private int critWaitTicks;

    private boolean strafing;
    // Đang lùi giữ tầm cho giáo (tick); lâu quá hoặc va tường thì đổi vũ khí.
    private int backOffTicks;

    // A2c: Riptide — đang giữ đinh ba để lao (tick), và thời gian chờ giữa hai lần lao.
    private int riptideCharge;
    private int riptideCooldown;
    private int strafeTicks;
    private float strafeSide = 0.5F;

    public CompanionMeleeGoal(SoulfellowEntity companion, double speedModifier) {
        this.companion = companion;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
    }

    // ---------- Tầm đánh theo vũ khí (AttackRange của game) ----------

    private AttackRange range() {
        return companion.getAttackRangeWith(companion.getMainHandItem());
    }

    // Khoảng cách từ mắt Companion tới hộp va chạm của mục tiêu (cách game đo tầm đánh).
    private double reachDistance(LivingEntity target) {
        return Math.sqrt(target.getBoundingBox().distanceToSqr(companion.getEyePosition()));
    }

    private boolean inReach(LivingEntity target) {
        return range().isInRange(companion, target.getBoundingBox(), 0.0);
    }

    // Vũ khí có tầm tối thiểu (giáo...) mà địch đứng sát quá.
    private boolean tooClose(LivingEntity target) {
        AttackRange range = range();
        double min = range.effectiveMinRange(companion) - range.hitboxMargin();
        return min > 0.0 && reachDistance(target) < min;
    }

    private boolean staying() {
        return companion.getCommand() == Command.STAY;
    }

    // A2: đang cầm cung còn tên và địch chưa áp sát thì để goal bắn cung lo.
    private boolean bowShouldHandle(LivingEntity target) {
        return companion.getWeaponSwitcher().rangedReady() && companion.distanceToSqr(target) >= 9.0;
    }

    @Override
    public boolean canUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target) || bowShouldHandle(target)) {
            return false;
        }
        if (staying()) {
            return inReach(target) || tooClose(target);
        }
        return companion.getNavigation().createPath(target, 0) != null || inReach(target);
    }

    @Override
    public boolean canContinueToUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target) || bowShouldHandle(target)) {
            return false;
        }
        if (staying()) {
            // Đứng yên: mục tiêu ra khỏi tầm tay (cộng chút dư) thì thôi.
            double max = range().effectiveMaxRange(companion) + 1.0;
            return reachDistance(target) <= max;
        }
        return true;
    }

    @Override
    public void start() {
        companion.setAggressive(true);
        this.ticksUntilNextPathRecalculation = 0;
        this.lastTarget = companion.getTarget();
        this.ticksUntilNextAttack = reactionDelay();
        this.critPending = false;
        this.strafeTicks = 0;
    }

    @Override
    public void stop() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target)) {
            companion.setTarget(null);
        }
        companion.setAggressive(false);
        companion.getNavigation().stop();
        endStrafe();
        if (riptideCharge > 0) {
            companion.stopUsingItem();
            riptideCharge = 0;
        }
        this.lastTarget = null;
        this.critPending = false;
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

        // Đổi mục tiêu giữa trận: cần thời gian để phản ứng lại.
        if (target != this.lastTarget) {
            this.lastTarget = target;
            this.ticksUntilNextAttack = Math.max(this.ticksUntilNextAttack, reactionDelay());
            this.critPending = false;
        }

        companion.getLookControl().setLookAt(target, 30.0F, 30.0F);
        this.ticksUntilNextAttack = Math.max(this.ticksUntilNextAttack - 1, 0);

        boolean inReach = inReach(target);
        boolean canSee = companion.getSensing().hasLineOfSight(target);

        // Báo cho khiên: chỉ coi là "sắp chém" khi đòn đã nạp VÀ mục tiêu trong tầm tay.
        // Đòn nạp xong mà còn đang áp sát thì vẫn giơ khiên.
        int readyIn = this.critPending ? 0
                : (inReach && canSee) ? this.ticksUntilNextAttack : Math.max(this.ticksUntilNextAttack, 2);
        companion.getShieldControl().reportAttackReadyIn(readyIn);

        // ----- Đang nhảy để chém chí mạng -----
        if (this.critPending) {
            endStrafe();
            this.critWaitTicks++;
            boolean falling = !companion.onGround() && companion.getDeltaMovement().y < 0.0;
            boolean landed = companion.onGround() && this.critWaitTicks > 2;
            if (inReach && canSee && falling) {
                attack(target, true);
            } else if (landed || this.critWaitTicks > MAX_CRIT_WAIT) {
                this.critPending = false;
                if (inReach && canSee) {
                    attack(target, false);
                }
            }
            if (!staying()) {
                moveTowards(target);
            }
            return;
        }

        // ----- A2c: lao Riptide áp sát (giữ 10 tick như người chơi rồi lao) -----
        if (riptideCooldown > 0) {
            riptideCooldown--;
        }
        if (riptideCharge > 0) {
            endStrafe();
            riptideCharge++;
            if (riptideCharge > TridentItem.THROW_THRESHOLD_TIME) {
                companion.stopUsingItem();
                riptideCharge = 0;
                riptideCooldown = 40;
                if (RangedCombat.canRiptide(companion, target, true)) {
                    RangedCombat.riptide(companion, target);
                }
            }
            return;
        }
        if (!staying() && !inReach && riptideCooldown <= 0 && !companion.isUsingItem()
                && RangedCombat.canRiptide(companion, target)) {
            companion.getNavigation().stop();
            companion.startUsingItem(InteractionHand.MAIN_HAND);
            riptideCharge = 1;
            return;
        }

        // ----- Đòn đã sẵn sàng -----
        if (this.ticksUntilNextAttack <= 0 && inReach && canSee
                && !companion.getShieldControl().wantsToHoldAttack()) {
            endStrafe();
            if (canStartCrit()) {
                companion.getNavigation().stop();
                companion.getShieldControl().lowerForAttack();
                companion.getJumpControl().jump();
                this.critPending = true;
                this.critWaitTicks = 0;
            } else {
                attack(target, false);
            }
            return;
        }

        // ----- Vũ khí có tầm tối thiểu (giáo) mà địch áp sát: lùi giữ tầm -----
        if (tooClose(target)) {
            if (staying() || backOffTicks > 30) {
                // Không lùi được (đứng yên / kẹt tường): đổi sang vũ khí đánh sát trong túi.
                endStrafe();
                companion.getWeaponSwitcher().swapToCloseQuarters(reachDistance(target));
                backOffTicks = 0;
                return;
            }
            backOffTicks += companion.horizontalCollision ? 3 : 1;
            companion.getNavigation().stop();
            this.strafing = true;
            companion.getMoveControl().strafe(-0.8F, this.strafeSide * 0.3F);
            return;
        }
        backOffTicks = 0;

        if (staying()) {
            endStrafe();
            return;
        }

        // ----- Chờ hồi chiêu trong tầm tay: lùi/né ngang như người chơi -----
        if (inReach && this.ticksUntilNextAttack > 4) {
            strafe();
            return;
        }

        endStrafe();
        this.strafeTicks = 0;
        // Vũ khí tầm xa (giáo): chỉ áp tới mép tầm, không áp sát hẳn.
        if (range().effectiveMinRange(companion) > 0.0
                && reachDistance(target) <= range().effectiveMaxRange(companion)) {
            companion.getNavigation().stop();
            return;
        }
        moveTowards(target);
    }

    private void moveTowards(LivingEntity target) {
        this.ticksUntilNextPathRecalculation = Math.max(this.ticksUntilNextPathRecalculation - 1, 0);
        if (this.ticksUntilNextPathRecalculation <= 0) {
            this.ticksUntilNextPathRecalculation = 4 + companion.getRandom().nextInt(7);
            if (!companion.getNavigation().moveTo(target, 0, this.speedModifier)) {
                this.ticksUntilNextPathRecalculation += 15;
            }
        }
    }

    private void strafe() {
        if (this.strafeTicks <= 0) {
            // Đổi hướng né sau mỗi 10–20 tick.
            this.strafeTicks = 10 + companion.getRandom().nextInt(11);
            if (companion.getRandom().nextFloat() < 0.5F) {
                this.strafeSide = -this.strafeSide;
            }
        }
        this.strafeTicks--;
        this.strafing = true;
        companion.getNavigation().stop();
        this.ticksUntilNextPathRecalculation = 0; // hết hồi chiêu thì tính lại đường ngay
        companion.getMoveControl().strafe(CombatStyle.strafeBackward(companion.getTraits()), this.strafeSide);
    }

    // MoveControl chỉ tự xóa lực tiến/lùi sau khi né, không xóa lực ngang,
    // nên phải tự xóa, không thì Companion trượt ngang một đoạn sau trận.
    private void endStrafe() {
        if (this.strafing) {
            this.strafing = false;
            companion.xxa = 0.0F;
            companion.zza = 0.0F;
        }
    }

    private boolean canStartCrit() {
        if (!companion.onGround() || companion.isInWater() || companion.onClimbable() || companion.isPassenger()) {
            return false;
        }
        // Đòn quá nhanh (tay không) thì không bõ nhảy.
        if (attackIntervalTicks() < 8) {
            return false;
        }
        return companion.getRandom().nextFloat() < CombatStyle.critJumpChance(companion.getTraits());
    }

    private void attack(LivingEntity target, boolean critical) {
        companion.getShieldControl().lowerForAttack();
        this.critPending = false;
        this.ticksUntilNextAttack = attackIntervalTicks();
        ServerLevel level = getServerLevel(companion);
        companion.swingForAttack(InteractionHand.MAIN_HAND);

        if (!critical) {
            companion.doHurtTarget(level, target);
            return;
        }

        AttributeInstance damage = companion.getAttribute(Attributes.ATTACK_DAMAGE);
        if (damage != null) {
            damage.addTransientModifier(CRIT_BONUS);
        }
        boolean hit;
        try {
            hit = companion.doHurtTarget(level, target);
        } finally {
            if (damage != null) {
                damage.removeModifier(CRIT_BONUS_ID);
            }
        }
        if (hit) {
            level.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT, companion.getSoundSource(), 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY(0.5), target.getZ(),
                    12, target.getBbWidth() * 0.3, target.getBbHeight() * 0.25, target.getBbWidth() * 0.3, 0.3);
        }
    }

    private int reactionDelay() {
        return CombatStyle.reactionTicks(companion.getTraits()) + companion.getRandom().nextInt(3);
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
