package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;

// Beta 1: xuống chỗ sâu theo chủ (thiết kế "Xuống chỗ sâu theo chủ").
// Chủ đã xuống vực / hang sâu (thấp hơn từ 4 khối), đường bộ không tới, không có thang (CompanionClimbGoal lo),
// nhảy thì nguy hiểm: com tự tạo đường như người chơi, theo thứ tự:
//   0. Mặc đủ bộ trang trí Xoắn ốc / Làn gió (Trimlight): ra mép rồi nhảy xuống luôn.
//   1. Thuốc rơi chậm: đi ra mép, uống, bước xuống.
//   2. Xô nước: đổ ra ô trống trước mép thành thác, chờ thác chảy tới đáy rồi bước vào, chìm theo dòng xuống.
//      Thác để lại (đường bơi ngược lên); com còn xô rỗng, gặp nguồn nước thì múc lại (CompanionClutch).
//   3. Xếp khối bậc: từ mép, mỗi bậc đặt khối dưới chỗ sẽ bước (kèm khối đỡ khi cần), bước xuống từng bậc.
//   4. Đào bậc thang ngay chỗ đứng, hướng về phía chủ: mỗi bậc đào 3 khối, theo luật phá khối như chủ,
//      tối thì cắm Đuốc lên vách (để lại soi đường).
//   Không cách nào: đứng chờ, báo chủ (mỗi phút một lần).
// Đang bước xuống mà đường bộ tới chủ mở ra thì thôi, để đi theo bình thường.
public class CompanionDescendGoal extends Goal {
    private enum Method { LEAP, POTION, WATER, BUILD, DIG }
    private enum Phase { GOTO, DRINK, POUR, WAIT_FALLS, STEP_OFF, FALLING, BUILD, DIG }

    private static final int CHECK_INTERVAL = 20;
    private static final int MIN_GAP = 4;
    private static final int OWNER_RANGE = 24;
    private static final int EDGE_RADIUS = 8;
    private static final int MAX_DEPTH = 64;
    private static final int GIVE_UP_TICKS = 2400;
    private static final int STUCK_TELL_TICKS = 1200;
    private static final int PATH_CHECKS = 4;
    private static final int STEP_TIMEOUT = 60;

    private record Edge(BlockPos stand, BlockPos drop, Direction dir, FallSafety.Landing landing) {}

    private final SoulfellowEntity companion;
    private Player owner;
    private Method method;
    private Phase phase;
    private Edge edge;
    private Direction digDir;
    private int checkTimer;
    private int ticks;
    private int phaseTicks;
    private int steps;
    private boolean finished;
    private long lastStuckTell = -STUCK_TELL_TICKS;
    // Uống thuốc: vũ khí cất tạm vào ô túi của chai thuốc.
    private int potionSlot = -1;
    private ItemStack storedMainHand = ItemStack.EMPTY;
    // Đào: khối đang đập và tiến độ.
    private BlockPos breaking;
    private float progress;
    private int hitTicks;
    private BlockPos stepTarget;
    private String reason = "";

    public CompanionDescendGoal(SoulfellowEntity companion) {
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
        if (found == null || found.isSpectator() || found.level() != level || !(found.onGround() || found.isInWater())) {
            return false;
        }
        double gap = companion.getY() - found.getY();
        double dx = found.getX() - companion.getX();
        double dz = found.getZ() - companion.getZ();
        if (gap < MIN_GAP || dx * dx + dz * dz > OWNER_RANGE * OWNER_RANGE) {
            return false;
        }
        Path direct = companion.getNavigation().createPath(found, 0);
        if (direct != null && direct.canReach()) {
            return false; // đi bộ / nhảy chỗ mềm được: CompanionFollowGoal lo
        }
        this.owner = found;
        return plan(level);
    }

