package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.ArmorStand;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.Vec3;

// Cận chiến kiểu người chơi. Dựa trên MeleeAttackGoal của game, thêm:
// - hồi chiêu theo tốc độ đánh của vũ khí (chỉ đánh khi đòn gần nạp đầy),
// - lệnh STAY thì không rời chỗ, chỉ đánh kẻ trong tầm tay,
// - không đuổi xa chủ quá 24 block,
// - A1b: nhảy chém chí mạng (x1.5), lùi/né ngang khi chờ hồi chiêu, thời gian phản ứng theo tính cách,
// - A2c: lao Riptide áp sát khi ở trong nước hoặc dưới mưa (có kiểm tra chỗ đáp).
// - A3i: lùi/né qua CompanionFooting.strafe: không lùi ra mép vực, vào lava, lửa.
// - A3h: chọn quét hay chí mạng theo số quái quanh mục tiêu và Quét lưỡi (prefersSweep).
// - A3g: chém quét bằng kiếm (đứng yên/đi chậm), cú vừa chạy vừa chém có lực đẩy, âm thanh đòn đánh như người chơi.
// - A3g: tầm đánh tính như người chơi (CompanionReach, không nhân mobFactor), giáo chọc xa đúng tầm.
// - A3d/A3e: đánh creeper kiểu "thả diều" (tickCreeper):
//   chờ hồi chiêu ở ngoài tầm creeper bắt đầu rít (3 block), đòn sẵn sàng mới bước vào,
//   kiếm/rìu: luôn nhảy chém chí mạng rồi lùi ngay (chí mạng không kèm lực đẩy, như người chơi);
//   giáo: đứng ở mép tầm giáo mà chọc, không nhảy. Không Riptide vào creeper.
public class CompanionMeleeGoal extends Goal {
    private static final Identifier CRIT_BONUS_ID = Soulfellow.id("crit_bonus");
    private static final AttributeModifier CRIT_BONUS =
            new AttributeModifier(CRIT_BONUS_ID, 0.5, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    // Đang nhảy chờ rơi xuống để chém, quá số tick này thì đánh thường.
    private static final int MAX_CRIT_WAIT = 12;
    // A3h: chờ hết đà tối đa bấy nhiêu tick trước cú quét.
    private static final int MAX_SWEEP_WAIT = 5;

    private final SoulfellowEntity companion;
    private final double speedModifier;
    private int ticksUntilNextPathRecalculation;
    private int ticksUntilNextAttack;
    private LivingEntity lastTarget;

    private boolean critPending;
    private int sweepWaitTicks;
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

    // Better Combat: vũ khí có tầm cộng thêm (giáo dài, đại kiếm...) như người chơi cài mod đó.
    private double rangeBonus() {
        return com.tranquoc.soulfellow.compat.BetterCombatCompat.rangeBonus(companion.getMainHandItem());
    }

    // Khoảng cách từ mắt Companion tới hộp va chạm của mục tiêu (cách game đo tầm đánh).
    private double reachDistance(LivingEntity target) {
        return Math.sqrt(target.getBoundingBox().distanceToSqr(companion.getEyePosition()));
    }

    private boolean inReach(LivingEntity target) {
        return CompanionReach.isInRange(companion, range(), target.getBoundingBox(), rangeBonus());
    }

    // Vũ khí có tầm tối thiểu (giáo...) mà địch đứng sát quá.
    private boolean tooClose(LivingEntity target) {
        AttackRange range = range();
        double min = CompanionReach.min(range) - range.hitboxMargin();
        return min > 0.0 && reachDistance(target) < min;
    }

    // A3d: đang cầm giáo đánh creeper.
    private boolean pokingCreeper(LivingEntity target) {
        return target instanceof Creeper && (CompanionReach.isSpear(companion.getMainHandItem())
                || CreeperTactics.canPoke(companion, companion.getMainHandItem()));
    }

    // Lệnh Đứng yên, hoặc A5b4: đang cố thủ trong hộp (đánh qua cửa sổ, không rời chỗ).
    private boolean staying() {
        return companion.getCommand() == Command.STAY || companion.isFortified();
    }

    // A2: đang cầm cung còn tên và địch chưa áp sát thì để goal bắn cung lo.
    // A3d: creeper mà không một nhát được và có đồ bắn (tay hoặc túi): luôn để goal bắn, không lao vào.
    private boolean bowShouldHandle(LivingEntity target) {
        if (target instanceof Creeper creeper && CreeperTactics.prefersRanged(companion, creeper)) {
            return true;
        }
        double close = companion.getCombatClass() == com.tranquoc.soulfellow.entity.CombatClass.ARCHER ? 4.0 : 9.0;
        return companion.getWeaponSwitcher().rangedReady() && companion.distanceToSqr(target) >= close;
    }

    @Override
    public boolean canUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target) || bowShouldHandle(target)
                || CompanionSpellGoal.shouldCast(companion, target)) {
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
        if (!CompanionTargetRules.isValidTarget(companion, target) || bowShouldHandle(target)
                || CompanionSpellGoal.shouldCast(companion, target)) {
            return false;
        }
        if (staying()) {
            // Đứng yên: mục tiêu ra khỏi tầm tay (cộng chút dư) thì thôi.
            double max = CompanionReach.max(range()) + rangeBonus() + 1.0;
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

        // ----- A3e: creeper: thả diều -----
        if (target instanceof Creeper creeper && !staying() && !this.critPending && riptideCharge == 0) {
            tickCreeper(creeper, inReach, canSee);
            return;
        }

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
                && !(target instanceof Creeper)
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
            // A3h: quét lợi hơn chí mạng (nhiều quái quanh mục tiêu, nhất là kiếm có Quét lưỡi):
            // đứng lại cho hết đà rồi chém quét, không nhảy.
            boolean sweepPlan = prefersSweep(target);
            if (sweepPlan && movingToward(target) && this.sweepWaitTicks < MAX_SWEEP_WAIT) {
                companion.getNavigation().stop();
                this.sweepWaitTicks++;
                return;
            }
            this.sweepWaitTicks = 0;
            if (!sweepPlan && canStartCrit()) {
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
            CompanionFooting.strafe(companion, -0.8F, this.strafeSide * 0.3F);
            companion.lookAt(target, 30.0F, 30.0F);
            return;
        }
        backOffTicks = 0;

        if (staying()) {
            endStrafe();
            return;
        }

        // ----- Chờ hồi chiêu trong tầm tay: lùi/né ngang như người chơi -----
        if (inReach && this.ticksUntilNextAttack > 4) {
            strafe(target);
            return;
        }

        endStrafe();
        this.strafeTicks = 0;
        // Vũ khí tầm xa (giáo): chỉ áp tới mép tầm, không áp sát hẳn.
        if ((CompanionReach.min(range()) > 0.0 || pokingCreeper(target))
                && reachDistance(target) <= CompanionReach.max(range()) + rangeBonus()) {
            companion.getNavigation().stop();
            return;
        }
        moveTowards(target);
    }

    // ---------- A3e: đánh creeper kiểu thả diều ----------

    private void tickCreeper(Creeper creeper, boolean inReach, boolean canSee) {
        boolean poke = pokingCreeper(creeper);
        boolean ready = this.ticksUntilNextAttack <= 0 && !companion.getShieldControl().wantsToHoldAttack();

        // Đòn sẵn sàng và với tới: kiếm thì nhảy chém chí mạng, không nhảy được (hoặc giáo) thì chém thường.
        // Lực đẩy thêm nằm trong attack().
        if (ready && inReach && canSee) {
            endStrafe();
            if (canStartCrit()) {
                companion.getShieldControl().lowerForAttack();
                companion.getJumpControl().jump();
                this.critPending = true;
                this.critWaitTicks = 0;
            } else {
                attack(creeper, false);
            }
            return;
        }

        double dist = companion.distanceTo(creeper);
        double maxReach = CompanionReach.max(range()) + rangeBonus();

        // Đòn sẵn sàng: bước vào chém (giáo chỉ tới mép tầm).
        if (ready && !tooClose(creeper)) {
            endStrafe();
            if (poke && reachDistance(creeper) <= maxReach) {
                companion.getNavigation().stop();
            } else {
                moveTowards(creeper);
            }
            return;
        }

        // Đang hồi chiêu: đứng chờ ngoài tầm creeper bắt đầu rít.
        // Giáo: chờ ở mép tầm giáo, nó bước vào là chọc được ngay.
        boolean tooNear = dist < CreeperTactics.POKE_KEEP_DIST
                || (poke && reachDistance(creeper) < maxReach - 0.6)
                || tooClose(creeper);
        boolean tooFar = poke ? reachDistance(creeper) > maxReach : dist > CreeperTactics.POKE_KEEP_DIST + 1.5;
        if (tooNear) {
            backOffFrom(creeper);
        } else if (tooFar) {
            endStrafe();
            moveTowards(creeper);
        } else {
            endStrafe();
            companion.getNavigation().stop();
        }
    }

    // Lùi nhanh, mặt vẫn nhìn địch; vướng tường thì né ngang mạnh để trượt dọc tường.
    private void backOffFrom(LivingEntity target) {
        companion.getNavigation().stop();
        if (companion.horizontalCollision && companion.getRandom().nextInt(10) == 0) {
            this.strafeSide = -this.strafeSide;
        }
        float side = companion.horizontalCollision ? this.strafeSide : this.strafeSide * 0.3F;
        this.strafing = true;
        CompanionFooting.strafe(companion, -1.0F, side);
        companion.lookAt(target, 30.0F, 30.0F);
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

    // A3d: lùi/né thì xoay cả thân về phía địch (MoveControl.strafe không tự xoay thân).
    private void strafe(LivingEntity target) {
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
        CompanionFooting.strafe(companion, CombatStyle.strafeBackward(companion), this.strafeSide);
        companion.lookAt(target, 30.0F, 30.0F);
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
        // A3e: đánh creeper: giáo không nhảy (nhảy làm hụt mép tầm), kiếm/rìu luôn nhảy chém chí mạng.
        if (companion.getTarget() instanceof Creeper creeper) {
            return !pokingCreeper(creeper);
        }
        return companion.getRandom().nextFloat() < CombatStyle.critJumpChance(companion);
    }

    private void attack(LivingEntity target, boolean critical) {
        companion.getShieldControl().lowerForAttack();
        this.critPending = false;
        this.ticksUntilNextAttack = attackIntervalTicks();
        ServerLevel level = getServerLevel(companion);
        companion.swingForAttack(InteractionHand.MAIN_HAND);

        // Better Combat: đòn tiếp theo trong chuỗi; ngừng đánh lâu (3 lần hồi chiêu) thì chuỗi bắt đầu lại.
        com.tranquoc.soulfellow.compat.BetterCombatCompat.Attack combo = null;
        if (com.tranquoc.soulfellow.compat.BetterCombatCompat.isWeapon(companion.getMainHandItem())) {
            long now = level.getGameTime();
            if (now - lastComboTick > com.tranquoc.soulfellow.compat.BetterCombatCompat.COMBO_RESET_RATE * attackIntervalTicks()) {
                comboCount = 0;
            }
            combo = com.tranquoc.soulfellow.compat.BetterCombatCompat.attack(companion.getMainHandItem(), comboCount);
            comboCount++;
            lastComboTick = now;
        }
        if (combo != null && !critical) {
            betterCombatAttack(level, target, combo);
            return;
        }

        if (!critical) {
            // Như Player.attack (đòn luôn nạp đầy vì goal chờ hồi chiêu):
            // - đang lao nhanh: cú vừa chạy vừa chém, thêm lực đẩy, không quét;
            // - đứng yên/đi chậm trên mặt đất, cầm kiếm: chém quét;
            // - còn lại: chém thường.
            // "Đang lao tới" thay cho isSprinting của người chơi: đang di chuyển về phía mục tiêu.
            Vec3 motion = companion.getDeltaMovement().multiply(1.0, 0.0, 1.0);
            boolean sprintHit = movingToward(target);
            // Điều kiện tốc độ của Player.isSweepAttack: chậm hơn 2.5 lần tốc độ của mình.
            double maxSweepSpeed = companion.getSpeed() * 2.5;
            boolean slowEnough = motion.lengthSqr() < Mth.square(maxSweepSpeed);
            boolean sweep = !sprintHit && slowEnough && companion.onGround()
                    && companion.getMainHandItem().is(ItemTags.SWORDS);
            if (companion.doHurtTarget(level, target)) {
                if (sprintHit) {
                    playAttackSound(level, SoundEvents.PLAYER_ATTACK_KNOCKBACK);
                    CreeperTactics.sprintKnockback(companion, target);
                }
                if (sweep) {
                    sweepAttack(level, target);
                } else if (!sprintHit) {
                    playAttackSound(level, SoundEvents.PLAYER_ATTACK_STRONG);
                }
            } else {
                playAttackSound(level, SoundEvents.PLAYER_ATTACK_NODAMAGE);
            }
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
        // Như người chơi: chém chí mạng (đang rơi) thì không có lực đẩy của cú vừa chạy vừa chém.
        if (hit) {
            level.playSound(null, companion.getX(), companion.getY(), companion.getZ(),
                    SoundEvents.PLAYER_ATTACK_CRIT, companion.getSoundSource(), 1.0F, 1.0F);
            level.sendParticles(ParticleTypes.CRIT,
                    target.getX(), target.getY(0.5), target.getZ(),
                    12, target.getBbWidth() * 0.3, target.getBbHeight() * 0.25, target.getBbWidth() * 0.3, 0.3);
        }
    }

    // ---------- Better Combat ----------

    private static final Identifier COMBO_ID = Soulfellow.id("better_combat_combo");
    private int comboCount;
    private long lastComboTick;

    // Như Better Combat xử lý đòn của người chơi: một nhát trúng mọi kẻ địch trong vùng chém (theo góc chém và kiểu
    // vùng: hộp phía trước / mặt phẳng dọc / mặt phẳng ngang), sát thương nhân hệ số của đòn trong chuỗi, trúng nhiều
    // con thì yếu bớt (quét kiểu mới: tối đa -50% khi trúng 5 con, Quét lưỡi bù lại). Không chém quét kiểu cũ.
    private void betterCombatAttack(ServerLevel level, LivingEntity target, com.tranquoc.soulfellow.compat.BetterCombatCompat.Attack combo) {
        double reach = CompanionReach.max(range()) + rangeBonus();
        Vec3 origin = companion.getEyePosition().subtract(0.0, companion.getBbHeight() * 0.15, 0.0);
        Vec3 facing = target.getBoundingBox().getCenter().subtract(origin).normalize();
        Vec3 flat = new Vec3(facing.x, 0.0, facing.z);
        flat = flat.lengthSqr() > 1.0E-6 ? flat.normalize() : new Vec3(0.0, 0.0, 1.0);
        Player owner = companion.getOwnerPlayer();
        java.util.List<LivingEntity> victims = new java.util.ArrayList<>();
        victims.add(target);
        for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, companion.getBoundingBox().inflate(reach + 1.0))) {
            if (e == target || e == companion || !e.isAlive() || companion.isAlliedTo(e) || RangedCombat.isFriendly(companion, e)
                    || (e instanceof ArmorStand stand && stand.isMarker())) {
                continue;
            }
            boolean hostile = e instanceof Enemy
                    || e instanceof Mob mob && (mob.getTarget() == companion || owner != null && mob.getTarget() == owner);
            if (!hostile || Math.sqrt(e.getBoundingBox().distanceToSqr(origin)) > reach) {
                continue;
            }
            Vec3 to = e.getBoundingBox().getCenter().subtract(origin);
            if (combo.angle() > 0.0 && combo.angle() < 360.0) {
                double cos = to.normalize().dot(facing);
                if (Math.toDegrees(Math.acos(Math.clamp(cos, -1.0, 1.0))) > combo.angle() / 2.0) {
                    continue;
                }
            }
            double lateral = Math.abs(to.x * -flat.z + to.z * flat.x) - e.getBbWidth() / 2.0;
            double vertical = Math.abs(to.y - facing.y * to.length()) - e.getBbHeight() / 2.0;
            boolean inside = switch (combo.hitbox()) {
                case "HORIZONTAL_PLANE" -> vertical <= reach / 6.0;
                case "VERTICAL_PLANE" -> lateral <= reach / 6.0;
                default -> lateral <= reach / 4.0 && vertical <= reach / 4.0;
            };
            if (inside && companion.hasLineOfSight(e)) {
                victims.add(e);
            }
        }
        double multiplier = combo.damageMultiplier() - 1.0;
        if (victims.size() > 1) {
            int extra = Math.min(com.tranquoc.soulfellow.compat.BetterCombatCompat.SWEEP_TARGETS, victims.size() - 1);
            double penalty = com.tranquoc.soulfellow.compat.BetterCombatCompat.SWEEP_PENALTY;
            multiplier += -penalty / com.tranquoc.soulfellow.compat.BetterCombatCompat.SWEEP_TARGETS * extra
                    + penalty * companion.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO);
            playAttackSound(level, SoundEvents.PLAYER_ATTACK_SWEEP);
        }
        AttributeInstance damage = companion.getAttribute(Attributes.ATTACK_DAMAGE);
        boolean modified = damage != null && multiplier != 0.0;
        if (modified) {
            damage.addTransientModifier(new AttributeModifier(COMBO_ID, multiplier, AttributeModifier.Operation.ADD_MULTIPLIED_BASE));
        }
        boolean sprintHit = movingToward(target);
        boolean any = false;
        try {
            for (LivingEntity victim : victims) {
                if (companion.doHurtTarget(level, victim)) {
                    any = true;
                    if (victim == target && sprintHit) {
                        playAttackSound(level, SoundEvents.PLAYER_ATTACK_KNOCKBACK);
                        CreeperTactics.sprintKnockback(companion, target);
                    }
                }
            }
        } finally {
            if (modified) {
                damage.removeModifier(COMBO_ID);
            }
        }
        if (!any) {
            playAttackSound(level, SoundEvents.PLAYER_ATTACK_NODAMAGE);
        } else if (victims.size() == 1 && !sprintHit) {
            playAttackSound(level, SoundEvents.PLAYER_ATTACK_STRONG);
        }
    }

    // "Đang lao tới" thay cho isSprinting của người chơi: đang di chuyển về phía mục tiêu.
    private boolean movingToward(LivingEntity target) {
        Vec3 toTarget = new Vec3(target.getX() - companion.getX(), 0.0, target.getZ() - companion.getZ());
        Vec3 motion = companion.getDeltaMovement().multiply(1.0, 0.0, 1.0);
        return toTarget.lengthSqr() > 1.0E-4 && motion.dot(toTarget.normalize()) > 0.05;
    }

    // A3h: chém quét có lợi hơn nhảy chém chí mạng không (cầm kiếm, có quái quanh mục tiêu).
    // Chí mạng thêm 0.5 × sát thương gốc cho một con; quét thêm (1 + Quét lưỡi × gốc) cho mỗi con quanh đó.
    // Kiếm thường (quét 1 sát thương) cần nhiều quái; kiếm Quét lưỡi chỉ cần 1 con là quét lợi hơn.
    // Creeper vẫn nhảy chém rồi lùi (A3e).
    private boolean prefersSweep(LivingEntity target) {
        if (target instanceof Creeper || !companion.getMainHandItem().is(ItemTags.SWORDS)) {
            return false;
        }
        float base = (float) companion.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float sweepDamage = 1.0F + (float) companion.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO) * base;
        Player owner = companion.getOwnerPlayer();
        int others = companion.level().getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(1.0, 0.25, 1.0),
                e -> e != target && e != companion && e.isAlive()
                        && companion.distanceToSqr(e) < 9.0
                        && !RangedCombat.isFriendly(companion, e)
                        && (e instanceof Enemy
                            || (e instanceof Mob mob && (mob.getTarget() == companion || (owner != null && mob.getTarget() == owner)))))
                .size();
        return others > 0 && others * sweepDamage > 0.5F * base;
    }

    private void playAttackSound(ServerLevel level, SoundEvent sound) {
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), sound, companion.getSoundSource(), 1.0F, 1.0F);
    }

    // Chép theo Player.doSweepAttack (26.3): quét quanh mục tiêu 1 block ngang, 0.25 dọc, trong 3 block quanh mình.
    // Sát thương quét = 1 + SWEEPING_DAMAGE_RATIO (phù phép Quét lưỡi) × sát thương gốc, cộng phù phép theo từng con.
    // Thêm: không quét trúng người phe mình (chủ, người chơi, Companion khác, thú nuôi, dân làng).
    private void sweepAttack(ServerLevel level, LivingEntity target) {
        playAttackSound(level, SoundEvents.PLAYER_ATTACK_SWEEP);
        ItemStack weapon = companion.getMainHandItem();
        DamageSource source = weapon.getDamageSource(companion);
        float baseDamage = (float) companion.getAttributeValue(Attributes.ATTACK_DAMAGE);
        float sweepDamage = 1.0F + (float) companion.getAttributeValue(Attributes.SWEEPING_DAMAGE_RATIO) * baseDamage;
        float yaw = companion.getYRot() * Mth.DEG_TO_RAD;

        for (LivingEntity nearby : level.getEntitiesOfClass(LivingEntity.class, target.getBoundingBox().inflate(1.0, 0.25, 1.0))) {
            if (nearby != companion
                    && nearby != target
                    && !companion.isAlliedTo(nearby)
                    && !(nearby instanceof ArmorStand armorStand && armorStand.isMarker())
                    && !RangedCombat.isFriendly(companion, nearby)
                    && companion.distanceToSqr(nearby) < 9.0) {
                float damage = EnchantmentHelper.modifyDamage(level, weapon, nearby, source, sweepDamage);
                if (nearby.hurtServer(level, source, damage)) {
                    nearby.knockback(0.4F, Mth.sin(yaw), -Mth.cos(yaw), source, damage);
                    EnchantmentHelper.doPostAttackEffects(level, nearby, source);
                }
            }
        }

        double dx = -Mth.sin(yaw);
        double dz = Mth.cos(yaw);
        level.sendParticles(ParticleTypes.SWEEP_ATTACK, companion.getX() + dx, companion.getY(0.5), companion.getZ() + dz,
                0, dx, 0.0, dz, 0.0);
    }

    private int reactionDelay() {
        return CombatStyle.reactionTicks(companion) + companion.getRandom().nextInt(3);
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
