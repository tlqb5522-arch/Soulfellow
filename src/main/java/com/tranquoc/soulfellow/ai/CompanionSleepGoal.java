package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Ngủ Giường rơm trong chòi, như người chơi đêm đầu chưa có Len:
//   - com làm Giường rơm từ 3 Kiện rơm (ra 4 cái, CompanionCrafting.craftStrawBeds), mang theo trong túi;
//   - chòi bịt cửa xong, com dựng chòi đặt 1 giường cho chủ và 1 giường cho mình (CompanionShelterGoal gọi placeBeds),
//     chỗ đặt tránh dãy bậc thang (b = -1) và Lửa trại ở góc;
//   - com đào bậc thang xong (nếu có việc đó) thì nằm lên giường của mình; đêm có bỏ qua hay không là do chủ ngủ;
//   - dậy khi trời sáng, chủ rời chòi, có quái hay bị đánh. Ở Thế giới chính Giường rơm ngủ dậy là tự mất (luật của game,
//     AbstractBedBlock.onStopSleeping), nên sáng ra không phải nhổ giường.
public class CompanionSleepGoal extends Goal {
    private static final double LEAVE_SHELTER = 6.0;  // chủ ra xa chòi chừng này thì dậy đi theo
    private static final int GOTO_TIMEOUT = 200;

    private final SoulfellowEntity companion;
    private int ticks;
    private boolean asleep;

    public CompanionSleepGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    // ---------- Chỗ đặt giường trong chòi ----------

    // Hai chỗ giường trong chòi 3x3: [chân, đầu]. Chỗ 0 cho chủ (dãy b = 1), chỗ 1 cho com (dãy b = 0).
    // Chân ở a = 0, đầu ở a = 1 (giường quay đầu về phía cửa). Dãy b = -1 để đào bậc thang, góc (-1, 1) là Lửa trại.
    public static List<BlockPos[]> bedSlots(BlockPos center, Direction door) {
        return List.of(
                new BlockPos[] {CompanionShelterGoal.cell(center, door, 0, 1), CompanionShelterGoal.cell(center, door, 1, 1)},
                new BlockPos[] {CompanionShelterGoal.cell(center, door, 0, 0), CompanionShelterGoal.cell(center, door, 1, 0)});
    }

    // Chòi vừa bịt cửa: đặt giường cho chủ vào chỗ trống đầu tiên, rồi giường cho mình vào chỗ còn lại (nếu còn giường).
    // Chủ đang đứng ở chỗ nào thì bỏ chỗ đó. Trả về true nếu đã đặt được giường cho chủ.
    public static boolean placeBeds(SoulfellowEntity companion, ServerLevel level, BlockPos center, Direction door) {
        CompanionCrafting.craftStrawBeds(companion, level);
        boolean ownerBed = false;
        for (BlockPos[] slot : bedSlots(center, door)) {
            if (!placeBed(companion, level, slot, door)) {
                continue;
            }
            if (!ownerBed) {
                ownerBed = true;
                companion.tellOwner(Component.translatable("soulfellow.sleep.bed_ready"));
            } else {
                companion.setBedPos(slot[1]);
                break;
            }
        }
        return ownerBed;
    }

    private static boolean placeBed(SoulfellowEntity companion, ServerLevel level, BlockPos[] slot, Direction facing) {
        if (CompanionCrafting.count(companion.getBag(), s -> s.is(Items.STRAW_BED)) <= 0) {
            return false;
        }
        BlockPos foot = slot[0];
        BlockPos head = slot[1];
        BlockState footState = Blocks.STRAW_BED.defaultBlockState()
                .setValue(AbstractBedBlock.FACING, facing).setValue(AbstractBedBlock.PART, BedPart.FOOT);
        BlockState headState = footState.setValue(AbstractBedBlock.PART, BedPart.HEAD);
        for (BlockPos pos : new BlockPos[] {foot, head}) {
            if (!level.getBlockState(pos).canBeReplaced() || !level.getFluidState(pos).isEmpty()
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                    || !level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty()) {
                return false; // chủ đang đứng đó / không có nền: thôi chỗ này (com đứng đó thì lát nằm lên)
            }
        }
        if (!BlockBreaking.mayPlace(companion, level, foot, footState) || !BlockBreaking.mayPlace(companion, level, head, headState)
                || !CompanionCrafting.take(companion.getBag(), s -> s.is(Items.STRAW_BED), 1)) {
            return false;
        }
        // Như AbstractBedBlock.setPlacedBy: đặt chân rồi đặt đầu theo hướng giường.
        BlockBreaking.place(companion, level, foot, footState);
        level.setBlockAndUpdate(head, headState);
        return true;
    }

