package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionBond;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayDeque;
import java.util.Deque;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.PostSpawnProcessor;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.sheep.Sheep;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.item.crafting.SingleRecipeInput;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.entity.CampfireBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Đêm cắm trại: trời tối, chủ đứng cạnh Lửa trại đang cháy (chủ đặt, hoặc com dựng khi chủ bảo "cắm trại")
// thì com tới ngồi bên lửa, luôn ngồi trên Đệm (Cushion) như người chơi:
//   1. có Đệm trống gần lửa thì ngồi luôn;
//   2. không có thì đặt Đệm trong túi, hoặc tự làm (Len → Phiến len → Đệm, cần Bàn chế tạo; không có bàn thì
//      tự làm bàn từ Khúc gỗ / Ván);
//   3. không có Len: có Kéo thì đi xén Cừu gần đó rồi nhặt len; không thì xin chủ (chủ ném Len cho là com nhặt).
// Lúc chờ Đệm thì đứng cạnh lửa, vẫn nướng đồ và kể chuyện.
// Com đặt đồ sống trong túi lên lửa nướng như người chơi (đồ chín tự bật ra, com tạm đứng dậy để CompanionCollectLootGoal
// nhặt rồi ngồi lại), và kể chuyện: kỷ niệm đã cùng trải qua hoặc truyền thuyết về linh hồn Soulfellow
// (CompanionMemories). Tối đa 2 chuyện mỗi đêm, mỗi chuyện xong thêm chút hảo cảm.
// Có quái (có mục tiêu) thì đứng dậy ngay; chủ đi khỏi lửa hoặc trời sáng thì thôi.
public class CompanionCampGoal extends Goal {
    private static final double OWNER_NEAR_FIRE = 6.0;     // chủ đứng trong khoảng này quanh lửa thì tính là đang cắm trại
    private static final double LEAVE_FIRE = 10.0;         // chủ ra xa hơn thì com đứng dậy đi theo
    private static final int SEARCH = 6;
    private static final int LINE_DELAY = 70;              // 3,5 giây mỗi câu
    private static final int COOK_INTERVAL = 40;
    // Giới hạn nướng mỗi đêm, số chuyện, bật / tắt: config/soulfellow.json (mục camp).
    private static final double CUSHION_NEAR_FIRE = 3.5;   // Đệm cách lửa trong khoảng này thì tính là chỗ ngồi
    private static final double SHEEP_RANGE = 24.0;        // đi xén Cừu trong khoảng này quanh lửa
    private static final double WOOL_RANGE = 10.0;         // nhặt Len rơi trong khoảng này
    private static final int REPLAN_TICKS = 40;
    private static final double LOOT_RANGE = 8.0;          // đồ chín văng ra trong khoảng này quanh lửa thì đi nhặt

    private enum Phase { TO_CUSHION, TO_SPOT, SHEAR, FETCH, WAIT, SEATED }

    private final SoulfellowEntity companion;
    private BlockPos fire;
    private BlockPos seat;              // chỗ đặt Đệm / đứng chờ
    private Cushion cushion;
    private Sheep sheep;
    private ItemEntity fetchItem;       // đồ đang đi nhặt (Len, hoặc đồ chín bật khỏi lửa)
    private int lootCheck;
    private boolean offeredSeat;        // đã đặt thêm Đệm cho chủ trong lần ngồi này
    private final java.util.Set<java.util.UUID> unreachable = new java.util.HashSet<>(); // đồ không tới được, bỏ qua
    private Phase phase;
    private int replan;
    private int checkCooldown;
    private long askedDay = -1L;        // đã xin Len đêm nay chưa
    private long bedDay = -1L;          // đã đặt Giường rơm quanh lửa đêm nay chưa
    private int restTicks;
    private int storyAt;
    private int lineTimer;
    private int cookTimer;
    private boolean saidCooking;
    private final Deque<Component> pendingLines = new ArrayDeque<>();

    private static SoulfellowConfig.Camp camp() {
        return SoulfellowConfig.get().camp;
    }

    public CompanionCampGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    // Cho /companion debug: đang ở bước nào, hoặc vì sao chưa cắm trại.
    private String debugReason = "";

