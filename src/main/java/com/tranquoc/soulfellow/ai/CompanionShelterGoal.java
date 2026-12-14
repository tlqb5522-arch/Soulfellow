package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.HashSet;
import java.util.List;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Chòi trú đêm khi chưa có giường, như đêm đầu của người chơi:
//   - trời tối, chủ đứng yên gần com vài giây ở ngoài trời (hoặc chủ bảo "trú đêm") thì com dựng chòi quanh chỗ chủ đứng:
//     trong 3x3, tường cao 2, mái phẳng, bằng Đá cuội / Đất / đá trong túi (thiếu thì đào Đất / đá tự nhiên quanh đó);
//     vách núi, khối sẵn có được dùng luôn cho đỡ tốn;
//   - chừa 2 ô làm cửa, chủ vào trong thì bịt lại; đặt Lửa trại ở một góc cho sáng (không làm được thì cắm Đuốc);
//   - trong đêm com đào bậc thang xuống tìm quặng (CompanionWorkGoal, việc STAIRS); đào xong mới ngồi bên lửa
//     (CompanionCampGoal: nướng, kể chuyện nếu đã quen đủ ngày);
//   - sáng ra com mở 2 ô cửa, để chòi lại.
// Đặt / phá khối theo luật chung ở BlockBreaking (mobGriefing, khoanh đất, bảo vệ điểm hồi sinh).
// Nhiều com cùng chủ (CompanionRoles): chỉ com có phần dựng chòi (Thợ xây, hoặc com làm thay) dựng; com khác là khách:
// vào trong trước khi bịt cửa, ở chung tới sáng (khách không mở cửa, chủ chòi mở).
public class CompanionShelterGoal extends Goal {
    private static final double OWNER_NEAR = 6.0;
    private static final double OWNER_RANGE = 16.0;
    private static final int PLACE_INTERVAL = 4;          // như người chơi bấm đặt liên tục
    private static final int WAIT_OWNER_TICKS = 600;      // chờ chủ vào chòi 30 giây
    private static final int GATHER_RANGE = 8;
    private static final int GOTO_TIMEOUT = 160;
    private static final int COLLECT_TIMEOUT = 80;
    private static final int WAIT_GUESTS_TICKS = 200;     // chủ đã vào: chờ các com khách thêm 10 giây rồi bịt cửa

    private enum Phase { GATHER_GOTO, GATHER_BREAK, COLLECT, INSIDE, BUILD, WAIT_OWNER, OPEN, GUEST }

    private final SoulfellowEntity companion;
    private final Set<BlockPos> unreachable = new HashSet<>();
    private final Set<UUID> skipItems = new HashSet<>();
    private Phase phase;
    private BlockPos target;
    private BlockPos lastBroken;
    private ItemEntity collectItem;
    private float progress;
    private int ticks;
    private int checkCooldown;
    private Vec3 lastOwnerPos;
    private int stillChecks;
    private boolean askedOwnerIn;
    private int guestWait;
    private String debugReason = "";

    // Khối để xây: khối lấp chỗ (Đá cuội, Đất, các loại đá...) trừ Ván.
    public static final Predicate<ItemStack> BUILD_BLOCK = s -> CompanionPickup.isFillerBlock(s)
            && !s.is(ItemTags.PLANKS) && s.getItem() instanceof BlockItem;

    public CompanionShelterGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    private static SoulfellowConfig.Shelter cfg() {
        return SoulfellowConfig.get().shelter;
    }

    public String debugReason() {
        return phase != null ? phase.name() : debugReason;
    }

    // ---------- Bố cục chòi (theo hướng cửa) ----------

    // Ô trong chòi: a theo hướng cửa (-1..1), b sang phải (-1..1). Tường ở |a| = 2 hoặc |b| = 2, cửa ở a = 2, b = 0.
    public static BlockPos cell(BlockPos center, Direction door, int a, int b) {
        return center.relative(door, a).relative(door.getClockWise(), b);
    }

