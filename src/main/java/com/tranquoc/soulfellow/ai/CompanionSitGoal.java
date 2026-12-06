package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 1: ngồi đúng lúc bằng Đệm (Cushion, 26.3), như người chơi ngồi nghỉ.
//   - Chủ ngồi Đệm thì com ngồi Đệm trống ngay bên cạnh (trong 3 khối quanh Đệm của chủ).
//   - Chủ đứng yên lâu (30 giây; ở nhà 10 giây) mà com đang rảnh thì com ngồi Đệm trống gần đó.
// Không có Đệm trống thì thôi, không tự đặt (khác đêm cắm trại). Chủ đi khỏi, có quái, có lệnh khác thì đứng dậy.
// Đi theo, việc, nghề đã chạy thì không chen ngang (cùng mức ưu tiên, đăng ký sau cùng).
public class CompanionSitGoal extends Goal {
    private static final double SEARCH = 8.0;
    private static final double OWNER_RANGE = 10.0;
    private static final double NEXT_TO_OWNER = 3.0;
    private static final int IDLE_TICKS = 600;
    private static final int IDLE_TICKS_HOME = 200;
    private static final double OWNER_MOVED = 3.0;
    private static final int WALK_TIMEOUT = 200;

    private final SoulfellowEntity companion;
    private @Nullable Vec3 ownerStill;
    private long stillSince;
    private @Nullable Cushion cushion;
    private @Nullable Vec3 ownerAtSit;
    private boolean ownerOnCushion;
    private boolean seated;
    private int ticks;

    public CompanionSitGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != companion.level()) {
            ownerStill = null;
            return false;
        }
        long now = companion.level().getGameTime();
        if (ownerStill == null || owner.position().distanceToSqr(ownerStill) > 0.25) {
            ownerStill = owner.position();
            stillSince = now;
        }
        if (companion.tickCount % 20 != 0 || !free() || companion.isPassenger() || companion.isInWater()
                || !companion.getNavigation().isDone() || companion.distanceTo(owner) > OWNER_RANGE) {
            return false;
        }
        Entity ownerSeat = owner.getVehicle();
        boolean onCushion = ownerSeat instanceof Cushion;
        int idle = CompanionHome.isAtHome(companion) ? IDLE_TICKS_HOME : IDLE_TICKS;
        if (!onCushion && now - stillSince < idle) {
            return false;
        }
        cushion = onCushion ? freeCushion(ownerSeat.getBoundingBox().inflate(NEXT_TO_OWNER), owner)
                : freeCushion(companion.getBoundingBox().inflate(SEARCH), owner);
        ownerOnCushion = onCushion;
        return cushion != null;
    }

    private boolean free() {
        return companion.getCommand() == Command.FOLLOW && companion.getTarget() == null && !companion.isDowned()
                && companion.getAreaJob() == null && !companion.getGapJump().isActive();
    }

    private @Nullable Cushion freeCushion(AABB box, Player owner) {
        Cushion best = null;
        double bestDist = Double.MAX_VALUE;
        for (Cushion c : companion.level().getEntitiesOfClass(Cushion.class, box)) {
            if (!c.isAlive() || c.isVehicle() || c.distanceTo(owner) > OWNER_RANGE) {
                continue;
            }
            double d = companion.distanceToSqr(c);
            if (d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    @Override
    public void start() {
        seated = false;
        ticks = 0;
        Player owner = companion.getOwnerPlayer();
        ownerAtSit = owner != null ? owner.position() : companion.position();
        if (cushion != null) {
            companion.getNavigation().moveTo(cushion, 1.0);
        }
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = companion.getOwnerPlayer();
        if (cushion == null || !cushion.isAlive() || owner == null || owner.level() != companion.level() || !free()
                || companion.isInWater()) {
            return false;
        }
        if (!seated) {
            return ticks < WALK_TIMEOUT && !cushion.isVehicle();
        }
        if (companion.getVehicle() != cushion) {
            return false;
        }
        if (ownerOnCushion) {
            return owner.getVehicle() instanceof Cushion || owner.position().distanceToSqr(ownerAtSit) < OWNER_MOVED * OWNER_MOVED;
        }
        return owner.position().distanceToSqr(ownerAtSit) < OWNER_MOVED * OWNER_MOVED;
    }

    @Override
    public void tick() {
        ticks++;
        Player owner = companion.getOwnerPlayer();
        if (seated) {
            if (owner != null) {
                companion.getLookControl().setLookAt(owner, 10.0F, 30.0F);
                if (ownerOnCushion && owner.getVehicle() instanceof Cushion) {
                    ownerAtSit = owner.position(); // chủ còn ngồi: tính từ chỗ chủ ngồi
                }
            }
            return;
        }
        companion.getLookControl().setLookAt(cushion);
        if (companion.distanceToSqr(cushion) <= 2.25 && companion.startRiding(cushion)) {
            companion.getNavigation().stop();
            companion.playSound(SoundEvents.CUSHION_SIT, 1.0F, 1.0F);
            companion.setCampSeated(true); // không để phần cắm trại kéo com đứng dậy
            seated = true;
            if (owner != null) {
                ownerAtSit = owner.position();
            }
        } else if (companion.getNavigation().isDone()) {
            companion.getNavigation().moveTo(cushion, 1.0);
        }
    }

    @Override
    public void stop() {
        if (seated && companion.getVehicle() instanceof Cushion) {
            companion.stopRiding();
        }
        if (seated) {
            companion.setCampSeated(false);
        }
        seated = false;
        cushion = null;
        ownerStill = null;
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }
}
