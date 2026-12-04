package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.CompanionProgression.Job;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.Set;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// Làm việc đầu game khi chủ ở gần (CompanionProgression quyết định cần gỗ, đá, quặng hay nung):
//   - chặt cây tự nhiên: khúc gỗ có Lá do game sinh ra (không phải lá người chơi đặt) quanh ngọn; chặt hết phần với tới
//     rồi nhặt đồ rơi, không trồng lại;
//   - đào đá tự nhiên (Đá, Đá hoa cương, Diorite, Andesite, Tuff, Đá phiến sâu): chỉ khối lộ ra không khí, không cạnh
//     nước / dung nham, không đào khối ngay dưới chân mình hay dưới chân chủ (không đào thẳng xuống);
//   - có đồ đá rồi thì đào quặng Đồng / Sắt / Than nhìn thấy được (lộ ra, mắt thấy, trong 10 block);
//   - nung: đặt Lò nung cạnh mình, làm việc khác trong lúc chờ, xong thì lấy thỏi và đập lò mang theo;
//   - đập như người chơi: thời gian theo độ cứng và công cụ, vết nứt hiện dần, vung tay, tiếng gõ, công cụ mòn,
//     sai công cụ thì không rơi đồ (nên chưa có cuốc thì không đào đá);
//   - xong mỗi món thì tự chế đồ (Ván, Que, Bàn, cuốc / kiếm / rìu, Lò nung) và báo chủ.
// Có mục tiêu đánh nhau thì dừng ngay (đánh trước); chủ đi xa quá thì bỏ việc đi theo, chủ dừng lại thì làm tiếp.
public class CompanionWorkGoal extends Goal {
    private static final int SEARCH_H = 12;
    private static final double REACH = 4.5;             // tầm với khối như người chơi (tính từ mắt)
    private static final int GOTO_TIMEOUT = 200;
    private static final int COLLECT_TIMEOUT = 80;
    private static final int UNREACHABLE_RESET = 60;
    private static final double RESCUE_RANGE = 48.0;     // chủ cách xa chừng này vẫn quay về lấy lò
    private static final int ORE_SIGHT = 10;     // số lần xét canUse (mỗi lần 1 giây) thì quên danh sách bỏ qua

    private enum Phase { GOTO, BREAK, COLLECT }

    private final SoulfellowEntity companion;
    private final Set<BlockPos> unreachable = new HashSet<>();
    private final Set<UUID> skipItems = new HashSet<>();
    private Job job = Job.NONE;
    private Phase phase;
    private BlockPos target;
    private BlockPos lastBroken;
    private ItemEntity collectItem;
    private float progress;
    private int lastStage = -1;
    private int ticks;
    private int checkCooldown;
    private int resetCounter;
    private String debugReason = "";

    public CompanionWorkGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private static SoulfellowConfig.Work cfg() {
        return SoulfellowConfig.get().work;
    }

    public String debugReason() {
        if (phase != null) {
            return job.name() + " " + phase.name() + (phase == Phase.BREAK ? String.format(" %.0f%%", progress * 100) : "");
        }
        return debugReason;
    }

