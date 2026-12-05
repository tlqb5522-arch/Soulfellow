package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.phys.Vec3;

// Beta 1: che khiên cho chủ, như người chơi đứng chắn cho bạn.
// - Chắn tên: com Hộ vệ (hoặc com đi một mình, vì làm hết mọi việc) thấy quái cầm cung / nỏ đang ngắm bắn chủ
//   (đang kéo cung, nỏ đã nạp) thì chạy tới đứng chắn giữa chủ và nó, giơ khiên về phía nó. Bắn xong thì thôi,
//   để cận chiến / tầm xa đánh tiếp giữa hai lượt bắn.
// - Núp sau khiên (hảo cảm từ Vàng): chủ ngồi xổm sát com (trong 2,5 khối) mà có quái đang nhắm chủ hoặc com thì com
//   đứng chắn phía con gần nhất, giơ khiên che cả hai, tới khi chủ đứng dậy hoặc hết quái.
// Chỉ khi có khiên dùng được (không bị rìu phá). Ưu tiên 0: trước khi đuổi đánh.
public class CompanionCoverGoal extends Goal {
    private static final int RECHECK = 5;
    private static final double SHOOTER_RANGE = 20.0;
    private static final double MIN_SHOOTER_DIST = 4.0;
    private static final double OWNER_REACH = 8.0;
    private static final double SHELTER_DIST = 2.5;
    private static final double THREAT_RANGE = 16.0;
    private static final double STAND_OFF = 1.3;
    private static final int SHELTER_TIER = 4;

    private enum Mode { COVER, SHELTER }

    private final SoulfellowEntity companion;
    private Player owner;
    private Mob threat;
    private Mode mode;
    private int recheck;

    public CompanionCoverGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (--recheck > 0) {
            return false;
        }
        recheck = RECHECK;
        return evaluate();
    }

    private boolean evaluate() {
        threat = null;
        if (companion.isDowned() || companion.isQuarantined() || companion.isPassenger() || companion.isEating()
                || companion.getCommand() != Command.FOLLOW || !companion.getShieldControl().canBlock()) {
            return false;
        }
        Player found = companion.getOwnerPlayer();
        if (found == null || found.level() != companion.level() || found.isSpectator()) {
            return false;
        }
        owner = found;
        double toOwner = companion.distanceTo(found);
        if (found.isShiftKeyDown() && toOwner <= SHELTER_DIST && companion.getBondTier() >= SHELTER_TIER) {
            Mob near = nearestThreat(found);
            if (near != null) {
                threat = near;
                mode = Mode.SHELTER;
                return true;
            }
        }
        boolean guard = companion.getActiveRole() == CompanionRole.GUARD || companion.getTeamSize() < 2;
        if (guard && toOwner <= OWNER_REACH) {
            Mob shooter = aimingShooter(found);
            if (shooter != null) {
                threat = shooter;
                mode = Mode.COVER;
                return true;
            }
        }
        return false;
    }

    // Quái cầm cung / nỏ nhắm chủ, đang kéo cung hoặc nỏ đã nạp, đứng cách chủ từ 4 khối.
    private Mob aimingShooter(Player target) {
        Mob best = null;
        double bestDist = Double.MAX_VALUE;
        for (Mob mob : companion.level().getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(SHOOTER_RANGE),
                m -> m.isAlive() && m.getTarget() == target)) {
            ItemStack weapon = mob.getMainHandItem();
            if (!(weapon.getItem() instanceof ProjectileWeaponItem)) {
                continue;
            }
            boolean aiming = mob.isUsingItem() || CrossbowItem.isCharged(weapon);
            double dist = mob.distanceTo(target);
            if (aiming && dist >= MIN_SHOOTER_DIST && dist < bestDist) {
                best = mob;
                bestDist = dist;
            }
        }
        return best;
    }

    // Quái gần nhất đang nhắm chủ hoặc com.
    private Mob nearestThreat(Player target) {
        Mob best = null;
        double bestDist = Double.MAX_VALUE;
        for (Mob mob : companion.level().getEntitiesOfClass(Mob.class, target.getBoundingBox().inflate(THREAT_RANGE),
                m -> m.isAlive() && m instanceof Enemy && (m.getTarget() == target || m.getTarget() == companion))) {
            double dist = mob.distanceToSqr(target);
            if (dist < bestDist) {
                best = mob;
                bestDist = dist;
            }
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        if (--recheck > 0) {
            return threat != null && threat.isAlive() && owner != null && owner.isAlive()
                    && companion.getShieldControl().canBlock();
        }
        recheck = RECHECK;
        return evaluate();
    }

    @Override
    public void start() {
        recheck = RECHECK;
    }

    @Override
    public void stop() {
        threat = null;
        owner = null;
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (threat == null || owner == null) {
            return;
        }
        // Chỗ đứng: trên đường từ chủ tới con quái, cách chủ 1,3 khối.
        Vec3 from = owner.position();
        Vec3 dir = threat.position().subtract(from).multiply(1.0, 0.0, 1.0);
        if (dir.lengthSqr() < 1.0E-4) {
            return;
        }
        Vec3 spot = from.add(dir.normalize().scale(STAND_OFF));
        double off = companion.position().multiply(1.0, 0.0, 1.0).distanceToSqr(spot.multiply(1.0, 0.0, 1.0));
        if (off > 0.36) {
            if (off < 4.0) {
                companion.getMoveControl().setWantedPosition(spot.x, owner.getY(), spot.z, 1.0);
            } else if (companion.getNavigation().isDone() || companion.tickCount % 10 == 0) {
                companion.getNavigation().moveTo(spot.x, owner.getY(), spot.z, 1.3);
            }
        } else {
            companion.getNavigation().stop();
        }
        companion.getLookControl().setLookAt(threat, 60.0F, 60.0F);
        Entity source = threat;
        companion.getShieldControl().coverFrom(source);
    }

    public LivingEntity threat() {
        return threat;
    }
}
