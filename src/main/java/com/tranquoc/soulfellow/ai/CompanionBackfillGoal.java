package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Beta 2: đá kén chọn (Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu, Canxit...) buộc phải đào ra thì không bỏ lại:
// trước hết dùng làm khối lót (bắc cầu, đắp bậc, dựng cột — các việc đó lấy loại đá này trước), còn dư thì lúc rảnh
// lấp vào hố gần đó: ô trống 1×1 có nền cứng bên dưới và bốn phía đều kín (hố nhỏ, chỗ trũng), không lấp lối đi,
// không lấp chỗ mình hay chủ đang đứng, không lấp trong nhà. Lấp xong hoặc hết đá thì thôi.
public class CompanionBackfillGoal extends Goal {
    private static final int CHECK_INTERVAL = 60;
    private static final int RADIUS = 5;
    private static final int MAX_TICKS = 200;
    private static final double OWNER_RANGE = 16.0;

    private final SoulfellowEntity companion;
    private int checkTimer;
    private @Nullable BlockPos hole;
    private int ticks;

    public CompanionBackfillGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (--this.checkTimer > 0) {
            return false;
        }
        this.checkTimer = CHECK_INTERVAL;
        if (!(this.companion.level() instanceof ServerLevel level) || this.companion.getTarget() != null
                || this.companion.isDowned() || this.companion.getCommand() != Command.FOLLOW
                || this.companion.isAtHome() || this.companion.getBuildId() != null || stoneSlot() < 0) {
            return false;
        }
        Player owner = this.companion.getOwnerPlayer();
        if (owner == null || this.companion.distanceToSqr(owner) > OWNER_RANGE * OWNER_RANGE) {
            return false;
        }
        this.hole = findHole(level, owner);
        return this.hole != null;
    }

    @Override
    public boolean canContinueToUse() {
        return this.hole != null && this.ticks < MAX_TICKS && this.companion.getTarget() == null
                && !this.companion.isDowned() && stoneSlot() >= 0;
    }

    @Override
    public void start() {
        this.ticks = 0;
    }

    @Override
    public void stop() {
        this.hole = null;
        this.companion.getNavigation().stop();
    }

    @Override
    public void tick() {
        this.ticks++;
        if (!(this.companion.level() instanceof ServerLevel level) || this.hole == null) {
            return;
        }
        BlockPos pos = this.hole;
        if (!isHole(level, pos, this.companion.getOwnerPlayer())) {
            this.hole = null; // đã có gì lấp rồi
            return;
        }
        this.companion.getLookControl().setLookAt(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
        if (!BlockBreaking.canReachToPlace(this.companion, pos)) {
            if (this.ticks % 10 == 1) {
                this.companion.getNavigation().moveTo(pos.getX() + 0.5, pos.getY() + 1.0, pos.getZ() + 0.5, 1.0);
            }
            return;
        }
        int slot = stoneSlot();
        if (slot < 0) {
            this.hole = null;
            return;
        }
        ItemStack stack = this.companion.getBag().getItem(slot);
        BlockState state = Block.byItem(stack.getItem()).defaultBlockState();
        if (!BlockBreaking.mayPlace(this.companion, level, pos, state)) {
            this.hole = null;
            return;
        }
        stack.shrink(1);
        BlockBreaking.place(this.companion, level, pos, state);
        this.hole = null;
        this.checkTimer = 10; // còn đá thì tìm hố kế tiếp ngay
    }

    private int stoneSlot() {
        SimpleContainer bag = this.companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(CompanionPickup.PICKY_STONES) && !(Block.byItem(stack.getItem()) instanceof FallingBlock)) {
                return i;
            }
        }
        return -1;
    }

    private @Nullable BlockPos findHole(ServerLevel level, Player owner) {
        BlockPos base = this.companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-RADIUS, -2, -RADIUS), base.offset(RADIUS, 1, RADIUS))) {
            if (!isHole(level, p, owner)) {
                continue;
            }
            double d = p.distSqr(base);
            if (d < bestDist) {
                bestDist = d;
                best = p.immutable();
            }
        }
        return best;
    }

    // Hố 1×1: trống (không nước), dưới là khối cứng, bốn phía là khối cứng; không phải chỗ ai đang đứng.
    private boolean isHole(ServerLevel level, BlockPos p, @Nullable Player owner) {
        if (!BlockBreaking.freeToPlace(level, p) || !level.getBlockState(p).isAir()) {
            return false;
        }
        if (p.equals(this.companion.blockPosition()) || p.equals(this.companion.blockPosition().above())
                || (owner != null && (p.equals(owner.blockPosition()) || p.equals(owner.blockPosition().above())))) {
            return false;
        }
        if (!solid(level, p.below())) {
            return false;
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!solid(level, p.relative(dir))) {
                return false;
            }
        }
        return true;
    }

    private static boolean solid(ServerLevel level, BlockPos p) {
        BlockState s = level.getBlockState(p);
        return s.isFaceSturdy(level, p, Direction.UP) && s.isCollisionShapeFullBlock(level, p);
    }
}
