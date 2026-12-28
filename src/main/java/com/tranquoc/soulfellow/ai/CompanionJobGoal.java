package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.registries.BuiltInRegistries;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Beta 1: nghề ở nhà theo khối chức năng, như dân làng.
// Nhận nghề: com rảnh ở nhà (chủ cũng ở nhà) tự nhận khối nghề còn trống gần nhất trong 12 khối (com khác chưa nhận);
// chủ giao bằng chat ("com làm đầu bếp"...) thì com tìm khối nghề đó. Đi xa thì vai trò Thợ mỏ / Thợ xây / Hộ vệ như cũ.
// Việc (mỗi lượt đi tới khối nghề làm một lần, ban ngày, chủ ở nhà):
// - Đầu bếp (Lò xông khói): lấy đồ chín ra; bỏ thịt / cá / Khoai tây / Tảo bẹ sống (trong túi, thiếu thì lấy trong rương nhà)
//   và nhiên liệu vào; đồ chín quá 16 món thì cất vào rương "Đồ ăn" (nếu có).
// - Thợ rèn giáp (Lò luyện kim): như Đầu bếp với quặng thô (Sắt, Đồng, Vàng) → thỏi.
// - Thợ làm tên (Bàn làm tên): 1 Đá lửa + 1 Que + 1 Lông vũ → 8 Mũi tên (bàn làm tên của mod), tối đa 4 lần mỗi lượt.
// - Nông dân (Thùng ủ phân): trong 12 khối quanh thùng: thu Lúa mì / Cà rốt / Khoai tây / Củ dền đã chín, trồng lại;
//   đất cày còn trống thì gieo hạt có trong túi; Lá lốt chỗ râm, nhân giống Hồ tiêu / Linh chi... (SpecialCrops).
public class CompanionJobGoal extends Goal {
    // Nhường cho việc nhặt đồ khi quanh đây có từ chừng này đống hạt / nông sản.
    private static final int DROPS_TO_COLLECT = 4;
    private static final double DROP_SCAN = 8.0;
    // Nhường tối đa chừng này lần liên tiếp (không nhặt được thì thôi, làm tiếp).
    private static final int MAX_YIELDS = 20;
    private int yields;
    // Số tick đi lối trống mà chưa với tới ô ruộng thì mới cho bước vào ruộng.
    private static final int FARM_SAFE_PATIENCE = 100;
    private static final int CHECK_INTERVAL = 100;
    private static final int CLAIM_RADIUS = 12;
    private static final int FARM_RADIUS = 12;
    private static final int GIVE_UP_TICKS = 400;
    private static final int KITCHEN_INTERVAL = 30;
    private static final int WATCH_TICKS = 800; // trông một mẻ xào / chiên lâu nhất chừng này
    private static final int COOKED_KEEP = 16;
    private static final int FETCH = 16;
    private static final List<Item> RAW_FOOD = List.of(Items.BEEF, Items.PORKCHOP, Items.CHICKEN, Items.MUTTON,
            Items.RABBIT, Items.COD, Items.SALMON, Items.POTATO, Items.KELP);
    private static final List<Item> RAW_METAL = List.of(Items.RAW_IRON, Items.RAW_COPPER, Items.RAW_GOLD);

    private final SoulfellowEntity companion;
    private int checkTimer;
    private BlockPos target;
    private final FruitPicking fruits = new FruitPicking();
    private SpecialCrops.Spot special; // chỗ sắp trồng cây có cách mọc riêng (null: việc ruộng thường)
    private int ticks;
    private int watched;
    private boolean watching;
    private boolean finished;

    public CompanionJobGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---------- Nhận nghề (mỗi giây, từ SoulfellowEntity) ----------