    public static BlockPos doorLower(BlockPos center, Direction door) {
        return cell(center, door, 2, 0);
    }

    public static BlockPos campfirePos(BlockPos center, Direction door) {
        return cell(center, door, -1, 1);
    }

    // Thứ tự đặt: tường dưới, tường trên, mái; cửa để riêng.
    public static List<BlockPos> plan(BlockPos center, Direction door) {
        List<BlockPos> list = new ArrayList<>();
        BlockPos doorPos = doorLower(center, door);
        for (int dy = 0; dy <= 1; dy++) {
            for (int a = -2; a <= 2; a++) {
                for (int b = -2; b <= 2; b++) {
                    if (Math.max(Math.abs(a), Math.abs(b)) != 2) {
                        continue;
                    }
                    BlockPos pos = cell(center, door, a, b).above(dy);
                    if (!pos.equals(doorPos) && !pos.equals(doorPos.above())) {
                        list.add(pos);
                    }
                }
            }
        }
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                list.add(cell(center, door, a, b).above(2));
            }
        }
        return list;
    }

    // Ô tường / mái còn trống (kể cả cỏ, hoa: đập đi trước rồi đặt).
    private static boolean needsBlock(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() || BlockBreaking.isPlant(level, pos, state);
    }

    private static boolean passableForSite(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() || BlockBreaking.isPlant(level, pos, state);
    }

    // Chỗ dựng được: 9 ô trong trống (chân, đầu), nền chắc. Trả về hướng cửa hợp (phía có lối vào trống), null nếu không.
    public static Direction siteDoor(Level level, BlockPos center, Direction preferred) {
        for (int a = -1; a <= 1; a++) {
            for (int b = -1; b <= 1; b++) {
                BlockPos pos = center.offset(a, 0, b);
                if (!passableForSite(level, pos) || !passableForSite(level, pos.above())
                        || !level.getFluidState(pos).isEmpty()
                        || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                    return null;
                }
            }
        }
        return preferred.getAxis().isHorizontal() ? preferred : Direction.NORTH;
    }

    // ---------- Goal ----------

    @Override
    public boolean canUse() {
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = 10;
        if (!cfg().enabled || !(companion.level() instanceof ServerLevel level) || !ready()) {
            stillChecks = 0;
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        BlockPos center = companion.getShelterCenter();
        if (center != null) {
            if (companion.distanceToSqr(Vec3.atCenterOf(center)) > 48.0 * 48.0) {
                companion.clearShelter(); // đã đi xa chòi: thôi
                return false;
            }
            if (companion.isShelterGuest()) {
                return guestCanUse();
            }
            if (companion.isShelterClosed()) {
                // Sáng ra: mở cửa.
                if (!companion.isNightTime() && companion.distanceToSqr(Vec3.atCenterOf(center)) <= 16.0 * 16.0) {
                    phase = Phase.OPEN;
                    return true;
                }
                return false;
            }
            // Chòi dựng dở (bị quái cắt ngang...): làm tiếp nếu còn tối và chủ còn gần.
            if (!companion.isNightTime() && !companion.isShelterRequested()) {
                companion.clearShelter();
                return false;
            }
            phase = haveEnoughBlocks(level) ? Phase.INSIDE : Phase.GATHER_GOTO;
            return true;
        }
        if (owner.distanceToSqr(companion) > OWNER_NEAR * OWNER_NEAR || !companion.hasBuildDuty()) {
            stillChecks = 0; // nhiều com: việc dựng chòi là của com khác
            return false;
        }
        boolean requested = companion.isShelterRequested();
        if (!requested && companion.isAtHome()) {
            return false; // Beta 1: ở nhà thì ngủ giường nhà, không dựng chòi
        }
        if (!requested && !autoConditions(level, owner)) {
            return false;
        }
        BlockPos spot = findSite(level, owner);
        companion.clearShelterRequest();
        if (spot == null) {
            companion.markShelterTried();
            companion.tellOwner(Component.translatable("soulfellow.shelter.no_site"));
            return false;
        }
        Direction door = Direction.fromYRot(owner.getYRot()); // cửa quay về phía chủ đang nhìn
        companion.startShelter(spot, door);
        CompanionRoles.inviteGuests(companion); // nhiều com: cả nhóm ở chung
        askedOwnerIn = false;
        if (!requested) {
            companion.tellOwner(Component.translatable("soulfellow.shelter.start"));
        }
        phase = haveEnoughBlocks(level) ? Phase.INSIDE : Phase.GATHER_GOTO;
        return true;
    }

    // Khách: chưa bịt cửa thì vào trong chờ; chủ chòi bỏ dở thì thôi; đã bịt cửa thì ở yên (cắm trại, đào bậc thang),
    // sáng ra chủ chòi mở cửa, khách chỉ quên chòi đi.
    private boolean guestCanUse() {
        if (companion.isShelterClosed()) {
            if (!companion.isNightTime()) {
                companion.clearShelter();
            }
            return false;
        }
        if (!companion.isNightTime() || CompanionRoles.shelterHost(companion) == null) {
            companion.clearShelter();
            return false;
        }
        phase = Phase.GUEST;
        return true;
    }

    private boolean ready() {
        Player owner = companion.getOwnerPlayer();
        return owner != null && owner.level() == companion.level() && !owner.isSpectator()
                && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isQuarantined()
                && !companion.isImmobilized() && companion.getTarget() == null && !companion.isInWater()
                && !companion.isEating() && !companion.isPassenger()
                && companion.distanceToSqr(owner) <= OWNER_RANGE * OWNER_RANGE;
    }

    // Tự dựng: đang làm việc, trời tối, đêm nay chưa dựng, chủ đứng yên ngoài trời, không có Lửa trại sẵn (đêm cắm trại).
    private boolean autoConditions(ServerLevel level, Player owner) {
        if (companion.getWorkMode() != SoulfellowEntity.WorkMode.WORK || !companion.isNightTime()
                || companion.getShelterDay() == companion.currentDay()) {
            stillChecks = 0;
            return false;
        }
        Vec3 pos = owner.position();
        if (lastOwnerPos != null && pos.distanceToSqr(lastOwnerPos) < 0.09 && owner.onGround()) {
            stillChecks++;
        } else {
            stillChecks = 0;
        }
        lastOwnerPos = pos;
        if (stillChecks < cfg().ownerStillSeconds * 2) { // canUse xét mỗi 10 tick
            return false;
        }
        stillChecks = 0;
        return level.getBrightness(LightLayer.SKY, owner.blockPosition()) >= 8 // ngoài trời, chưa có mái
                && !owner.isInWater() && !owner.isPassenger()
                && CompanionCampGoal.findLitCampfire(level, owner.blockPosition(), 6) == null;
    }

    // Chỗ chủ đứng, không được thì ô gần đó (lệch tối đa 2 khối, cao thấp 1).
    private BlockPos findSite(ServerLevel level, Player owner) {
        BlockPos at = owner.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-2, -1, -2), at.offset(2, 1, 2))) {
            double d = pos.distSqr(at);
            if (d < bestDist && siteDoor(level, pos, Direction.NORTH) != null) {
                best = pos.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        if (phase == null || !ready() || companion.getShelterCenter() == null) {
            return false;
        }
        if (phase == Phase.GUEST) {
            return companion.isShelterGuest() && !companion.isShelterClosed() && companion.isNightTime();
        }
        return phase == Phase.OPEN || companion.isNightTime() || !companion.isShelterClosed();
    }

    @Override
    public void start() {
        ticks = 0;
        target = null;
        progress = 0.0F;
        if (phase == Phase.OPEN) {
            walkTo(cell(companion.getShelterCenter(), companion.getShelterDoor(), 1, 0));
        } else if (phase == Phase.GUEST) {
            walkTo(freeInsideCell(companion.getShelterCenter()));
        } else if (phase == Phase.INSIDE) {
            walkInside();
        } else {
            nextGather();
        }
    }

    @Override
    public void stop() {
        if (target != null && companion.level() instanceof ServerLevel level) {
            BlockBreaking.clearCrack(companion, level, target);
        }
        companion.getNavigation().stop();
        BlockBreaking.equipBestWeapon(companion);
        phase = null;
        target = null;
        collectItem = null;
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
        BlockPos center = companion.getShelterCenter();
        if (center == null) {
            phase = null;
            return;
        }
        ticks++;
        switch (phase) {
            case GATHER_GOTO -> tickGatherGoto(level);
            case GATHER_BREAK -> tickGatherBreak(level);
            case COLLECT -> tickCollect(level);
            case INSIDE -> tickInside(level, center);
            case BUILD -> tickBuild(level, center);
            case WAIT_OWNER -> tickWaitOwner(level, center);
            case OPEN -> tickOpen(level, center);
            case GUEST -> tickGuest(center);
        }
    }

    // ---------- Gom khối ----------

    private int blocksNeeded(ServerLevel level) {
        BlockPos center = companion.getShelterCenter();
        Direction door = companion.getShelterDoor();
        int n = 0;
        for (BlockPos pos : plan(center, door)) {
            if (needsBlock(level, pos)) {
                n++;
            }
        }
        BlockPos d = doorLower(center, door);
        if (needsBlock(level, d)) n++;
        if (needsBlock(level, d.above())) n++;
        return n;
    }

    private boolean haveEnoughBlocks(ServerLevel level) {
        return CompanionCrafting.count(companion.getBag(), BUILD_BLOCK) >= blocksNeeded(level);
    }

    private void nextGather() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (haveEnoughBlocks(level)) {
            phase = Phase.INSIDE;
            walkInside();
            return;
        }
        target = findGatherBlock(level);
        if (target == null) {
            companion.tellOwner(Component.translatable("soulfellow.shelter.no_blocks"));
            companion.clearShelter();
            companion.markShelterTried();
            phase = null;
            return;
        }
        phase = Phase.GATHER_GOTO;
        ticks = 0;
        walkTo(target);
    }

    // Đất (mặt trên lộ ra) hoặc đá tự nhiên lộ ra (khi có cuốc), quanh chòi nhưng ngoài nền chòi.
    private BlockPos findGatherBlock(ServerLevel level) {
        BlockPos center = companion.getShelterCenter();
        Player owner = companion.getOwnerPlayer();
        boolean pickaxe = CompanionProgression.pickaxeLevel(companion) >= 1;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-GATHER_RANGE, -2, -GATHER_RANGE),
                center.offset(GATHER_RANGE, 3, GATHER_RANGE))) {
            if (Math.abs(pos.getX() - center.getX()) <= 2 && Math.abs(pos.getZ() - center.getZ()) <= 2
                    && pos.getY() >= center.getY() - 1 && pos.getY() <= center.getY() + 2) {
                continue; // nền và tường chòi
            }
            if (unreachable.contains(pos) || (owner != null && pos.equals(owner.blockPosition().below()))
                    || pos.equals(companion.blockPosition().below())) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d >= bestDist) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            boolean dirt = state.is(BlockTags.DIRT) && level.getBlockState(pos.above()).isAir();
            boolean stone = pickaxe && CompanionWorkGoal.isMineable(level, pos, state, owner);
            if ((dirt || stone) && level.getFluidState(pos.above()).isEmpty()
                    && BlockBreaking.mayBreak(companion, level, pos, state)) {
                best = pos.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private void tickGatherGoto(ServerLevel level) {
        if (target == null || level.getBlockState(target).isAir()) {
            nextGather();
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (BlockBreaking.canHit(companion, level, target)) {
            companion.getNavigation().stop();
            phase = Phase.GATHER_BREAK;
            progress = 0.0F;
            ticks = 0;
            BlockBreaking.equipFor(companion, level.getBlockState(target));
        } else if (ticks > GOTO_TIMEOUT || (companion.getNavigation().isDone() && ticks > 10)) {
            unreachable.add(target);
            nextGather();
        }
    }

    private void tickGatherBreak(ServerLevel level) {
        BlockState state = level.getBlockState(target);
        if (state.isAir() || !BlockBreaking.canHit(companion, level, target)) {
            BlockBreaking.clearCrack(companion, level, target);
            nextGather();
            return;
        }
        progress = BlockBreaking.hit(companion, level, target, state, progress, ticks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, target, state);
            lastBroken = target;
            target = null;
            phase = Phase.COLLECT;
            ticks = 0;
            collectItem = null;
        }
    }

    private void tickCollect(ServerLevel level) {
        if (collectItem == null || collectItem.isRemoved() || ticks > COLLECT_TIMEOUT) {
            if (collectItem != null && !collectItem.isRemoved()) {
                skipItems.add(collectItem.getUUID());
            }
            collectItem = findDrop(level);
            ticks = 0;
            if (collectItem == null) {
                nextGather();
                return;
            }
            companion.getNavigation().moveTo(collectItem, 1.0);
        }
        if (ticks % 20 == 0) {
            companion.getNavigation().moveTo(collectItem, 1.0);
        }
    }

    private ItemEntity findDrop(ServerLevel level) {
        if (lastBroken == null) {
            return null;
        }
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(lastBroken).inflate(3.0))) {
            ItemStack stack = item.getItem();
            if (item.isRemoved() || skipItems.contains(item.getUUID()) || !BUILD_BLOCK.test(stack)
                    || !BagKeeper.hasRoom(companion.getBag(), stack)) {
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

    // ---------- Xây ----------

    private void walkInside() {
        BlockPos center = companion.getShelterCenter();
        ticks = 0;
        walkTo(freeInsideCell(center));
    }

    // Ô trong chòi không có chủ hay com khác đứng (com đứng trong mà đặt tường). Khách tránh dãy bậc thang (b = -1).
    private BlockPos freeInsideCell(BlockPos center) {
        Direction door = companion.getShelterDoor();
        Player owner = companion.getOwnerPlayer();
        int[][] order = companion.isShelterGuest()
                ? new int[][] {{0, 1}, {1, 1}, {0, 0}, {1, 0}, {-1, 0}, {0, -1}, {1, -1}, {-1, -1}}
                : new int[][] {{0, 0}, {0, -1}, {0, 1}, {1, -1}, {1, 1}, {-1, 0}, {1, 0}, {-1, -1}};
        for (int[] ab : order) {
            BlockPos pos = cell(center, door, ab[0], ab[1]);
            if ((owner == null || !owner.blockPosition().equals(pos)) && !takenByOther(pos)) {
                return pos;
            }
        }
        return center;
    }

    private boolean takenByOther(BlockPos pos) {
        if (companion.blockPosition().equals(pos)) {
            return false; // chỗ mình đang đứng
        }
        return !companion.level().getEntitiesOfClass(SoulfellowEntity.class, new AABB(pos),
                other -> other != companion).isEmpty();
    }

    // Khách: vào trong, đứng yên chờ chủ chòi bịt cửa.
    private void tickGuest(BlockPos center) {
        if (isInside(center, companion.blockPosition())) {
            if (!companion.getNavigation().isDone()) {
                companion.getNavigation().stop();
            }
            return;
        }
        if (ticks % 20 == 1) {
            walkTo(freeInsideCell(center));
        }
    }

    private boolean isInside(BlockPos center, BlockPos pos) {
        return Math.abs(pos.getX() - center.getX()) <= 1 && Math.abs(pos.getZ() - center.getZ()) <= 1
                && Math.abs(pos.getY() - center.getY()) <= 1;
    }

    private void tickInside(ServerLevel level, BlockPos center) {
        if (isInside(center, companion.blockPosition())) {
            companion.getNavigation().stop();
            phase = Phase.BUILD;
            ticks = 0;
            return;
        }
        if (ticks > GOTO_TIMEOUT || (companion.getNavigation().isDone() && ticks > 20)) {
            if (ticks > GOTO_TIMEOUT * 2) {
                companion.tellOwner(Component.translatable("soulfellow.shelter.no_site"));
                companion.clearShelter();
                phase = null;
                return;
            }
            walkTo(freeInsideCell(center));
        }
    }

    private void tickBuild(ServerLevel level, BlockPos center) {
        if (ticks % PLACE_INTERVAL != 0) {
            return;
        }
        Direction door = companion.getShelterDoor();
        for (BlockPos pos : plan(center, door)) {
            if (!needsBlock(level, pos)) {
                continue;
            }
            if (!placeBuildBlock(level, pos)) {
                continue; // vướng ai đứng / không được đặt: đi tiếp, lát quay lại
            }
            return;
        }
        // Tường và mái xong (chỗ không đặt được thì bỏ qua). Thiếu khối giữa chừng thì đi gom.
        if (CompanionCrafting.count(companion.getBag(), BUILD_BLOCK) < 2 && blocksNeeded(level) > 0) {
            nextGather();
            return;
        }
        phase = Phase.WAIT_OWNER;
        ticks = 0;
        guestWait = 0;
    }

    private boolean placeBuildBlock(ServerLevel level, BlockPos pos) {
        ItemStack stack = CompanionCrafting.findStack(companion.getBag(), BUILD_BLOCK);
        if (stack == null || !BlockBreaking.canReachToPlace(companion, pos)) {
            return false;
        }
        BlockState state = ((BlockItem) stack.getItem()).getBlock().defaultBlockState();
        if (!BlockBreaking.mayPlace(companion, level, pos, state)) {
            return false;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        stack.shrink(1);
        companion.getBag().setChanged();
        BlockBreaking.place(companion, level, pos, state);
        return true;
    }

    // Chờ chủ vào trong rồi bịt cửa, đặt Lửa trại.
    private void tickWaitOwner(ServerLevel level, BlockPos center) {
        Player owner = companion.getOwnerPlayer();
        Direction door = companion.getShelterDoor();
        boolean ownerIn = owner != null && isInside(center, owner.blockPosition());
        if (!ownerIn) {
            if (!askedOwnerIn) {
                askedOwnerIn = true;
                companion.tellOwner(Component.translatable("soulfellow.shelter.come_in"));
            }
            if (ticks > WAIT_OWNER_TICKS || owner == null || owner.distanceToSqr(Vec3.atCenterOf(center)) > OWNER_RANGE * OWNER_RANGE) {
                companion.clearShelter(); // chủ không vào: để chòi đó, thôi
                companion.markShelterTried();
                phase = null;
            }
            return;
        }
        if (!isInside(center, companion.blockPosition())) {
            if (ticks % 20 == 0) {
                walkTo(freeInsideCell(center));
            }
            return;
        }
        // Chờ các com khách vào hết (tối đa WAIT_GUESTS_TICKS), com nào gục / ở xa thì thôi.
        if (guestWait < WAIT_GUESTS_TICKS) {
            boolean waiting = false;
            for (SoulfellowEntity guest : CompanionRoles.guests(companion)) {
                if (!guest.isDowned() && !isInside(center, guest.blockPosition())) {
                    waiting = true;
                    break;
                }
            }
            if (waiting) {
                guestWait++;
                return;
            }
            guestWait = WAIT_GUESTS_TICKS;
        }
        if (ticks % PLACE_INTERVAL != 0) {
            return;
        }
        BlockPos d = doorLower(center, door);
        for (BlockPos pos : new BlockPos[] {d, d.above()}) {
            if (needsBlock(level, pos)) {
                if (!placeBuildBlock(level, pos) && ticks > 200) {
                    break; // không bịt được (hết khối / vướng): thôi, cửa để ngỏ
                }
                return;
            }
        }
        placeLight(level, center, door);
        companion.closeShelter();
        for (SoulfellowEntity guest : CompanionRoles.guests(companion)) {
            guest.closeShelter(); // khách ở chung: đêm nay coi như có chòi (cắm trại, Thợ mỏ đào bậc thang)
        }
        CompanionSleepGoal.placeBeds(companion, level, center, door); // có Giường rơm: 1 cho chủ, 1 cho mình
        companion.tellOwner(Component.translatable(companion.getTeamSize() >= 2 && !companion.hasMineDuty()
                ? "soulfellow.shelter.done_team" : "soulfellow.shelter.done"));
        phase = null;
    }

    // Lửa trại ở góc trong cùng (làm được thì làm), không thì cắm Đuốc lên vách ở góc đó, ngang tầm mắt.
    private void placeLight(ServerLevel level, BlockPos center, Direction door) {
        BlockPos pos = campfirePos(center, door);
        if (CompanionProgression.craftCampfire(companion, level)) {
            BlockState fire = Blocks.CAMPFIRE.defaultBlockState().setValue(CampfireBlock.FACING, door);
            if (BlockBreaking.mayPlace(companion, level, pos, fire)
                    && CompanionCrafting.take(companion.getBag(), s -> s.is(Items.CAMPFIRE), 1)) {
                BlockBreaking.place(companion, level, pos, fire);
                return;
            }
        }
        BlockPos high = pos.above();
        BlockState torch = CompanionWorkGoal.wallTorch(level, high);
        if (torch != null && BlockBreaking.freeToPlace(level, high) && BlockBreaking.mayPlace(companion, level, high, torch)
                && !DeepFreeze.icicleNear(level, high, 9) // 26.4: ánh Đuốc làm Nhũ băng rơi
                && CompanionCrafting.take(companion.getBag(), s -> s.is(Items.TORCH), 1)) {
            BlockBreaking.place(companion, level, high, torch);
        }
    }

    // ---------- Sáng ra: mở cửa ----------

    private void tickOpen(ServerLevel level, BlockPos center) {
        Direction door = companion.getShelterDoor();
        BlockPos d = doorLower(center, door);
        BlockPos next = !level.getBlockState(d.above()).isAir() ? d.above() : !level.getBlockState(d).isAir() ? d : null;
        if (next == null) {
            companion.clearShelter(); // cửa đã mở (chủ mở hay com mở)
            phase = null;
            return;
        }
        BlockState state = level.getBlockState(next);
        if (!BuildBlocks.isOurs(state) || !BlockBreaking.mayBreak(companion, level, next, state)) {
            companion.clearShelter();
            phase = null;
            return;
        }
        if (!BlockBreaking.canHit(companion, level, next)) {
            if (ticks > GOTO_TIMEOUT) {
                companion.clearShelter();
                phase = null;
            } else if (ticks % 20 == 0) {
                walkTo(cell(center, door, 1, 0));
            }
            return;
        }
        companion.getNavigation().stop();
        if (target == null || !target.equals(next)) {
            target = next;
            progress = 0.0F;
            BlockBreaking.equipFor(companion, state);
        }
        progress = BlockBreaking.hit(companion, level, next, state, progress, ticks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, next, state);
            target = null;
            progress = 0.0F;
        }
    }

    // Cửa là khối xây chòi (Đá cuội, Đất, đá...), không phải thứ khác chủ đã đặt vào đó.
    private static final class BuildBlocks {
        static boolean isOurs(BlockState state) {
            return BUILD_BLOCK.test(new ItemStack(state.getBlock().asItem())) || state.is(Blocks.GRASS_BLOCK);
        }
    }

    private void walkTo(BlockPos pos) {
        companion.getNavigation().moveTo(companion.getNavigation().createPath(pos, 0), 1.0);
    }
}
