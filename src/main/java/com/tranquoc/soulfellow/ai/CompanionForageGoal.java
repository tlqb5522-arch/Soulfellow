package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Farmer's Delight (và bản Delight khác): Nông dân đi theo chủ, thấy cây hoang (Bắp cải hoang, Cà chua hoang,
// Lúa hoang... — khối "wild_*") gần đường thì ghé hái lấy hạt / củ về trồng, như người chơi.
// Chỉ khi rảnh: theo chủ, không đánh nhau, chủ ở gần; không hái cây hoang trong vùng nhà (có thể chủ trồng làm cảnh).
public class CompanionForageGoal extends Goal {
    private static final int CHECK_INTERVAL = 40;
    private static final int SEARCH = 8;
    private static final double OWNER_RANGE = 16.0;
    private static final int GIVE_UP_TICKS = 160;

    private final SoulfellowEntity companion;
    private final Set<BlockPos> skipped = new HashSet<>();
    private int checkTimer;
    private int ticks;
    private BlockPos target;

    public CompanionForageGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    public static boolean isWildCrop(BlockState state) {
        return !state.hasBlockEntity() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().startsWith("wild_");
    }

    @Override
    public boolean canUse() {
        if (++checkTimer < CHECK_INTERVAL) {
            return false;
        }
        checkTimer = 0;
        if (!(companion.level() instanceof ServerLevel level) || companion.getProfession() != CompanionProfession.FARMER
                || companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isDowned()
                || companion.isEating() || companion.isPassenger() || BagKeeper.freeSlots(companion.getBag()) < 1) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || companion.distanceToSqr(owner) > OWNER_RANGE * OWNER_RANGE) {
            return false;
        }
        if (skipped.size() > 64) {
            skipped.clear();
        }
        target = null;
        double best = Double.MAX_VALUE;
        BlockPos here = companion.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(here.offset(-SEARCH, -3, -SEARCH), here.offset(SEARCH, 3, SEARCH))) {
            if (!isWildCrop(level.getBlockState(pos)) || skipped.contains(pos)
                    || CompanionHome.isInHome(companion, level, Vec3.atCenterOf(pos))) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < best) {
                best = d;
                target = pos.immutable();
            }
        }
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = companion.getOwnerPlayer();
        return target != null && ticks < GIVE_UP_TICKS && companion.getTarget() == null && !companion.isDowned()
                && companion.getCommand() == Command.FOLLOW && owner != null
                && companion.distanceToSqr(owner) <= OWNER_RANGE * OWNER_RANGE;
    }

    @Override
    public void start() {
        ticks = 0;
    }

    @Override
    public void stop() {
        if (target != null && ticks >= GIVE_UP_TICKS) {
            skipped.add(target); // không tới được: thôi cây này
        }
        target = null;
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || target == null) {
            target = null;
            return;
        }
        ticks++;
        BlockState state = level.getBlockState(target);
        if (!isWildCrop(state)) {
            target = null;
            return;
        }
        if (!BlockBreaking.canHit(companion, level, target)) {
            if (ticks % 20 == 1) {
                companion.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (!BlockBreaking.mayBreak(companion, level, target, state)) {
            skipped.add(target);
            target = null;
            return;
        }
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        BlockBreaking.breakBlock(companion, level, target, state);
        // Hạt / củ rơi ra: nhặt luôn (com thường không nhặt hạt giống, nhưng Nông dân cần để trồng).
        for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(target).inflate(1.5), e -> e.tickCount == 0)) {
            CompanionCrafting.give(companion, drop.getItem().copy());
            drop.discard();
        }
        target = null;
    }
}