    private boolean plan(ServerLevel level) {
        Edge found = findEdge(level);
        // Đủ bộ trang trí Xoắn ốc / Làn gió (Trimlight): cứ thế nhảy xuống, khỏi tốn thuốc, nước hay khối.
        if (found != null && !found.landing().stuck() && com.tranquoc.soulfellow.compat.TrimlightCompat.landsSoftly(companion)) {
            return choose(Method.LEAP, found);
        }
        if (found != null && potionSlot() >= 0) {
            return choose(Method.POTION, found);
        }
        if (found != null && companion.getClutch().canPourAt(level, found.drop())
                && !level.getFluidState(found.landing().feet()).is(FluidTags.LAVA)) {
            return choose(Method.WATER, found);
        }
        if (found != null && fillerCount() >= blocksNeeded(found)) {
            return choose(Method.BUILD, found);
        }
        Direction dir = towardOwner();
        if (canDigStep(level, companion.blockPosition(), dir) == null) {
            this.digDir = dir;
            return choose(Method.DIG, null);
        }
        long now = level.getGameTime();
        if (now - lastStuckTell >= STUCK_TELL_TICKS) {
            lastStuckTell = now;
            companion.tellOwner(Component.translatable("soulfellow.descend.stuck"));
        }
        reason = "stuck";
        return false;
    }

    private boolean choose(Method chosen, Edge found) {
        this.method = chosen;
        this.edge = found;
        reason = chosen.name().toLowerCase();
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && ticks < GIVE_UP_TICKS && owner != null && owner.isAlive() && !companion.isDowned()
                && companion.getCommand() == Command.FOLLOW && companion.getTarget() == null;
    }

    @Override
    public void start() {
        ticks = 0;
        steps = 0;
        finished = false;
        breaking = null;
        progress = 0.0F;
        stepTarget = null;
        setPhase(method == Method.DIG ? Phase.DIG : Phase.GOTO);
    }

    @Override
    public void stop() {
        finishDrinking();
        companion.setDescending(false);
        if (breaking != null && companion.level() instanceof ServerLevel level) {
            BlockBreaking.clearCrack(companion, level, breaking);
        }
        companion.getNavigation().stop();
        breaking = null;
        owner = null;
        edge = null;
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
        reason = method.name().toLowerCase() + ":" + phase.name().toLowerCase();
        switch (phase) {
            case GOTO -> tickGoto();
            case DRINK -> tickDrink();
            case POUR -> tickPour(level);
            case WAIT_FALLS -> tickWaitFalls(level);
            case STEP_OFF -> tickStepOff();
            case FALLING -> tickFalling();
            case BUILD -> tickBuild(level);
            case DIG -> tickDig(level);
        }
    }

