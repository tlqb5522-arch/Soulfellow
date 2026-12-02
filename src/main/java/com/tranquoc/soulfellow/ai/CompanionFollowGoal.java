package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.personality.Trait;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;

// Đi theo chủ như một người chơi khác, KHÔNG teleport.
// A3j:
// - Chủ đang đi: đi song song bên cạnh / hơi phía sau (mỗi Companion có một bên quen), chủ chạy nhanh thì chạy theo.
// - Chủ đứng yên: đi loanh quanh gần đó, lúc lại gần lúc ra xa, có lúc đứng nhìn ngó
//   (tầm đi loanh quanh và độ năng động theo tính cách).
// - Không đứng sát tới mức đẩy chủ (hai thực thể đẩy nhau): luôn cách ít nhất 1.5 block, sát quá thì tránh ra.
// - Chủ ở xa hơn 12 block: chạy nhanh thẳng về phía chủ.
// Chỉ giữ cờ MOVE: lúc đứng chơi thì LookAtPlayerGoal / RandomLookAroundGoal lo việc nhìn ngó.
public class CompanionFollowGoal extends Goal {
    private static final double MIN_GAP = 1.5;
    private static final double TOO_CLOSE = 1.2;
    private static final double FAR = 12.0;
    private static final double SPRINT_FACTOR = 1.4;
    private static final double STROLL_FACTOR = 0.7;
    private static final int MOVING_RECALC_TICKS = 10;
    // Đi loanh quanh mà quá chừng này tick chưa tới nơi (kẹt, vướng chủ...): bỏ, chọn chỗ khác.
    private static final int ROAM_TIMEOUT_TICKS = 60;

    private final SoulfellowEntity mob;
    private final double speed;
    private Player owner;
    private Vec3 lastOwnerPos;
    private int recalcTicks;
    private int idleTicks;
    private float sideSign;
    private int navTicks;

    // startDistance / stopDistance giữ lại để không phải sửa SoulfellowEntity; khoảng cách giờ tính tự nhiên.
    public CompanionFollowGoal(SoulfellowEntity mob, double speed, float startDistance, float stopDistance) {
        this.mob = mob;
        this.speed = speed;
        this.sideSign = mob.getRandom().nextBoolean() ? 1.0F : -1.0F;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (mob.getCommand() != Command.FOLLOW || mob.isFortified()) { // A5b4: cố thủ thì không đi theo
            return false;
        }
        Player found = mob.getOwnerPlayer();
        if (found == null || found.isSpectator()) {
            return false;
        }
        this.owner = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return mob.getCommand() == Command.FOLLOW && !mob.isFortified() && owner != null && owner.isAlive()
                && !owner.isSpectator() && owner.level() == mob.level();
    }

    @Override
    public void start() {
        this.recalcTicks = 0;
        this.idleTicks = 0;
        this.lastOwnerPos = owner.position();
    }

    @Override
    public void stop() {
        this.owner = null;
        mob.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Vec3 ownerPos = owner.position();
        Vec3 ownerMotion = ownerPos.subtract(lastOwnerPos);
        lastOwnerPos = ownerPos;
        double dist = mob.distanceTo(owner);

        // Sát quá thì đẩy nhau: tránh ra.
        if (dist < TOO_CLOSE) {
            stepAwayFromOwner();
            return;
        }

        // Xa quá: chạy nhanh thẳng về phía chủ.
        if (dist > FAR) {
            if (--recalcTicks <= 0) {
                recalcTicks = this.adjustedTickDelay(MOVING_RECALC_TICKS);
                mob.getNavigation().moveTo(owner, speed * SPRINT_FACTOR);
            }
            idleTicks = 0;
            return;
        }

        // Chủ đang đi (khoảng 0.05 block/tick trở lên): đi song song bên cạnh / hơi phía sau.
        if (ownerMotion.horizontalDistanceSqr() > 0.0025) {
            if (--recalcTicks <= 0) {
                recalcTicks = this.adjustedTickDelay(MOVING_RECALC_TICKS);
                walkAlongside(ownerPos, ownerMotion, dist);
            }
            idleTicks = 0;
            return;
        }

        // Chủ đứng yên: đi loanh quanh.
        if (!mob.getNavigation().isDone()) {
            if (++navTicks < ROAM_TIMEOUT_TICKS) {
                return;
            }
            mob.getNavigation().stop(); // đi mãi không tới (thường là đường cũ dẫn vào chỗ chủ đứng)
            idleTicks = 0;
        }
        navTicks = 0;
        if (--idleTicks > 0) {
            return;
        }
        idleTicks = roamIntervalTicks();
        roamAround(ownerPos, dist);
    }

    // ---------- Đi cùng khi chủ đang di chuyển ----------