    @Override
    public boolean canUse() {
        // Không dùng tickCount % N: canUse chỉ được xét mỗi 2 tick, lệch theo id.
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = 20;
        if (++resetCounter >= UNREACHABLE_RESET) {
            resetCounter = 0;
            unreachable.clear();
            skipItems.clear();
        }
        double start = Math.max(4.0, cfg().ownerRange - 4.0);
        boolean ownerNear = ready(start);
        // Chủ đi xa: chỉ quay về lấy Lò nung / nhổ Đuốc (trong tầm RESCUE_RANGE), không làm việc khác.
        if ((!ownerNear && !ready(RESCUE_RANGE)) || !(companion.level() instanceof ServerLevel level)) {
            debugReason = companion.getWorkMode() == SoulfellowEntity.WorkMode.WORK ? "wait" : "";
            return false;
        }
        craftAll(level);
        if (ownerNear) {
            job = decide(level);
            target = job == Job.NONE ? null : find(level, job);
        } else {
            job = CompanionProgression.furnaceNeedsService(companion) ? Job.FURNACE : Job.NONE;
            target = job == Job.NONE ? null : find(level, job);
        }
        if (target == null && (job == Job.NONE || job == Job.ORE || job == Job.WOOD || job == Job.STONE)) {
            // Hết việc ở chỗ này (hoặc không thấy gì để làm): nhổ Đuốc đã cắm nếu hang nông.
            BlockPos torch = nearestTorch(level);
            if (torch != null) {
                job = Job.TORCHES;
                target = torch;
            }
        }
        if (job == Job.NONE) {
            debugReason = CompanionProgression.isDone(companion) ? "done" : "need?";
            if (CompanionProgression.isDone(companion)) {
                companion.announceWorkDone();
            }
            return false;
        }
        if (target == null) {
            debugReason = switch (job) {
                case WOOD -> "no tree";
                case STONE -> "no stone";
                case ORE -> "no ore seen";
                default -> "no target";
            };
            return false;
        }
        debugReason = "";
        return true;
    }

    // Còn được làm việc không: chế độ làm việc, đi theo chủ, chủ trong tầm, không đánh nhau / gục / ngồi / ăn.
    private boolean ready(double range) {
        Player owner = companion.getOwnerPlayer();
        if (companion.getWorkMode() != SoulfellowEntity.WorkMode.WORK || companion.isWorkPaused() || owner == null
                || owner.level() != companion.level() || owner.isSpectator() || companion.getCommand() != Command.FOLLOW
                || companion.isDowned() || companion.isQuarantined() || companion.isImmobilized()
                || companion.getTarget() != null || companion.isInWater() || companion.isEating()
                || companion.isResting() || companion.isPassenger()
                || companion.distanceToSqr(owner) > range * range) {
            return false;
        }
        // Đêm cắm trại: nhường cho CompanionCampGoal.
        return !(companion.isNightTime()
                && CompanionCampGoal.findLitCampfire(companion.level(), owner.blockPosition(), 6) != null);
    }

    @Override
    public boolean canContinueToUse() {
        return phase != null && ready(job == Job.FURNACE || job == Job.TORCHES ? RESCUE_RANGE : cfg().ownerRange);
    }

    @Override
    public void start() {
        ticks = 0;
        phase = Phase.GOTO;
        equipFor(target);
        walkTo(target);
    }