    public static void tickClaim(SoulfellowEntity companion, ServerLevel level) {
        if (companion.tickCount % 100 != 0 || !companion.isAtHome() || companion.isDowned()) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || !CompanionHome.isInHome(companion, level, owner.position())) {
            return;
        }
        BlockPos site = companion.getJobSite();
        CompanionProfession job = companion.getProfession();
        // Mỗi nghề (trừ nghề cần nhiều người như Nông dân) chỉ một bạn đồng hành trong nhà nhận. Nghề do chủ giao
        // bằng lệnh thì giữ. Hai người lỡ cùng nhận (nhận cùng lúc, hoặc bản cũ) thì người đến sau thôi.
        // Xét trước khi kiểm khối nghề: người đang giữ khối nghề còn nguyên cũng phải nhường.
        java.util.Set<CompanionProfession> taken = takenJobs(companion, level);
        if (job != CompanionProfession.NONE && !job.shared() && !companion.isProfessionManual() && taken.contains(job)) {
            companion.tellOwner(Component.translatable("soulfellow.job.duplicate", Component.translatable(
                    "soulfellow.profession." + job.key())));
            companion.setJobSite(null);
            companion.setProfession(CompanionProfession.NONE, false);
            job = CompanionProfession.NONE;
            site = null;
        }
        if (site != null && job != CompanionProfession.NONE && level.isLoaded(site)) {
            if (job.isJobBlock(level.getBlockState(site))) {
                return;
            }
            companion.setJobSite(null); // khối nghề bị đập / đổi
            if (!companion.isProfessionManual()) {
                companion.setProfession(CompanionProfession.NONE, false);
                job = CompanionProfession.NONE;
            }
        }
        BlockPos base = companion.blockPosition();
        boolean stove = job == CompanionProfession.NONE && !taken.contains(CompanionProfession.COOK) && stoveNearby(companion, level, base);
        BlockPos best = null;
        CompanionProfession bestJob = CompanionProfession.NONE;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-CLAIM_RADIUS, -4, -CLAIM_RADIUS), base.offset(CLAIM_RADIUS, 4, CLAIM_RADIUS))) {
            CompanionProfession p = jobFor(level.getBlockState(pos), job, taken, stove);
            if (p == CompanionProfession.NONE) {
                continue;
            }
            // Thợ thuộc da là nghề nhận sau cùng: nhà nào cũng hay có Vạc để làm việc khác.
            double d = pos.distSqr(base) + (p == CompanionProfession.TANNER ? 1.0E6 : 0.0);
            if (d < bestDist && !claimedByOther(companion, level, pos)) {
                bestDist = d;
                best = pos.immutable();
                bestJob = p;
            }
        }
        if (best != null) {
            companion.setProfession(bestJob, companion.isProfessionManual());
            companion.setJobSite(best);
            boolean kitchen = bestJob == CompanionProfession.COOK && CompanionProfession.isKitchenStove(level.getBlockState(best));
            companion.tellOwner(Component.translatable("soulfellow.job.claim." + bestJob.key() + (kitchen ? "_kitchen" : "")));
        }
    }

    // Nghề nhận được ở khối này. Đang có nghề (chủ giao, hoặc khối cũ bị đập) thì chỉ tìm đúng khối nghề đó.
    // Lò xông khói dùng chung: chưa có Đầu bếp thì là Đầu bếp (nhà có Bếp thì chừa lò, Đầu bếp nên nhận Bếp),
    // có Đầu bếp rồi thì là Đồ tể. Vạc đang có nước không tự nhận (nhà dùng để lấy nước).
    static CompanionProfession jobFor(net.minecraft.world.level.block.state.BlockState state, CompanionProfession job,
                                      java.util.Set<CompanionProfession> taken, boolean stove) {
        if (job != CompanionProfession.NONE) {
            return job.isJobBlock(state) ? job : CompanionProfession.NONE;
        }
        if (state.is(Blocks.SMOKER) && stove || state.is(Blocks.WATER_CAULDRON)) {
            return CompanionProfession.NONE;
        }
        for (CompanionProfession p : CompanionProfession.values()) {
            if (p.isJobBlock(state) && (p.shared() || !taken.contains(p))) {
                return p;
            }
        }
        return CompanionProfession.NONE;
    }

    private static boolean stoveNearby(SoulfellowEntity companion, ServerLevel level, BlockPos base) {
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-CLAIM_RADIUS, -4, -CLAIM_RADIUS), base.offset(CLAIM_RADIUS, 4, CLAIM_RADIUS))) {
            if (CompanionProfession.isKitchenStove(level.getBlockState(pos)) && !claimedByOther(companion, level, pos)) {
                return true;
            }
        }
        return false;
    }

    // Trong nhà có Đầu bếp quản cả gian bếp (nhận nghề ở Bếp) không.
    public static boolean hasKitchenCook(SoulfellowEntity companion, ServerLevel level) {
        return !level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(64.0),
                o -> o != companion && o.isAlive() && o.getProfession() == CompanionProfession.COOK && o.getJobSite() != null
                        && companion.getOwnerUuid() != null && companion.getOwnerUuid().equals(o.getOwnerUuid())
                        && CompanionProfession.isKitchenStove(level.getBlockState(o.getJobSite()))).isEmpty();
    }

    public static boolean isRawFood(ItemStack stack) {
        return RAW_FOOD.contains(stack.getItem());
    }

    // Nghề mà bạn đồng hành khác cùng chủ, cùng nhà đang giữ. Hai người cùng nghề thì người có mã nhỏ hơn được giữ,
    // nên với người có mã lớn hơn, nghề đó tính là "đã có người".
    private static java.util.Set<CompanionProfession> takenJobs(SoulfellowEntity companion, ServerLevel level) {
        java.util.Set<CompanionProfession> taken = java.util.EnumSet.noneOf(CompanionProfession.class);
        java.util.UUID owner = companion.getOwnerUuid();
        if (owner == null || companion.getHome() == null) {
            return taken;
        }
        for (SoulfellowEntity other : level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(96.0),
                o -> o != companion && o.isAlive() && owner.equals(o.getOwnerUuid()) && companion.getHome().equals(o.getHome()))) {
            CompanionProfession p = other.getProfession();
            if (p == CompanionProfession.NONE || p.shared()) {
                continue;
            }
            // Người kia được giữ nghề nếu: chủ giao, hoặc mình đang không giữ nghề đó, hoặc người kia có mã nhỏ hơn.
            if (other.isProfessionManual() || companion.getProfession() != p
                    || other.getCompanionId().compareTo(companion.getCompanionId()) < 0) {
                taken.add(p);
            }
        }
        return taken;
    }

    // Khối nghề của com khác, hoặc lò com nào đó đặt tạm lúc làm việc (Lò luyện kim mang theo) thì không nhận.
    private static boolean claimedByOther(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        if (pos.equals(companion.getWorkFurnace())) {
            return true;
        }
        for (SoulfellowEntity other : level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(64.0),
                o -> o != companion)) {
            if (pos.equals(other.getJobSite()) || pos.equals(other.getWorkFurnace())) {
                return true;
            }
        }
        return false;
    }

    // ---------- Goal ----------

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.isQuarantined()
                || companion.isPassenger() || companion.getTarget() != null || companion.isEating()
                || companion.getCommand() != Command.FOLLOW || !companion.isAtHome() || companion.isNightTime()) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        BlockPos site = companion.getJobSite();
        CompanionProfession job = companion.getProfession();
        if (owner == null || site == null || job == CompanionProfession.NONE
                || !CompanionHome.isInHome(companion, level, owner.position()) || !job.isJobBlock(level.getBlockState(site))) {
            return false;
        }
        if (job == CompanionProfession.COOK && CompanionProfession.isKitchenStove(level.getBlockState(site))) {
            // Đầu bếp nhận nghề ở Bếp (Farmer's Delight): làm cả gian bếp quanh đó — Lò xông khói gần đó trước,
            // rồi Nồi nấu, món đặt thành khối, Bếp / Chảo, Thớt. Nhận nghề ở Lò xông khói thì chỉ hun đồ sống.
            target = nearbySmokerWork(level, site);
            if (target == null) {
                target = com.tranquoc.soulfellow.compat.DelightCooking.findWork(companion, level, site);
            }
            return target != null;
        }
        if (job == CompanionProfession.BEEKEEPER) {
            target = BeekeeperWork.findWork(companion, level, site);
            return target != null;
        }
        if (job == CompanionProfession.TANNER) {
            target = TannerWork.findWork(companion, level, site);
            return target != null;
        }
        if (job == CompanionProfession.FARMER && yieldToDrops(level)) {
            return false; // nhặt hạt / nông sản vừa rơi trước (CompanionCollectLootGoal)
        }
        if (job == CompanionProfession.FARMER) {
            // Hạt đúng mùa trong túi ít hơn số ô trống: ra rương nhà lấy cho đủ, chia đều các loại (xen canh).
            int empty = countEmptyFarmland(level, site);
            int have = FarmSeeds.countInBag(companion, level, false, false);
            if (empty > have) {
                FarmSeeds.fetchRegularSeeds(companion, level, empty - have, false);
            }
        }
        target = job == CompanionProfession.FARMER ? nextCrop(level, site) : hasWork(level, job, site) ? site : null;
        if (job == CompanionProfession.FARMER && target != null) {
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info("[FarmDebug] Farmer work found: companion={}, target={}, block={}",
                    companion.getUUID(), target.toShortString(),
                    net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(level.getBlockState(target).getBlock()));
        }
        return target != null;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && ticks < GIVE_UP_TICKS && target != null && companion.getTarget() == null && !companion.isDowned();
    }

    @Override
    public void start() {
        ticks = 0;
        watched = 0;
        watching = false;
        finished = false;
        // Nông dân thu hoạch / gieo như lúc làm ruộng: đi lối trống, không giẫm lên đất, cây, quả.
        if (companion.getProfession() == CompanionProfession.FARMER) {
            companion.setFarmSafeMode(true);
        }
    }

    @Override
    public void stop() {
        // Quả không với tới được (bỏ cuộc giữa chừng): thôi thử chỗ đó một lúc.
        if (target != null && companion.level() instanceof ServerLevel level
                && !(level.getBlockState(target).getBlock() instanceof CropBlock) && FruitPicking.ripe(level.getBlockState(target))) {
            fruits.skip(level, target);
        }
        if (special != null && companion.level() instanceof ServerLevel level && !finished) {
            fruits.skip(level, special.pos()); // chỗ trồng không tới được
        }
        special = null;
        if (companion.getProfession() == CompanionProfession.FARMER || companion.isFarmSafeMode()) {
            companion.setFarmSafeMode(false);
        }
        companion.getNavigation().stop();
        target = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level)) {
            finished = true;
            return;
        }
        ticks++;
        // Mục tiêu có thể bị thu hoạch/phá bởi tick trước hoặc tác nhân khác.
        // GoalSelector có thể gọi tick thêm một nhịp trước khi dừng goal.
        if (target == null) {
            finished = true;
            companion.getNavigation().stop();
            return;
        }
        if (!BlockBreaking.canHit(companion, level, target)) {
            // Ruộng tự làm rộng quá tầm với từ lối đi: sau 5 giây cho đi vào ruộng
            // (đi bộ không làm nát Đất canh tác, FarmGuard chặn cú đáp làm nát).
            if (ticks == FARM_SAFE_PATIENCE && companion.isFarmSafeMode()) {
                companion.setFarmSafeMode(false);
                companion.getNavigation().stop();
                com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                        "[FarmDebug] Farmer cannot reach from paths, walking into the field: companion={}, target={}",
                        companion.getUUID(), target.toShortString());
            }
            if (ticks % 20 == 1 || ticks == FARM_SAFE_PATIENCE) {
                companion.getNavigation().moveTo(target.getX() + 0.5, target.getY(), target.getZ() + 0.5, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(target));
        if (!watching) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        switch (companion.getProfession()) {
            case COOK -> {
                if (com.tranquoc.soulfellow.compat.DelightCooking.isKitchen(level, target)) {
                    watching = com.tranquoc.soulfellow.compat.DelightCooking.service(companion, level, target);
                    if (watching && ++watched < WATCH_TICKS) {
                        ticks = 0;
                        return; // đang xào, đang chiên: đứng lại trông
                    }
                    BlockBreaking.equipBestWeapon(companion); // cất xẻng, dao
                    checkTimer = KITCHEN_INTERVAL; // bếp nhiều dụng cụ: xong việc này xem ngay việc khác
                    storeExtraFood(level);
                } else {
                    serviceFurnace(level, target, RAW_FOOD, true);
                }
            }
            case ARMORER -> {
                serviceFurnace(level, target, RAW_METAL, false);
                makeArmor(level);
            }
            case BUTCHER -> serviceFurnace(level, target, RAW_FOOD, true);
            case TANNER -> TannerWork.service(companion, level, target);
            case FLETCHER -> fletch(level);
            case BEEKEEPER -> BeekeeperWork.service(companion, level, target);
            case FARMER -> {
                farm(level, target);
                if (yieldToDrops(level)) {
                    finished = true; // đồ rơi đủ nhiều: đi nhặt rồi làm tiếp
                    return;
                }
                target = nextCrop(level, companion.getJobSite());
                ticks = 0;
                companion.setFarmSafeMode(true); // ô mới: lại thử đi lối trống trước
                return;
            }
            default -> {
            }
        }
        finished = true;
    }

    // ---------- Lò ----------

    private BlockPos nearbySmokerWork(ServerLevel level, BlockPos site) {
        int r = com.tranquoc.soulfellow.compat.DelightCooking.SEARCH;
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-r, -3, -r), site.offset(r, 3, r))) {
            if (level.getBlockState(pos).is(Blocks.SMOKER) && !claimedByOther(companion, level, pos) && furnaceWork(level, pos, RAW_FOOD)) {
                return pos.immutable();
            }
        }
        return null;
    }

    private boolean hasWork(ServerLevel level, CompanionProfession job, BlockPos site) {
        return switch (job) {
            case COOK, BUTCHER -> furnaceWork(level, site, RAW_FOOD);
            case ARMORER -> furnaceWork(level, site, RAW_METAL) || armorWanted(level) != null;
            case FLETCHER -> (count(s -> s.is(Items.FLINT)) > 0 && count(s -> s.is(Items.STICK)) > 0
                    && count(s -> s.is(Items.FEATHER)) > 0)
                    || (count(s -> s.is(Items.GLOWSTONE_DUST)) >= 4 && count(s -> s.is(Items.ARROW)) > 0)
                    || (count(DeepFreeze::isLingeringFreezing) > 0 && count(s -> s.is(Items.ARROW)) >= 24);
            default -> false;
        };
    }

    private boolean furnaceWork(ServerLevel level, BlockPos site, List<Item> raw) {
        if (!(level.getBlockEntity(site) instanceof AbstractFurnaceBlockEntity furnace)) {
            return false;
        }
        if (!furnace.getItem(2).isEmpty()) {
            return true;
        }
        return furnace.getItem(0).isEmpty() && (count(s -> raw.contains(s.getItem())) > 0 || !leaveRawInChests(level) && chestHas(level, raw));
    }

    private void serviceFurnace(ServerLevel level, BlockPos site, List<Item> raw, boolean food) {
        if (!(level.getBlockEntity(site) instanceof AbstractFurnaceBlockEntity furnace)) {
            return;
        }
        ItemStack out = furnace.getItem(2);
        if (!out.isEmpty()) {
            CompanionCrafting.give(companion, out.copy());
            furnace.setItem(2, ItemStack.EMPTY);
            level.playSound(null, site, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4F, 1.0F);
        }
        if (furnace.getItem(0).isEmpty()) {
            if (count(s -> raw.contains(s.getItem())) == 0 && !leaveRawInChests(level)) {
                fetchFromChests(level, raw);
            }
            ItemStack rawStack = CompanionCrafting.findStack(companion.getBag(), s -> raw.contains(s.getItem()));
            if (rawStack != null) {
                Item item = rawStack.getItem();
                int amount = Math.min(rawStack.getMaxStackSize(), count(s -> s.is(item)));
                int need = amount * 2 - CompanionProgression.fuelHalves(furnace.getItem(1));
                if (need > 0) {
                    CompanionProgression.addFuel(companion, level, furnace, need);
                }
                amount = Math.min(amount, CompanionProgression.fuelHalves(furnace.getItem(1)) / 2); // đủ nhiên liệu tới đâu bỏ tới đó
                if (amount > 0 && CompanionCrafting.take(companion.getBag(), s -> s.is(item), amount)) {
                    furnace.setItem(0, new ItemStack(item, amount));
                    com.tranquoc.soulfellow.ai.CompanionSmelting.markBatch(level, site, item); // mẻ này nung nhanh
                }
            }
        }
        furnace.setChanged();
        if (food) {
            storeExtraFood(level);
        }
    }

    // Đồ tể chỉ hun thịt mình mổ, để thịt trong rương cho gian bếp nếu nhà có Đầu bếp ở Bếp.
    private boolean leaveRawInChests(ServerLevel level) {
        return companion.getProfession() == CompanionProfession.BUTCHER && hasKitchenCook(companion, level);
    }

    private boolean chestHas(ServerLevel level, List<Item> raw) {
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    if (raw.contains(container.getItem(i).getItem())) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // Thiếu đồ sống thì lấy trong rương nhà (rương gần nhất có, tối đa 16 món), như người chơi ra rương lấy.
    private void fetchFromChests(ServerLevel level, List<Item> raw) {
        int taken = 0;
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (!(level.getBlockEntity(pos) instanceof Container container)) {
                continue;
            }
            for (int i = 0; i < container.getContainerSize() && taken < FETCH; i++) {
                ItemStack stack = container.getItem(i);
                if (!raw.contains(stack.getItem())) {
                    continue;
                }
                int move = Math.min(stack.getCount(), FETCH - taken);
                CompanionCrafting.give(companion, stack.split(move));
                taken += move;
            }
            container.setChanged();
            if (taken >= FETCH) {
                return;
            }
        }
    }

    // Đồ chín quá 16 món: cất phần dư vào rương có nhãn "Đồ ăn".
    private void storeExtraFood(ServerLevel level) {
        int cooked = count(s -> s.has(DataComponents.FOOD) && !RAW_FOOD.contains(s.getItem()));
        if (cooked <= COOKED_KEEP) {
            return;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (CompanionStoreGoal.chestLabel(level, pos) != CompanionStoreGoal.Category.FOOD
                    || !(level.getBlockEntity(pos) instanceof Container container)) {
                continue;
            }
            SimpleContainer bag = companion.getBag();
            for (int i = 0; i < bag.getContainerSize() && cooked > COOKED_KEEP; i++) {
                ItemStack stack = bag.getItem(i);
                if (!stack.has(DataComponents.FOOD) || RAW_FOOD.contains(stack.getItem()) || stack.is(Items.GOLDEN_APPLE)
                        || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                    continue;
                }
                int give = Math.min(stack.getCount(), cooked - COOKED_KEEP);
                ItemStack left = CompanionStoreGoal.insertInto(container, stack.split(give));
                stack.grow(left.getCount());
                cooked -= give - left.getCount();
            }
            bag.setChanged();
            return;
        }
    }

    // ---------- Bàn làm tên ----------

    private void fletch(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        for (int n = 0; n < 4; n++) {
            if (count(s -> s.is(Items.FLINT)) == 0 || count(s -> s.is(Items.STICK)) == 0 || count(s -> s.is(Items.FEATHER)) == 0) {
                break;
            }
            CompanionCrafting.take(bag, s -> s.is(Items.FLINT), 1);
            CompanionCrafting.take(bag, s -> s.is(Items.STICK), 1);
            CompanionCrafting.take(bag, s -> s.is(Items.FEATHER), 1);
            CompanionCrafting.give(companion, new ItemStack(Items.ARROW, 8));
            level.playSound(null, target, SoundEvents.UI_LOOM_TAKE_RESULT, SoundSource.BLOCKS, 0.5F, 1.2F);
        }
        // Mũi tên phát sáng: 4 Bụi đá phát sáng + 1 Mũi tên → 2, giữ lại ít nhất 16 Mũi tên thường.
        for (int n = 0; n < 4 && count(s -> s.is(Items.GLOWSTONE_DUST)) >= 4 && count(s -> s.is(Items.ARROW)) > 16; n++) {
            CompanionCrafting.take(bag, s -> s.is(Items.GLOWSTONE_DUST), 4);
            CompanionCrafting.take(bag, s -> s.is(Items.ARROW), 1);
            CompanionCrafting.give(companion, new ItemStack(Items.SPECTRAL_ARROW, 2));
        }
        // 26.4: Mũi tên đóng băng: 1 Thuốc đóng băng lưu lại + 8 Mũi tên → 8, giữ lại ít nhất 16 Mũi tên thường.
        while (count(DeepFreeze::isLingeringFreezing) > 0 && count(s -> s.is(Items.ARROW)) >= 24) {
            ItemStack lingering = CompanionCrafting.findStack(bag, DeepFreeze::isLingeringFreezing).copy();
            CompanionCrafting.take(bag, DeepFreeze::isLingeringFreezing, 1);
            CompanionCrafting.take(bag, s -> s.is(Items.ARROW), 8);
            CompanionCrafting.give(companion, DeepFreeze.freezingArrows(lingering));
            level.playSound(null, target, SoundEvents.UI_LOOM_TAKE_RESULT, SoundSource.BLOCKS, 0.5F, 1.0F);
        }
    }

    // ---------- Thợ rèn giáp: làm giáp Sắt cho com trong nhà còn giáp kém (da, vàng, xích, đồng, trống) ----------

    private record ArmorJob(SoulfellowEntity wearer, net.minecraft.world.entity.EquipmentSlot slot, Item item, String pattern,
                            int height, int iron) {}

    private ArmorJob armorWanted(ServerLevel level) {
        com.tranquoc.soulfellow.entity.CompanionProgression.unpack(companion, level, Items.IRON_INGOT, 8); // Khối sắt → thỏi
        int iron = count(s -> s.is(Items.IRON_INGOT));
        for (SoulfellowEntity mate : level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(24.0),
                m -> m.getOwnerUuid() != null && m.getOwnerUuid().equals(companion.getOwnerUuid()))) {
            ArmorJob[] jobs = {
                    new ArmorJob(mate, net.minecraft.world.entity.EquipmentSlot.CHEST, Items.IRON_CHESTPLATE, "I IIIIIII", 3, 8),
                    new ArmorJob(mate, net.minecraft.world.entity.EquipmentSlot.LEGS, Items.IRON_LEGGINGS, "IIII II I", 3, 7),
                    new ArmorJob(mate, net.minecraft.world.entity.EquipmentSlot.HEAD, Items.IRON_HELMET, "IIII I", 2, 5),
                    new ArmorJob(mate, net.minecraft.world.entity.EquipmentSlot.FEET, Items.IRON_BOOTS, "I II I", 2, 4)};
            for (ArmorJob job : jobs) {
                if (iron >= job.iron() + 4 && weakArmor(mate.getItemBySlot(job.slot()))
                        && CompanionCrafting.findStack(mate.getBag(), s -> s.is(job.item())) == null) {
                    return job;
                }
            }
        }
        return null;
    }

    private static boolean weakArmor(ItemStack worn) {
        if (worn.isEmpty()) {
            return true;
        }
        String id = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(worn.getItem()).getPath();
        return id.startsWith("leather_") || id.startsWith("golden_") || id.startsWith("chainmail_") || id.startsWith("copper_");
    }

    // Làm một món giáp Sắt (cần Bàn chế tạo, giữ lại 4 thỏi), đưa cho com cần (đứng gần thì trao tay, xa thì để trong túi mình).
    private void makeArmor(ServerLevel level) {
        ArmorJob job = armorWanted(level);
        if (job == null || !CompanionCrafting.ensureTable(companion, level)) {
            return;
        }
        java.util.List<ItemStack> grid = new java.util.ArrayList<>();
        for (char c : job.pattern().toCharArray()) {
            grid.add(c == 'I' ? new ItemStack(Items.IRON_INGOT) : ItemStack.EMPTY);
        }
        ItemStack result = CompanionCrafting.result(level, 3, job.height(), grid);
        if (!result.is(job.item()) || !CompanionCrafting.take(companion.getBag(), s -> s.is(Items.IRON_INGOT), job.iron())) {
            return;
        }
        SoulfellowEntity mate = job.wearer();
        if (mate != companion && mate.distanceTo(companion) <= 6.0) {
            CompanionCrafting.give(mate, result);
            mate.autoEquip(false);
            companion.tellOwner(Component.translatable("soulfellow.job.armor_given", mate.getName()));
        } else {
            CompanionCrafting.give(companion, result);
            companion.autoEquip(false);
        }
    }

    // ---------- Ruộng ----------

    // Có đủ đồ ruộng rơi quanh đây (com muốn và túi còn chỗ) thì dừng tay để đi nhặt, như người chơi.
    // Đếm cả đồ vừa rơi còn thời gian chờ nhặt. Nhường liên tiếp quá nhiều lần (không tới được) thì thôi.
    private boolean yieldToDrops(ServerLevel level) {
        int drops = 0;
        for (net.minecraft.world.entity.item.ItemEntity item : level.getEntitiesOfClass(
                net.minecraft.world.entity.item.ItemEntity.class, companion.getBoundingBox().inflate(DROP_SCAN))) {
            if (item.isAlive() && !companion.didDrop(item.getUUID())
                    && com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(item.getItem())
                    && com.tranquoc.soulfellow.entity.BagKeeper.canTake(companion.getBag(), item.getItem())) {
                drops++;
            }
        }
        if (drops < DROPS_TO_COLLECT) {
            yields = 0;
            return false;
        }
        if (yields >= MAX_YIELDS) {
            return false;
        }
        yields++;
        return true;
    }


    // Ô ruộng kế tiếp: cây đã chín (thu rồi trồng lại), hoặc đất cày trống mà túi có hạt.
    // Vùng ruộng của Nông dân: quanh khối nghề (±12) và mọi ruộng trong sổ ruộng (của mình hoặc com cùng chủ)
    // nằm trong phạm vi nhà, để Thùng Ủ Phân đặt xa ruộng vẫn chăm được cả ruộng.
    private List<BlockPos> farmArea(ServerLevel level, BlockPos site) {
        java.util.LinkedHashSet<BlockPos> area = new java.util.LinkedHashSet<>();
        // Cao tới +7: Cà chua leo Dây thừng chín ở các tầng trên, quả trên cây ăn quả quanh ruộng.
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-FARM_RADIUS, -2, -FARM_RADIUS), site.offset(FARM_RADIUS, 7, FARM_RADIUS))) {
            area.add(pos.immutable());
        }
        for (BlockPos center : FarmPlots.knownPlots(companion, level)) {
            if (!CompanionHome.isInHome(companion, level, Vec3.atCenterOf(center))) {
                continue;
            }
            for (BlockPos pos : BlockPos.betweenClosed(center.offset(-FarmPlots.HALF_X, -1, -FarmPlots.HALF_Z),
                    center.offset(FarmPlots.HALF_X, 3, FarmPlots.HALF_Z))) {
                area.add(pos.immutable());
            }
        }
        return new java.util.ArrayList<>(area);
    }

    private BlockPos nextCrop(ServerLevel level, BlockPos site) {
        special = null;
        if (site == null) {
            return null;
        }
        List<BlockPos> area = farmArea(level, site);
        boolean hasSeed = anySeed(level) != null;
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : area) {
            BlockState state = level.getBlockState(pos);
            boolean ripe = (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state))
                    || state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON);
            boolean empty = hasSeed && state.isAir() && isFarmland(level.getBlockState(pos.below()));
            // Có hạt đúng mùa thì nhổ cây trái mùa không lớn được nữa / còn non đầu mùa để trồng lại.
            boolean uproot = hasSeed && !ripe && shouldUproot(level, pos, state);
            // Quả chín trên cây ăn quả / bụi / quả treo: hái tay, cây giữ nguyên (FruitPicking).
            boolean pick = !ripe && !empty && !uproot && FruitPicking.ripe(state)
                    && !fruits.skipped(level, pos) && FruitPicking.reachable(level, pos);
            if (!ripe && !empty && !uproot && !pick) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        if (best == null) {
            // Hết việc ruộng thường mới trồng thêm Lá lốt chỗ râm, nhân giống Hồ tiêu, Linh chi...
            special = SpecialCrops.findSpot(companion, level, area, pos -> fruits.skipped(level, pos));
            best = special != null ? special.pos() : null;
        }
        return best;
    }

    // Số ô Đất canh tác trống quanh khối nghề (cùng vùng với nextCrop).
    private int countEmptyFarmland(ServerLevel level, BlockPos site) {
        int empty = 0;
        for (BlockPos pos : farmArea(level, site)) {
            if (level.getBlockState(pos).isAir() && isFarmland(level.getBlockState(pos.below()))) {
                empty++;
            }
        }
        return empty;
    }

    private void farm(ServerLevel level, BlockPos pos) {
        if (special != null && special.pos().equals(pos)) {
            if (!SpecialCrops.plant(companion, level, special)) {
                fruits.skip(level, pos);
            }
            return;
        }
        BlockState state = level.getBlockState(pos);
        // Bí ngô / dưa hấu là quả mọc cạnh Stem, không phải CropBlock.
        // Thu quả bằng cách phá block quả; giữ nguyên Stem để nó tiếp tục ra quả.
        if (state.is(Blocks.PUMPKIN) || state.is(Blocks.MELON)) {
            if (BlockBreaking.mayBreak(companion, level, pos, state)) {
                BlockBreaking.breakBlock(companion, level, pos, state);
                CompanionParty.onHarvest(companion);
            }
            return;
        }
        if (!(state.getBlock() instanceof CropBlock) && FruitPicking.ripe(state)) {
            if (BlockBreaking.mayBreak(companion, level, pos, state) && pickByHand(level, pos, state)) {
                CompanionParty.onHarvest(companion);
            } else {
                fruits.skip(level, pos);
            }
            return;
        }
        Block plant = Blocks.WHEAT;
        if (shouldUproot(level, pos, state)) {
            if (!BlockBreaking.mayBreak(companion, level, pos, state)) {
                return;
            }
            // Cây non bị nhổ rơi lại hạt / củ như người chơi phá; trồng cây đúng mùa vào chỗ đó.
            Soulfellow.LOGGER.info("[Farm] Uprooted out-of-season crop: companion={}, crop={}, pos={}, season={}",
                    companion.getName().getString(), BuiltInRegistries.BLOCK.getKey(state.getBlock()), pos.toShortString(),
                    com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().describe(level));
            BlockBreaking.breakBlock(companion, level, pos, state);
            state = level.getBlockState(pos);
        } else if (state.getBlock() instanceof CropBlock crop && crop.isMaxAge(state)) {
            if (!BlockBreaking.mayBreak(companion, level, pos, state)) {
                return;
            }
            // Như người chơi: cây hái bằng chuột phải (Cà chua của Farmer's Delight, mod hái nhanh...) thì hái, không phá cây.
            if (pickByHand(level, pos, state)) {
                CompanionParty.onHarvest(companion);
                return;
            }
            if (level.getBlockState(pos.below()).is(state.getBlock())) {
                return; // tầng trên của cây leo (Cà chua trên Dây thừng): không hái tay được thì để yên, không phá cả cây
            }
            plant = state.getBlock();
            BlockBreaking.breakBlock(companion, level, pos, state);
            // Ký ức tiền kiếp (sổ Ký Ức Nhà Nông): có lúc hái được thêm một lượt nông sản.
            if (com.tranquoc.soulfellow.item.AlmanacMemory.bonusHarvest(companion)) {
                Block.dropResources(state, level, pos);
            }
            CompanionParty.onHarvest(companion);
        }
        if (!level.getBlockState(pos).isAir() || !isFarmland(level.getBlockState(pos.below()))) {
            return;
        }
        // Ruộng có mái: xen hàng Lá lốt.
        SpecialCrops.Spot shade = plant == Blocks.WHEAT ? SpecialCrops.shadeRow(companion, level, pos) : null;
        if (shade != null && SpecialCrops.plant(companion, level, shade)) {
            return;
        }
        List<Block> order = new java.util.ArrayList<>(List.of(plant, Blocks.WHEAT, Blocks.CARROTS, Blocks.POTATOES, Blocks.BEETROOTS));
        Block other = anySeed(level);
        if (other != null) {
            order.add(other); // hạt cây trồng của mod khác (Bắp cải, Hành... của Farmer's Delight)
        }
        // Loại trùng lặp, sau đó ưu tiên cây đúng mùa thay vì phụ thuộc thứ tự cố định.
        List<Block> candidates = new java.util.ArrayList<>();
        for (Block crop : order) {
            if (!candidates.contains(crop) && seedFor(crop) != null
                    && com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().canPlant(level, crop, pos)
                    && crop.defaultBlockState().canSurvive(level, pos)) {
                candidates.add(crop);
            }
        }
        candidates.sort((a, b) -> Integer.compare(
                com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().plantingPriority(level, a), com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().plantingPriority(level, b)));
        // Mấy ngày cuối mùa (có mod mùa vụ): chuẩn bị cho mùa sau, chỉ gieo cây còn đúng mùa sang mùa sau (nếu có hạt).
        candidates = new java.util.ArrayList<>(com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().forSeasonEnd(level, candidates));
        for (Block crop : candidates) {
            Item seed = seedFor(crop);
            if (seed != null && CompanionCrafting.take(companion.getBag(), s -> s.is(seed), 1)) {
                level.setBlockAndUpdate(pos, crop.defaultBlockState());
                level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1.0F, 1.0F);
                // Có Bột xương thì bón luôn cho mau lớn (như người chơi).
                ItemStack meal = CompanionCrafting.findStack(companion.getBag(), s -> s.is(Items.BONE_MEAL));
                if (meal != null) {
                    net.minecraft.world.item.BoneMealItem.growCrop(meal, level, pos);
                }
                return;
            }
        }
    }

    // Cây trái mùa nên nhổ để trồng lại (mod mùa vụ quyết định, xem CropSeasons.shouldUproot). Chỉ cây có tuổi (age) như CropBlock.
    static boolean shouldUproot(ServerLevel level, BlockPos pos, BlockState state) {
        // Chỉ cây trên Đất canh tác (nhổ xong trồng lại được); Lúa dưới nước của Farmer's Delight thì để yên.
        if (!(state.getBlock() instanceof CropBlock) || !isFarmland(level.getBlockState(pos.below()))) {
            return false;
        }
        int age = -1;
        int maxAge = -1;
        for (net.minecraft.world.level.block.state.properties.Property<?> property : state.getProperties()) {
            if (property instanceof net.minecraft.world.level.block.state.properties.IntegerProperty ints
                    && property.getName().equals("age")) {
                age = state.getValue(ints);
                for (Integer value : ints.getPossibleValues()) {
                    maxAge = Math.max(maxAge, value);
                }
            }
        }
        if (age < 0) {
            return false;
        }
        return com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().shouldUproot(level, pos, state, age, maxAge);
    }

    // Hạt của cây trồng là vật phẩm đặt ra khối cây đó (Hạt lúa mì → Lúa mì, Cà rốt, Hạt bắp cải → Bắp cải...).
    private Item seedFor(Block crop) {
        Item seed = crop.asItem();
        return seed != Items.AIR && count(s -> s.is(seed)) > 0 ? seed : null;
    }

    // Đất trồng: Đất canh tác, và Đất canh tác màu mỡ của Farmer's Delight (cây mau lớn hơn).
    private static boolean isFarmland(BlockState state) {
        return state.getBlock() instanceof net.minecraft.world.level.block.FarmlandBlock;
    }

    // Cây trồng bất kỳ có hạt trong túi, kể cả của mod khác (Cà chua của FD mọc từ khối "budding" chứ không phải CropBlock).
    private Block anySeed(ServerLevel level) {
        net.minecraft.world.SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).getItem() instanceof net.minecraft.world.item.BlockItem blockItem
                    && !SpecialCrops.isSpecial(blockItem.getBlock())
                    && (blockItem.getBlock() instanceof CropBlock
                    || net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(blockItem.getBlock()).getPath().startsWith("budding_"))
                    && com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().canPlant(level, blockItem.getBlock(), companion.blockPosition())) {
                return blockItem.getBlock();
            }
        }
        return null;
    }

    // Thử hái bằng tay như người chơi bấm chuột phải. Cây nào không hái tay được thì game không đổi gì → trả false để phá.
    private boolean pickByHand(ServerLevel level, BlockPos pos, BlockState state) {
        net.minecraft.world.entity.player.Player hand = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        hand.setPos(companion.getX(), companion.getY(), companion.getZ());
        net.minecraft.world.phys.BlockHitResult hit = new net.minecraft.world.phys.BlockHitResult(
                Vec3.atCenterOf(pos), net.minecraft.core.Direction.UP, pos, false);
        net.minecraft.world.InteractionResult result = state.useWithoutItem(level, hand, hit);
        return result.consumesAction() && level.getBlockState(pos) != state;
    }

    private int count(Predicate<ItemStack> match) {
        return CompanionCrafting.count(companion.getBag(), match);
    }
}
