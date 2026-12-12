package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Beta 1: căn cứ (nhà) của com, như người chơi coi chỗ có giường là nhà.
// - Chủ đặt điểm hồi sinh ở Giường Len (ngủ, hoặc bấm giường ban ngày; ServerPlayer.getRespawnConfig) thì chỗ đó là nhà:
//   com báo "Chúng ta đã có nhà rồi!". Chủ gõ "com không phải nhà" thì bỏ (và không nhận lại đúng giường đó);
//   gõ "com đây là nhà" thì đặt nhà ngay chỗ chủ đứng.
// - Vùng nhà: bán kính base.radius (32) quanh giường. Trong nhà com không dựng chòi, không đặt Giường rơm.
// - Giường Len của com: ở gần giường chủ thì com đặt giường của mình cạnh đó (chưa có thì làm từ 3 Len cùng màu + 3 Ván);
//   đêm chủ ngủ thì com ngủ giường đó (CompanionSleepGoal). Ra ngoài vẫn dùng Giường rơm.
// - Ở nhà, hết việc làm đồ: com chặt cây tự nhiên, phát cỏ trong bán kính base.clearRadius (16) quanh giường để có chỗ
//   trống sau này xây nhà (CompanionWorkGoal, việc CLEAR). Không đụng hoa, cây non, cây trồng, khối chủ đặt.
public final class CompanionHome {
    private static final int BED_PLACE_RANGE = 6;

    private CompanionHome() {
    }

    private static SoulfellowConfig.Base cfg() {
        return SoulfellowConfig.get().base;
    }

    // ---------- Nhà ở đâu ----------

    public static boolean isAtHome(SoulfellowEntity companion) {
        return isInHome(companion, companion.level(), companion.position());
    }

    public static boolean isInHome(SoulfellowEntity companion, Level level, Vec3 pos) {
        GlobalPos home = companion.getHome();
        if (home == null || !cfg().enabled || level.dimension() != home.dimension()) {
            return false;
        }
        double r = cfg().radius;
        return pos.distanceToSqr(Vec3.atCenterOf(home.pos())) <= r * r;
    }

    // Mỗi giây: nhận nhà theo điểm hồi sinh của chủ, đặt giường của mình, ngủ đêm ở nhà.
    public static void tickSecond(SoulfellowEntity companion, ServerLevel level) {
        if (!cfg().enabled) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (!(owner instanceof ServerPlayer player) || owner.level() != level) {
            return;
        }
        ServerPlayer.RespawnConfig respawn = player.getRespawnConfig();
        if (respawn != null) {
            GlobalPos spawn = respawn.respawnData().globalPos();
            if (!spawn.equals(companion.getHome()) && !spawn.equals(companion.getHomeRejected())
                    && spawn.dimension() == level.dimension() && level.isLoaded(spawn.pos())
                    && level.getBlockState(spawn.pos()).getBlock() instanceof BedBlock) {
                setHome(companion, spawn);
            }
        }
        if (!isAtHome(companion) || companion.isDowned()) {
            return;
        }
        BlockPos ownerBed = companion.getHome().pos();
        if (!validBed(level, companion.getHomeBed())) {
            companion.setHomeBed(null);
            if (companion.getTarget() == null && companion.distanceToSqr(Vec3.atCenterOf(ownerBed)) <= BED_PLACE_RANGE * BED_PLACE_RANGE
                    && level.getBlockState(ownerBed).getBlock() instanceof BedBlock) {
                placeHomeBed(companion, level, ownerBed);
            }
        }
        BlockPos mine = companion.getHomeBed();
        if (mine != null && companion.getBedPos() == null && companion.isNightTime() && owner.isSleeping()
                && CompanionSleepGoal.bedFree(level, mine)) {
            companion.setBedPos(mine); // CompanionSleepGoal lo việc đi tới và nằm
        }
    }

    public static void setHome(SoulfellowEntity companion, GlobalPos home) {
        companion.setHome(home);
        companion.setHomeRejected(null);
        companion.setHomeBed(null);
        companion.tellOwner(Component.translatable("soulfellow.home.set"));
        com.tranquoc.soulfellow.item.Handbook.unlock(companion, com.tranquoc.soulfellow.item.Handbook.Book.WORK);
    }

    public static void rejectHome(SoulfellowEntity companion) {
        companion.setHomeRejected(companion.getHome());
        companion.setHome(null);
        companion.setHomeBed(null);
        companion.tellOwner(Component.translatable("soulfellow.home.cancel"));
    }

    private static boolean validBed(Level level, BlockPos head) {
        if (head == null || !level.isLoaded(head)) {
            return head != null; // chưa nạp: coi như còn
        }
        BlockState state = level.getBlockState(head);
        return state.getBlock() instanceof BedBlock && state.getValue(AbstractBedBlock.PART) == BedPart.HEAD;
    }

    // ---------- Giường Len của com ----------