    @Override
    public void stop() {
        clearCrack();
        companion.getNavigation().stop();
        equipBestWeapon();
        phase = null;
        target = null;
        collectItem = null;
        progress = 0.0F;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || phase == null) {
            return;
        }
        ticks++;
        if (ticks % 20 == 0 && job != Job.TORCHES) {
            placeTorchIfDark(level);
        }
        switch (phase) {
            case GOTO -> {
                if (!stillValid(level, target)) {
                    next(level);
                    return;
                }
                companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
                if (canHit(level, target)) {
                    companion.getNavigation().stop();
                    if (job == Job.FURNACE && !serviceFurnace(level)) {
                        next(level); // lấy thỏi, bỏ thêm quặng; lò còn nung tiếp
                        return;
                    }
                    beginBreak();
                } else if (ticks > GOTO_TIMEOUT || (companion.getNavigation().isDone() && ticks > 10)) {
                    unreachable.add(target);
                    next(level);
                }
            }
            case BREAK -> tickBreak(level);
            case COLLECT -> tickCollect(level);
        }
    }

    // ---------- Đập khối ----------

    private void beginBreak() {
        phase = Phase.BREAK;
        progress = 0.0F;
        lastStage = -1;
        ticks = 0;
        equipFor(target);
    }

    private void tickBreak(ServerLevel level) {
        BlockState state = level.getBlockState(target);
        if (!stillValid(level, target) || !canHit(level, target)) {
            clearCrack();
            next(level);
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (ticks % 6 == 1) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        if (ticks % 4 == 1) {
            SoundType sound = state.getSoundType();
            level.playSound(null, target, sound.getHitSound(), SoundSource.BLOCKS,
                    (sound.getVolume() + 1.0F) / 8.0F, sound.getPitch() * 0.5F);
        }
        progress += destroyDelta(level, target, state, companion.getMainHandItem(), companion.onGround());
        int stage = Math.min(9, (int) (progress * 10.0F));
        if (stage != lastStage) {
            level.destroyBlockProgress(companion.getId(), target, stage);
            lastStage = stage;
        }
        if (progress >= 1.0F) {
            breakBlock(level, target, state);
            if (job == Job.FURNACE) {
                companion.setWorkFurnace(null);
            } else if (job == Job.TORCHES) {
                companion.removeWorkTorch(target);
            }
            lastBroken = target;
            target = null;
            // Gỗ: chặt tiếp khúc trong tầm (cùng cây) rồi mới nhặt; đá: nhặt ngay (đồ rơi ngay cạnh).
            if (job == Job.WOOD) {
                BlockPos more = findInReach(level);
                if (more != null) {
                    target = more;
                    beginBreak();
                    return;
                }
            }
            phase = Phase.COLLECT;
            ticks = 0;
            collectItem = null;
        }
    }

    // Lượng tiến độ mỗi tick, như Player.getDestroySpeed / BlockBehaviour.getDestroyProgress (không tính phù phép).
    public static float destroyDelta(Level level, BlockPos pos, BlockState state, ItemStack tool, boolean onGround) {
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0F) {
            return 0.0F;
        }
        if (hardness == 0.0F) {
            return 1.0F;
        }
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        float delta = tool.getDestroySpeed(state) / hardness / (correct ? 30.0F : 100.0F);
        return onGround ? delta : delta / 5.0F;
    }

    private void breakBlock(ServerLevel level, BlockPos pos, BlockState state) {
        clearCrack();
        ItemStack tool = companion.getMainHandItem();
        boolean correct = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        BlockEntity blockEntity = state.hasBlockEntity() ? level.getBlockEntity(pos) : null;
        ItemStack toolCopy = tool.copy();
        if (level.destroyBlock(pos, false, companion)) {
            if (correct) {
                Block.dropResources(state, level, pos, blockEntity, companion, toolCopy);
            }
            if (!tool.isEmpty()) {
                tool.getItem().mineBlock(tool, level, state, pos, companion); // mòn công cụ như người chơi
            }
        }
    }

    private void clearCrack() {
        if (lastStage >= 0 && target != null && companion.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(companion.getId(), target, -1);
        }
        lastStage = -1;
    }

    // ---------- Nhặt đồ rơi ----------

    private void tickCollect(ServerLevel level) {
        if (collectItem == null || collectItem.isRemoved() || ticks > COLLECT_TIMEOUT) {
            if (collectItem != null && !collectItem.isRemoved()) {
                skipItems.add(collectItem.getUUID());
            }
            collectItem = findDrop(level);
            ticks = 0;
            if (collectItem == null) {
                next(level);
                return;
            }
            companion.getNavigation().moveTo(collectItem, 1.0);
        }
        companion.getLookControl().setLookAt(collectItem);
        if (ticks % 20 == 0) {
            companion.getNavigation().moveTo(collectItem, 1.0); // đồ còn lăn
        }
    }

    private ItemEntity findDrop(ServerLevel level) {
        if (lastBroken == null) {
            return null;
        }
        AABB area = new AABB(lastBroken).inflate(3.0, 6.0, 3.0);
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area)) {
            ItemStack stack = item.getItem();
            if (item.isRemoved() || skipItems.contains(item.getUUID()) || companion.didDrop(item.getUUID())
                    || !(CompanionPickup.wantsToPickUp(stack) || companion.wantsForWork(stack))
                    || CompanionPickup.isInHazard(item) || !BagKeeper.hasRoom(companion.getBag(), stack)) {
                continue;
            }
            double d = companion.distanceToSqr(item);
            if (d < bestDist) {
                bestDist = d;
                best = item;
            }
        }
        return best;
    }

    // ---------- Việc tiếp theo ----------

    private void next(ServerLevel level) {
        clearCrack();
        craftAll(level);
        boolean ownerNear = ready(Math.max(4.0, cfg().ownerRange - 4.0));
        job = ownerNear ? decide(level) : CompanionProgression.furnaceNeedsService(companion) ? Job.FURNACE : Job.NONE;
        target = job == Job.NONE ? null : find(level, job);
        if (target == null && job != Job.FURNACE) {
            BlockPos torch = nearestTorch(level);
            if (torch != null) {
                job = Job.TORCHES;
                target = torch;
            }
        }
        if (target == null) {
            phase = null; // canContinueToUse trả false, goal dừng
            return;
        }
        phase = Phase.GOTO;
        ticks = 0;
        equipFor(target);
        walkTo(target);
    }

    private void craftAll(ServerLevel level) {
        for (int i = 0; i < 8; i++) {
            ItemStack made = CompanionProgression.craftNext(companion, level);
            if (made.isEmpty()) {
                return;
            }
            if (!made.is(net.minecraft.world.item.Items.TORCH)) {
                companion.tellOwner(CompanionProgression.craftedMessage(made));
            }
        }
    }

    // Việc tiếp theo; nung quặng làm ngay tại chỗ (đặt lò) rồi xét tiếp. ORE không thấy quặng thì để việc khác.
    private Job decide(ServerLevel level) {
        for (int i = 0; i < 3; i++) {
            Job next = CompanionProgression.nextJob(companion);
            if (next != Job.SMELT) {
                return next;
            }
            if (!CompanionProgression.placeFurnace(companion, level)) {
                return Job.NONE; // quanh đây không có chỗ đặt lò: chờ lần sau
            }
            companion.tellOwner(Component.translatable("soulfellow.work.smelting"));
        }
        return Job.NONE;
    }

    // Tới lò: lấy thỏi; còn quặng thì bỏ thêm và để lò nung tiếp (trả false); xong hẳn / chủ đi xa thì
    // lấy hết ra để đập lò mang theo (trả true).
    private boolean serviceFurnace(ServerLevel level) {
        AbstractFurnaceBlockEntity furnace = CompanionProgression.placedFurnace(companion);
        if (furnace == null) {
            companion.setWorkFurnace(null);
            return false;
        }
        CompanionProgression.takeFromFurnace(companion, furnace, false);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        craftAll(level);
        if (!CompanionProgression.ownerLeavingFurnace(companion)) {
            CompanionProgression.loadFurnace(companion, level, furnace);
            if (!CompanionProgression.furnaceDone(furnace)) {
                return false;
            }
        }
        CompanionProgression.takeFromFurnace(companion, furnace, true);
        return true;
    }

    private void walkTo(BlockPos pos) {
        companion.getNavigation().moveTo(companion.getNavigation().createPath(pos, 1), 1.0);
    }

    // ---------- Tìm khối ----------

    private BlockPos find(ServerLevel level, Job kind) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return null;
        }
        if (kind == Job.FURNACE) {
            return companion.getWorkFurnace();
        }
        if (kind == Job.ORE) {
            return findOre(level, owner);
        }
        BlockPos from = companion.blockPosition();
        double ownerRange = cfg().ownerRange;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        int down = kind == Job.WOOD ? 3 : 2;
        int up = kind == Job.WOOD ? 8 : 3;
        int h = kind == Job.WOOD ? SEARCH_H : 10;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-h, -down, -h), from.offset(h, up, h))) {
            if (unreachable.contains(pos) || owner.distanceToSqr(Vec3.atCenterOf(pos)) > ownerRange * ownerRange) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            double score = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (kind == Job.STONE && pos.getY() < from.getY()) {
                score += 9.0; // ưu tiên khối ngang tầm / cao hơn chân
            }
            if (score >= bestScore) {
                continue;
            }
            boolean ok = kind == Job.WOOD ? isChoppable(level, pos, state) : isMineable(level, pos, state, owner);
            if (ok) {
                best = pos.immutable();
                bestScore = score;
            }
        }
        return best;
    }

    // Quặng đang muốn (Đồng còn thiếu, Sắt chưa đủ tích, Than làm nhiên liệu) mà mắt thấy được.
    private BlockPos findOre(ServerLevel level, Player owner) {
        boolean copper = CompanionProgression.wantsCopper(companion);
        boolean iron = CompanionProgression.wantsIron(companion);
        boolean coal = CompanionProgression.wantsCoal(companion);
        BlockPos from = companion.blockPosition();
        Vec3 eye = companion.getEyePosition();
        double ownerRange = cfg().ownerRange;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-ORE_SIGHT, -4, -ORE_SIGHT), from.offset(ORE_SIGHT, 5, ORE_SIGHT))) {
            BlockState state = level.getBlockState(pos);
            boolean wanted = copper && state.is(BlockTags.COPPER_ORES) || iron && state.is(BlockTags.IRON_ORES)
                    || coal && state.is(COAL_ORES);
            if (!wanted || unreachable.contains(pos)
                    || owner.distanceToSqr(Vec3.atCenterOf(pos)) > ownerRange * ownerRange) {
                continue;
            }
            // Đồng xếp trước (đang cần làm đồ), rồi Sắt, rồi Than.
            double score = eye.distanceToSqr(Vec3.atCenterOf(pos))
                    + (state.is(BlockTags.COPPER_ORES) ? 0.0 : state.is(BlockTags.IRON_ORES) ? 25.0 : 50.0);
            if (score >= bestScore || !isMineable(level, pos, state, owner, ORE) || !sees(level, eye, pos)) {
                continue;
            }
            best = pos.immutable();
            bestScore = score;
        }
        return best;
    }

    private boolean sees(Level level, Vec3 eye, BlockPos pos) {
        BlockHitResult hit = level.clip(new ClipContext(eye, Vec3.atCenterOf(pos), ClipContext.Block.OUTLINE,
                ClipContext.Fluid.NONE, companion));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    // Khúc gỗ tiếp theo của cùng cây mà đứng đây với tới được.
    private BlockPos findInReach(ServerLevel level) {
        BlockPos from = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-5, -2, -5), from.offset(5, 6, 5))) {
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.LOGS) || unreachable.contains(pos)) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < bestDist && canHit(level, pos) && isNaturalTree(level, pos)) {
                best = pos.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private boolean isChoppable(Level level, BlockPos pos, BlockState state) {
        if (!state.is(BlockTags.LOGS)) {
            return false;
        }
        // Khúc gỗ cao hơn tầm với tính từ gốc thì bỏ (không bắc cột lên chặt).
        BlockPos base = pos;
        for (int i = 0; i < 24 && level.getBlockState(base.below()).is(BlockTags.LOGS); i++) {
            base = base.below();
        }
        return pos.getY() - base.getY() <= 4 && isNaturalTree(level, pos);
    }

    // Cây tự nhiên: quanh ngọn có Lá không bền (PERSISTENT = false: lá game sinh ra, chưa qua tay người chơi).
    public static boolean isNaturalTree(Level level, BlockPos log) {
        BlockPos top = log;
        for (int i = 0; i < 32 && level.getBlockState(top.above()).is(BlockTags.LOGS); i++) {
            top = top.above();
        }
        for (BlockPos pos : BlockPos.betweenClosed(top.offset(-3, -2, -3), top.offset(3, 3, 3))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.LEAVES) && state.hasProperty(LeavesBlock.PERSISTENT)
                    && !state.getValue(LeavesBlock.PERSISTENT)) {
                return true;
            }
        }
        return false;
    }

    private static final TagKey<Block> COAL_ORES = BlockItemTags.COAL_ORES.block();
    private static final java.util.function.Predicate<BlockState> NATURAL_STONE = s -> s.is(BlockTags.BASE_STONE_OVERWORLD);
    private static final java.util.function.Predicate<BlockState> ORE = s -> s.is(BlockTags.COPPER_ORES)
            || s.is(BlockTags.IRON_ORES) || s.is(COAL_ORES);

    public static boolean isMineable(Level level, BlockPos pos, BlockState state, Player owner) {
        return isMineable(level, pos, state, owner, NATURAL_STONE);
    }

    // Đá / quặng tự nhiên lộ ra không khí, không cạnh chất lỏng, không nằm ngay dưới chân chủ.
    public static boolean isMineable(Level level, BlockPos pos, BlockState state, Player owner,
                                     java.util.function.Predicate<BlockState> kind) {
        if (!kind.test(state)) {
            return false;
        }
        if (owner != null && pos.equals(owner.blockPosition().below())) {
            return false;
        }
        boolean exposed = false;
        for (Direction dir : Direction.values()) {
            BlockPos n = pos.relative(dir);
            if (!level.getFluidState(n).isEmpty()) {
                return false; // đào ra là nước / dung nham tràn vào
            }
            if (dir != Direction.DOWN && level.getBlockState(n).isAir()) {
                exposed = true;
            }
        }
        return exposed;
    }

    private boolean stillValid(Level level, BlockPos pos) {
        if (pos == null) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (job == Job.WOOD) {
            return state.is(BlockTags.LOGS);
        }
        if (job == Job.FURNACE) {
            return state.getBlock() instanceof AbstractFurnaceBlock && pos.equals(companion.getWorkFurnace());
        }
        if (job == Job.TORCHES) {
            return isTorch(state) && companion.getWorkTorches().contains(pos);
        }
        // Không đào thẳng xuống: khối ngay dưới chân mình thì thôi.
        BlockPos feet = companion.blockPosition();
        if (pos.getX() == feet.getX() && pos.getZ() == feet.getZ() && pos.getY() < feet.getY()) {
            return false;
        }
        return isMineable(level, pos, state, companion.getOwnerPlayer(), job == Job.ORE ? ORE : NATURAL_STONE);
    }

    // Với tới được và nhìn thấy (không đập xuyên tường).
    private boolean canHit(Level level, BlockPos pos) {
        Vec3 eye = companion.getEyePosition();
        Vec3 center = Vec3.atCenterOf(pos);
        if (eye.distanceToSqr(center) > REACH * REACH) {
            return false;
        }
        BlockHitResult hit = level.clip(new ClipContext(eye, center, ClipContext.Block.OUTLINE, ClipContext.Fluid.NONE, companion));
        return hit.getType() == HitResult.Type.MISS || hit.getBlockPos().equals(pos);
    }

    // ---------- Đuốc ----------

    private static boolean isTorch(BlockState state) {
        return state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH);
    }

    // Đuốc mình đã cắm gần nhất còn trên tường / đất (bỏ khỏi danh sách cây đã mất).
    private BlockPos nearestTorch(Level level) {
        companion.getWorkTorches().removeIf(pos -> level.isLoaded(pos) && !isTorch(level.getBlockState(pos)));
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : companion.getWorkTorches()) {
            if (unreachable.contains(pos) || !level.isLoaded(pos)) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < bestDist) {
                bestDist = d;
                best = pos;
            }
        }
        return best;
    }

    // Đang làm việc mà chỗ đứng tối (trong hang / dưới mái che: ánh trời yếu; chưa có đuốc gần) thì cắm một cây
    // ngay dưới chân, không được thì cắm lên vách cạnh mình, như người chơi soi đường.
    private void placeTorchIfDark(ServerLevel level) {
        BlockPos feet = companion.blockPosition();
        if (CompanionProgression.torchCount(companion) <= 0
                || level.getBrightness(LightLayer.SKY, feet) >= 8 || level.getBrightness(LightLayer.BLOCK, feet) > 4
                || !level.getBlockState(feet).isAir() || !level.getFluidState(feet).isEmpty()) {
            return;
        }
        BlockState state = Blocks.TORCH.defaultBlockState();
        if (!state.canSurvive(level, feet)) {
            state = null;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockState wall = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, dir.getOpposite());
                if (wall.canSurvive(level, feet)) {
                    state = wall;
                    break;
                }
            }
            if (state == null) {
                return;
            }
        }
        boolean fromBag = CompanionCrafting.take(companion.getBag(), s -> s.is(net.minecraft.world.item.Items.TORCH), 1);
        if (!fromBag) {
            ItemStack off = companion.getOffhandItem();
            if (!off.is(net.minecraft.world.item.Items.TORCH)) {
                return;
            }
            off.shrink(1);
        }
        level.setBlock(feet, state, 3);
        level.gameEvent(GameEvent.BLOCK_PLACE, feet, GameEvent.Context.of(companion, state));
        SoundType sound = state.getSoundType();
        level.playSound(null, feet, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F,
                sound.getPitch() * 0.8F);
        companion.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, false);
        companion.addWorkTorch(feet);
    }

    // ---------- Cầm đồ ----------

    // Cầm công cụ đập nhanh nhất mà vẫn rơi đồ; chặt gỗ không có rìu thì cất vũ khí, đấm tay không.
    private void equipFor(BlockPos pos) {
        if (pos == null) {
            return;
        }
        BlockState state = companion.level().getBlockState(pos);
        SimpleContainer bag = companion.getBag();
        ItemStack held = companion.getMainHandItem();
        float bestSpeed = usableSpeed(held, state);
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            float speed = usableSpeed(bag.getItem(i), state);
            if (speed > bestSpeed) {
                bestSpeed = speed;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swap(bestSlot);
        } else if (bestSpeed <= 1.0F && !held.isEmpty() && held.has(net.minecraft.core.component.DataComponents.TOOL)) {
            int empty = emptySlot();
            if (empty >= 0) {
                swap(empty); // tay không, khỏi mòn kiếm
            }
        }
    }

    private static float usableSpeed(ItemStack stack, BlockState state) {
        if (stack.isEmpty() || !stack.has(net.minecraft.core.component.DataComponents.TOOL)) {
            return stack.isEmpty() ? 1.0F : 0.0F;
        }
        if (state.requiresCorrectToolForDrops() && !stack.isCorrectToolForDrops(state)) {
            return 0.0F;
        }
        float speed = stack.getDestroySpeed(state);
        return speed > 1.0F ? speed : 0.0F;
    }

    // Xong việc: cầm lại vũ khí đánh mạnh nhất theo thời gian (kiếm đồng trở lên, không thì Rìu đá).
    private void equipBestWeapon() {
        SimpleContainer bag = companion.getBag();
        double best = WeaponSwitcher.dpsScore(companion.getMainHandItem());
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            double score = WeaponSwitcher.dpsScore(bag.getItem(i));
            if (score > best) {
                best = score;
                bestSlot = i;
            }
        }
        if (bestSlot >= 0) {
            swap(bestSlot);
        }
    }

    private int emptySlot() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private void swap(int slot) {
        SimpleContainer bag = companion.getBag();
        ItemStack fromBag = bag.getItem(slot);
        ItemStack held = companion.getMainHandItem();
        if (companion.isUsingItem()) {
            companion.stopUsingItem();
        }
        companion.setItemSlot(EquipmentSlot.MAINHAND, fromBag);
        bag.setItem(slot, held);
        bag.setChanged();
    }

}
