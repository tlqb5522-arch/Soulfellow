package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

// A3a: tránh creeper (dựa trên AvoidEntityGoal của game).
// - Creeper đang rít (hoặc bị châm lửa) trong tầm nổ + dư: chạy thoát, chạy nhanh khi còn gần.
// - Creeper chưa rít mà đứng quá sát: lùi ra.
// Ưu tiên cao nhất trong các goal di chuyển, kể cả khi đang STAY: an toàn trên hết.
// A3b:
// - Tìm chỗ chạy bằng nhiều lần thử, lấy chỗ xa creeper nhất mà đi tới được
//   (phòng kín, hang tròn: chạy sát vách bên kia thay vì quanh quẩn).
// - Creeper đuổi theo: cứ 10 tick tính lại đường.
// - Không kịp chạy (sắp nổ, ở trong tầm nổ) hoặc hết đường chạy mà có khiên:
//   đứng lại, quay mặt về phía creeper rồi mới giơ khiên. Đang chạy thì không giơ khiên.
// - Hết đường chạy và không có khiên: nhường cho cận chiến (đánh hất lùi hoặc giết creeper).
// A3c:
// - Chạy thoát rồi thì đứng chờ ở chỗ an toàn, nhìn creeper, chưa quay về chủ
//   cho tới khi creeper nổ, chết, xẹp hẳn (thêm 1 giây cho chắc) hoặc ở xa ngoài tầm theo dõi.
// - Đang chờ mà creeper lại gần vào tầm nguy hiểm: chạy tiếp (hoặc gồng khiên).
// A3d (xem CreeperTactics):
// - Một nhát chết được và creeper trong tầm tay (chưa sắp nổ): không chạy, để cận chiến chém.
// A3f: tính cách chỉ đổi độ liều (tầm nguy hiểm, tầm chờ, lúc nào còn dám chém, chờ bao lâu), xem CombatStyle.
// A3e:
// - Creeper vừa mới rít (dưới 45%, đủ thời gian cho một cú nhảy chém chí mạng) mà đòn chém của mình đã sẵn sàng và đang trong tầm: chém xong (kèm lực đẩy) rồi mới chạy.
// - Có đồ bắn: không đứng chờ suông mà nhắm creeper, để goal bắn hạ nó từ ngoài tầm theo dõi.
public class CompanionAvoidCreeperGoal extends Goal {
    private static final double TOO_CLOSE = 2.5;
    private static final double WALK_SPEED = 1.0;
    private static final double SPRINT_SPEED = 1.4;
    private static final int ESCAPE_SAMPLES = 12;
    private static final int REPLAN_TICKS = 10;
    private static final int RETRY_TICKS = 10;
    // Chỗ chạy tới phải xa creeper hơn chỗ đang đứng ít nhất 1.5 block.
    private static final double MIN_GAIN = 1.5;

    private enum Mode { FLEE, BRACE, WAIT }

    private final SoulfellowEntity companion;
    private Creeper toAvoid;
    private Path path;
    private Mode mode = Mode.FLEE;
    private int replanIn;
    private int retryAt;
    private int calmTicks;

    public CompanionAvoidCreeperGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    // Bán kính nổ của game: 3, creeper tích điện gấp đôi.
    public static double blastRadius(Creeper creeper) {
        return creeper.isPowered() ? 6.0 : 3.0;
    }

    // Tầm nguy hiểm: bán kính nổ + khoảng dư theo tính cách (A3f: Dũng cảm 2, thường 3, Nhát gan 4.5).
    public static double dangerRadius(SoulfellowEntity companion, Creeper creeper) {
        return blastRadius(creeper) + CombatStyle.creeperSafetyMargin(companion.getTraits());
    }

    public static boolean isArmed(Creeper creeper) {
        return creeper.isAlive() && (creeper.getSwellDir() > 0 || creeper.isIgnited());
    }

    // Tầm theo dõi: ngoài tầm nguy hiểm thêm một khoảng theo tính cách; trong vùng này chưa quay về chủ.
    public static double watchRadius(SoulfellowEntity companion, Creeper creeper) {
        return dangerRadius(companion, creeper) + CombatStyle.creeperWatchExtra(companion.getTraits());
    }

    // Còn rít, hoặc vừa ngừng rít nhưng chưa xẹp hẳn (có thể rít lại rất nhanh).
    private static boolean isLingering(Creeper creeper) {
        return isArmed(creeper) || (creeper.isAlive() && creeper.getSwelling(1.0F) > 0.0F);
    }

