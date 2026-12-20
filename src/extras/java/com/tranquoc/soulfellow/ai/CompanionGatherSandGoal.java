package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.extras.BottleSupply;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Đầu game: thiếu Chai đựng nước (BottleSupply) thì tự đào Cát / Cát đỏ lộ thiên gần đó (12 khối), đủ số còn thiếu thì thôi.
// Chỉ lúc rảnh: không đánh nhau, không đang dở một việc của chế độ làm việc, chủ ở gần (24 khối). Mỗi lượt tối đa 40 giây.
public class CompanionGatherSandGoal extends Goal {
    private static final int RADIUS = 12;
    private static final int MAX_TICKS = 800;

    private final SoulfellowEntity companion;
    private BlockPos sand;
    private float progress;
    private int digTicks;
    private int ticks;
    private int cooldown;
    private boolean announced;

    public CompanionGatherSandGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        cooldown = 100;
        if (!idle() || BottleSupply.missing(companion) <= 0 || !(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        sand = findSand(level);
        return sand != null;
    }

    private boolean idle() {
        LivingEntity target = companion.getTarget();
        Player owner = companion.getOwnerPlayer();
        return !companion.isQuarantined() && !companion.isDowned() && !companion.isEating()
                && (target == null || !target.isAlive()) && owner != null && owner.level() == companion.level()
                && owner.distanceToSqr(companion) < 24.0 * 24.0
                // Chế độ làm việc mà đang không có việc (vd. cần quặng mà không thấy quặng lộ ra) thì vẫn đi đào Cát.
                && (companion.getWorkMode() != SoulfellowEntity.WorkMode.WORK || !companion.isWorkJobActive());
    }

    private BlockPos findSand(ServerLevel level) {
        BlockPos center = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-RADIUS, -3, -RADIUS), center.offset(RADIUS, 3, RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(Blocks.SAND) && !state.is(Blocks.RED_SAND)) {
                continue;
            }
            if (!level.getBlockState(pos.above()).isAir() || !BlockBreaking.mayBreak(companion, level, pos, state)) {
                continue; // chỉ Cát lộ thiên (trên là không khí), không đào Cát đang đỡ khối khác
            }
            double d = pos.distSqr(center);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    @Override
    public void start() {
        ticks = 0;
        progress = 0.0F;
        digTicks = 0;
        if (!announced) {
            announced = true;
            companion.tellOwner(Component.translatable("soulfellow.bottles.start"));
        }
        companion.getNavigation().moveTo(sand.getX() + 0.5, sand.getY() + 1, sand.getZ() + 0.5, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return ticks < MAX_TICKS && sand != null && idle() && BottleSupply.missing(companion) > 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        BlockState state = level.getBlockState(sand);
        if (!state.is(Blocks.SAND) && !state.is(Blocks.RED_SAND)) {
            BlockBreaking.clearCrack(companion, level, sand);
            progress = 0.0F;
            digTicks = 0;
            sand = findSand(level);
            if (sand != null) {
                companion.getNavigation().moveTo(sand.getX() + 0.5, sand.getY() + 1, sand.getZ() + 0.5, 1.0);
            }
            return;
        }
        if (!BlockBreaking.canHit(companion, level, sand)) {
            if (companion.getNavigation().isDone()) {
                companion.getNavigation().moveTo(sand.getX() + 0.5, sand.getY() + 1, sand.getZ() + 0.5, 1.0);
            }
            if (ticks % 100 == 0 && companion.distanceToSqr(Vec3.atCenterOf(sand)) > 6.0 * 6.0) {
                sand = findSand(level); // đi mãi không tới: tìm chỗ khác
            }
            return;
        }
        companion.getNavigation().stop();
        progress = BlockBreaking.hit(companion, level, sand, state, progress, ++digTicks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, sand, state);
            progress = 0.0F;
            digTicks = 0;
        }
    }

    @Override
    public void stop() {
        if (companion.level() instanceof ServerLevel level && sand != null) {
            BlockBreaking.clearCrack(companion, level, sand);
        }
        sand = null;
        BlockBreaking.equipBestWeapon(companion);
    }
}