    // Đặt Giường Len (làm nếu chưa có) cạnh giường chủ: chỗ [chân, đầu] trong 3 khối quanh giường chủ, nền chắc, không đè
    // giường chủ, với tới được. Trả về true nếu đã đặt.
    public static boolean placeHomeBed(SoulfellowEntity companion, ServerLevel level, BlockPos ownerBed) {
        if (findBed(companion) == null && !craftWoolBed(companion, level)) {
            return false;
        }
        ItemStack bed = findBed(companion);
        if (bed == null || !(Block.byItem(bed.getItem()) instanceof BedBlock block)) {
            return false;
        }
        BlockPos[] taken = ownerBedCells(level, ownerBed);
        BlockPos[] best = null;
        Direction bestDir = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos foot : BlockPos.betweenClosed(ownerBed.offset(-3, -1, -3), ownerBed.offset(3, 1, 3))) {
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos head = foot.relative(dir);
                if (near(foot, taken) || near(head, taken) || !spot(level, foot) || !spot(level, head)
                        || !BlockBreaking.canReachToPlace(companion, foot) || !BlockBreaking.canReachToPlace(companion, head)) {
                    continue;
                }
                double d = Vec3.atCenterOf(head).distanceToSqr(Vec3.atCenterOf(ownerBed));
                if (d < bestDist) {
                    bestDist = d;
                    best = new BlockPos[] {foot.immutable(), head.immutable()};
                    bestDir = dir;
                }
            }
        }
        if (best == null) {
            return false;
        }
        BlockState footState = block.defaultBlockState().setValue(AbstractBedBlock.FACING, bestDir)
                .setValue(AbstractBedBlock.PART, BedPart.FOOT);
        BlockState headState = footState.setValue(AbstractBedBlock.PART, BedPart.HEAD);
        if (!BlockBreaking.mayPlace(companion, level, best[0], footState) || !BlockBreaking.mayPlace(companion, level, best[1], headState)) {
            return false;
        }
        bed.shrink(1);
        BlockBreaking.clearForPlace(companion, level, best[1]);
        BlockBreaking.place(companion, level, best[0], footState);
        level.setBlockAndUpdate(best[1], headState);
        companion.setHomeBed(best[1]);
        companion.tellOwner(Component.translatable("soulfellow.home.bed"));
        return true;
    }

    private static BlockPos[] ownerBedCells(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof AbstractBedBlock)) {
            return new BlockPos[] {pos};
        }
        Direction facing = state.getValue(AbstractBedBlock.FACING);
        BlockPos other = state.getValue(AbstractBedBlock.PART) == BedPart.FOOT ? pos.relative(facing) : pos.relative(facing.getOpposite());
        return new BlockPos[] {pos, other};
    }

    private static boolean near(BlockPos pos, BlockPos[] taken) {
        for (BlockPos t : taken) {
            if (t.closerThan(pos, 1.5)) {
                return true; // chừa một khe giữa hai giường
            }
        }
        return false;
    }

    private static boolean spot(Level level, BlockPos pos) {
        return BlockBreaking.freeToPlace(level, pos) && BlockBreaking.freeToPlace(level, pos.above())
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && level.getEntitiesOfClass(Player.class, new AABB(pos)).isEmpty();
    }

    private static ItemStack findBed(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && Block.byItem(stack.getItem()) instanceof BedBlock) {
                return stack;
            }
        }
        return null;
    }

    // Giường Len: 3 Len cùng màu trên 3 Ván, cần Bàn chế tạo. Ván xẻ từ Khúc gỗ khi thiếu.
    public static boolean craftWoolBed(SoulfellowEntity companion, ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        ItemStack wool = null;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(ItemTags.WOOL) && CompanionCrafting.count(bag, s -> ItemStack.isSameItem(s, stack)) >= 3) {
                wool = stack;
                break;
            }
        }
        if (wool == null || !CompanionProgression.makePlanks(companion, level, 3)
                || !CompanionCrafting.ensureTable(companion, level)) {
            return false;
        }
        ItemStack plank = CompanionCrafting.findStack(bag, s -> s.is(ItemTags.PLANKS));
        if (plank == null) {
            return false;
        }
        ItemStack oneWool = wool.copyWithCount(1);
        ItemStack onePlank = plank.copyWithCount(1);
        List<ItemStack> grid = new ArrayList<>(List.of(oneWool, oneWool.copy(), oneWool.copy(),
                onePlank, onePlank.copy(), onePlank.copy()));
        ItemStack result = CompanionCrafting.result(level, 3, 2, grid);
        if (result.isEmpty() || !(Block.byItem(result.getItem()) instanceof BedBlock)) {
            return false;
        }
        if (!CompanionCrafting.take(bag, s -> ItemStack.isSameItem(s, oneWool), 3)
                || !CompanionCrafting.take(bag, s -> ItemStack.isSameItem(s, onePlank), 3)) {
            return false;
        }
        CompanionCrafting.give(companion, result);
        return true;
    }

    // ---------- Phát quang quanh nhà ----------

    // Khối kế tiếp nên dọn quanh nhà: cỏ, dương xỉ, bụi khô (cây cỏ "thay được") hoặc khúc gỗ của cây tự nhiên.
    public static boolean shouldClear(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state,
                                      java.util.function.BiPredicate<BlockPos, BlockState> naturalLog) {
        GlobalPos home = companion.getHome();
        if (home == null || level.dimension() != home.dimension()) {
            return false;
        }
        BlockPos center = home.pos();
        int r = cfg().clearRadius;
        if (Math.abs(pos.getX() - center.getX()) > r || Math.abs(pos.getZ() - center.getZ()) > r
                || pos.getY() < center.getY() - 3 || pos.getY() > center.getY() + 12) {
            return false;
        }
        boolean grass = BlockBreaking.isPlant(level, pos, state) && state.canBeReplaced();
        if (!grass && !naturalLog.test(pos, state)) {
            return false;
        }
        return BlockBreaking.mayBreak(companion, level, pos, state);
    }
}
