package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.personality.Trait;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.phys.Vec3;

// Beta 1: bắc cầu và dựng cột nhảy lên (movement.bridge), như người chơi, bằng khối lót trong túi (soulfellow:filler_blocks).
// - Bắc cầu: chủ ngang tầm (chênh dưới 2 khối) ở bên kia vực, đường bộ không tới: ra mép, nhìn chéo xuống, đặt khối
//   ra trước mép rồi bước lên, liên tục như bắc cầu kiểu Bedrock (không ngồi). Qua nước thì bơi như cũ; chỉ com
//   Sợ nước mới bắc cầu qua nước. Hố nhảy qua được (GapJump, 1–3 khối có lấy đà) thì không bắc. Chỉ bắc qua vực thật (sâu từ 2 khối), chủ trong 14 khối, cầu đưa lại gần chủ.
//   Cầu ngắn (≤ 4 khối) sang tới bờ thì đập lấy lại khối; cầu dài để lại làm đường về.
// - Dựng cột: chủ ở cao hơn từ 2 khối, không có thang (CompanionClimbGoal lo thang): tới chân vách ngay dưới mép chỗ chủ,
//   nhảy lên và đặt khối dưới chân tới ngang chủ, rồi bước sang mép. Cột để lại (đường quay xuống; đập từ trên thì
//   khối rơi nằm trên phần cột còn lại, ngoài tầm nhặt, như người chơi).
// Không giới hạn chiều cao cột, miễn đủ khối. Cầu dài tối đa 48 khối.
public class CompanionBridgeGoal extends Goal {
    private enum Mode { BRIDGE, PILLAR }
    private enum Phase { GOTO, BRIDGE, PILLAR, STEP_OVER, TAKE_BACK }

    private static final int CHECK_INTERVAL = 20;
    private static final int OWNER_RANGE = 24;
    // Chủ xa hơn tầm tìm đường thì đường "không tới" chỉ vì xa, chưa chắc có vực: đi theo lại gần trước đã.
    private static final int BRIDGE_OWNER_RANGE = 14;
    private static final int TAKE_BACK_MAX = 4;   // cầu ngắn (≤ 4 khối, với tới hết từ bờ bên kia) thì đập lấy lại
    private static final int SEARCH_RADIUS = 8;
    private static final int MAX_BRIDGE = 48;
    private static final int PATH_CHECKS = 4;
    private static final int GIVE_UP_TICKS = 2400;
    private static final int STEP_TIMEOUT = 60;

    // Bắc cầu: đứng ở `stand`, đi theo `dir`, `length` ô cần lót. Dựng cột: chân cột `stand`, bước sang `exit` ở trên.
    private record Plan(Mode mode, BlockPos stand, Direction dir, int length, BlockPos exit) {}

    private final SoulfellowEntity companion;
    private Player owner;
    private Plan plan;
    private Phase phase;
    private int checkTimer;
    private int ticks;
    private int phaseTicks;
    private int placed;
    private boolean finished;
    private BlockPos stepTarget;
    private boolean lastStep;           // bước này lên tới bờ bên kia
    private final List<BlockPos> laid = new ArrayList<>(); // khối cầu đã đặt (để đập lấy lại)
    private String reason = "";

    public CompanionBridgeGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    public String debugReason() {
        return reason;
    }