    // Đầu giường còn nguyên, chưa ai nằm.
    public static boolean bedFree(Level level, BlockPos head) {
        BlockState state = level.getBlockState(head);
        return state.getBlock() instanceof AbstractBedBlock && state.getValue(AbstractBedBlock.PART) == BedPart.HEAD
                && !state.getValue(AbstractBedBlock.OCCUPIED);
    }

    // ---------- Goal ----------

    @Override
    public boolean canUse() {
        if (companion.isSleeping() && companion.getBedPos() == null) {
            companion.getSleepingPos().ifPresent(companion::setBedPos); // vào lại thế giới khi đang ngủ
        }
        BlockPos bed = companion.getBedPos();
        if (bed == null) {
            return false;
        }
        if (!stillNight() || (!companion.isSleeping() && !bedFree(companion.level(), bed))) {
            if (!companion.isSleeping()) {
                companion.setBedPos(null); // giường mất / có người nằm / trời sáng: thôi
            }
            return false;
        }
        return ready() && !companion.isShelterDigging(); // còn đào bậc thang thì đào xong mới ngủ
    }

    private boolean stillNight() {
        return companion.isNightTime() && companion.hasShelterTonight();
    }

    private boolean ready() {
        Player owner = companion.getOwnerPlayer();
        BlockPos center = companion.getShelterCenter();
        return owner != null && owner.level() == companion.level() && center != null
                && owner.distanceToSqr(Vec3.atCenterOf(center)) <= LEAVE_SHELTER * LEAVE_SHELTER
                && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isQuarantined()
                && companion.getTarget() == null && !companion.isInWater() && !companion.isPassenger();
    }

    @Override
    public boolean canContinueToUse() {
        if (!stillNight() || !ready() || companion.getBedPos() == null) {
            return false;
        }
        // Đã nằm mà bị đánh thức (bị đánh, giường mất): game tự cho dậy, goal thôi.
        return !asleep || companion.isSleeping();
    }

    @Override
    public void start() {
        ticks = 0;
        asleep = companion.isSleeping();
        if (!asleep) {
            BlockPos bed = companion.getBedPos();
            companion.getNavigation().moveTo(companion.getNavigation().createPath(bed, 1), 1.0);
        }
    }

    @Override
    public void stop() {
        if (companion.isSleeping()) {
            companion.stopSleeping(); // Giường rơm: dậy là giường tự mất (luật Thế giới chính)
        }
        companion.setBedPos(null);
        companion.getNavigation().stop();
        asleep = false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        BlockPos bed = companion.getBedPos();
        if (bed == null) {
            return;
        }
        if (asleep) {
            companion.getNavigation().stop();
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(bed));
        boolean near = companion.distanceToSqr(Vec3.atCenterOf(bed)) <= 2.5 * 2.5;
        if (near && bedFree(companion.level(), bed)) {
            companion.getNavigation().stop();
            if (companion.startSleeping(bed)) {
                asleep = true;
                return;
            }
        }
        if (ticks > GOTO_TIMEOUT) {
            companion.setBedPos(null); // không tới được giường: ngồi bên lửa như cũ
        } else if (ticks % 20 == 0 && companion.getNavigation().isDone()) {
            companion.getNavigation().moveTo(companion.getNavigation().createPath(bed, 1), 1.0);
        }
    }
}
