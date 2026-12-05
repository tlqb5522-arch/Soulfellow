package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.phys.Vec3;

// Hộ vệ đứng canh trong chòi ban đêm: đứng ở ô ngay trong cửa (không có giường) hoặc ô góc còn trống, nhìn ra cửa,
// không ngồi bên lửa. Có quái thì goal đánh nhau (mức 1) chen vào; xong lại về chỗ canh. Sáng ra thì thôi.
public class CompanionGuardPostGoal extends Goal {
    private static final double OWNER_NEAR = 6.0;

    private final SoulfellowEntity companion;
    private BlockPos post;
    private int ticks;

    public CompanionGuardPostGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // Chỗ canh: ô ngay trong cửa nếu trống (không phải giường), không thì ô (-1, 0).
    public static BlockPos postFor(Level level, BlockPos center, Direction door) {
        BlockPos nearDoor = CompanionShelterGoal.cell(center, door, 1, 0);
        if (!(level.getBlockState(nearDoor).getBlock() instanceof AbstractBedBlock)) {
            return nearDoor;
        }
        return CompanionShelterGoal.cell(center, door, -1, 0);
    }

    @Override
    public boolean canUse() {
        if (!ready()) {
            return false;
        }
        post = postFor(companion.level(), companion.getShelterCenter(), companion.getShelterDoor());
        return true;
    }

    private boolean ready() {
        Player owner = companion.getOwnerPlayer();
        BlockPos center = companion.getShelterCenter();
        return companion.getActiveRole() == CompanionRole.GUARD && companion.isNightTime()
                && companion.hasShelterTonight() && center != null && owner != null && owner.level() == companion.level()
                && owner.distanceToSqr(Vec3.atCenterOf(center)) <= OWNER_NEAR * OWNER_NEAR
                && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isQuarantined()
                && companion.getTarget() == null && !companion.isShelterDigging() && !companion.isSleeping()
                && !companion.isEating();
    }

    @Override
    public boolean canContinueToUse() {
        return ready() && post != null;
    }

    @Override
    public void start() {
        ticks = 0;
        walk();
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        post = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        BlockPos door = CompanionShelterGoal.cell(companion.getShelterCenter(), companion.getShelterDoor(), 2, 0);
        companion.getLookControl().setLookAt(door.getX() + 0.5, door.getY() + 1.5, door.getZ() + 0.5);
        if (companion.blockPosition().equals(post)) {
            companion.getNavigation().stop();
        } else if (ticks % 20 == 0 && companion.getNavigation().isDone()) {
            walk();
        }
    }

    private void walk() {
        companion.getNavigation().moveTo(post.getX() + 0.5, post.getY(), post.getZ() + 0.5, 0.9);
    }
}
