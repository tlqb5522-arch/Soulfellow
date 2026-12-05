package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.TrapDoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.pathfinder.Path;

// A8d: leo thang dây, dây leo, giàn giáo (mọi ô trong thẻ block "climbable") như người chơi.
// Bộ tìm đường mặt đất không có cạnh dọc, nên goal này lo phần dọc: khi chủ ở cao hơn / thấp hơn từ 2 khối
// mà đường bộ không tới được, tìm cột leo gần đó dẫn tới tầm chủ, đi tới chân (hoặc đỉnh) cột, leo, rồi bước ra.
// - Leo lên: đứng trong ô leo, nhấn nhảy (như giữ phím nhảy / tiến vào thang); thang tự nâng lên 0.2 khối mỗi tick.
// - Leo xuống: bước vào ô leo ở đỉnh cột rồi để trọng lực kéo xuống; game tự hạ tốc độ rơi trên thang.
// - Cửa sập gỗ đóng ngay trên đỉnh cột: mở ra khi tới nơi, đóng lại sau khi bước ra (cửa sắt thì bỏ qua).
// Chỉ chạy khi lệnh là FOLLOW. Ưu tiên 2 (trên Follow 3, dưới chiến đấu).
public class CompanionClimbGoal extends Goal {
    private enum Phase { APPROACH, CLIMB, EXIT }

    private static final int CHECK_INTERVAL = 10;
    private static final int SEARCH_RADIUS = 10;
    private static final int MAX_COLUMN = 512;   // chỉ để chặn vòng lặp vô hạn; cao hơn chiều cao thế giới nên coi như không giới hạn
    private static final double MIN_HEIGHT_GAP = 2.0;
    private static final double MAX_OWNER_DISTANCE = 32.0;
    private static final int GIVE_UP_TICKS = 500;
    private static final int REPATH_TICKS = 10;
    private static final double NEAR_ENTRY = 1.8;      // gần ô thang hơn thế (khối) thì bước thẳng vào

    private final SoulfellowEntity companion;
    private Player owner;
    private Phase phase;
    private int checkTimer;
    private int totalTicks;
    private int repathTimer;
    private boolean finished;

    private boolean goingUp;
    private BlockPos entry;     // ô leo gần mình để bước vào
    private int topY;           // ô leo cao nhất của cột
    private int bottomY;        // ô leo thấp nhất của cột
    private BlockPos openedTrapdoor;
    private BlockPos trapCell;  // đi xuống: cửa sập gỗ che đỉnh cột (null nếu không có)
    private BlockPos exitCell;  // đi xuống: ô trống cạnh chân thang để bước ra
    private String reason = "";   // lý do lần xét gần nhất không leo (hiện ở /companion debug)

    public String debugReason() {
        return reason;
    }

