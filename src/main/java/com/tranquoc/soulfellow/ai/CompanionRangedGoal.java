package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TridentItem;

// A2: bắn cung và nỏ như người chơi. Dựa trên RangedBowAttackGoal / RangedCrossbowAttackGoal của game, thêm:
// - cung: kéo căng 20 tick rồi mới thả (lực đầy, tên chí mạng),
// - nỏ: nạp (Quick Charge nạp nhanh hơn), giữ nỏ đã nạp, bắn khi có đường; hết trận vẫn giữ nỏ đã nạp,
// - đinh ba Loyalty: giữ 10 tick rồi ném, chờ bay về rồi ném tiếp,
// - giữ khoảng cách theo tính cách, lùi khi địch áp sát, né ngang khi đứng bắn,
// - không thả tên khi đường bắn vướng chủ/người chơi/Companion/thú nuôi/dân làng; né sang để tìm góc,
// - lệnh STAY: đứng tại chỗ bắn.
// - A3i: né/lùi không bước ra mép vực, vào lava, lửa (CompanionFooting).
// - A3d: né/lùi thì xoay cả thân về phía địch (thân không quay lưng mà vẫn bắn).
// - A3d: bắn creeper ở mọi khoảng cách, giữ ngoài tầm theo dõi (10 block, tích điện 13).
public class CompanionRangedGoal extends Goal {
    private static final int FULL_DRAW_TICKS = 20;

    private final SoulfellowEntity companion;
    private final double speedModifier;
    private int seeTime;
    private int shotCooldown;
    private int strafeTicks;
    private float strafeSide = 0.5F;
    private boolean strafing;

    public CompanionRangedGoal(SoulfellowEntity companion, double speedModifier) {
        this.companion = companion;
        this.speedModifier = speedModifier;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    // Lệnh Đứng yên, hoặc A5b4: đang cố thủ trong hộp (đánh qua cửa sổ, không rời chỗ).
    private boolean staying() {
        return companion.getCommand() == Command.STAY || companion.isFortified();
    }

    @Override
    public boolean canUse() {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target) || !companion.getWeaponSwitcher().rangedReady()) {
            return false;
        }
        boolean creeper = target instanceof Creeper c && !CreeperTactics.canOneShot(companion, c);
        double close = companion.getCombatClass() == com.tranquoc.soulfellow.entity.CombatClass.ARCHER ? 4.0 : 9.0;
        if (!creeper && companion.distanceToSqr(target) < close) {
            return false; // sát quá thì để cận chiến lo
        }
        return !staying() || companion.getSensing().hasLineOfSight(target);
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        companion.setAggressive(true);
        this.seeTime = 0;
        this.shotCooldown = CombatStyle.reactionTicks(companion);
    }

    @Override
    public void stop() {
        companion.setAggressive(false);
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        endStrafe();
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
        boolean canSee = companion.getSensing().hasLineOfSight(target);
        if (canSee != (seeTime > 0)) {
            seeTime = 0;
        }
        seeTime += canSee ? 1 : -1;

        boolean clear = canSee && RangedCombat.isLineOfFireClear(companion, target);
        double dist = companion.distanceTo(target);
        companion.getLookControl().setLookAt(target, 30.0F, 30.0F);

        if (!staying()) {
            move(target, dist, canSee, clear);
        }

        if (shotCooldown > 0) {
            shotCooldown--;
        }

        ItemStack weapon = companion.getMainHandItem();
        if (RangedCombat.isCrossbow(weapon)) {
            tickCrossbow(target, canSee, clear);
            return;
        }
        if (RangedCombat.isTrident(weapon)) {
            tickTrident(target, canSee, clear);
            return;
        }
        if (!RangedCombat.isBow(weapon)) {
            return; // tay trống: đinh ba đang bay về, chỉ giữ khoảng cách
        }

        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            if (!canSee && seeTime < -60) {
                companion.stopUsingItem();
                return;
            }
            int pull = companion.getTicksUsingItem();
            if (pull >= FULL_DRAW_TICKS && clear) {
                companion.stopUsingItem();
                RangedCombat.shootBow(companion, target, BowItem.getPowerForTime(pull));
                shotCooldown = CombatStyle.bowShotCooldown(companion);
            }
        } else if (!companion.isUsingItem() && shotCooldown <= 0 && seeTime > -60) {
            companion.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    private void tickCrossbow(LivingEntity target, boolean canSee, boolean clear) {
        ItemStack crossbow = companion.getMainHandItem();
        boolean loading = companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND;
        if (CrossbowItem.isCharged(crossbow)) {
            if (loading) {
                companion.releaseUsingItem(); // nạp xong: thả tay, nỏ giữ trạng thái đã nạp
                return;
            }
            if (shotCooldown <= 0 && canSee && clear) {
                RangedCombat.shootCrossbow(companion, target);
                shotCooldown = CombatStyle.bowShotCooldown(companion);
            }
        } else if (!loading && !companion.isUsingItem() && RangedCombat.hasAmmo(companion, crossbow)) {
            // Game tự nạp tên khi giữ đủ thời gian (onUseTick của nỏ).
            companion.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    // Đinh ba Loyalty: giữ 10 tick (như người chơi) rồi ném; bay về thì ném tiếp.
    private void tickTrident(LivingEntity target, boolean canSee, boolean clear) {
        boolean charging = companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND;
        if (companion.hasThrownTrident()) {
            return;
        }
        if (charging) {
            if (companion.getTicksUsingItem() >= TridentItem.THROW_THRESHOLD_TIME && canSee && clear) {
                companion.stopUsingItem();
                if (RangedCombat.throwTrident(companion, target)) {
                    shotCooldown = CombatStyle.bowShotCooldown(companion);
                }
            }
        } else if (!companion.isUsingItem() && shotCooldown <= 0 && canSee) {
            companion.startUsingItem(InteractionHand.MAIN_HAND);
        }
    }

    private void move(LivingEntity target, double dist, boolean canSee, boolean clear) {
        double min = CombatStyle.bowMinRange(companion);
        double max = CombatStyle.bowMaxRange(companion);
        if (target instanceof Creeper creeper) {
            min = Math.max(min, CreeperTactics.minShootRange(companion, creeper));
            max = Math.max(max, min + 3.0);
        }

        if (!canSee || dist > max) {
            endStrafe();
            companion.getNavigation().moveTo(target, speedModifier);
            return;
        }
        companion.getNavigation().stop();

        if (strafeTicks <= 0) {
            strafeTicks = 20 + companion.getRandom().nextInt(20);
            if (companion.getRandom().nextFloat() < 0.4F) {
                strafeSide = -strafeSide;
            }
        }
        strafeTicks--;

        float forward = 0.0F;
        if (dist < min) {
            forward = -0.5F; // lùi giữ khoảng cách
        } else if (dist > max * 0.85) {
            forward = 0.3F;
        }
        // Đường bắn vướng người phe mình: né ngang mạnh hơn để tìm góc.
        float side = clear ? strafeSide * 0.4F : strafeSide;
        strafing = true;
        CompanionFooting.strafe(companion, forward, side);
        // A3d: như cung thủ của game: khi né/lùi phải xoay cả thân về phía địch.
        // Không thì thân vẫn quay theo hướng chạy trước đó (ví dụ vừa chạy khỏi creeper) mà vẫn bắn.
        companion.lookAt(target, 30.0F, 30.0F);
    }

    // MoveControl không tự xóa lực ngang sau khi né (xem A1b).
    private void endStrafe() {
        if (strafing) {
            strafing = false;
            companion.xxa = 0.0F;
            companion.zza = 0.0F;
        }
    }
}