    private void walkAlongside(Vec3 ownerPos, Vec3 ownerMotion, double dist) {
        if (mob.getRandom().nextFloat() < 0.03F) {
            sideSign = -sideSign; // thỉnh thoảng đổi bên
        }
        Vec3 forward = ownerMotion.multiply(1.0, 0.0, 1.0).normalize();
        Vec3 side = new Vec3(-forward.z, 0.0, forward.x).scale(sideSign);
        double back = 1.0 + mob.getRandom().nextDouble() * 1.5;
        double lateral = 1.3 + mob.getRandom().nextDouble() * 1.0;
        Vec3 wanted = ownerPos.add(forward.scale(-back)).add(side.scale(lateral));

        double moveSpeed = owner.isSprinting() || dist > 8.0 ? speed * SPRINT_FACTOR : speed;
        BlockPos spot = standableNear(wanted);
        if (spot == null || !mob.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, moveSpeed)) {
            mob.getNavigation().moveTo(owner, moveSpeed);
        }
    }

    // ---------- Đi loanh quanh khi chủ đứng yên ----------

    private void roamAround(Vec3 ownerPos, double dist) {
        double radius = roamRadius();
        // Có lúc chỉ đứng yên nhìn ngó (trừ khi đang ở ngoài tầm quen).
        if (dist <= radius + 1.0 && mob.getRandom().nextFloat() < standStillChance()) {
            return;
        }
        for (int attempt = 0; attempt < 6; attempt++) {
            double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
            double r = MIN_GAP + mob.getRandom().nextDouble() * (radius - MIN_GAP);
            Vec3 wanted = ownerPos.add(Mth.cos((float) angle) * r, 0.0, Mth.sin((float) angle) * r);
            BlockPos spot = standableNear(wanted);
            if (spot == null) {
                continue;
            }
            if (mob.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, speed * STROLL_FACTOR)) {
                navTicks = 0;
                return;
            }
        }
        idleTicks = 20; // thử lại sớm
    }


    private void stepAwayFromOwner() {
        Vec3 away = mob.position().subtract(owner.position()).multiply(1.0, 0.0, 1.0);
        if (away.lengthSqr() < 1.0E-4) {
            double angle = mob.getRandom().nextDouble() * Math.PI * 2.0;
            away = new Vec3(Math.cos(angle), 0.0, Math.sin(angle));
        }
        Vec3 wanted = owner.position().add(away.normalize().scale(MIN_GAP + 0.8));
        BlockPos spot = standableNear(wanted);
        if (spot != null) {
            mob.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, speed);
        }
    }

    // Ô đứng được gần điểm muốn tới (dò lên xuống 2 block): có nền, không nguy hiểm, không phải nước, không có bẫy.
    private BlockPos standableNear(Vec3 wanted) {
        BlockPos base = BlockPos.containing(wanted);
        int[] offsets = {0, 1, -1, 2, -2};
        for (int dy : offsets) {
            BlockPos pos = base.above(dy);
            PathType type = WalkNodeEvaluator.getPathTypeStatic(mob, pos);
            if (type != PathType.OPEN && type != PathType.WATER && mob.getPathfindingMalus(type) == 0.0F
                    && !TrapAwareness.isTrap(mob.level(), pos)) { // A6b: không chọn chỗ đứng trên bẫy
                return pos;
            }
        }
        return null;
    }

    // ---------- Theo tính cách ----------

    // Tầm đi loanh quanh quanh chủ (block). Nhát gan đứng gần, Dũng cảm / Tinh mắt đi xa hơn.
    // A7b: Bảo vệ đứng sát chủ hơn, Độc lập đi xa hơn; mọi số nhân theo mức.
    private double roamRadius() {
        double radius = 4.0;
        float far = Math.max(mob.strength(Trait.BRAVE), mob.strength(Trait.SHARP_EYED));
        if (far > 0.0F) radius += far * 2.0;
        float near = mob.strength(Trait.COWARDLY);
        if (near > 0.0F) radius -= near * 1.5;
        radius += 2.0 * mob.strength(Trait.INDEPENDENT) - 1.5 * mob.strength(Trait.PROTECTIVE);
        return Math.max(1.5, radius);
    }

    // Bao lâu đổi chỗ một lần (tick). Lười ít đi lại, Siêng năng hay đi lại.
    private int roamIntervalTicks() {
        float lazy = mob.strength(Trait.LAZY);
        float diligent = mob.strength(Trait.DILIGENT);
        int base = 50;
        int spread = 50;
        if (lazy > 0.0F) {
            base = Math.round(50 + 50 * lazy);
            spread = Math.round(50 + 30 * lazy);
        } else if (diligent > 0.0F) {
            base = Math.max(15, Math.round(50 - 20 * diligent));
            spread = Math.max(15, Math.round(50 - 20 * diligent));
        }
        return base + mob.getRandom().nextInt(spread);
    }

    private float standStillChance() {
        return Math.min(0.6F, 0.15F + 0.25F * mob.strength(Trait.LAZY));
    }
}