    public String debugReason() {
        if (phase == null || fire == null) {
            return debugReason;
        }
        if (phase == Phase.SEATED || phase == Phase.WAIT) {
            // ví dụ "SEATED story 1/2 in 45s"
            return phase.name() + " story " + companion.getMemories().storiesOn(companion.currentDay()) + "/"
                    + camp().maxStoriesPerNight + (pendingLines.isEmpty() ? " in " + Math.max(0, (storyAt - restTicks) / 20) + "s" : " telling");
        }
        return phase.name();
    }

    @Override
    public boolean canUse() {
        // Không dùng tickCount % 20: GoalSelector chỉ xét canUse mỗi 2 tick (lệch theo id), com id lẻ không bao giờ trùng.
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = 10;
        if (!ready()) {
            debugReason = companion.isNightTime() ? (companion.getTarget() != null ? "target" : "busy") : "";
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        BlockPos found = findLitCampfire(companion.level(), owner.blockPosition(), SEARCH);
        if (found == null || owner.distanceToSqr(Vec3.atCenterOf(found)) > OWNER_NEAR_FIRE * OWNER_NEAR_FIRE
                || companion.distanceToSqr(Vec3.atCenterOf(found)) > 20.0 * 20.0) {
            debugReason = "";
            return false;
        }
        BlockPos spot = findSeat(found, owner);
        Cushion free = findCushion(found);
        if (spot == null && free == null) {
            debugReason = "no seat";
            return false;
        }
        debugReason = "";
        fire = found;
        seat = spot;
        cushion = free;
        return true;
    }

    // Còn đủ điều kiện ngồi bên lửa không (dùng cả lúc bắt đầu lẫn lúc đang ngồi).
    private boolean ready() {
        Player owner = companion.getOwnerPlayer();
        return camp().enabled && owner != null && owner.level() == companion.level() && !owner.isSpectator()
                && companion.getCommand() == Command.FOLLOW && !companion.isDowned() && !companion.isQuarantined()
                && companion.isNightTime() && companion.getTarget() == null && !companion.isInWater()
                && !companion.isEating() && !companion.isShelterDigging() // trong chòi: đào bậc thang trước
                && !companion.isSleeping()
                && !(companion.getActiveRole() == com.tranquoc.soulfellow.entity.CompanionRole.GUARD
                        && companion.hasShelterTonight()) // Hộ vệ đứng canh trong chòi (CompanionGuardPostGoal)
                // có Giường rơm: trong chòi thì ngủ luôn; cắm trại thì ngồi kể chuyện tới khi chủ lên giường (CompanionSleepGoal)
                && !(companion.getBedPos() != null && (companion.hasShelterTonight() || owner.isSleeping()));
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = companion.getOwnerPlayer();
        return ready() && fire != null && isLitCampfire(companion.level().getBlockState(fire))
                && owner.distanceToSqr(Vec3.atCenterOf(fire)) <= LEAVE_FIRE * LEAVE_FIRE;
    }

    @Override
    public void start() {
        restTicks = 0;
        storyAt = camp().secondsBeforeFirstStory * 20;
        lineTimer = 0;
        cookTimer = 0;
        saidCooking = false;
        replan = 0;
        unreachable.clear();
        offeredSeat = false;
        pendingLines.clear();
        phase = cushion != null ? Phase.TO_CUSHION : Phase.TO_SPOT;
        walkTo();
    }

    @Override
    public void stop() {
        if (companion.getVehicle() instanceof Cushion) {
            companion.stopRiding(); // đứng dậy khỏi Đệm
        }
        companion.setCampSeated(false);
        companion.setResting(false);
        companion.setWantsWool(false);
        companion.getNavigation().stop();
        pendingLines.clear(); // bị gọi đi giữa chừng thì thôi không kể nốt
        phase = null;
        fire = null;
        seat = null;
        cushion = null;
        sheep = null;
        fetchItem = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        switch (phase) {
            case TO_CUSHION -> tickToCushion();
            case TO_SPOT -> tickToSpot(level);
            case SHEAR -> tickShear(level);
            case FETCH -> tickFetch(level);
            case WAIT, SEATED -> {
                companion.getLookControl().setLookAt(fire.getX() + 0.5, fire.getY() + 0.3, fire.getZ() + 0.5);
                if (phase == Phase.SEATED && companion.getVehicle() != cushion) {
                    // Bị hất khỏi Đệm (Đệm vỡ, bị đẩy): tìm lại.
                    companion.setCampSeated(false);
                    replan(level);
                    return;
                }
                if (phase == Phase.WAIT && --replan <= 0) {
                    replan(level); // chủ ném Len cho chưa, có ai đặt Đệm chưa
                    return;
                }
                // Đồ chín bật khỏi lửa (có khi văng xa): đứng dậy đi nhặt rồi quay lại. Đang kể dở thì kể nốt đã.
                if (pendingLines.isEmpty() && ++lootCheck >= 20) {
                    lootCheck = 0;
                    ItemEntity loot = findLoot();
                    if (loot != null) {
                        if (companion.getVehicle() instanceof Cushion) {
                            companion.stopRiding();
                        }
                        companion.setCampSeated(false);
                        fetchItem = loot;
                        replan = REPLAN_TICKS * 3;
                        setPhase(Phase.FETCH);
                        return;
                    }
                }
                if (companion.distanceToSqr(Vec3.atCenterOf(fire)) > 4.0 * 4.0) {
                    if (phase == Phase.WAIT && seat != null && companion.getNavigation().isDone()) {
                        companion.getNavigation().moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 0.9);
                    }
                    return; // chưa về tới lửa (vừa đi xén cừu / nhặt len) thì chưa nướng, chưa kể
                }
                restTicks++;
                if (restTicks == 40) {
                    tryCampBeds(level);
                }
                if (++cookTimer >= COOK_INTERVAL) {
                    cookTimer = 0;
                    if (phase == Phase.SEATED && !offeredSeat) {
                        offerSeat(level);
                    }
                    cook();
                }
                tellStories();
            }
        }
    }