    @Override
    public boolean canUse() {
        // A5b3: đang trong hộp kín thì không thấy creeper bên ngoài (nó cũng không thấy mình nên không rít được).
        if (companion.isSheltered()) {
            return false;
        }
        toAvoid = findThreat();
        if (toAvoid == null) {
            // Đã ở ngoài tầm nguy hiểm nhưng creeper còn rít gần đó: đứng chờ, chưa quay về chủ.
            toAvoid = findLingering();
            if (toAvoid == null || engageAtRange(toAvoid)) {
                return false;
            }
            mode = Mode.WAIT;
            return true;
        }
        if (yieldsToOneShot(toAvoid) || yieldsToStrike(toAvoid)) {
            return false;
        }
        if (mustBrace(toAvoid)) {
            mode = Mode.BRACE;
            return true;
        }
        if (companion.tickCount >= retryAt) {
            path = findEscape(toAvoid);
            if (path != null) {
                mode = Mode.FLEE;
                return true;
            }
            retryAt = companion.tickCount + RETRY_TICKS;
        }
        // Hết đường chạy: có khiên và creeper đã rít thì đứng gồng đỡ.
        if (isArmed(toAvoid) && companion.getShieldControl().canBlock()) {
            mode = Mode.BRACE;
            return true;
        }
        return false; // không khiên: để cận chiến lo
    }

    private Creeper findThreat() {
        List<Creeper> creepers = companion.level().getEntitiesOfClass(Creeper.class,
                companion.getBoundingBox().inflate(12.0), Creeper::isAlive);
        Creeper nearest = null;
        double best = Double.MAX_VALUE;
        for (Creeper creeper : creepers) {
            double dist = companion.distanceTo(creeper);
            if (isThreat(creeper, dist) && dist < best) {
                best = dist;
                nearest = creeper;
            }
        }
        return nearest;
    }

    private Creeper findLingering() {
        List<Creeper> creepers = companion.level().getEntitiesOfClass(Creeper.class,
                companion.getBoundingBox().inflate(16.0), CompanionAvoidCreeperGoal::isLingering);
        Creeper nearest = null;
        double best = Double.MAX_VALUE;
        for (Creeper creeper : creepers) {
            double dist = companion.distanceTo(creeper);
            if (dist < watchRadius(companion, creeper) && dist < best) {
                best = dist;
                nearest = creeper;
            }
        }
        return nearest;
    }

    // A3d: một nhát chết được và đã (gần) trong tầm tay: chém luôn còn hơn chạy.
    private boolean yieldsToOneShot(Creeper creeper) {
        if (!CreeperTactics.canOneShot(companion, creeper)) {
            return false;
        }
        float swelling = creeper.getSwelling(1.0F);
        if (swelling >= 0.9F) {
            return false; // sắp nổ: chém không kịp
        }
        double margin = swelling < 0.6F ? 1.0 : 0.0; // còn sớm thì cho bước thêm 1 block để chém
        return CompanionReach.isInRange(companion, companion.getAttackRangeWith(companion.getMainHandItem()),
                creeper.getBoundingBox(), margin);
    }

    // A3e: đòn chém đã sẵn sàng trong tầm và creeper mới bắt đầu rít: cho chém một nhát rồi chạy.
    private boolean yieldsToStrike(Creeper creeper) {
        return companion.getTarget() == creeper
                && creeper.getSwelling(1.0F) < CombatStyle.creeperStrikeSwelling(companion.getTraits())
                && companion.getShieldControl().attackReadyIn() <= 1;
    }

    // A3d: có đồ bắn thì nhắm creeper để goal bắn lo (goal bắn tự giữ ngoài tầm theo dõi).
    private boolean engageAtRange(Creeper creeper) {
        if (!companion.getWeaponSwitcher().hasRangedOption()) {
            return false;
        }
        if (companion.getTarget() == creeper) {
            return true;
        }
        boolean mayEngage = companion.getStance() == Stance.AGGRESSIVE || CreeperTactics.threatensUs(companion, creeper);
        if (companion.getTarget() == null && mayEngage && CompanionTargetRules.isValidTarget(companion, creeper)) {
            companion.setTarget(creeper);
            return true;
        }
        return false;
    }

    private boolean isThreat(Creeper creeper, double dist) {
        return isArmed(creeper) ? dist < dangerRadius(companion, creeper) : dist < TOO_CLOSE;
    }

    // Sắp nổ (đã phồng quá 3/4) mà mình còn trong tầm nổ: chạy không kịp nữa.
    private boolean mustBrace(Creeper creeper) {
        return isArmed(creeper)
                && creeper.getSwelling(1.0F) > 0.75F
                && companion.distanceTo(creeper) < blastRadius(creeper) + 1.5
                && companion.getShieldControl().canBlock();
    }