    // ---------- Xét ----------

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        reason = "";
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.isPassenger()
                || companion.isQuarantined() || companion.getCommand() != Command.FOLLOW || companion.isInWater()
                || !companion.onGround() || companion.getTarget() != null || companion.isUsingItem()) {
            return false;
        }
        Player found = companion.getOwnerPlayer();
        if (found == null || found.isSpectator() || found.level() != level || !found.onGround()) {
            return false;
        }
        double dx = found.getX() - companion.getX();
        double dz = found.getZ() - companion.getZ();
        if (dx * dx + dz * dz > BRIDGE_OWNER_RANGE * BRIDGE_OWNER_RANGE) {
            return false;
        }
        double gap = found.getY() - companion.getY();
        if (gap <= -2.0) {
            return false; // chủ ở dưới: CompanionDescendGoal lo
        }
        boolean hydrophobic = companion.strength(Trait.HYDROPHOBIC) > 0.0F;
        Path direct = companion.getNavigation().createPath(found, 0);
        if (direct != null && direct.canReach() && !(hydrophobic && crossesWater(direct))) {
            return false;
        }
        this.owner = found;
        int blocks = fillerCount();
        Plan chosen = gap >= 2.0 ? findPillar(level, blocks) : findBridge(level, blocks, hydrophobic);
        if (chosen == null) {
            reason = gap >= 2.0 ? "no pillar spot" : "no bridge";
            return false;
        }
        this.plan = chosen;
        return true;
    }

    private static boolean crossesWater(Path path) {
        for (int i = 0; i < path.getNodeCount(); i++) {
            if (path.getNode(i).type == PathType.WATER) {
                return true;
            }
        }
        return false;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && ticks < GIVE_UP_TICKS && owner != null && owner.isAlive() && !companion.isDowned()
                && companion.getCommand() == Command.FOLLOW && companion.getTarget() == null;
    }

    @Override
    public void start() {
        ticks = 0;
        placed = 0;
        finished = false;
        stepTarget = null;
        lastStep = false;
        laid.clear();
        setPhase(Phase.GOTO);
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        owner = null;
        plan = null;
        phase = null;
        reason = "";
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    // ---------- Chạy ----------

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level)) {
            finished = true;
            return;
        }
        ticks++;
        phaseTicks++;
        reason = plan.mode().name().toLowerCase() + ":" + phase.name().toLowerCase();
        switch (phase) {
            case GOTO -> tickGoto();
            case BRIDGE -> tickBridge(level);
            case PILLAR -> tickPillar(level);
            case STEP_OVER -> tickStepOver();
            case TAKE_BACK -> tickTakeBack(level);
        }
    }

    private void tickGoto() {
        BlockPos stand = plan.stand();
        double hx = stand.getX() + 0.5 - companion.getX();
        double hz = stand.getZ() + 0.5 - companion.getZ();
        if (hx * hx + hz * hz < 0.15 && companion.blockPosition().getY() == stand.getY() && companion.onGround()) {
            companion.getNavigation().stop();
            setPhase(plan.mode() == Mode.BRIDGE ? Phase.BRIDGE : Phase.PILLAR);
            return;
        }
        if (phaseTicks > 300) {
            finished = true;
            return;
        }
        if (hx * hx + hz * hz < 2.0) {
            companion.getMoveControl().setWantedPosition(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 0.7);
        } else if (phaseTicks % 10 == 1) {
            companion.getNavigation().moveTo(stand.getX() + 0.5, stand.getY(), stand.getZ() + 0.5, 1.0);
        }
    }

    // Bắc cầu: nhìn chéo xuống ô trước mép, đặt khối, bước lên; tới bờ bên kia (nền có sẵn) thì xong.
    private void tickBridge(ServerLevel level) {
        if (stepTarget != null) {
            walkStep();
            return;
        }
        if (!companion.onGround() || phaseTicks < 4) {
            return;
        }
        phaseTicks = 0;
        BlockPos feet = companion.blockPosition();
        BlockPos ahead = feet.relative(plan.dir());
        BlockPos floor = ahead.below();
        if (!passable(level, ahead) || !passable(level, ahead.above())) {
            finished = true; // vướng: lần xét sau tìm đường khác
            return;
        }
        if (landSolid(level, floor)) {
            lastStep = placed > 0; // đã lót xong, ô trước là bờ bên kia
        } else if (placed >= plan.length() + 2 || !placeFiller(level, floor, true)) {
            finished = true;
            return;
        } else {
            placed++;
            laid.add(floor.immutable());
        }
        stepTarget = ahead;
    }

    // Dựng cột: đứng giữa ô, nhảy, lên tới đỉnh cú nhảy thì đặt khối vào ô chân cũ; tới ngang chủ thì bước sang mép.
    private void tickPillar(ServerLevel level) {
        BlockPos column = plan.stand();
        int targetY = plan.exit().getY();
        if (companion.onGround() && companion.blockPosition().getY() >= targetY) {
            setPhase(Phase.STEP_OVER);
            return;
        }
        if (phaseTicks > 40 * (targetY - column.getY() + 2)) {
            finished = true;
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(column.getX() + 0.5, companion.getY() - 1.0, column.getZ() + 0.5);
        int feetY = Math.max(column.getY(), (int) Math.floor(companion.getY() + 0.01));
        if (companion.onGround()) {
            BlockPos feet = new BlockPos(column.getX(), companion.getBlockY(), column.getZ());
            if (!passable(level, feet.above(2))) {
                finished = true; // trần thấp: không nhảy lên được
                return;
            }
            companion.getMoveControl().setWantedPosition(column.getX() + 0.5, companion.getY(), column.getZ() + 0.5, 0.5);
            companion.getJumpControl().jump();
            return;
        }
        // Đang ở trên không: đủ cao thì đặt khối vào ô chân cũ (ngay dưới mình).
        BlockPos under = new BlockPos(column.getX(), feetY - 1, column.getZ());
        if (companion.getY() >= under.getY() + 1.05 && needsBlock(level, under) && under.getY() >= column.getY()) {
            if (!placeFiller(level, under, false)) {
                finished = true;
            }
        }
    }

    private void tickStepOver() {
        BlockPos exit = plan.exit();
        companion.getMoveControl().setWantedPosition(exit.getX() + 0.5, exit.getY(), exit.getZ() + 0.5, 0.6);
        if (companion.blockPosition().equals(exit) && companion.onGround()) {
            finished = true;
            companion.gainTeamwork(1.0F); // dựng cột lên tới chỗ chủ
        } else if (phaseTicks > STEP_TIMEOUT) {
            finished = true;
        }
    }

    // Cầu ngắn: sang tới bờ rồi thì quay lại đập từng khối đã đặt, nhặt vào túi (như người chơi đứng ở mép đập lại).
    private void tickTakeBack(ServerLevel level) {
        if (laid.isEmpty() || phaseTicks > 200) {
            finished = true;
            return;
        }
        BlockPos pos = laid.get(0);
        BlockState state = level.getBlockState(pos);
        if (state.isAir() || !CompanionPickup.isFillerBlock(new ItemStack(state.getBlock().asItem()))) {
            laid.remove(0);
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (!BlockBreaking.canHit(companion, level, pos)) {
            laid.remove(0); // ngoài tầm với: để lại
            return;
        }
        if (phaseTicks % 8 != 0) {
            return; // nhịp đập như người chơi
        }
        ItemStack item = new ItemStack(state.getBlock().asItem());
        if (level.destroyBlock(pos, false, companion)) {
            companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            ItemStack left = companion.getBag().addItem(item);
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
        laid.remove(0);
    }

    private void walkStep() {
        companion.getMoveControl().setWantedPosition(stepTarget.getX() + 0.5, stepTarget.getY(), stepTarget.getZ() + 0.5, 0.6);
        if (companion.blockPosition().equals(stepTarget) && companion.onGround()) {
            stepTarget = null;
            phaseTicks = 0;
            if (lastStep) {
                companion.gainTeamwork(1.0F); // bắc cầu sang tới chỗ chủ
                if (!laid.isEmpty() && laid.size() <= TAKE_BACK_MAX) {
                    java.util.Collections.reverse(laid); // gần mình trước
                    setPhase(Phase.TAKE_BACK);
                } else {
                    finished = true; // cầu dài thì để lại làm đường về
                }
            }
        } else if (phaseTicks++ > STEP_TIMEOUT) {
            finished = true;
        }
    }

    // ---------- Tìm chỗ ----------

    // Mép bắc cầu: ô đứng được gần mình, ô kế theo hướng về phía chủ không có nền; dọc theo hướng đó đếm số ô cần lót
    // tới khi gặp nền có sẵn. Cầu thẳng theo trục, chọn chỗ mà bờ bên kia gần chủ nhất.
    private Plan findBridge(ServerLevel level, int blocks, boolean overWater) {
        BlockPos base = companion.blockPosition();
        List<Plan> candidates = new ArrayList<>();
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos stand = base.offset(dx, dy, dz);
                    if (!standable(level, stand)) {
                        continue;
                    }
                    for (Direction dir : Direction.Plane.HORIZONTAL) {
                        int length = gapLength(level, stand, dir, overWater);
                        if (length > 0 && length <= GapJump.MAX_GAP && jumpable(level, stand, dir, length)) {
                            continue; // nhảy qua được (GapJump, có lấy đà): khỏi bắc cầu
                        }
                        if (length > 0 && length <= blocks && length <= MAX_BRIDGE
                                && stand.relative(dir, length + 1).distToCenterSqr(owner.position())
                                        < stand.distToCenterSqr(owner.position()) - 4.0) { // cầu phải đưa mình lại gần chủ
                            candidates.add(new Plan(Mode.BRIDGE, stand.immutable(), dir, length, null));
                        }
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(p -> bridgeScore(p, base)));
        return firstReachable(candidates, base);
    }

    // Số ô cần lót từ mép tới bờ bên kia; 0 nếu không phải mép hoặc không có bờ (vướng, quá dài).
    private int gapLength(ServerLevel level, BlockPos stand, Direction dir, boolean overWater) {
        int length = 0;
        for (int k = 1; k <= MAX_BRIDGE + 1; k++) {
            BlockPos feet = stand.relative(dir, k);
            BlockPos floor = feet.below();
            if (!passable(level, feet) || !passable(level, feet.above()) || !level.getFluidState(feet).isEmpty()) {
                return 0;
            }
            if (landSolid(level, floor)) {
                return length;
            }
            if (landSolid(level, floor.below()) && level.getFluidState(floor).isEmpty()) {
                return 0; // chỉ trũng 1 khối: bước xuống rồi nhảy lên được, không phải vực
            }
            boolean water = level.getFluidState(floor).is(FluidTags.WATER);
            if ((water && !overWater) || level.getFluidState(floor).is(FluidTags.LAVA)) {
                return 0; // qua nước thì bơi (trừ com Sợ nước); không bắc cầu trên dung nham
            }
            length++;
        }
        return 0;
    }

    // Hố này nhảy qua được như người chơi (đứng mép, đi bộ hay chạy nhanh lấy đà) thì không bắc cầu.
    private boolean jumpable(ServerLevel level, BlockPos stand, Direction dir, int gap) {
        for (int dy : GapJump.LANDING_DY) {
            if (GapJump.planFor(companion, level, stand, dir, gap, dy) != null) {
                return true;
            }
        }
        return false;
    }

    private double bridgeScore(Plan p, BlockPos base) {
        BlockPos far = p.stand().relative(p.dir(), p.length() + 1);
        return far.distToCenterSqr(owner.position()) + 0.5 * p.stand().distSqr(base) + p.length();
    }

    // Chân cột: ô đứng được gần mình, cột trống thẳng lên tới ngang chủ (+2 cho đầu), ở trên có ô đứng được cạnh bên
    // (mép chỗ chủ). Chọn chỗ mà ô bước sang gần chủ nhất.
    private Plan findPillar(ServerLevel level, int blocks) {
        BlockPos base = companion.blockPosition();
        int topY = owner.getBlockY();
        List<Plan> candidates = new ArrayList<>();
        for (int dx = -SEARCH_RADIUS; dx <= SEARCH_RADIUS; dx++) {
            for (int dz = -SEARCH_RADIUS; dz <= SEARCH_RADIUS; dz++) {
                for (int dy = -2; dy <= 1; dy++) {
                    BlockPos stand = base.offset(dx, dy, dz);
                    int height = topY - stand.getY();
                    if (height < 2 || height > blocks || !standable(level, stand) || !clearColumn(level, stand, topY + 1)) {
                        continue;
                    }
                    for (Direction dir : Direction.Plane.HORIZONTAL) {
                        BlockPos exit = new BlockPos(stand.getX(), topY, stand.getZ()).relative(dir);
                        if (standable(level, exit)) {
                            candidates.add(new Plan(Mode.PILLAR, stand.immutable(), dir, height, exit));
                        }
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(p -> p.exit().distToCenterSqr(owner.position())
                + 0.5 * p.stand().distSqr(base)));
        return firstReachable(candidates, base);
    }

    private static boolean clearColumn(ServerLevel level, BlockPos stand, int topY) {
        for (int y = stand.getY(); y <= topY + 1; y++) {
            BlockPos pos = new BlockPos(stand.getX(), y, stand.getZ());
            if (!passable(level, pos) || !level.getFluidState(pos).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    private Plan firstReachable(List<Plan> candidates, BlockPos base) {
        int checks = 0;
        for (Plan candidate : candidates) {
            if (candidate.stand().equals(base)) {
                return candidate;
            }
            if (checks++ >= PATH_CHECKS) {
                break;
            }
            Path path = companion.getNavigation().createPath(candidate.stand(), 0);
            if (path != null && path.canReach()) {
                return candidate;
            }
        }
        return null;
    }

    // ---------- Khối ----------

    private boolean placeFiller(ServerLevel level, BlockPos pos, boolean allowWater) {
        SimpleContainer bag = companion.getBag();
        for (int i : CompanionPickup.fillerOrder(bag)) { // đá kén chọn dùng trước
            ItemStack stack = bag.getItem(i);
            if (!CompanionPickup.isFillerBlock(stack)) {
                continue;
            }
            BlockState state = Block.byItem(stack.getItem()).defaultBlockState();
            if (state.getBlock() instanceof FallingBlock || !BlockBreaking.canReachToPlace(companion, pos)
                    || !BlockBreaking.mayPlace(companion, level, pos, state, allowWater)) {
                continue;
            }
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos)); // nhìn chéo xuống chỗ đặt
            stack.shrink(1);
            BlockBreaking.place(companion, level, pos, state);
            return true;
        }
        return false;
    }

    private int fillerCount() {
        SimpleContainer bag = companion.getBag();
        int n = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (CompanionPickup.isFillerBlock(stack) && !(Block.byItem(stack.getItem()) instanceof FallingBlock)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    // Ô cần lót: trống hoặc nước (không có nền đứng được).
    private static boolean needsBlock(Level level, BlockPos floor) {
        return !landSolid(level, floor);
    }

    private static boolean landSolid(Level level, BlockPos floor) {
        return !level.getBlockState(floor).getCollisionShape(level, floor).isEmpty();
    }

    private static boolean standable(Level level, BlockPos pos) {
        return passable(level, pos) && passable(level, pos.above()) && level.getFluidState(pos).isEmpty()
                && landSolid(level, pos.below());
    }

    private static boolean passable(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && !level.getFluidState(pos).is(FluidTags.LAVA);
    }
}
