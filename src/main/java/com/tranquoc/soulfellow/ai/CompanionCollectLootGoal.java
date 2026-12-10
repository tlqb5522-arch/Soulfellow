package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.entity.BagKeeper;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.pathfinder.Path;

// Nhặt đồ rơi như người chơi: đánh xong, quanh đây không còn quái thì đi tới chỗ đồ rơi gần nhất (trong 8 block,
// không xa chủ quá 16 block) để nhặt. Chỉ nhặt đồ Companion muốn (CompanionPickup) và túi còn chỗ.
// Đang đánh, đang trốn / cố thủ, lệnh Đứng yên thì không đi nhặt.
public class CompanionCollectLootGoal extends Goal {
    private static final double SEARCH = 12.0;
    private static final double OWNER_LEASH = 24.0;
    private static final double ENEMY_SCAN = 8.0;
    private static final int CHECK_INTERVAL = 10;
    private static final int TIMEOUT = 240;
    private static final int MAX_PATH_TESTS = 3;
    private static final double SWAP_RANGE = 2.5;   // tới gần món đồ này thì nhường chỗ trong túi

    private final SoulfellowEntity companion;
    private ItemEntity item;
    private net.minecraft.core.BlockPos approach;
    private int checkTimer;
    private int ticks;

    public CompanionCollectLootGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        if (++checkTimer < CHECK_INTERVAL) {
            return false;
        }
        checkTimer = 0;
        if (companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isDowned()
                || companion.isFortified() || companion.isSheltered() || companion.isQuarantined()) {
            return false;
        }
        if (!companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(ENEMY_SCAN),
                m -> m instanceof Enemy && m.isAlive()).isEmpty()) {
            return false;
        }
        item = findItem();
        return item != null;
    }

    // A9: bỏ đồ trong chỗ nguy hiểm, đồ do chính mình vừa bỏ, đồ không có đường bộ tới; túi đầy thì chỉ lấy đồ quý hơn
    // món kém nhất trong túi (BagKeeper sẽ bỏ món đó khi tới nơi).
    private ItemEntity findItem() {
        Player owner = companion.getOwnerPlayer();
        List<ItemEntity> candidates = new ArrayList<>();
        for (ItemEntity entity : companion.level().getEntitiesOfClass(ItemEntity.class, companion.getBoundingBox().inflate(SEARCH))) {
            if (!entity.isAlive() || entity.hasPickUpDelay()
                    || !(CompanionPickup.wantsToPickUp(entity.getItem()) || companion.isGiftFromOwner(entity)
                            || companion.wantsForCamp(entity.getItem()) // Que, Hạt giống, Hoa từ cây cỏ vừa đập
                            || companion.wantsForWork(entity.getItem())) // đồ làm nghề: hạt giống, nông sản của Nông dân
                    || companion.didDrop(entity.getUUID()) || CompanionPickup.isInHazard(entity)
                    || !BagKeeper.canTake(companion.getBag(), entity.getItem())) {
                continue;
            }
            // Nông dân nhặt đồ quanh khu ruộng ở nhà dù chủ đi xa.
            boolean nearJob = companion.getJobSite() != null
                    && companion.getJobSite().distSqr(entity.blockPosition()) <= OWNER_LEASH * OWNER_LEASH;
            if (owner != null && !nearJob && owner.distanceToSqr(entity) > OWNER_LEASH * OWNER_LEASH) {
                continue;
            }
            candidates.add(entity);
        }
        candidates.sort(Comparator.comparingDouble(companion::distanceToSqr));
        int tested = 0;
        for (ItemEntity entity : candidates) {
            if (tested++ >= MAX_PATH_TESTS) {
                break;
            }
            Path path = companion.getNavigation().createPath(entity, 0);
            if (path != null && path.canReach()) {
                approach = null;
                return entity;
            }
            // Item rơi trên farmland/cạnh thân cây có thể không phải node đi được.
            // Tìm ô đứng an toàn sát bên để Ash vẫn tới đủ gần nhặt mà không phải bước lên luống.
            for (net.minecraft.core.Direction direction : net.minecraft.core.Direction.Plane.HORIZONTAL) {
                net.minecraft.core.BlockPos candidate = entity.blockPosition().relative(direction);
                Path adjacent = companion.getNavigation().createPath(candidate, 0);
                if (adjacent != null && adjacent.canReach()) {
                    approach = candidate.immutable();
                    return entity;
                }
            }
        }
        return null;
    }

    @Override
    public void start() {
        ticks = 0;
        if (approach != null) {
            companion.getNavigation().moveTo(approach.getX() + 0.5, approach.getY(), approach.getZ() + 0.5, 1.0);
        } else {
            companion.getNavigation().moveTo(item, 1.0);
        }
    }

    @Override
    public boolean canContinueToUse() {
        return item != null && item.isAlive() && ticks < TIMEOUT && companion.getTarget() == null
                && !companion.isDowned() && BagKeeper.canTake(companion.getBag(), item.getItem())
                && !CompanionPickup.isInHazard(item);
    }

    @Override
    public void tick() {
        ticks++;
        if (ticks % 10 == 0 && companion.getNavigation().isDone()) {
            if (approach != null) {
                companion.getNavigation().moveTo(approach.getX() + 0.5, approach.getY(), approach.getZ() + 0.5, 1.0);
            } else {
                companion.getNavigation().moveTo(item, 1.0);
            }
        }
        companion.getLookControl().setLookAt(item, 30.0F, 30.0F);
        if (companion.distanceToSqr(item) < SWAP_RANGE * SWAP_RANGE) {
            BagKeeper.makeRoom(companion, item.getItem());
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        item = null;
        approach = null;
    }
}
