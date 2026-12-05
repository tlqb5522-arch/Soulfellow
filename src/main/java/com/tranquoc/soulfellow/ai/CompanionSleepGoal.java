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

// Ngủ Giường rơm khi ra ngoài (trong chòi, hoặc cạnh Lửa trại khi cắm trại), như người chơi đêm đầu chưa có Len:
//   - com làm Giường rơm từ 3 Kiện rơm (ra 4 cái, CompanionCrafting.craftStrawBeds), mang theo trong túi;
//   - chòi bịt cửa xong, com dựng chòi đặt 1 giường cho chủ và 1 giường cho mình (CompanionShelterGoal gọi placeBeds),
//     chỗ đặt tránh dãy bậc thang (b = -1) và Lửa trại ở góc;
//   - cắm trại bên Lửa trại: com có phần dựng chòi đặt 1 giường cho chủ, 1 cho mình quanh lửa (placeBedsNearFire),
//     vẫn ngồi kể chuyện, chủ lên giường thì com mới đi ngủ;
//   - com đào bậc thang xong (nếu có việc đó) thì nằm lên giường của mình; đêm có bỏ qua hay không là do chủ ngủ;
//   - dậy khi trời sáng, chủ rời chòi, có quái hay bị đánh. Ở Thế giới chính Giường rơm ngủ dậy là tự mất (luật của game,
//     AbstractBedBlock.onStopSleeping), nên sáng ra không phải nhổ giường.
public class CompanionSleepGoal extends Goal {
    private static final double LEAVE_SHELTER = 6.0;  // chủ ra xa chòi chừng này thì dậy đi theo
    private static final double LEAVE_CAMP = 10.0;    // cắm trại: chủ ra xa giường chừng này thì dậy đi theo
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
        if (!canSleepHere(level, center)) {
            return false; // Nether / End: Giường rơm bấm vào là mất, không ngủ được (luật của game)
        }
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
            if (!BlockBreaking.freeToPlace(level, pos)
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
        BlockBreaking.clearForPlace(companion, level, head); // cây cỏ chỗ đầu giường: đập đi trước
        BlockBreaking.place(companion, level, foot, footState);
        level.setBlockAndUpdate(head, headState);
        return true;
    }

    // Cắm trại bên Lửa trại (không có chòi): đặt giường cho chủ (gần chủ nhất) rồi cho mình, quanh lửa cách 2–3 khối,
    // trong tầm tay, trên nền chắc. Trả về true nếu đặt được giường cho chủ.
    public static boolean placeBedsNearFire(SoulfellowEntity companion, ServerLevel level, BlockPos fire, Player owner) {
        if (!canSleepHere(level, fire)) {
            return false;
        }
        CompanionCrafting.craftStrawBeds(companion, level);
        BlockPos[] ownerSlot = bestCampSlot(companion, level, fire, owner.position(), null);
        if (ownerSlot == null || !placeBed(companion, level, ownerSlot, facingOf(ownerSlot))) {
            return false;
        }
        companion.tellOwner(Component.translatable("soulfellow.sleep.bed_ready"));
        BlockPos[] mine = bestCampSlot(companion, level, fire, companion.position(), ownerSlot);
        if (mine != null && placeBed(companion, level, mine, facingOf(mine))) {
            companion.setBedPos(mine[1]);
        }
        return true;
    }

    private static Direction facingOf(BlockPos[] slot) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (slot[0].relative(dir).equals(slot[1])) {
                return dir;
            }
        }
        return Direction.NORTH;
    }

    // Chỗ giường [chân, đầu] quanh lửa gần điểm near nhất; tránh lửa (cách ≥ 2) và tránh giường đã đặt (taken).
    private static BlockPos[] bestCampSlot(SoulfellowEntity companion, Level level, BlockPos fire, Vec3 near, BlockPos[] taken) {
        BlockPos[] best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos foot : BlockPos.betweenClosed(fire.offset(-3, -1, -3), fire.offset(3, 1, 3))) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos head = foot.relative(dir);
                if (tooClose(foot, fire) || tooClose(head, fire) || overlaps(foot, head, taken)
                        || !BlockBreaking.canReachToPlace(companion, foot) || !BlockBreaking.canReachToPlace(companion, head)
                        || !freeSpot(level, foot) || !freeSpot(level, head)) {
                    continue;
                }
                double d = near.distanceToSqr(Vec3.atCenterOf(head));
                if (d < bestDist) {
                    bestDist = d;
                    best = new BlockPos[] {foot.immutable(), head.immutable()};
                }
            }
        }
        return best;
    }

    private static boolean tooClose(BlockPos pos, BlockPos fire) {
        return Math.abs(pos.getX() - fire.getX()) <= 1 && Math.abs(pos.getZ() - fire.getZ()) <= 1
                && Math.abs(pos.getY() - fire.getY()) <= 1;
    }

    private static boolean overlaps(BlockPos foot, BlockPos head, BlockPos[] taken) {
        if (taken == null) {
            return false;
        }
        for (BlockPos t : taken) {
            if (t.closerThan(foot, 1.5) || t.closerThan(head, 1.5)) {
                return true; // để một khe giữa hai giường cho dễ trèo lên
            }
        }
        return false;
    }

    private static boolean freeSpot(Level level, BlockPos pos) {
        return BlockBreaking.freeToPlace(level, pos) && BlockBreaking.freeToPlace(level, pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty();
    }

    // Luật Giường rơm ở chỗ này cho ngủ không (Thế giới chính: khi trời tối; Nether / End: không bao giờ).
    public static boolean canSleepHere(Level level, BlockPos pos) {
        AbstractBedBlock bed = (AbstractBedBlock) Blocks.STRAW_BED;
        return !bed.getBedRule(level, pos).destroyOnUse() && bed.getBedRule(level, pos).canSleep(level);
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
        if (!companion.isSleeping() && !canSleepHere(companion.level(), bed)) {
            companion.setBedPos(null);
            return false;
        }
        // Trong chòi: đào bậc thang xong là ngủ. Cắm trại: chủ lên giường thì mới ngủ (trước đó ngồi bên lửa kể chuyện).
        return ready() && !companion.isShelterDigging() && (companion.hasShelterTonight() || ownerAsleep());
    }

    private boolean ownerAsleep() {
        Player owner = companion.getOwnerPlayer();
        return owner != null && owner.isSleeping();
    }

    // Ngủ ngoài trời theo nghĩa của game: trời tối là được (luật Giường rơm), có chòi hay không đều được.
    private boolean stillNight() {
        return companion.isNightTime();
    }

    private boolean ready() {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != companion.level() || companion.getBedPos() == null) {
            return false;
        }
        BlockPos center = companion.getShelterCenter();
        boolean ownerNear = companion.hasShelterTonight() && center != null
                ? owner.distanceToSqr(Vec3.atCenterOf(center)) <= LEAVE_SHELTER * LEAVE_SHELTER
                : owner.distanceToSqr(Vec3.atCenterOf(companion.getBedPos())) <= LEAVE_CAMP * LEAVE_CAMP;
        return ownerNear && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isQuarantined()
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
