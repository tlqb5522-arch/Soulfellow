package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.mc.McSounds;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.CompanionProgression.Job;
import com.tranquoc.soulfellow.entity.CompanionRole;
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
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FallingBlock;
import net.minecraft.world.level.block.WallTorchBlock;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.LeavesBlock;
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
    private static final int GOTO_TIMEOUT = 200;
    private static final int COLLECT_TIMEOUT = 80;
    private static final int UNREACHABLE_RESET = 60;
    private static final double RESCUE_RANGE = 48.0;     // chủ cách xa chừng này vẫn quay về lấy lò
    private static final int ORE_SIGHT = 10;
    private static final double ORE_NEARBY = 6.0;   // quặng trong chừng này (tính từ mắt) thì đào luôn, dù đang làm việc khác     // số lần xét canUse (mỗi lần 1 giây) thì quên danh sách bỏ qua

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
    private String torchDebug = "";

    public CompanionWorkGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private static SoulfellowConfig.Work cfg() {
        return SoulfellowConfig.get().work;
    }

    // Đang làm một việc (đi tới / đập / nhặt). Chế độ làm việc mà không có việc (vd. cần quặng mà không thấy) thì false.
    public boolean busy() {
        return phase != null;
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
        // Beta 2: đang xây thì không làm việc khác, trừ khi việc xây nhờ đi chặt cây / đào đá.
        if (companion.getBuildId() != null && companion.getBuildPlanksNeed() == 0 && companion.getBuildStoneNeed() == 0
                && companion.getBuildSmelt().isEmpty()) {
            debugReason = "build";
            return false;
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
            if (target == null && job == Job.NONE) {
                job = clearIfHome(level);
                target = job == Job.NONE ? null : find(level, job);
            }
            // Thiếu gỗ cho đủ mẻ mà quanh đây không có cây (trong hang): còn chút nhiên liệu thì cứ nung phần đó trước.
            if (target == null && job == Job.WOOD && CompanionProgression.canSmeltNow(companion)
                    && CompanionProgression.placeFurnace(companion, level)) {
                announceSmelting(level);
                job = Job.NONE;
            }
            if (target == null && job == Job.ORE) {
                tunnelInstead(level);
            }
            askForNeed(level, target == null ? job : Job.NONE);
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
            debugReason = CompanionProgression.isDone(companion) ? "done"
                    : companion.getActiveRole() == CompanionRole.BUILDER ? "stocked" : "need?";
            if (CompanionProgression.isDone(companion)) {
                companion.announceWorkDone();
            }
            return false;
        }
        if (target == null) {
            debugReason = switch (job) {
                case WOOD -> "no tree";
                case STONE -> "no stone";
                case ORE -> "no ore seen (" + (CompanionProgression.wantsCopper(companion) ? "copper " : "")
                        + (CompanionProgression.wantsIron(companion) ? "iron " : "")
                        + (CompanionProgression.wantsCoal(companion) ? "coal" : "coal ok") + ")";
                case TUNNEL -> "tunnel blocked";
                default -> "no target";
            };
            return false;
        }
        debugReason = "";
        return true;
    }

    // Còn được làm việc không: chế độ làm việc, đi theo chủ, chủ trong tầm, không đánh nhau / gục / ngồi / ăn.
    // Vị trí của chủ 1, 2, 3 giây trước (lấy mẫu mỗi giây).
    private final Vec3[] ownerTrail = new Vec3[4];
    private int ownerSampleTick = -100;

    private boolean ownerTravelling(Player owner) {
        if (companion.tickCount - ownerSampleTick >= 20 || companion.tickCount < ownerSampleTick) {
            ownerSampleTick = companion.tickCount;
            System.arraycopy(ownerTrail, 0, ownerTrail, 1, ownerTrail.length - 1);
            ownerTrail[0] = owner.position();
        }
        Vec3 oldest = ownerTrail[ownerTrail.length - 1];
        return oldest != null && owner.position().distanceToSqr(oldest) > 6.0 * 6.0;
    }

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
        // Chủ đang đi đường (3 giây qua đi được hơn 6 khối): bám theo chủ, không dừng lại đào quặng / chặt cây.
        if (ownerTravelling(owner) && !companion.isShelterDigging()) {
            return false;
        }
        // Beta 2: chủ đã về nhà mà mình còn ở ngoài thì thôi việc, đi theo về (trừ khi việc làm ở chính nhà).
        if (companion.getHome() != null && !companion.isAtHome() && companion.level() instanceof ServerLevel homeLevel
                && CompanionHome.isInHome(companion, homeLevel, owner.position())) {
            return false;
        }
        if (companion.isShelterDigging()) {
            return true;
        }
        // Nhiều com cùng chủ: com không vai trò chỉ đi theo, canh, nhặt đồ (CompanionRoles).
        if (!companion.worksInTeam()) {
            return false;
        }
        // Đêm cắm trại: nhường cho CompanionCampGoal (trừ lúc đang đào bậc thang trong chòi).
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
        if (target != null) {
            BlockBreaking.equipFor(companion, companion.level().getBlockState(target));
        }
        walkTo(target);
    }

    @Override
    public void stop() {
        clearCrack();
        companion.getNavigation().stop();
        BlockBreaking.equipBestWeapon(companion);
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
                // Đang đi chặt cây / đào đá mà thấy quặng cần ngay gần: đổi sang đào quặng.
                if ((job == Job.WOOD || job == Job.STONE) && ticks % 10 == 0) {
                    BlockPos ore = oreNearby(level);
                    if (ore != null) {
                        job = Job.ORE;
                        target = ore;
                        ticks = 0;
                        walkTo(target);
                        return;
                    }
                }
                companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
                if (diggable() && underFeet(target)) {
                    // Không đào thẳng xuống: bước sang bên rồi đào.
                    if (ticks % 10 == 1 && !stepAside(level, target)) {
                        unreachable.add(target);
                        next(level);
                    } else if (ticks > GOTO_TIMEOUT) {
                        unreachable.add(target);
                        next(level);
                    }
                    return;
                }
                if (BlockBreaking.canHit(companion, level, target)) {
                    companion.getNavigation().stop();
                    if (job == Job.FURNACE && !serviceFurnace(level)) {
                        next(level); // lấy thỏi, bỏ thêm quặng; lò còn nung tiếp
                        return;
                    }
                    if (job == Job.FURNACE && CompanionHome.isInHome(companion, level, Vec3.atCenterOf(target))) {
                        companion.setWorkFurnace(null); // Beta 2: lò ở nhà để lại, không đập mang theo
                        next(level);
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
        if (target != null) {
            BlockBreaking.equipFor(companion, companion.level().getBlockState(target));
        }
    }

    private void tickBreak(ServerLevel level) {
        BlockState state = level.getBlockState(target);
        if (diggable() && underFeet(target)) {
            clearCrack(); // lỡ đứng lên trên khối đang đào: bước sang bên rồi đào tiếp
            phase = Phase.GOTO;
            ticks = 0;
            return;
        }
        if (!stillValid(level, target) || !BlockBreaking.canHit(companion, level, target)) {
            clearCrack();
            next(level);
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (ticks % 6 == 1) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        if (ticks % 4 == 1) {
            McSounds.playHit(level, target, state);
        }
        progress += destroyDelta(level, target, state, companion.getMainHandItem(), companion.onGround());
        int stage = Math.min(9, (int) (progress * 10.0F));
        if (stage != lastStage) {
            level.destroyBlockProgress(companion.getId(), target, stage);
            lastStage = stage;
        }
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, target, state);
            if (job == Job.FURNACE) {
                companion.setWorkFurnace(null);
            } else if (job == Job.TORCHES) {
                companion.removeWorkTorch(target);
            }
            lastBroken = target;
            target = null;
            // Gỗ: chặt tiếp khúc trong tầm (cùng cây) rồi mới nhặt; đá: nhặt ngay (đồ rơi ngay cạnh).
            if (job == Job.WOOD || (job == Job.CLEAR && state.is(BlockTags.LOGS))) {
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
        return BlockBreaking.destroyDelta(level, pos, state, tool, onGround);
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
        if (target == null && job == Job.ORE && ownerNear) {
            tunnelInstead(level);
        }
        if (target == null && job == Job.NONE && ownerNear) {
            job = clearIfHome(level);
            target = job == Job.NONE ? null : find(level, job);
        }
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
        if (target != null) {
            BlockBreaking.equipFor(companion, companion.level().getBlockState(target));
        }
        walkTo(target);
    }

    private void craftAll(ServerLevel level) {
        CompanionProgression.packIngots(companion, level); // thỏi dư ép thành khối, thiếu thì tách ra (không báo)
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
    // Beta 1: ở nhà (com và chủ đều trong vùng nhà), hết việc làm đồ: phát quang quanh nhà (CompanionHome).
    private Job clearIfHome(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || SoulfellowConfig.get().base.clearRadius <= 0 || !companion.isAtHome()
                || !CompanionHome.isInHome(companion, level, owner.position()) || companion.isNightTime()) {
            return Job.NONE;
        }
        return Job.CLEAR;
    }

    // Khối gần nhất cần dọn quanh nhà: cỏ, dương xỉ, bụi khô, khúc gỗ cây tự nhiên.
    private BlockPos findClear(ServerLevel level) {
        BlockPos from = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-10, -3, -10), from.offset(10, 6, 10))) {
            if (unreachable.contains(pos)) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d >= bestDist) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                continue;
            }
            if (CompanionHome.shouldClear(companion, level, pos, state, (p, s) -> isChoppable(level, p, s))) {
                best = pos.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private Job decide(ServerLevel level) {
        if (companion.isShelterDigging()) {
            Player owner = companion.getOwnerPlayer();
            boolean wantOre = CompanionProgression.stoneAgeDone(companion) && (CompanionProgression.wantsCopper(companion)
                    || CompanionProgression.wantsIron(companion) || CompanionProgression.wantsCoal(companion));
            return wantOre && owner != null && findOre(level, owner) != null ? Job.ORE : Job.STAIRS;
        }
        if (!CompanionProgression.furnaceNeedsService(companion) && oreNearby(level) != null) {
            return Job.ORE; // thấy quặng ngay gần: đào luôn rồi làm tiếp việc đang dở
        }
        for (int i = 0; i < 3; i++) {
            Job next = CompanionProgression.nextJob(companion);
            if (next == Job.NONE && companion.getActiveRole() != CompanionRole.BUILDER && cfg().mineValuableOres) {
                Player owner = companion.getOwnerPlayer();
                if (owner != null && findOre(level, owner) != null) {
                    return Job.ORE; // hết việc làm đồ mà thấy quặng (quý) trong tầm mắt: đi đào
                }
            }
            if (next != Job.SMELT) {
                return roleFilter(next);
            }
            if (!CompanionProgression.placeFurnace(companion, level)) {
                return Job.NONE; // quanh đây không có chỗ đặt lò: chờ lần sau
            }
            announceSmelting(level);
        }
        return Job.NONE;
    }

    // Báo chủ lúc đặt lò, nhưng không lặp mỗi mẻ: cùng loại lò thì 5 phút mới nói lại một lần.
    private long lastSmeltNotice = -100000L;
    private boolean lastNoticeBlast;

    private void announceSmelting(ServerLevel level) {
        net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity placed = CompanionProgression.placedFurnace(companion);
        boolean blast = placed != null && placed.getBlockState().is(net.minecraft.world.level.block.Blocks.BLAST_FURNACE);
        long now = level.getGameTime();
        if (blast == lastNoticeBlast && now - lastSmeltNotice < SMELT_NOTICE_TICKS) {
            return;
        }
        lastSmeltNotice = now;
        lastNoticeBlast = blast;
        companion.tellOwner(Component.translatable(blast ? "soulfellow.work.smelting_blast" : "soulfellow.work.smelting"));
    }

    private static final int SMELT_NOTICE_TICKS = 6000;

    // Thiếu món gì mà quanh đây không có (không cây, không đá, không thấy quặng, hết nhiên liệu): thiếu liền
    // 1 phút thì xin chủ; cùng một món thì 10 phút mới xin lại.
    private String needKey;
    private long needSince;
    private final java.util.Map<String, Long> lastAsk = new java.util.HashMap<>();

    private void askForNeed(ServerLevel level, Job blocked) {
        CompanionProgression.Need need = CompanionProgression.missing(companion, blocked);
        long now = level.getGameTime();
        if (need == null) {
            needKey = null;
            return;
        }
        if (!need.key().equals(needKey)) {
            needKey = need.key();
            needSince = now;
            return;
        }
        if (now - needSince < NEED_WAIT_TICKS || now - lastAsk.getOrDefault(needKey, -100000L) < NEED_ASK_TICKS) {
            return;
        }
        lastAsk.put(needKey, now);
        companion.tellOwner(Component.translatable("soulfellow.work.need_" + needKey, need.amount()));
    }

    private static final int NEED_WAIT_TICKS = 1200;
    private static final int NEED_ASK_TICKS = 12000;

    // Thợ xây (khi có từ 2 com): làm đồ gỗ, đồ đá như mọi com, nhưng không đi tìm quặng; thay vào đó gom Đá cuội
    // để dựng chòi (đào đá tự nhiên lộ ra, việc STONE) tới roles.builderBlockStock khối. Thợ mỏ làm như com đơn lẻ.
    private Job roleFilter(Job next) {
        if (companion.getActiveRole() != CompanionRole.BUILDER || (next != Job.ORE && next != Job.NONE)) {
            return next;
        }
        boolean wantBlocks = CompanionProgression.pickaxeLevel(companion) >= 1
                && CompanionCrafting.count(companion.getBag(), CompanionShelterGoal.BUILD_BLOCK)
                        < SoulfellowConfig.get().roles.builderBlockStock;
        if (wantBlocks) {
            return Job.STONE;
        }
        // Còn thiếu Đồng / Sắt: chờ Thợ mỏ chia (CompanionShareGoal); không có Thợ mỏ hoặc chờ quá lâu thì tự đào.
        if (next == Job.ORE && (!CompanionRoles.teamHasRole(companion, CompanionRole.MINER) || companion.shareWaitExpired())) {
            return Job.ORE;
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
        if (kind == Job.STAIRS) {
            return nextStairTarget(level);
        }
        if (kind == Job.TUNNEL) {
            return nextTunnelTarget(level, owner);
        }
        if (kind == Job.CLEAR) {
            return findClear(level);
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
            boolean ok = (kind == Job.WOOD ? isChoppable(level, pos, state) : isMineable(level, pos, state, owner))
                    && !inShelter(pos) && BlockBreaking.mayBreak(companion, level, pos, state);
            if (ok) {
                best = pos.immutable();
                bestScore = score;
            }
        }
        return best;
    }

    // Quặng mắt thấy được. Bật "mineValuableOres" (mặc định): thấy quặng nào đào được (đúng cuốc) là đào hết, mang về
    // ép thành khối (packIngots) rồi cất vào rương nhà (CompanionStoreGoal). Tắt: chỉ đào quặng đang cần cho đồ
    // (Đồng còn thiếu, Sắt chưa đủ tích, Than làm nhiên liệu).
    private BlockPos findOre(ServerLevel level, Player owner) {
        int pick = CompanionProgression.pickaxeLevel(companion);
        boolean copper = pick >= 2 && CompanionProgression.wantsCopper(companion); // Đồng, Sắt cần cuốc đá trở lên
        boolean iron = pick >= 2 && CompanionProgression.wantsIron(companion);
        boolean coal = pick >= 1 && CompanionProgression.wantsCoal(companion);
        boolean all = pick >= 1 && cfg().mineValuableOres;
        if (!copper && !iron && !coal && !all) {
            return null;
        }
        BlockPos from = companion.blockPosition();
        Vec3 eye = companion.getEyePosition();
        double ownerRange = cfg().ownerRange;
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(from.offset(-ORE_SIGHT, -6, -ORE_SIGHT), from.offset(ORE_SIGHT, 6, ORE_SIGHT))) {
            BlockState state = level.getBlockState(pos);
            boolean needed = copper && state.is(BlockTags.COPPER_ORES) || iron && state.is(BlockTags.IRON_ORES)
                    || coal && state.is(COAL_ORES);
            boolean wanted = needed || all && ORE.test(state) && CompanionProgression.canHarvest(companion, state);
            if (!wanted || unreachable.contains(pos)
                    || owner.distanceToSqr(Vec3.atCenterOf(pos)) > ownerRange * ownerRange) {
                continue;
            }
            // Quặng đang cần trước (Đồng, Sắt, Than), quặng quý, rồi quặng dư; cùng loại thì gần trước.
            double score = eye.distanceToSqr(Vec3.atCenterOf(pos)) + (needed ? (state.is(BlockTags.COPPER_ORES) ? 0.0
                    : state.is(BlockTags.IRON_ORES) ? 25.0 : 50.0) : VALUABLE_ORE.test(state) ? 60.0 : 100.0);
            if (score >= bestScore || !isMineable(level, pos, state, owner, ORE) || inShelter(pos)
                    || !sees(level, eye, pos) || !BlockBreaking.mayBreak(companion, level, pos, state)) {
                continue;
            }
            best = pos.immutable();
            bestScore = score;
        }
        return best;
    }

    private boolean sees(Level level, Vec3 eye, BlockPos pos) {
        return BlockBreaking.visible(companion, level, eye, pos);
    }

    // Quặng đang muốn ở ngay gần (trong tầm với, hoặc vài bước), như người chơi đang đào đá thấy quặng thì đào luôn.
    // Thợ xây (khi có nhiều com) không đi tìm quặng.
    private BlockPos oreNearby(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || CompanionProgression.pickaxeLevel(companion) < 1
                || (companion.getActiveRole() == CompanionRole.BUILDER && roleFilter(Job.ORE) != Job.ORE)) {
            return null;
        }
        BlockPos ore = findOre(level, owner);
        return ore != null && companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(ore)) <= ORE_NEARBY * ORE_NEARBY
                ? ore : null;
    }

    private boolean diggable() {
        return job == Job.WOOD || job == Job.STONE || job == Job.ORE || job == Job.CLEAR || job == Job.TUNNEL;
    }

    // Khối ngay dưới chân (cùng cột, thấp hơn): không đào thẳng xuống, phải bước sang bên rồi mới đào.
    private boolean underFeet(BlockPos pos) {
        BlockPos feet = companion.blockPosition();
        return pos.getX() == feet.getX() && pos.getZ() == feet.getZ() && pos.getY() < feet.getY();
    }

    // Bước sang ô bên cạnh khối (đứng được, không phải đứng trên chính nó) để đào nó như người chơi.
    private boolean stepAside(ServerLevel level, BlockPos pos) {
        BlockPos above = pos.above();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos stand = above.relative(dir).above(dy);
                BlockPos floor = stand.below();
                if (floor.equals(pos) || !passable(level, stand) || !passable(level, stand.above())
                        || !level.getBlockState(floor).isFaceSturdy(level, floor, Direction.UP)
                        || !level.getFluidState(stand).isEmpty()) {
                    continue;
                }
                double d = companion.distanceToSqr(Vec3.atBottomCenterOf(stand));
                if (d < bestDist) {
                    bestDist = d;
                    best = stand.immutable();
                }
            }
        }
        if (best == null) {
            return false;
        }
        companion.getNavigation().moveTo(best.getX() + 0.5, best.getY(), best.getZ() + 0.5, 1.0);
        return true;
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
            if (d < bestDist && BlockBreaking.canHit(companion, level, pos) && isNaturalTree(level, pos)
                    && BlockBreaking.mayBreak(companion, level, pos, state)) {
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
    // Đào lấy đá: chỉ Đá tự nhiên (rơi ra Đá cuội). Khối Đá cuội thường là đồ người xây thì không đụng;
    // Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu thì để yên.
    private static final java.util.function.Predicate<BlockState> NATURAL_STONE = s -> s.is(Blocks.STONE);

    // Đá kén chọn (không đào khi đào hầm; nếu buộc phải đào thì nhặt về làm khối lót, không bỏ lại).
    private static boolean pickyStone(BlockState s) {
        return s.getBlock().asItem().getDefaultInstance().is(com.tranquoc.soulfellow.entity.CompanionPickup.PICKY_STONES)
                && !s.is(Blocks.STONE);
    }
    // Quặng quý: không cần cho đồ của bạn đồng hành, nhưng thấy là đào mang về cho chủ (cần đúng cuốc, vd. Kim cương
    // phải cuốc sắt).
    private static final java.util.function.Predicate<BlockState> VALUABLE_ORE = s -> s.is(BlockItemTags.GOLD_ORES.block())
            || s.is(BlockItemTags.REDSTONE_ORES.block()) || s.is(BlockItemTags.LAPIS_ORES.block())
            || s.is(BlockItemTags.DIAMOND_ORES.block()) || s.is(BlockItemTags.EMERALD_ORES.block());
    private static final java.util.function.Predicate<BlockState> ORE = s -> s.is(BlockTags.COPPER_ORES)
            || s.is(BlockTags.IRON_ORES) || s.is(COAL_ORES) || VALUABLE_ORE.test(s);

    public static boolean isMineable(Level level, BlockPos pos, BlockState state, Player owner) {
        return isMineable(level, pos, state, owner, NATURAL_STONE);
    }

    public static boolean isMineableOre(Level level, BlockPos pos, BlockState state, Player owner) {
        return isMineable(level, pos, state, owner, ORE);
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
            // Đá: chỉ tính mặt lộ bên cạnh / bên trên (không đào trần). Quặng: lộ ở trần cũng đào (với tới thì đào).
            if ((dir != Direction.DOWN || kind == ORE) && level.getBlockState(n).isAir()) {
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
        if (job == Job.CLEAR) {
            return state.is(BlockTags.LOGS) || (BlockBreaking.isPlant(level, pos, state) && state.canBeReplaced());
        }
        if (job == Job.FURNACE) {
            return state.getBlock() instanceof AbstractFurnaceBlock && pos.equals(companion.getWorkFurnace());
        }
        if (job == Job.TORCHES) {
            return isTorch(state) && companion.getWorkTorches().contains(pos);
        }
        if (job == Job.STAIRS) {
            return !state.isAir() && level instanceof ServerLevel server && pos.equals(nextStairTarget(server));
        }
        if (job == Job.TUNNEL) {
            return !passable(level, pos) && isStairDiggable(state) && level instanceof ServerLevel server
                    && BlockBreaking.mayBreak(companion, server, pos, state);
        }
        if (level instanceof ServerLevel server && !BlockBreaking.mayBreak(companion, server, pos, state)) {
            return false;
        }
        return isMineable(level, pos, state, companion.getOwnerPlayer(), job == Job.ORE ? ORE : NATURAL_STONE);
    }


    // ---------- Đào hầm tìm quặng ----------

    private static final int TUNNEL_LENGTH = 8;
    private static final int TUNNEL_NOTICE_TICKS = 6000;
    private BlockPos tunnelStart;
    private Direction tunnelDir;
    private long lastTunnelNotice = -100000L;

    // Cần quặng mà không thấy: dưới lòng đất thì đào hầm đi tìm (như người chơi đào nhánh mỏ).
    private void tunnelInstead(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        BlockPos dig = owner == null ? null : nextTunnelTarget(level, owner);
        if (dig == null) {
            return;
        }
        job = Job.TUNNEL;
        target = dig;
        long now = level.getGameTime();
        if (now - lastTunnelNotice > TUNNEL_NOTICE_TICKS) {
            lastTunnelNotice = now;
            companion.tellOwner(Component.translatable("soulfellow.work.tunnel"));
        }
    }

    // Khối kế tiếp của đường hầm 1x2 (đầu rồi chân) dài TUNNEL_LENGTH; hết hầm thì mở hầm mới từ chỗ đang đứng
    // theo hướng còn đá đặc. Không đào khi trên mặt đất, gặp nước / dung nham, sỏi / cát treo trên đầu, hố dưới chân,
    // khối không tự nhiên, hay đi quá tầm làm việc quanh chủ.
    private BlockPos nextTunnelTarget(ServerLevel level, Player owner) {
        BlockPos feet = companion.blockPosition();
        // Chỉ đào hầm khi chủ cũng đang ở dưới lòng đất gần cùng độ sâu (như cùng đào nhánh mỏ); chủ lên mặt đất,
        // về nhà, hay đi tầng khác thì thôi.
        if (level.canSeeSky(owner.blockPosition().above()) || Math.abs(owner.getY() - companion.getY()) > 6.0) {
            tunnelDir = null;
            return null;
        }
        if (!cfg().tunnelForOre || CompanionProgression.pickaxeLevel(companion) < 1 || companion.isAtHome()
                || level.canSeeSky(feet.above()) || feet.getY() >= level.getSeaLevel() || feet.getY() <= level.getMinY() + 5) {
            tunnelDir = null;
            return null;
        }
        double range = Math.max(4.0, cfg().ownerRange - 3.0);
        for (int attempt = 0; attempt < 2; attempt++) {
            if (tunnelDir == null && !pickTunnel(level, owner, feet, range)) {
                return null;
            }
            for (int i = 1; i <= TUNNEL_LENGTH; i++) {
                BlockPos step = tunnelStart.relative(tunnelDir, i);
                if (owner.distanceToSqr(Vec3.atCenterOf(step)) > range * range || tunnelProblem(level, step) != null
                        || passable(level, step.below())) {
                    break; // xa chủ, nguy hiểm, hoặc hố / hang: thôi hầm này
                }
                for (int dy = 1; dy >= 0; dy--) {
                    BlockPos pos = step.above(dy);
                    if (!passable(level, pos) && !unreachable.contains(pos)) {
                        return pos.immutable();
                    }
                }
            }
            tunnelDir = null; // hết hầm: mở hầm mới từ chỗ đứng
        }
        return null;
    }

    private boolean pickTunnel(ServerLevel level, Player owner, BlockPos feet, double range) {
        java.util.List<Direction> dirs = new java.util.ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        java.util.Collections.shuffle(dirs, new java.util.Random(companion.getRandom().nextLong()));
        for (Direction dir : dirs) {
            BlockPos first = feet.relative(dir);
            BlockPos end = feet.relative(dir, TUNNEL_LENGTH);
            boolean solid = !passable(level, first) || !passable(level, first.above());
            if (solid && tunnelProblem(level, first) == null && !passable(level, first.below())
                    && owner.distanceToSqr(Vec3.atCenterOf(end)) <= range * range) {
                tunnelStart = feet.immutable();
                tunnelDir = dir;
                return true;
            }
        }
        return false;
    }

    // Ô hầm (chân, đầu) có nguy hiểm gì không; null nếu đào được.
    private String tunnelProblem(ServerLevel level, BlockPos feet) {
        if (level.getBlockState(feet.above(2)).getBlock() instanceof FallingBlock) {
            return "gravel";
        }
        for (int dy = 0; dy <= 1; dy++) {
            BlockPos pos = feet.above(dy);
            if (!level.getFluidState(pos).isEmpty()) {
                return "fluid";
            }
            for (Direction dir : Direction.values()) {
                if (!level.getFluidState(pos.relative(dir)).isEmpty()) {
                    return "fluid";
                }
            }
            if (passable(level, pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (!isStairDiggable(state) || !BlockBreaking.mayBreak(companion, level, pos, state)) {
                return "structure";
            }
            if (pickyStone(state)) {
                return "stone"; // gặp Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu: đổi hướng hầm, không đào phá
            }
            if (state.requiresCorrectToolForDrops() && !hasCorrectTool(state)) {
                return "tool";
            }
        }
        return null;
    }

    // ---------- Bậc thang trong chòi ----------

    // Nền và tường chòi: việc khác không đụng vào (bậc thang tự tính riêng).
    private boolean inShelter(BlockPos pos) {
        BlockPos center = companion.getShelterCenter();
        return center != null && Math.abs(pos.getX() - center.getX()) <= 2 && Math.abs(pos.getZ() - center.getZ()) <= 2
                && pos.getY() >= center.getY() - 1 && pos.getY() <= center.getY() + 2;
    }

    // Khối kế tiếp của bậc thang. Bậc k: cột cách ô đầu k khối theo hướng vào trong chòi, chân ở (sàn - 1 - k);
    // mỗi bậc đào 3 khối (chân, đầu, trên đầu) như người chơi đào bậc thang đi xuống được.
    // Gặp nước / dung nham, sỏi / cát treo trên đầu, hang trống bên dưới, khối không tự nhiên, quá sâu thì dừng.
    private BlockPos nextStairTarget(ServerLevel level) {
        BlockPos center = companion.getShelterCenter();
        if (center == null || companion.isStairsDone()) {
            return null;
        }
        if (CompanionProgression.pickaxeLevel(companion) < 1) {
            stopStairs("no_pickaxe");
            return null;
        }
        Direction door = companion.getShelterDoor();
        int max = SoulfellowConfig.get().shelter.maxStairSteps;
        Player owner = companion.getOwnerPlayer();
        double range = Math.max(4.0, cfg().ownerRange - 3.0);
        for (int guard = 0; guard < 4; guard++) {
            int k = companion.getStairStep();
            BlockPos column = CompanionShelterGoal.cell(center, door, 1 - k, -1);
            BlockPos feet = new BlockPos(column.getX(), center.getY() - 1 - k, column.getZ());
            if (k > max || feet.getY() <= level.getMinY() + 5
                    || (owner != null && owner.distanceToSqr(Vec3.atCenterOf(feet)) > range * range)) {
                stopStairs("deep");
                return null;
            }
            String problem = stairProblem(level, feet);
            if (problem != null) {
                stopStairs(problem);
                return null;
            }
            for (int dy = 2; dy >= 0; dy--) {
                BlockPos pos = feet.above(dy);
                if (!passable(level, pos)) {
                    return pos;
                }
            }
            if (passable(level, feet.below())) {
                stopStairs("cave"); // bên dưới là hang trống
                return null;
            }
            companion.setStairStep(k + 1);
        }
        return null;
    }

    private static boolean passable(Level level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private String stairProblem(ServerLevel level, BlockPos feet) {
        if (level.getBlockState(feet.above(3)).getBlock() instanceof FallingBlock) {
            return "gravel";
        }
        for (int dy = 0; dy <= 2; dy++) {
            BlockPos pos = feet.above(dy);
            BlockState state = level.getBlockState(pos);
            for (Direction dir : Direction.values()) {
                if (!level.getFluidState(pos.relative(dir)).isEmpty() || !level.getFluidState(pos).isEmpty()) {
                    return "fluid";
                }
            }
            if (passable(level, pos)) {
                continue;
            }
            if (!isStairDiggable(state) || !BlockBreaking.mayBreak(companion, level, pos, state)) {
                return "structure";
            }
            if (pickyStone(state)) {
                return "stone"; // gặp Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu: đổi hướng hầm, không đào phá
            }
            if (state.requiresCorrectToolForDrops() && !hasCorrectTool(state)) {
                return "tool";
            }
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

    // Khối tự nhiên dưới đất: đá, đất, sỏi, đất sét, quặng các loại.
    public static boolean isStairDiggable(BlockState state) {
        return state.is(BlockTags.BASE_STONE_OVERWORLD) || state.is(BlockTags.DIRT) || state.is(Blocks.GRAVEL)
                || state.is(Blocks.CLAY) || state.is(Blocks.CALCITE) || state.is(Blocks.DRIPSTONE_BLOCK)
                || state.is(Blocks.SMOOTH_BASALT) || state.is(BlockTags.COPPER_ORES) || state.is(BlockTags.IRON_ORES)
                || state.is(COAL_ORES) || state.is(BlockItemTags.GOLD_ORES.block())
                || state.is(BlockItemTags.REDSTONE_ORES.block()) || state.is(BlockItemTags.LAPIS_ORES.block())
                || state.is(BlockItemTags.DIAMOND_ORES.block()) || state.is(BlockItemTags.EMERALD_ORES.block());
    }

    private void stopStairs(String reason) {
        if (!companion.isStairsDone()) {
            companion.setStairsDone(true);
            companion.tellOwner(Component.translatable("soulfellow.shelter.stairs_stop." + reason));
        }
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

    // Đang làm việc mà chỗ đứng tối (trong hang / dưới mái che: ánh trời yếu, ánh đuốc dưới work.torchLightLevel)
    // thì cắm Đuốc lên vách gần mình, như người chơi soi đường. Chỉ cắm trên vách (Đuốc gắn tường), không cắm dưới
    // sàn; ưu tiên ngang tầm mắt. Không có vách nào trong tầm tay thì thôi, đi tiếp rồi cắm sau.
    private void placeTorchIfDark(ServerLevel level) {
        torchDebug = placeWallTorchIfDark(companion, level, companion::addWorkTorch);
    }

    // Dùng chung (Beta 1: cả lúc đào bậc xuống theo chủ). onPlaced: ghi nhớ Đuốc để nhổ lại, hoặc bỏ qua (để lại soi đường).
    // Trả về trạng thái cho /companion debug: none, lit, no wall, placed.
    public static String placeWallTorchIfDark(SoulfellowEntity companion, ServerLevel level,
                                              java.util.function.Consumer<BlockPos> onPlaced) {
        BlockPos feet = companion.blockPosition();
        if (CompanionProgression.torchCount(companion) <= 0 || !isDark(level, feet)) {
            return CompanionProgression.torchCount(companion) <= 0 ? "none" : "lit";
        }
        BlockPos spot = null;
        BlockState state = null;
        double bestDist = Double.MAX_VALUE;
        for (int dy = 1; dy >= 0 && spot == null; dy--) { // ngang mắt trước, rồi ngang chân
            for (int dx = -2; dx <= 2; dx++) {
                for (int dz = -2; dz <= 2; dz++) {
                    BlockPos pos = feet.offset(dx, dy, dz);
                    double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
                    if (d >= bestDist || !BlockBreaking.freeToPlace(level, pos)
                            || !BlockBreaking.canReachToPlace(companion, pos) || !isDark(level, pos)) {
                        continue;
                    }
                    BlockState wall = wallTorch(level, pos);
                    if (wall != null && BlockBreaking.mayPlace(companion, level, pos, wall)) {
                        spot = pos.immutable();
                        state = wall;
                        bestDist = d;
                    }
                }
            }
        }
        if (spot == null) {
            return "no wall";
        }
        // 26.4: ánh Đuốc làm Nhũ băng gần đó tan và rơi xuống: không cắm.
        if (DeepFreeze.icicleNear(level, spot, 9)) {
            return "icicles";
        }
        boolean fromBag = CompanionCrafting.take(companion.getBag(), s -> s.is(net.minecraft.world.item.Items.TORCH), 1);
        if (!fromBag) {
            ItemStack off = companion.getOffhandItem();
            if (!off.is(net.minecraft.world.item.Items.TORCH)) {
                return "none";
            }
            off.shrink(1);
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(spot));
        BlockBreaking.place(companion, level, spot, state);
        companion.swing(InteractionHand.OFF_HAND, SwingAnimation.DEFAULT, false);
        onPlaced.accept(spot);
        return "placed";
    }

    // Tối như người chơi thấy cần soi: dưới mái / trong hang (ánh trời < 8) và ánh đuốc, lửa yếu.
    private static boolean isDark(Level level, BlockPos pos) {
        return level.getBrightness(LightLayer.SKY, pos) < 8
                && level.getBrightness(LightLayer.BLOCK, pos) <= SoulfellowConfig.get().work.torchLightLevel;
    }

    // Đuốc gắn tường đứng được ở ô này (có vách chắc một bên), null nếu không.
    public static BlockState wallTorch(Level level, BlockPos pos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockState wall = Blocks.WALL_TORCH.defaultBlockState().setValue(WallTorchBlock.FACING, dir);
            if (wall.canSurvive(level, pos)) {
                return wall;
            }
        }
        return null;
    }

    public String torchDebug() {
        return torchDebug;
    }

    // ---------- Cầm đồ ----------






}