    // Cắm trại ngoài trời (không trong chòi): com có phần dựng chòi đặt Giường rơm cho chủ và cho mình quanh lửa,
    // mỗi đêm một lần, khi đã ngồi xuống bên lửa (trong tầm tay).
    private void tryCampBeds(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        long day = companion.currentDay();
        if (owner == null || bedDay == day || companion.hasShelterTonight() || !companion.hasBuildDuty()
                || companion.getBedPos() != null || companion.isAtHome()) { // Beta 1: ở nhà dùng Giường Len
            return;
        }
        bedDay = day;
        CompanionSleepGoal.placeBedsNearFire(companion, level, fire, owner);
    }

    // ---------- Tìm / làm Đệm ----------

    // Chọn bước tiếp theo khi chưa có chỗ ngồi.
    private void replan(ServerLevel level) {
        replan = REPLAN_TICKS;
        Cushion free = findCushion(fire);
        if (free != null) {
            cushion = free;
            setPhase(Phase.TO_CUSHION);
            return;
        }
        cushion = null;
        if (seat == null) {
            seat = findSeat(fire, companion.getOwnerPlayer());
        }
        SimpleContainer bag = companion.getBag();
        if (seat != null && camp().craftCushions && CompanionCrafting.craftCushion(companion, level)) {
            companion.setWantsWool(false);
            setPhase(Phase.TO_SPOT); // mang Đệm tới chỗ, đặt xuống rồi ngồi
            return;
        }
        companion.setWantsWool(true);
        ItemEntity dropped = findWoolItem();
        if (dropped != null) {
            fetchItem = dropped;
            setPhase(Phase.FETCH);
            return;
        }
        Sheep nearSheep = camp().shearSheep ? findSheep() : null;
        if (nearSheep != null && CompanionCrafting.findStack(bag, s -> s.is(Items.SHEARS)) == null
                && companion.level() instanceof net.minecraft.server.level.ServerLevel shearLevel) {
            // Cần Len, có Cừu gần mà chưa có Kéo: làm Kéo nếu Sắt dư sau các đồ cần thiết.
            ItemStack shears = com.tranquoc.soulfellow.entity.CompanionProgression.craftShearsIfNeeded(companion, shearLevel);
            if (!shears.isEmpty()) {
                companion.tellOwner(com.tranquoc.soulfellow.entity.CompanionProgression.craftedMessage(shears));
            }
        }
        if (camp().shearSheep && CompanionCrafting.findStack(bag, s -> s.is(Items.SHEARS)) != null) {
            Sheep found = nearSheep;
            if (found != null) {
                sheep = found;
                setPhase(Phase.SHEAR);
                return;
            }
        }
        // Không có cách nào: xin chủ (mỗi đêm một lần), đứng chờ cạnh lửa.
        long day = companion.currentDay();
        if (askedDay != day) {
            askedDay = day;
            companion.tellOwner(Component.translatable("soulfellow.camp.need_wool"));
        }
        if (phase != Phase.WAIT) {
            setPhase(Phase.WAIT);
            if (seat != null) {
                companion.getNavigation().moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 0.9);
            }
        }
    }

    private void setPhase(Phase next) {
        phase = next;
        walkTo();
    }

    private void walkTo() {
        switch (phase) {
            case TO_CUSHION -> companion.getNavigation().moveTo(cushion, 0.9);
            case TO_SPOT -> {
                if (seat != null) {
                    companion.getNavigation().moveTo(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5, 0.9);
                }
            }
            case SHEAR -> companion.getNavigation().moveTo(sheep, 1.0);
            case FETCH -> companion.getNavigation().moveTo(fetchItem, 1.0);
            default -> {
            }
        }
    }

    private void tickToCushion() {
        if (!cushion.isAlive() || cushion.isVehicle()) {
            replan((ServerLevel) companion.level()); // có người ngồi mất / Đệm bị phá
            return;
        }
        companion.getLookControl().setLookAt(cushion);
        if (companion.distanceToSqr(cushion) <= 2.25 && companion.startRiding(cushion)) {
            companion.getNavigation().stop();
            companion.playSound(SoundEvents.CUSHION_SIT, 1.0F, 1.0F);
            companion.setCampSeated(true);
            companion.setWantsWool(false);
            phase = Phase.SEATED;
        } else if (companion.getNavigation().isDone()) {
            walkTo();
        }
    }

    // Tới chỗ rồi: có Đệm trong túi thì đặt xuống (như người chơi chuột phải lên mặt khối) và ngồi.
    private void tickToSpot(ServerLevel level) {
        if (seat == null) {
            replan(level);
            return;
        }
        double dist = companion.distanceToSqr(seat.getX() + 0.5, seat.getY(), seat.getZ() + 0.5);
        if (dist > 4.0) {
            if (companion.getNavigation().isDone()) {
                walkTo();
            }
            return;
        }
        companion.getNavigation().stop();
        Cushion placed = placeCushion(level, seat);
        if (placed != null) {
            cushion = placed;
            setPhase(Phase.TO_CUSHION);
        } else {
            replan(level);
        }
    }

    private Cushion placeCushion(ServerLevel level, BlockPos pos) {
        ItemStack stack = CompanionCrafting.findStack(companion.getBag(), s -> s.is(ItemTags.CUSHIONS));
        if (stack == null) {
            return null;
        }
        Vec3 at = Vec3.atCenterOfWithY(pos, pos.getY());
        AABB box = EntityTypes.CUSHION.getSpawnAABB(at);
        if (!Cushion.canBePlacedAt(level, box) || !level.getEntitiesOfClass(Cushion.class, box).isEmpty()) {
            seat = null; // chỗ này không đặt được, lần sau tìm chỗ khác
            return null;
        }
        PostSpawnProcessor<Cushion> config = EntityType.createDefaultStackConfig(level, stack, companion);
        Cushion placed = EntityTypes.CUSHION.create(level, config, pos, EntitySpawnReason.SPAWN_ITEM_USE, true, true);
        if (placed == null) {
            return null;
        }
        // Quay Đệm về phía lửa.
        float yaw = (float) (Math.atan2(fire.getZ() - pos.getZ(), fire.getX() - pos.getX()) * (180.0 / Math.PI)) - 90.0F;
        placed.snapTo(at, Direction.fromYRot(yaw).toYRot(), 0.0F);
        level.addFreshEntity(placed);
        companion.addCampCushion(placed.getUUID()); // sáng ra / lúc đi thì thu lại
        level.playSound(null, placed.getX(), placed.getY(), placed.getZ(), SoundEvents.CUSHION_PLACE, SoundSource.BLOCKS, 0.75F, 0.8F);
        placed.gameEvent(GameEvent.ENTITY_PLACE, companion);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        stack.shrink(1);
        companion.getBag().setChanged();
        return placed;
    }

    // Đi xén Cừu (có Kéo trong túi): tới gần thì xén, Kéo mòn như người chơi, rồi đi nhặt len.
    private void tickShear(ServerLevel level) {
        if (sheep == null || !sheep.isAlive() || !sheep.readyForShearing()) {
            replan(level);
            return;
        }
        companion.getLookControl().setLookAt(sheep);
        if (companion.distanceToSqr(sheep) <= 4.0) {
            ItemStack shears = CompanionCrafting.findStack(companion.getBag(), s -> s.is(Items.SHEARS));
            if (shears == null) {
                replan(level);
                return;
            }
            companion.getNavigation().stop();
            sheep.shear(level, SoundSource.NEUTRAL, shears);
            sheep.gameEvent(GameEvent.SHEAR, companion);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            shears.hurtAndBreak(1, level, null, item -> { });
            companion.getBag().setChanged();
            replan = 10; // chờ len rơi xuống rồi đi nhặt
            phase = Phase.WAIT;
        } else if (companion.getNavigation().isDone() && --replan <= 0) {
            replan = REPLAN_TICKS;
            walkTo();
        }
    }

    // Đi nhặt đồ: Len rơi (len xén ra, hoặc chủ ném cho; setWantsWool đang bật) hoặc đồ chín bật khỏi lửa.
    // Chạm vào là pickUpNearbyItems nhặt; nhặt xong thì replan quay về Đệm.
    private void tickFetch(ServerLevel level) {
        if (fetchItem == null || !fetchItem.isAlive()) {
            replan(level); // nhặt xong (hoặc mất): xem đủ làm Đệm chưa
            return;
        }
        if (companion.getNavigation().isDone()) {
            // Đồ trên Lửa trại: đường đi dừng ở ô cạnh lửa (không bước lên lửa), đứng đó là với tới.
            if (companion.distanceToSqr(fetchItem) > 1.0) {
                walkTo();
            }
            if (--replan <= 0) {
                unreachable.add(fetchItem.getUUID());
                replan(level); // không tới được thì thôi
            }
        }
    }

    private ItemEntity findWoolItem() {
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ItemEntity entity : companion.level().getEntitiesOfClass(ItemEntity.class,
                companion.getBoundingBox().inflate(WOOL_RANGE))) {
            ItemStack stack = entity.getItem();
            if (!entity.isAlive() || !(stack.is(ItemTags.WOOL) || stack.is(ItemTags.WOOL_SLABS) || stack.is(ItemTags.CUSHIONS))
                    || companion.didDrop(entity.getUUID()) || CompanionPickup.isInHazard(entity)
                    || !BagKeeper.canTake(companion.getBag(), stack)) {
                continue;
            }
            double d = companion.distanceToSqr(entity);
            if (d < bestDist) {
                bestDist = d;
                best = entity;
            }
        }
        return best;
    }

    private Sheep findSheep() {
        Sheep best = null;
        double bestDist = Double.MAX_VALUE;
        for (Sheep candidate : companion.level().getEntitiesOfClass(Sheep.class, new AABB(fire).inflate(SHEEP_RANGE))) {
            if (!candidate.isAlive() || !candidate.readyForShearing()) {
                continue;
            }
            double d = companion.distanceToSqr(candidate);
            if (d < bestDist) {
                bestDist = d;
                best = candidate;
            }
        }
        return best;
    }

    // Đồ quanh lửa (thường là đồ chín vừa bật ra, có khi văng xa vài block) mà com muốn nhặt và túi còn chỗ.
    private ItemEntity findLoot() {
        ItemEntity best = null;
        double bestDist = Double.MAX_VALUE;
        for (ItemEntity entity : companion.level().getEntitiesOfClass(ItemEntity.class, new AABB(fire).inflate(LOOT_RANGE))) {
            if (!entity.isAlive() || entity.hasPickUpDelay() || unreachable.contains(entity.getUUID())
                    || !CompanionPickup.wantsToPickUp(entity.getItem())
                    || companion.didDrop(entity.getUUID()) || CompanionPickup.isInHazard(entity, true)
                    || !BagKeeper.canTake(companion.getBag(), entity.getItem())) {
                continue;
            }
            double d = companion.distanceToSqr(entity);
            if (d < bestDist) {
                bestDist = d;
                best = entity;
            }
        }
        return best;
    }

    // Đệm còn trống gần lửa, gần com nhất.
    private Cushion findCushion(BlockPos fire) {
        Cushion best = null;
        double bestDist = Double.MAX_VALUE;
        for (Cushion candidate : companion.level().getEntitiesOfClass(Cushion.class,
                new AABB(fire).inflate(CUSHION_NEAR_FIRE))) {
            if (!candidate.isAlive() || candidate.isVehicle()) {
                continue;
            }
            double d = companion.distanceToSqr(candidate);
            if (d < bestDist) {
                bestDist = d;
                best = candidate;
            }
        }
        return best;
    }

    // ---------- Nướng đồ ----------

    // Đặt một món sống trong túi lên lửa (như người chơi chuột phải). Chừa một ô trống cho chủ.
    private void cook() {
        if (!(companion.level() instanceof ServerLevel level) || !(level.getBlockEntity(fire) instanceof CampfireBlockEntity campfire)) {
            return;
        }
        int empty = 0;
        for (ItemStack item : campfire.getItems()) {
            if (item.isEmpty()) {
                empty++;
            }
        }
        if (empty <= 1 || !wantsToCook(level)) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || level.recipeAccess()
                    .getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(stack), level).isEmpty()) {
                continue;
            }
            Component name = stack.getHoverName();
            if (campfire.placeFood(level, companion, stack)) {
                companion.getMemories().addCooked(companion.currentDay());
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                bag.setChanged();
                if (!saidCooking) {
                    saidCooking = true;
                    companion.tellOwner(Component.translatable("soulfellow.camp.cooking", name));
                }
            }
            return;
        }
    }

    // Đêm nay còn nướng thêm không: chưa đủ 6 món, và túi chưa có đủ 8 món chín.
    private boolean wantsToCook(ServerLevel level) {
        if (companion.getMemories().cookedOn(companion.currentDay()) >= camp().maxCookPerNight) {
            return false;
        }
        int cooked = 0;
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && CompanionPickup.isFood(stack) && level.recipeAccess()
                    .getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(stack), level).isEmpty()) {
                cooked += stack.getCount();
            }
        }
        return cooked < camp().cookedStock;
    }

    // Còn đồ đang nướng trên lửa, hoặc còn đồ sống trong túi mà đêm nay còn định nướng.
    private boolean busyCooking(ServerLevel level) {
        if (level.getBlockEntity(fire) instanceof CampfireBlockEntity campfire) {
            for (ItemStack item : campfire.getItems()) {
                if (!item.isEmpty()) {
                    return true;
                }
            }
        }
        if (!wantsToCook(level)) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && level.recipeAccess()
                    .getRecipeFor(RecipeType.CAMPFIRE_COOKING, new SingleRecipeInput(stack), level).isPresent()) {
                return true;
            }
        }
        return false;
    }

    // ---------- Đặt thêm Đệm cho chủ ----------

    // Com đã ngồi, trong túi còn Đệm, chủ chưa ngồi Đệm và quanh lửa không còn Đệm trống:
    // đặt thêm một cái ở chỗ gần chủ (trong tầm với của com) cho chủ ngồi cùng.
    private void offerSeat(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.getVehicle() instanceof Cushion || findCushion(fire) != null
                || CompanionCrafting.findStack(companion.getBag(), s -> s.is(ItemTags.CUSHIONS)) == null) {
            return;
        }
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = fire.offset(dx, dy, dz);
                    if (!standable(level, pos) || companion.distanceToSqr(Vec3.atCenterOf(pos)) > 4.5 * 4.5
                            || !level.getEntitiesOfClass(Cushion.class, new AABB(pos).inflate(0.5)).isEmpty()) {
                        continue;
                    }
                    double d = owner.distanceToSqr(Vec3.atCenterOf(pos));
                    if (d < bestDist) {
                        bestDist = d;
                        best = pos;
                    }
                }
            }
        }
        if (best == null) {
            return;
        }
        BlockPos mySeat = seat;
        if (placeCushion(level, best) != null) {
            offeredSeat = true;
            companion.tellOwner(Component.translatable("soulfellow.camp.offer_cushion"));
        }
        seat = mySeat; // placeCushion xóa seat khi đặt hỏng; đây là chỗ của chủ, không phải chỗ của com
    }

    // ---------- Kể chuyện ----------

    private void tellStories() {
        if (!pendingLines.isEmpty()) {
            if (--lineTimer <= 0) {
                companion.tellOwner(pendingLines.poll());
                lineTimer = LINE_DELAY;
                if (pendingLines.isEmpty()) {
                    companion.gainAffinity(CompanionBond.Source.STORY, SoulfellowConfig.get().bond.story);
                    storyAt = restTicks + camp().secondsBetweenStories * 20;
                }
            }
            return;
        }
        if (restTicks < storyAt || !(companion.level() instanceof ServerLevel level)) {
            return;
        }
        // Đang lo nướng thịt (còn đồ trên lửa hoặc còn đồ sống trong túi) thì chưa kể; nướng xong mới kể.
        if (busyCooking(level)) {
            storyAt = restTicks + 100;
            return;
        }
        Player owner = companion.getOwnerPlayer();
        long day = level.getOverworldClockTime() / 24000L;
        // Chủ phải đang ngồi nghỉ gần lửa (không chạy nhảy) mới kể.
        // Mới quen chưa đủ ngày (camp.minDaysForStories) thì chưa kể.
        long met = companion.getMemories().metDay();
        boolean newFriend = met >= 0 && day - met < camp().minDaysForStories;
        if (newFriend || owner.isSprinting() || owner.distanceToSqr(Vec3.atCenterOf(fire)) > OWNER_NEAR_FIRE * OWNER_NEAR_FIRE
                || companion.getMemories().storiesOn(day) >= camp().maxStoriesPerNight) {
            storyAt = restTicks + 100; // đêm nay đã kể đủ 2 chuyện (tính theo ngày trong game)
            return;
        }
        pendingLines.addAll(companion.getMemories().nextStory(companion.getRandom(), companion, day));
        lineTimer = 1;
    }

    // ---------- Tìm lửa, tìm chỗ ngồi ----------

    public static boolean isLitCampfire(BlockState state) {
        return state.is(BlockTags.CAMPFIRES) && state.hasProperty(CampfireBlock.LIT) && state.getValue(CampfireBlock.LIT);
    }

    public static BlockPos findLitCampfire(Level level, BlockPos around, int radius) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(around.offset(-radius, -2, -radius), around.offset(radius, 2, radius))) {
            if (isLitCampfire(level.getBlockState(pos))) {
                double d = pos.distSqr(around);
                if (d < bestDist) {
                    bestDist = d;
                    best = pos.immutable();
                }
            }
        }
        return best;
    }

    // Chỗ ngồi cách lửa 2 block (không ngồi đè lên lửa để khỏi bỏng), không trùng chỗ chủ đứng, gần com nhất.
    private BlockPos findSeat(BlockPos fire, Player owner) {
        Level level = companion.level();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (Math.max(Math.abs(dx), Math.abs(dz)) != 2) {
                    continue;
                }
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos pos = fire.offset(dx, dy, dz);
                    if (!standable(level, pos) || pos.equals(owner.blockPosition())) {
                        continue;
                    }
                    double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
                    if (d < bestDist) {
                        bestDist = d;
                        best = pos;
                    }
                }
            }
        }
        return best;
    }

    public static boolean standable(Level level, BlockPos pos) {
        BlockState feet = level.getBlockState(pos);
        BlockState head = level.getBlockState(pos.above());
        return feet.getCollisionShape(level, pos).isEmpty() && feet.getFluidState().isEmpty()
                && head.getCollisionShape(level, pos.above()).isEmpty()
                && level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                && !feet.is(BlockTags.FIRE) && !feet.is(BlockTags.CAMPFIRES);
    }
}