    public CompanionClimbGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.isPassenger()
                || companion.isQuarantined() || companion.getCommand() != Command.FOLLOW || companion.isInWater()) {
            reason = "state";
            return false;
        }
        Player found = companion.getOwnerPlayer();
        if (found == null || found.isSpectator() || found.level() != level) {
            reason = "no owner";
            return false;
        }
        double gap = found.getY() - companion.getY();
        double dx = found.getX() - companion.getX();
        double dz = found.getZ() - companion.getZ();
        if (Math.abs(gap) < MIN_HEIGHT_GAP) {
            reason = "gap<2";
            return false;
        }
        if (dx * dx + dz * dz > MAX_OWNER_DISTANCE * MAX_OWNER_DISTANCE) {
            reason = "far";
            return false;
        }
        if (!companion.onGround() && !companion.onClimbable()) {
            reason = "air";
            return false;
        }
        // Đường bộ tới được chủ thì không cần leo.
        Path direct = companion.getNavigation().createPath(found, 0);
        if (direct != null && direct.canReach()) {
            reason = "walkable";
            return false;
        }
        if (!findColumn(level, found, gap > 0)) {
            return false;
        }
        reason = "climb";
        this.owner = found;
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && totalTicks < GIVE_UP_TICKS && owner != null && owner.isAlive()
                && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isInWater();
    }

    @Override
    public void start() {
        totalTicks = 0;
        repathTimer = 0;
        finished = false;
        exitCell = null;
        phase = companion.onClimbable() ? Phase.CLIMB : Phase.APPROACH;
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        if (companion.level() instanceof ServerLevel level) {
            closeTrapdoor(level);
        }
        owner = null;
        entry = null;
        trapCell = null;
        phase = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || entry == null) {
            finished = true;
            return;
        }
        totalTicks++;
        reason = "run:" + phase.name().toLowerCase();
        double cx = entry.getX() + 0.5;
        double cz = entry.getZ() + 0.5;
        switch (phase) {
            case APPROACH -> {
                if (companion.onClimbable()) {
                    phase = Phase.CLIMB;
                    return;
                }
                double hx = cx - companion.getX();
                double hz = cz - companion.getZ();
                boolean near = hx * hx + hz * hz < NEAR_ENTRY * NEAR_ENTRY;
                if (trapCell != null) {
                    // Đi xuống qua cửa sập che đỉnh cột: tới sát thì mở cửa, rồi bước vào ô cửa (rơi 1 khối xuống thang).
                    if (near && Math.abs(trapCell.getY() + 1 - companion.getY()) < 1.5) {
                        companion.getNavigation().stop();
                        if (openTrapdoorAt(level, trapCell)) {
                            companion.getMoveControl().setWantedPosition(cx, trapCell.getY(), cz, 1.0);
                        }
                    } else if (--repathTimer <= 0) {
                        repathTimer = REPATH_TICKS;
                        companion.getNavigation().moveTo(cx, trapCell.getY() + 1, cz, 1.0);
                    }
                    return;
                }
                // Đường bộ chỉ dẫn tới sát ô thang (sai số 1 khối); tới gần thì tự bước thẳng vào ô thang.
                if (near && Math.abs(entry.getY() - companion.getY()) < 1.5) {
                    companion.getNavigation().stop();
                    companion.getMoveControl().setWantedPosition(cx, entry.getY(), cz, 1.0);
                } else if (--repathTimer <= 0) {
                    repathTimer = REPATH_TICKS;
                    companion.getNavigation().moveTo(cx, entry.getY(), cz, 1.0);
                }
            }
            case CLIMB -> {
                if (!companion.onClimbable()) {
                    // Rơi khỏi thang, hoặc tới đỉnh / đáy: xử lý ở EXIT, chưa tới nơi thì quay lại APPROACH.
                    phase = reachedEnd() ? Phase.EXIT : Phase.APPROACH;
                    return;
                }
                // Trên thang không đi bộ: bỏ lệnh di chuyển (MoveControl sẽ quay ngẫu nhiên khi đích nằm ngay trên đầu
                // rồi đi ngang ra khỏi cột thang), đứng im quay mặt vào tường như người chơi bám thang.
                companion.getNavigation().stop();
                companion.getMoveControl().setWait();
                companion.setSpeed(0.0F);
                faceWall(level);
                if (goingUp) {
                    companion.getJumpControl().jump(); // giữ phím nhảy: thang tự nâng 0.2 khối mỗi tick
                    if (companion.getY() >= topY - 0.5) {
                        openTrapdoorAt(level, new BlockPos(entry.getX(), topY + 1, entry.getZ()));
                    }
                    if (companion.getY() >= topY + 0.5) {
                        phase = Phase.EXIT;
                    }
                } else {
                    // Đi xuống: trọng lực kéo, game tự hạ tốc độ rơi trên thang.
                    if (trapCell != null && companion.getY() <= trapCell.getY() - 0.8) {
                        closeTrapdoor(level); // đã xuống dưới cửa sập: đóng lại như người chơi
                    }
                    if (companion.getY() <= bottomY + 0.5) {
                        phase = Phase.EXIT;
                    }
                }
            }
            case EXIT -> {
                if (companion.onGround() && !companion.onClimbable() && reachedEnd()) {
                    finished = true;
                    return;
                }
                if (goingUp) {
                    // Lên đỉnh thì bước ra về phía chủ, nhảy qua mép sàn.
                    companion.getMoveControl().setWantedPosition(owner.getX(), topY + 1.0, owner.getZ(), 1.0);
                    if (companion.onGround()) {
                        companion.getJumpControl().jump();
                    }
                    return;
                }
                // Xuống tới đáy: bước ra ô trống cạnh chân thang (gần chủ nhất), không đi thẳng về phía chủ:
                // chủ ở sau bức tường dựng thang thì đi thẳng là đẩy vào tường, mà đẩy vào tường khi còn bám thang
                // thì game cho leo lên (như người chơi đi vào thang), nên com leo ngược lên.
                if (exitCell == null) {
                    exitCell = findExitCell(level);
                }
                if (exitCell == null) {
                    finished = true;
                    return;
                }
                companion.getMoveControl().setWantedPosition(exitCell.getX() + 0.5, exitCell.getY(), exitCell.getZ() + 0.5, 1.0);
            }
        }
    }

    // Ô bước ra ở đáy cột: cạnh ngang ô thang dưới cùng, đủ chỗ đứng (chân, đầu trống), có nền hoặc nước bên dưới;
    // chọn ô gần chủ nhất.
    private BlockPos findExitCell(ServerLevel level) {
        BlockPos base = new BlockPos(entry.getX(), bottomY, entry.getZ());
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            BlockPos cell = base.relative(dir);
            if (!open(level, cell) || !open(level, cell.above())) {
                continue;
            }
            BlockPos below = cell.below();
            boolean floor = !level.getBlockState(below).getCollisionShape(level, below).isEmpty()
                    || !level.getFluidState(cell).isEmpty() || !level.getFluidState(below).isEmpty();
            if (!floor) {
                continue;
            }
            double dist = owner.distanceToSqr(cell.getX() + 0.5, cell.getY(), cell.getZ() + 0.5);
            if (dist < bestDist) {
                bestDist = dist;
                best = cell;
            }
        }
        return best;
    }

    private static boolean open(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty() && !level.getFluidState(pos).is(net.minecraft.tags.FluidTags.LAVA);
    }

    // Quay mặt vào tường phía sau thang dây (thang quay mặt ra ngoài, người bám thang nhìn vào tường).
    private void faceWall(ServerLevel level) {
        BlockState state = level.getBlockState(companion.blockPosition());
        if (state.hasProperty(LadderBlock.FACING)) {
            float yaw = state.getValue(LadderBlock.FACING).getOpposite().toYRot();
            companion.setYRot(yaw);
            companion.yBodyRot = yaw;
            companion.setYHeadRot(yaw);
        }
    }

    private boolean reachedEnd() {
        return goingUp ? companion.getY() >= topY + 0.5 : companion.getY() <= bottomY + 0.9;
    }

    // ---------- Tìm cột leo ----------

    private static boolean isClimbable(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).is(BlockTags.CLIMBABLE);
    }

    // Chọn cột leo gần nhất dẫn tới tầm chủ. Lên: chân cột ở tầm mình, đỉnh cột ngang sàn chủ.
    // Xuống: đỉnh cột ở tầm mình, đáy cột ngang chỗ chủ đứng.
    private boolean findColumn(ServerLevel level, Player target, boolean up) {
        BlockPos base = companion.blockPosition();
        int ownerY = target.blockPosition().getY();
        double best = Double.MAX_VALUE;
        int cells = 0;
        int fitting = 0;
        int nearestTop = Integer.MIN_VALUE;
        BlockPos bestEntry = null;
        BlockPos bestTrap = null;
        int bestTop = 0;
        int bestBottom = 0;
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos pos = base.offset(dx, dy, dz);
                    if (!isClimbable(level, pos)) {
                        continue;
                    }
                    cells++;
                    int top = pos.getY();
                    while (top - pos.getY() < MAX_COLUMN && isClimbable(level, new BlockPos(pos.getX(), top + 1, pos.getZ()))) {
                        top++;
                    }
                    int bottom = pos.getY();
                    while (pos.getY() - bottom < MAX_COLUMN && isClimbable(level, new BlockPos(pos.getX(), bottom - 1, pos.getZ()))) {
                        bottom--;
                    }
                    boolean fits = up
                            ? bottom >= base.getY() - 1 && Math.abs(top + 1 - ownerY) <= 2
                            : top <= base.getY() + 1 && Math.abs(bottom - ownerY) <= 2;
                    if (!fits) {
                        nearestTop = top;
                        continue;
                    }
                    fitting++;
                    double dist = pos.distSqr(base);
                    if (dist >= best) {
                        continue;
                    }
                    // Đi xuống mà cửa sập gỗ che đỉnh cột thì vào từ trên cửa; không thì vào ô thang trên cùng.
                    BlockPos cover = new BlockPos(pos.getX(), top + 1, pos.getZ());
                    boolean viaTrap = !up && level.getBlockState(cover).is(BlockTags.WOODEN_TRAPDOORS);
                    // Phải có đường bộ tới ô vào (hoặc tới chỗ đứng ngay trên cửa sập).
                    Path toEntry = companion.getNavigation().createPath(viaTrap ? cover.above() : pos, viaTrap ? 2 : 1);
                    if (toEntry == null) {
                        continue;
                    }
                    best = dist;
                    bestTrap = viaTrap ? cover : null;
                    bestEntry = pos;
                    bestTop = top;
                    bestBottom = bottom;
                }
            }
        }
        if (bestEntry == null) {
            reason = cells == 0 ? "no ladder"
                    : fitting == 0 ? "ladder top y" + (nearestTop + 1) + " vs you y" + ownerY
                    : "no path to ladder";
            return false;
        }
        this.goingUp = up;
        this.trapCell = bestTrap;
        this.entry = bestTrap != null ? bestTrap : up ? new BlockPos(bestEntry.getX(), bestBottom, bestEntry.getZ()) : new BlockPos(bestEntry.getX(), bestTop, bestEntry.getZ());
        this.topY = bestTop;
        this.bottomY = bestBottom;
        return true;
    }

    // ---------- Cửa sập trên đỉnh cột ----------

    // Mở cửa sập gỗ tại pos (nếu có và đang đóng). Trả về true khi cửa đã mở sẵn sàng (hoặc không có cửa sập nào chặn).
    private boolean openTrapdoorAt(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.is(BlockTags.WOODEN_TRAPDOORS) || !state.hasProperty(TrapDoorBlock.OPEN)) {
            return true;
        }
        if (state.getValue(TrapDoorBlock.OPEN)) {
            return true;
        }
        level.setBlock(pos, state.setValue(TrapDoorBlock.OPEN, true), Block.UPDATE_ALL);
        level.playSound(null, pos, SoundEvents.WOODEN_TRAPDOOR_OPEN, SoundSource.BLOCKS, 1.0F,
                level.getRandom().nextFloat() * 0.1F + 0.9F);
        level.gameEvent(companion, GameEvent.BLOCK_OPEN, pos);
        openedTrapdoor = pos;
        return true;
    }

    private void closeTrapdoor(ServerLevel level) {
        if (openedTrapdoor == null) {
            return;
        }
        BlockState state = level.getBlockState(openedTrapdoor);
        if (state.is(BlockTags.WOODEN_TRAPDOORS) && state.hasProperty(TrapDoorBlock.OPEN) && state.getValue(TrapDoorBlock.OPEN)) {
            level.setBlock(openedTrapdoor, state.setValue(TrapDoorBlock.OPEN, false), Block.UPDATE_ALL);
            level.playSound(null, openedTrapdoor, SoundEvents.WOODEN_TRAPDOOR_CLOSE, SoundSource.BLOCKS, 1.0F,
                    level.getRandom().nextFloat() * 0.1F + 0.9F);
            level.gameEvent(companion, GameEvent.BLOCK_CLOSE, openedTrapdoor);
        }
        openedTrapdoor = null;
    }
}
