package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import org.jspecify.annotations.Nullable;

// Beta 2: còn cần Sợi chỉ (làm Túi, Cung, Cần câu) mà thấy Mạng nhện gần đó thì chém lấy Sợi chỉ như người chơi
// (Kiếm hoặc Kéo; Kéo thì ra cả khối Mạng nhện nên ưu tiên Kiếm). Chủ ở gần, không đánh nhau.
public class CompanionCobwebGoal extends Goal {
    private static final int CHECK_INTERVAL = 100;
    private static final int RADIUS = 8;
    private static final int GIVE_UP = 300;
    private static final double OWNER_RANGE = 16.0;

    private final SoulfellowEntity companion;
    private int checkTimer;
    private @Nullable BlockPos web;
    private int ticks;
    private float progress;

    public CompanionCobwebGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!(companion.level() instanceof ServerLevel level) || companion.getTarget() != null || companion.isDowned()
                || companion.getCommand() != Command.FOLLOW || companion.getBuildId() != null
                || !CompanionProgression.wantsForKit(companion, new ItemStack(Items.STRING))
                || !hasSword()) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || companion.distanceToSqr(owner) > OWNER_RANGE * OWNER_RANGE) {
            return false;
        }
        BlockPos base = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-RADIUS, -3, -RADIUS), base.offset(RADIUS, 3, RADIUS))) {
            if (!level.getBlockState(p).is(Blocks.COBWEB)) {
                continue;
            }
            double d = p.distSqr(base);
            if (d < bestDist && BlockBreaking.mayBreak(companion, level, p, level.getBlockState(p))) {
                bestDist = d;
                best = p.immutable();
            }
        }
        web = best;
        return web != null;
    }

    private boolean hasSword() {
        if (companion.getMainHandItem().is(net.minecraft.tags.ItemTags.SWORDS)) {
            return true;
        }
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            if (companion.getBag().getItem(i).is(net.minecraft.tags.ItemTags.SWORDS)) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return web != null && ticks < GIVE_UP && companion.getTarget() == null && !companion.isDowned()
                && companion.level().getBlockState(web).is(Blocks.COBWEB);
    }

    @Override
    public void start() {
        ticks = 0;
        progress = 0.0F;
    }

    @Override
    public void stop() {
        if (web != null && companion.level() instanceof ServerLevel level) {
            BlockBreaking.clearCrack(companion, level, web);
        }
        web = null;
        companion.getNavigation().stop();
        BlockBreaking.equipBestWeapon(companion);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        if (!(companion.level() instanceof ServerLevel level) || web == null) {
            return;
        }
        if (!BlockBreaking.canHit(companion, level, web)) {
            if (ticks % 20 == 1 || companion.getNavigation().isDone()) {
                Path path = companion.getNavigation().createPath(web, 1);
                if (path == null) {
                    web = null;
                    return;
                }
                companion.getNavigation().moveTo(path, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        BlockState state = level.getBlockState(web);
        progress = BlockBreaking.hit(companion, level, web, state, progress, ticks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, web, state);
            web = null;
        }
    }
}