    private void tickGoto() {
        BlockPos stand = edge.stand();
        double hx = stand.getX() + 0.5 - companion.getX();
        double hz = stand.getZ() + 0.5 - companion.getZ();
        if (hx * hx + hz * hz < 0.15 && companion.blockPosition().getY() == stand.getY() && companion.onGround()) {
            companion.getNavigation().stop();
            setPhase(switch (method) {
                case POTION -> Phase.DRINK;
                case WATER -> Phase.POUR;
                case LEAP -> Phase.STEP_OFF;
                default -> Phase.BUILD;
            });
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

    // Uống Thuốc rơi chậm như ăn: chai lên tay chính (vũ khí cất tạm vào ô túi đó), uống hết thời gian như người chơi.
    private void tickDrink() {
        if (potionSlot < 0) {
            potionSlot = potionSlot();
            if (potionSlot < 0) {
                finished = true;
                return;
            }
            SimpleContainer bag = companion.getBag();
            ItemStack potion = bag.getItem(potionSlot);
            storedMainHand = companion.getMainHandItem();
            bag.setItem(potionSlot, storedMainHand);
            companion.setItemSlot(EquipmentSlot.MAINHAND, potion);
            companion.setEating(true); // không cho đổi vũ khí lúc đang uống
            companion.startUsingItem(InteractionHand.MAIN_HAND);
            return;
        }
        lookAtDrop();
        if (companion.isUsingItem() && phaseTicks < 100) {
            return;
        }
        finishDrinking();
        if (companion.hasEffect(MobEffects.SLOW_FALLING)) {
            setPhase(Phase.STEP_OFF);
        } else {
            finished = true;
        }
    }

    private void finishDrinking() {
        if (potionSlot < 0) {
            return;
        }
        if (companion.isUsingItem()) {
            companion.stopUsingItem();
        }
        SimpleContainer bag = companion.getBag();
        ItemStack inHand = companion.getMainHandItem(); // chai rỗng, hoặc chai thuốc nếu bị ngắt
        if (bag.getItem(potionSlot) == storedMainHand) {
            bag.setItem(potionSlot, inHand);
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        } else {
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
            if (!inHand.isEmpty()) {
                com.tranquoc.soulfellow.entity.CompanionCrafting.give(companion, inHand);
            }
        }
        companion.setEating(false);
        potionSlot = -1;
        storedMainHand = ItemStack.EMPTY;
    }

    private void tickPour(ServerLevel level) {
        lookAtDrop();
        if (phaseTicks < 5) {
            return; // nhìn cho kỹ rồi mới đổ
        }
        if (!companion.getClutch().pourWaterfall(level, edge.drop())) {
            finished = true;
            return;
        }
        setPhase(Phase.WAIT_FALLS);
    }

    // Nước chảy xuống mỗi khối mất vài tick: chờ thác chạm đáy rồi mới bước vào, không thì rơi nhanh hơn nước.
    private void tickWaitFalls(ServerLevel level) {
        lookAtDrop();
        BlockPos bottom = edge.landing().feet();
        if (!level.getFluidState(bottom).isEmpty() || !level.getFluidState(bottom.above()).isEmpty()) {
            setPhase(Phase.STEP_OFF);
        } else if (phaseTicks > 400) {
            finished = true;
        }
    }

    private void tickStepOff() {
        BlockPos drop = edge.drop();
        if (method == Method.WATER) {
            companion.setDescending(true);
        }
        companion.getMoveControl().setWantedPosition(drop.getX() + 0.5, drop.getY(), drop.getZ() + 0.5, 0.6);
        if (companion.getY() < edge.stand().getY() - 0.8 || (!companion.onGround() && phaseTicks > 2)) {
            setPhase(Phase.FALLING);
        } else if (phaseTicks > 60) {
            finished = true;
        }
    }

    private void tickFalling() {
        boolean landed = companion.onGround() || (companion.isInWater() && companion.getY() <= edge.landing().feet().getY() + 1.0);
        if ((landed && companion.getY() < edge.stand().getY() - 1.0) || phaseTicks > 600) {
            companion.setDescending(false);
            finished = true;
            if (landed) {
                companion.gainTeamwork(1.0F); // xuống tới chỗ chủ
            }
        }
    }

    // ---------- Xếp khối bậc ----------

    private void tickBuild(ServerLevel level) {
        if (stepTarget != null) {
            walkStep();
            return;
        }
        if (!companion.onGround() || phaseTicks < 5) {
            return;
        }
        phaseTicks = 0;
        if (doneDescending()) {
            finished = true;
            companion.gainTeamwork(1.0F);
            return;
        }
        Direction dir = edge.dir();
        BlockPos feet = companion.blockPosition();
        BlockPos ahead = feet.relative(dir);
        BlockPos next = ahead.below();          // chân sau khi bước xuống
        BlockPos floor = next.below();          // khối bậc
        BlockPos support = feet.below(2);       // khối đỡ dưới bậc đang đứng (để có mặt bám mà đặt bậc)
        if (!passable(level, ahead) || !passable(level, ahead.above()) || !passable(level, next)
                || !level.getFluidState(next).isEmpty() || !level.getFluidState(floor).isEmpty()) {
            finished = true; // vướng vách, nước: thôi, lần xét sau chọn cách khác
            return;
        }
        if (passable(level, floor)) {
            if (passable(level, support) && !placeFiller(level, support)) {
                finished = true;
                return;
            }
            if (!placeFiller(level, floor)) {
                finished = true;
                return;
            }
        }
        stepTarget = next;
        steps++;
    }

    private boolean placeFiller(ServerLevel level, BlockPos pos) {
        SimpleContainer bag = companion.getBag();
        for (int i : CompanionPickup.fillerOrder(bag)) { // đá kén chọn dùng trước
            ItemStack stack = bag.getItem(i);
            if (!CompanionPickup.isFillerBlock(stack)) {
                continue;
            }
            BlockState state = Block.byItem(stack.getItem()).defaultBlockState();
            if (state.getBlock() instanceof FallingBlock || !BlockBreaking.canReachToPlace(companion, pos)
                    || !BlockBreaking.mayPlace(companion, level, pos, state)) {
                continue;
            }
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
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

    // Mỗi bậc tối đa 2 khối (bậc + khối đỡ), thêm 2 khối dự phòng.
    private int blocksNeeded(Edge found) {
        int depth = found.stand().getY() - Math.max(found.landing().feet().getY(), owner.getBlockY());
        return Math.max(2, depth * 2 + 2);
    }

    // ---------- Đào bậc thang ----------

    private void tickDig(ServerLevel level) {
        if (stepTarget != null) {
            walkStep();
            return;
        }
        if (breaking != null) {
            hitBlock(level);
            return;
        }
        if (!companion.onGround()) {
            return;
        }
        if (doneDescending() || steps > MAX_DEPTH) {
            finished = true;
            if (steps > 0 && steps <= MAX_DEPTH) {
                companion.gainTeamwork(1.0F);
            }
            return;
        }
        if (steps % 3 == 0) {
            CompanionWorkGoal.placeWallTorchIfDark(companion, level, pos -> { }); // để lại soi đường
        }
        BlockPos feet = companion.blockPosition();
        String problem = canDigStep(level, feet, digDir);
        if (problem != null) {
            if (!problem.equals("cave")) {
                companion.tellOwner(Component.translatable("soulfellow.descend.dig_stop." + problem));
                lastStuckTell = level.getGameTime(); // khỏi báo "không xuống được" ngay sau đó
            }
            finished = true;
            return;
        }
        BlockPos next = feet.relative(digDir).below();
        for (int dy = 2; dy >= 0; dy--) {
            BlockPos pos = next.above(dy);
            if (!passable(level, pos)) {
                breaking = pos;
                progress = 0.0F;
                hitTicks = 0;
                BlockBreaking.equipFor(companion, level.getBlockState(pos));
                return;
            }
        }
        stepTarget = next;
        steps++;
    }

    private void hitBlock(ServerLevel level) {
        BlockState state = level.getBlockState(breaking);
        if (passable(level, breaking)) {
            breaking = null;
            return;
        }
        companion.getNavigation().stop();
        progress = BlockBreaking.hit(companion, level, breaking, state, progress, ++hitTicks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, breaking, state);
            breaking = null;
        } else if (hitTicks > 600) {
            BlockBreaking.clearCrack(companion, level, breaking);
            finished = true;
        }
    }

    // null: bậc kế tiếp đào được. Không thì lý do: fluid, gravel, structure, tool, cave.
    private String canDigStep(ServerLevel level, BlockPos feet, Direction dir) {
        if (CompanionProgression.pickaxeLevel(companion) < 1) {
            return "tool";
        }
        BlockPos next = feet.relative(dir).below();
        if (level.getBlockState(next.above(3)).getBlock() instanceof FallingBlock) {
            return "gravel";
        }
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos pos = next.above(dy);
            for (Direction side : Direction.values()) {
                if (!level.getFluidState(pos.relative(side)).isEmpty() || !level.getFluidState(pos).isEmpty()) {
                    return "fluid";
                }
            }
            if (passable(level, pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!CompanionWorkGoal.isStairDiggable(state) || !BlockBreaking.mayBreak(companion, level, pos, state)) {
                return "structure";
            }
            if (state.requiresCorrectToolForDrops() && !hasCorrectTool(state)) {
                return "tool";
            }
        }
        if (passable(level, next.below())) {
            return "cave"; // bên dưới trống: dừng đào, để tìm đường / nhảy chỗ mềm xét lại
        }
        return null;
    }

    private boolean hasCorrectTool(BlockState state) {
        if (companion.getMainHandItem().isCorrectToolForDrops(state)) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isCorrectToolForDrops(state)) {
                return true;
            }
        }
        return false;
    }

    // ---------- Chung ----------

    private void walkStep() {
        companion.getMoveControl().setWantedPosition(stepTarget.getX() + 0.5, stepTarget.getY(), stepTarget.getZ() + 0.5, 0.7);
        if (companion.blockPosition().equals(stepTarget) && companion.onGround()) {
            stepTarget = null;
            phaseTicks = 0;
        } else if (phaseTicks++ > STEP_TIMEOUT) {
            finished = true;
        }
    }

    // Xuống tới tầm chủ, hoặc đường bộ tới chủ đã mở.
    private boolean doneDescending() {
        if (companion.getY() <= owner.getY() + 1.0) {
            return true;
        }
        Path direct = companion.getNavigation().createPath(owner, 0);
        return direct != null && direct.canReach();
    }

    private void lookAtDrop() {
        BlockPos drop = edge.drop();
        companion.getLookControl().setLookAt(drop.getX() + 0.5, drop.getY() - 1.0, drop.getZ() + 0.5);
    }

    private Direction towardOwner() {
        double dx = owner.getX() - companion.getX();
        double dz = owner.getZ() - companion.getZ();
        if (dx * dx + dz * dz < 1.0) {
            return companion.getDirection();
        }
        if (Math.abs(dx) > Math.abs(dz)) {
            return dx > 0 ? Direction.EAST : Direction.WEST;
        }
        return dz > 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private int potionSlot() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.is(Items.POTION)) {
                continue;
            }
            PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
            if (contents == null) {
                continue;
            }
            for (MobEffectInstance effect : contents.getAllEffects()) {
                if (effect.getEffect().value() == MobEffects.SLOW_FALLING.value()) {
                    return i;
                }
            }
        }
        return -1;
    }

    // Mép vực: ô đứng được gần mình, đi bộ tới được, bên cạnh là khoảng trống rơi xuống gần chủ (không phải dung nham).
    private Edge findEdge(ServerLevel level) {
        BlockPos base = companion.blockPosition();
        int ownerY = owner.getBlockY();
        List<Edge> candidates = new ArrayList<>();
        for (int dx = -EDGE_RADIUS; dx <= EDGE_RADIUS; dx++) {
            for (int dz = -EDGE_RADIUS; dz <= EDGE_RADIUS; dz++) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos stand = base.offset(dx, dy, dz);
                    if (!standable(level, stand)) {
                        continue;
                    }
                    for (Direction dir : Direction.Plane.HORIZONTAL) {
                        BlockPos drop = stand.relative(dir);
                        if (!passable(level, drop) || !passable(level, drop.above()) || !passable(level, drop.below())
                                || !level.getFluidState(drop).isEmpty()) {
                            continue;
                        }
                        FallSafety.Landing landing = FallSafety.predict(companion, level, drop, 0.0, MAX_DEPTH);
                        int landY = landing.feet().getY();
                        if (landing.harmful() || landY > ownerY + 2 || landY > stand.getY() - MIN_GAP + 1) {
                            continue;
                        }
                        candidates.add(new Edge(stand.immutable(), drop.immutable(), dir, landing));
                    }
                }
            }
        }
        candidates.sort(Comparator.comparingDouble(e -> score(e, base)));
        int checks = 0;
        for (Edge candidate : candidates) {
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

    private double score(Edge e, BlockPos base) {
        BlockPos land = e.landing().feet();
        double ox = land.getX() + 0.5 - owner.getX();
        double oz = land.getZ() + 0.5 - owner.getZ();
        return Math.sqrt(ox * ox + oz * oz) + 0.3 * Math.sqrt(e.stand().distSqr(base));
    }

    private static boolean standable(Level level, BlockPos pos) {
        BlockPos below = pos.below();
        return passable(level, pos) && passable(level, pos.above()) && level.getFluidState(pos).isEmpty()
                && !level.getBlockState(below).getCollisionShape(level, below).isEmpty();
    }

    private static boolean passable(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()
                && !level.getFluidState(pos).is(FluidTags.LAVA);
    }
}