    // Thử nhiều chỗ, lấy chỗ xa creeper nhất mà đường đi tới được.
    private Path findEscape(Creeper creeper) {
        double bestDist = Math.pow(companion.distanceTo(creeper) + MIN_GAIN, 2);
        Path best = null;
        for (int i = 0; i < ESCAPE_SAMPLES; i++) {
            Vec3 pos = DefaultRandomPos.getPosAway(companion, 16, 7, creeper.position());
            if (pos == null) {
                continue;
            }
            double dist = creeper.distanceToSqr(pos.x, pos.y, pos.z);
            if (dist <= bestDist) {
                continue;
            }
            Path candidate = companion.getNavigation().createPath(pos.x, pos.y, pos.z, 0);
            if (candidate == null || !candidate.canReach()) {
                continue;
            }
            best = candidate;
            bestDist = dist;
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        if (toAvoid == null || !toAvoid.isAlive()) {
            return false;
        }
        double dist = companion.distanceTo(toAvoid);
        if (mode != Mode.BRACE && yieldsToOneShot(toAvoid)) {
            return false;
        }
        if (mode == Mode.BRACE) {
            return isArmed(toAvoid) && dist < dangerRadius(companion, toAvoid) && companion.getShieldControl().canBlock();
        }
        if (mode == Mode.WAIT) {
            return dist < watchRadius(companion, toAvoid) && (isLingering(toAvoid) || calmTicks > 0);
        }
        if (companion.getNavigation().isDone()) {
            // Tới chỗ an toàn mà creeper vẫn rít: chuyển sang đứng chờ, không bỏ goal.
            if (!isThreat(toAvoid, dist) && isLingering(toAvoid) && dist < watchRadius(companion, toAvoid)) {
                mode = Mode.WAIT;
                calmTicks = CombatStyle.creeperCalmTicks(companion.getTraits());
                return true;
            }
            return false;
        }
        return isThreat(toAvoid, dist) || (isLingering(toAvoid) && dist < watchRadius(companion, toAvoid));
    }

    @Override
    public void start() {
        replanIn = REPLAN_TICKS;
        calmTicks = CombatStyle.creeperCalmTicks(companion.getTraits());
        if (mode == Mode.FLEE) {
            companion.getNavigation().moveTo(path, WALK_SPEED);
        } else {
            companion.getNavigation().stop();
        }
    }

    @Override
    public void stop() {
        toAvoid = null;
        path = null;
        mode = Mode.FLEE;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (toAvoid == null) {
            return;
        }
        if (mode == Mode.FLEE && mustBrace(toAvoid)) {
            mode = Mode.BRACE; // chạy không kịp: đứng lại đỡ
        }

        if (mode == Mode.WAIT) {
            tickWait();
            return;
        }

        if (mode == Mode.FLEE) {
            double speed = companion.distanceToSqr(toAvoid) < 49.0 ? SPRINT_SPEED : WALK_SPEED;
            if (--replanIn <= 0) {
                replanIn = REPLAN_TICKS;
                Path better = findEscape(toAvoid);
                if (better != null) {
                    path = better;
                    companion.getNavigation().moveTo(path, speed);
                }
            }
            companion.getNavigation().setSpeedModifier(speed);
            return;
        }

        // BRACE: đứng yên, quay cả người về phía creeper, báo khiên giơ lên.
        companion.getNavigation().stop();
        faceInstantly(toAvoid);
        companion.getShieldControl().braceAgainst(toAvoid);

        // Đang gồng mà creeper chưa sắp nổ: thử tìm đường chạy lại.
        if (!mustBrace(toAvoid) && --replanIn <= 0) {
            replanIn = REPLAN_TICKS;
            Path escape = findEscape(toAvoid);
            if (escape != null) {
                path = escape;
                mode = Mode.FLEE;
                companion.getNavigation().moveTo(path, SPRINT_SPEED);
            }
        }
    }

    // Đứng ở chỗ an toàn nhìn creeper; nó lại gần vào tầm nguy hiểm thì chạy tiếp hoặc gồng khiên.
    private void tickWait() {
        if (engageAtRange(toAvoid)) {
            toAvoid = null; // bỏ goal để goal bắn hạ creeper
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(toAvoid, 30.0F, 30.0F);
        if (isLingering(toAvoid)) {
            calmTicks = CombatStyle.creeperCalmTicks(companion.getTraits());
        } else if (calmTicks > 0) {
            calmTicks--;
        }

        double dist = companion.distanceTo(toAvoid);
        if (!isThreat(toAvoid, dist)) {
            return;
        }
        if (mustBrace(toAvoid)) {
            mode = Mode.BRACE;
            return;
        }
        if (companion.tickCount >= retryAt) {
            Path escape = findEscape(toAvoid);
            if (escape != null) {
                path = escape;
                mode = Mode.FLEE;
                replanIn = REPLAN_TICKS;
                companion.getNavigation().moveTo(path, SPRINT_SPEED);
                return;
            }
            retryAt = companion.tickCount + RETRY_TICKS;
        }
        if (isArmed(toAvoid) && companion.getShieldControl().canBlock()) {
            mode = Mode.BRACE;
            return;
        }
        toAvoid = null; // hết đường chạy, không khiên: bỏ goal để cận chiến lo
    }

    // Khiên đỡ theo hướng nhìn: quay đầu và thân cùng lúc để hình ảnh khớp với việc đỡ.
    private void faceInstantly(Creeper creeper) {
        double dx = creeper.getX() - companion.getX();
        double dz = creeper.getZ() - companion.getZ();
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        companion.setYRot(yaw);
        companion.setYHeadRot(yaw);
        companion.setYBodyRot(yaw);
        companion.getLookControl().setLookAt(creeper, 90.0F, 90.0F);
    }
}
