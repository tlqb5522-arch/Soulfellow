package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Deque;
import java.util.EnumSet;
import java.util.Iterator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.context.UseOnContext;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;

// Beta 1: làm ruộng khi chủ nhờ ("com cuốc đất", "com làm ruộng ở đây", "com làm đất màu mỡ"). Com nào cũng làm được.
// Như người chơi:
//   - cần Cuốc (không có thì chế Cuốc đá / gỗ), cầm Cuốc bấm vào Đất / Khối cỏ / Lối đi đất → Đất canh tác, Cuốc mòn;
//   - Đất canh tác cần nước trong 4 ô: quanh chỗ chủ đứng không có nước mà com có Xô nước thì đào ô giữa, đổ nước;
//     không có Xô nước thì chỉ cuốc những ô gần nước;
//   - Đất màu mỡ (Farmer's Delight): chế Phân ủ hữu cơ (Đất, Rơm, Bột xương, Vỏ cây / Thịt thối) ở Bàn chế tạo,
//     đặt thay Đất; ủ xong thành Đất màu mỡ thì com quay lại cuốc thành Đất canh tác màu mỡ;
//   - Nông dân cuốc xong thì gieo luôn hạt có trong túi.
// Ruộng 9x9 quanh khối dưới chân chủ (cùng độ cao).
public class CompanionTillGoal extends Goal {
    public record Job(BlockPos center, boolean rich, boolean forceSowAll) {
        public Job(BlockPos center, boolean rich) { this(center, rich, false); }
    }

    private static final int RADIUS = 4;
    private static final int GIVE_UP_TICKS = 7200;
    private static final int TILE_TIMEOUT = 400;
    // Số lần thử đổ nước (mỗi lần cách 20 tick) trước khi bỏ ô nước: 30 lần = 30 giây.
    private static final int WATER_PATIENCE = 30;
    private static final int COMPOST_CHECK = 200;
    private static final double COMPOST_RANGE = 32.0;

    private final SoulfellowEntity companion;
    private final Deque<BlockPos> tiles = new ArrayDeque<>();
    // Gieo hạt là pha riêng, chỉ bắt đầu sau khi toàn bộ kế hoạch cuốc đất kết thúc.
    private final Deque<BlockPos> sowTiles = new ArrayDeque<>();
    private final java.util.Set<BlockPos> compostTiles = new java.util.HashSet<>();
    private BlockPos water;
    private BlockPos secondWater;
    private final Deque<BlockPos> waterTiles = new ArrayDeque<>();
    private final java.util.Set<BlockPos> reservoirSources = new java.util.HashSet<>();
    // Bốn ô của bể 2x2: hai nguồn chéo nhau, hai ô còn lại phải được đào trống.
    private final java.util.Set<BlockPos> reservoirCells = new java.util.HashSet<>();
    private final List<BlockPos> irrigationSources = new ArrayList<>();
    private Job waitingForSecondBucket;
    // Tâm nguồn nước dùng làm mốc bố trí các hàng xen canh.
    private BlockPos farmCenter;
    private BlockPos naturalRefillSource;
    // Chốt loại ruộng ở đầu pha gieo: ruộng cây thường hoặc ruộng bí/dưa.
    private boolean sowModeChosen;
    private boolean gourdFarm;
    private boolean forceSowAll;
    // Cuốc xong thì gieo luôn hạt đúng mùa trong túi.
    private boolean sowAfterTill;
    // Xen canh: loại cây của từng hàng ruộng giữa, chốt khi bắt đầu gieo (hàng i trồng rowCrops[i % n]).
    private List<Block> rowCrops;
    private int compostLeft;
    private int placed;
    private int tilled;
    private boolean compostRound;
    private int ticks;
    private int tileTicks;
    private int compostTimer;
    private int pause;
    private int autoFarmScanTimer;
    private BlockPos lastAutoFarmWater;
    private boolean pendingBlockLogged;
    private int pendingWaitChecks;
    private int sowAttempts;
    private int sowSuccesses;
    private int sowNoCandidate;
    // Bộ đếm theo vùng để log chẩn đoán: nước thực sự đổ và hạt gieo được ở từng khu.
    private int waterPlaced;
    private int sowCentral;
    private int sowPumpkin;
    private int sowMelon;
    // Ô đất canh tác bị bỏ qua vì túi không còn hạt hợp vùng.
    private int sowNoSeed;
    // Số lần đổ nước liên tiếp không được (chưa nạp lại được xô) và số ô bỏ qua vì không tới được.
    private int waterFails;
    private int skipped;
    private FarmPlots.Source plotSource;

    public CompanionTillGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        if (waitingForSecondBucket != null) {
            // Giữ nguyên công việc khi chỉ có một xô; chỉ tiếp tục khi chủ bổ sung xô thứ hai
            // hoặc khi phát hiện được nguồn nước tự nhiên trong lúc chờ.
            if (isWaterSource(level, waitingForSecondBucket.center()) || waterBucketCount() >= 2) {
                companion.setTillJob(waitingForSecondBucket);
                waitingForSecondBucket = null;
                return true;
            }
            return false;
        }
        if (companion.getTillJob() != null) {
            String blocked = companion.isDowned() ? "DOWNED"
                    : companion.getTarget() != null ? "HAS_TARGET"
                    : companion.isEating() ? "EATING"
                    : companion.isPassenger() ? "PASSENGER" : null;
            if (blocked != null) {
                if (!pendingBlockLogged) {
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Till job pending but goal cannot start: companion={}, reason={}",
                            companion.getUUID(), blocked);
                    pendingBlockLogged = true;
                }
                return false;
            }
            if (++pendingWaitChecks % 100 == 0) {
                com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                        "[FarmDebug] Till job remains eligible but has not started: companion={}, pendingChecks={}, commandCenter={}",
                        companion.getUUID(), pendingWaitChecks, companion.getTillJob().center().toShortString());
            }
            return true;
        }
        if (companion.isDowned() || companion.getTarget() != null || companion.isEating() || companion.isPassenger()) {
            return false;
        }

        // Nông dân tự nhận ruộng khi chủ vừa đặt một nguồn nước gần đó;
        // không cần chủ gửi lại lệnh "com farmland".
        if (companion.getProfession() == CompanionProfession.FARMER && ++autoFarmScanTimer >= 10) {
            autoFarmScanTimer = 0;
            BlockPos autoWater = findAutoFarmWater(level);
            // Mọi nguồn nước thuộc một ruộng đã đăng ký (ô giữa, hàng nước bí/dưa)
            // quy về tâm ruộng đó, để chủ đi dọc hàng nước không kích hoạt lại liên tục.
            FarmPlots.Match autoPlot = autoWater == null ? null : FarmPlots.find(companion, level, autoWater);
            BlockPos autoKey = autoPlot != null ? autoPlot.center() : autoWater;
            if (autoKey == null) {
                lastAutoFarmWater = null;
            } else if (!autoKey.equals(lastAutoFarmWater)) {
                lastAutoFarmWater = autoKey.immutable();
                // Không tự cuốc thêm đất nếu túi không có hạt có thể gieo trong mùa hiện tại.
                // Lệnh làm ruộng thủ công vẫn có thể cuốc đất theo yêu cầu của chủ.
                if (!hasSeasonalSeed(level)) {
                    return false;
                }
                // Nước nằm ngoài mọi ruộng đã có nhưng ruộng mới sẽ đè lên ruộng cũ:
                // không tự làm (lệnh thủ công sẽ giải thích cho chủ).
                if (autoPlot == null && FarmPlots.overlapping(companion, level, autoKey) != null) {
                    return false;
                }
                companion.setTillJob(new Job(autoKey, false));
                return true;
            }
        }

        if (companion.getCompostField().isEmpty() || ++compostTimer < COMPOST_CHECK) {
            return false;
        }
        compostTimer = 0;
        return !readyRichSoil(level).isEmpty();
    }

    @Override
    public boolean canContinueToUse() {
        return (!tiles.isEmpty() || water != null || !waterTiles.isEmpty() || !sowTiles.isEmpty()) && ticks < GIVE_UP_TICKS && companion.getTarget() == null
                && !companion.isDowned();
    }

    @Override
    public void start() {
        companion.setFarmSafeMode(true);
        ServerLevel level = (ServerLevel) companion.level();
        ticks = 0;
        tileTicks = 0;
        placed = 0;
        tilled = 0;
        sowAttempts = 0;
        sowSuccesses = 0;
        sowNoCandidate = 0;
        waterPlaced = 0;
        sowCentral = 0;
        sowPumpkin = 0;
        sowMelon = 0;
        sowNoSeed = 0;
        rowCrops = null;
        waterFails = 0;
        skipped = 0;
        plotSource = null;
        pendingBlockLogged = false;
        pendingWaitChecks = 0;
        water = null;
        secondWater = null;
        waterTiles.clear();
        reservoirSources.clear();
        reservoirCells.clear();
        irrigationSources.clear();
        farmCenter = null;
        naturalRefillSource = null;
        sowModeChosen = false;
        gourdFarm = false;
        forceSowAll = false;
        compostLeft = 0;
        tiles.clear();
        sowTiles.clear();
        compostTiles.clear();
        Job job = companion.getTillJob();
        companion.setTillJob(null);
        compostRound = job == null;
        if (job != null) {
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[FarmDebug] Goal started: companion={}, center={}, rich={}, forceSowAll={}, profession={}, command={}",
                    companion.getUUID(), job.center().toShortString(), job.rich(), job.forceSowAll(),
                    companion.getProfession(), companion.getCommand());
        }
        forceSowAll = job != null && job.forceSowAll();
        sowAfterTill = sowsAfterTill(forceSowAll, companion.getProfession() == CompanionProfession.FARMER);
        if (!ensureHoe(level)) {
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[FarmDebug] Goal aborted: companion={}, reason=NO_HOE", companion.getUUID());
            return;
        }
        if (compostRound) {
            tiles.addAll(readyRichSoil(level));
            return;
        }
        // Tâm ruộng: ruộng đã đăng ký chứa chỗ chủ đứng → dùng lại tâm cũ;
        // nếu không, chỗ chủ đứng là tâm ruộng mới. Nước tự nhiên ở vị trí khác
        // không được phép dịch tâm ruộng.
        BlockPos farmAnchor = resolvePlot(level, job);
        if (farmAnchor == null) {
            return;
        }
        farmCenter = farmAnchor;
        // Nông dân: lấy hạt bí / dưa trong rương vừa đủ ô còn trống trên hàng thân (để mở hai dải bí / dưa).
        if (companion.getProfession() == CompanionProfession.FARMER) {
            FarmSeeds.fetchGourdSeeds(companion, level, forceSowAll,
                    stemRowNeed(level, farmAnchor, -7), stemRowNeed(level, farmAnchor, 7));
        }
        boolean centerAlreadyWater = isWaterSource(level, farmAnchor);
        naturalRefillSource = findNaturalRefillSource(level, farmAnchor);
        BlockPos existingReservoir = findExistingReservoir(level, farmAnchor);
        if (existingReservoir != null) {
            reservoirSources.add(existingReservoir.immutable());
            reservoirSources.add(existingReservoir.offset(1, 0, 1).immutable());
            if (naturalRefillSource == null) naturalRefillSource = existingReservoir.immutable();
        }
        boolean hasPumpkin = hasSeasonalGourdSeed(level, Blocks.PUMPKIN_STEM);
        boolean hasMelon = hasSeasonalGourdSeed(level, Blocks.MELON_STEM);
        boolean needsGourdWater = hasPumpkin || hasMelon;
        // Nguồn tự nhiên bên ngoài ô trung tâm có thể cấp nước mà không cần trạm.
        // Nếu chỉ có đúng ô giữa, vẫn dựng trạm riêng để không biến luống thành trạm nạp.
        boolean needsReservoir = naturalRefillSource == null && (!centerAlreadyWater || needsGourdWater);

        if (needsReservoir) {
            if (waterBucketCount() < 2) {
                if (waterBucketCount() == 1) {
                    // Giữ đúng tâm đã xác định để lượt sau tiếp tục cùng ruộng.
                    waitingForSecondBucket = new Job(farmAnchor, job.rich(), job.forceSowAll());
                    companion.registerFarmPlot(farmAnchor);
                    companion.tellOwner(Component.translatable("soulfellow.till.need_second_bucket"));
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Waiting for second water bucket: companion={}, farmCenter={}",
                            companion.getUUID(), farmAnchor.toShortString());
                } else {
                    companion.tellOwner(Component.translatable("soulfellow.till.no_water"));
                }
                return;
            }

            BlockPos reservoir = findReservoirCenter(level, farmAnchor);
            if (reservoir == null) {
                companion.tellOwner(Component.translatable("soulfellow.till.no_water"));
                com.tranquoc.soulfellow.Soulfellow.LOGGER.warn(
                        "[FarmDebug] No safe separate reservoir location: companion={}, farmCenter={}",
                        companion.getUUID(), farmAnchor.toShortString());
                return;
            }

            BlockPos reservoirA = reservoir.immutable();
            BlockPos reservoirB = reservoir.offset(1, 0, 1).immutable();
            reservoirSources.add(reservoirA);
            reservoirSources.add(reservoirB);
            reservoirCells.add(reservoirA);
            reservoirCells.add(reservoir.offset(1, 0, 0).immutable());
            reservoirCells.add(reservoir.offset(0, 0, 1).immutable());
            reservoirCells.add(reservoirB);
            waterTiles.addLast(reservoirA);
            waterTiles.addLast(reservoirB);
            companion.tellOwner(Component.translatable("soulfellow.till.water_infinite"));
        }
        int reservoirQueued = waterTiles.size();
        if (!centerAlreadyWater) {
            waterTiles.addLast(farmAnchor); // ô nước bắt buộc giữa ruộng 9x9
        }
        // Đã đủ điều kiện nước: ghi ruộng vào sổ để các lệnh sau tìm lại đúng tâm.
        companion.registerFarmPlot(farmAnchor);

        // Nguồn nước ở tâm tưới toàn bộ hình vuông 9x9 theo luật vanilla.
        irrigationSources.add(farmAnchor);

        // Hai dải gourd đối xứng hai bên. Từ ruộng ra ngoài:
        // một ô trống, đất cho quả mọc, đất gieo thân, hàng nước.
        // Xác định loại hạt theo mùa ngay từ đầu để không cuốc khu không thể gieo.
        List<BlockPos> plan = new ArrayList<>();
        List<BlockPos> existingFarmland = new ArrayList<>();

        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                BlockPos pos = farmAnchor.offset(dx, 0, dz);
                if (pos.equals(farmAnchor)) continue; // nguồn nước giữa, không cuốc/gieo
                if (tillable(level.getBlockState(pos)) && clearAbove(level, pos)) plan.add(pos);
                else if (level.getBlockState(pos).getBlock() instanceof FarmlandBlock && clearAbove(level, pos)) existingFarmland.add(pos.immutable());
            }
        }

        int fruitSoilReady = 0;
        int irrigationQueued = 0;
        for (int side : new int[]{-1, 1}) {
            boolean enabled = side < 0 ? hasPumpkin : hasMelon;
            if (!enabled) continue;
            int fruitX = side * 6;
            int stemX = side * 7;
            int waterX = side * 8;
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                BlockPos fruitSoil = farmAnchor.offset(fruitX, 0, dz);
                BlockPos stemSoil = farmAnchor.offset(stemX, 0, dz);
                BlockPos irrigation = farmAnchor.offset(waterX, 0, dz);
                // Hàng đất cho quả mọc giữ nguyên Đất/Cỏ: không cuốc, không gieo
                // (quả mọc trên farmland cũng biến nó thành đất, cuốc chỉ phí công).
                if (canGrowFruit(level, fruitSoil)) fruitSoilReady++;
                if (tillable(level.getBlockState(stemSoil)) && clearAbove(level, stemSoil)) plan.add(stemSoil);
                else if (level.getBlockState(stemSoil).getBlock() instanceof FarmlandBlock && clearAbove(level, stemSoil)) existingFarmland.add(stemSoil.immutable());
                if (!isWaterSource(level, irrigation)) {
                    waterTiles.addLast(irrigation.immutable());
                    irrigationQueued++;
                }
                irrigationSources.add(irrigation.immutable());
            }
        }

        // Ô nước trung tâm và các hàng nước bên được đặt trước khi cuốc/gieo.
        // Nếu tâm đã có nước tự nhiên thì bỏ qua việc đổ tại đó.
        if (centerAlreadyWater) {
            // Không đưa nguồn nước sẵn có vào queue; chỉ các hàng nước gourd cần đặt.
        }
        water = waterTiles.pollFirst();

        // Lọc theo đúng nguồn nước hiện có hoặc đã xếp lịch. Tâm ruộng và hai
        // hàng nước bên tưới lần lượt khu trung tâm và hai dải gourd.
        BlockPos finalWaterCenter = farmAnchor;
        plan.removeIf(p -> !nearWater(level, p) && !nearPlannedWater(p, irrigationSources));
        if (job.rich()) {
            int rich = (int) plan.stream().filter(p -> isRichSoil(level.getBlockState(p))).count();
            compostLeft = craftCompost(level, plan.size() - rich);
            if (compostLeft == 0 && rich == 0) {
                companion.tellOwner(Component.translatable("soulfellow.till.no_compost"));
            }
            // Phân ủ ủ nhanh hơn khi sát nước (trong 1 khối) và nằm cạnh nhau: chọn các ô quanh nước trước, sát nhau.
            BlockPos wet = water;
            List<BlockPos> order = new ArrayList<>(plan);
            order.removeIf(p -> isRichSoil(level.getBlockState(p)));
            order.sort((a, b) -> {
                boolean wa = wetFor(level, a, wet);
                boolean wb = wetFor(level, b, wet);
                if (wa != wb) {
                    return wa ? -1 : 1;
                }
                BlockPos c = wet != null ? wet : finalWaterCenter;
                return Double.compare(a.distSqr(c), b.distSqr(c));
            });
            compostTiles.addAll(order.subList(0, Math.min(compostLeft, order.size())));
        }
        // Gần trước, đi một vòng như người chơi.
        plan.sort((a, b) -> Double.compare(a.distSqr(finalWaterCenter), b.distSqr(finalWaterCenter)));
        tiles.addAll(plan);

        // Quan trọng: ruộng có thể đã được cuốc từ lần làm trước. Những ô
        // Farmland có sẵn không nằm trong plan cuốc (tillable chỉ nhận Dirt/Grass/Path),
        // nhưng vẫn phải được đưa vào pha gieo, đặc biệt với lệnh "plant all seeds".
        int existingFarmlandCount = 0;
        if (sowAfterTill) {
            existingFarmland.removeIf(soil -> !nearWater(level, soil) && !nearPlannedWater(soil, irrigationSources));
            existingFarmland.sort((a, b) -> Double.compare(a.distSqr(finalWaterCenter), b.distSqr(finalWaterCenter)));
            existingFarmlandCount = existingFarmland.size();
            sowTiles.addAll(existingFarmland);
        }
        // Nông dân: hạt cây thường trong túi ít hơn số ô ruộng giữa sẽ gieo thì ra rương lấy cho đủ,
        // chia đều mọi loại hạt có trong rương để mỗi hàng một loại cây (xen canh).
        if (sowAfterTill && companion.getProfession() == CompanionProfession.FARMER) {
            int need = countZone(tiles, farmAnchor, 0) + countZone(sowTiles, farmAnchor, 0)
                    - FarmSeeds.countInBag(companion, level, forceSowAll, false);
            if (need > 0) {
                FarmSeeds.fetchRegularSeeds(companion, level, need, forceSowAll);
            }
        }
        com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                "[FarmDebug] Plan ready: companion={}, waterCenter={}, plotSource={}, tillTiles={}, existingFarmlandForSow={}, queuedSow={}, sowAfterTill={}, forceSowAll={}, profession={}, inventorySeeds={}",
                companion.getUUID(), farmAnchor.toShortString(), plotSource, tiles.size(), existingFarmlandCount,
                sowTiles.size(), sowAfterTill, forceSowAll, companion.getProfession(), seedInventorySummary());
        com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                "[FarmDebug] Plan zones: companion={}, centerTill={}, centerSow={}, pumpkinStemTill={}, pumpkinStemSow={}, melonStemTill={}, melonStemSow={}, fruitSoilReady={}, pumpkinSide={}, melonSide={}, waterQueued[reservoir={}, center={}, irrigation={}]",
                companion.getUUID(),
                countZone(tiles, farmAnchor, 0), countZone(sowTiles, farmAnchor, 0),
                countZone(tiles, farmAnchor, -7), countZone(sowTiles, farmAnchor, -7),
                countZone(tiles, farmAnchor, 7), countZone(sowTiles, farmAnchor, 7),
                fruitSoilReady, hasPumpkin, hasMelon,
                reservoirQueued, centerAlreadyWater ? 0 : 1, irrigationQueued);
    }

    @Override
    public void stop() {
        companion.setFarmSafeMode(false);
        companion.getNavigation().stop();
        com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                "[FarmDebug] Goal stopped: companion={}, farmCenter={}, ticks={}, tilled={}, compostPlaced={}, waterPlaced={}, sowAttempts={}, sowSuccesses={} [center={}, pumpkin={}, melon={}], sowNoCandidate={}, sowNoSeed={}, skipped={}, remainingTill={}, remainingSow={}, waterPending={}, reason={}",
                companion.getUUID(), farmCenter != null ? farmCenter.toShortString() : "-", ticks, tilled, placed, waterPlaced,
                sowAttempts, sowSuccesses, sowCentral, sowPumpkin, sowMelon, sowNoCandidate, sowNoSeed, skipped,
                tiles.size(), sowTiles.size(), water != null,
                companion.getTarget() != null ? "INTERRUPTED_BY_TARGET"
                        : companion.isDowned() ? "DOWNED" : ticks >= GIVE_UP_TICKS ? "TIMEOUT" : "QUEUE_EMPTY_OR_STOPPED");
        if (!compostRound && placed > 0) {
            companion.tellOwner(Component.translatable("soulfellow.till.compost", placed));
        }
        if (sowSuccesses > 0) {
            companion.tellOwner(Component.translatable("soulfellow.till.sow_done", sowSuccesses));
        }
        int unsown = sowNoSeed + sowNoCandidate;
        if (unsown > 0) {
            companion.tellOwner(Component.translatable("soulfellow.till.sow_short", unsown));
        }
        if (tilled > 0) {
            companion.tellOwner(Component.translatable(compostRound ? "soulfellow.till.rich_done" : "soulfellow.till.done", tilled));
            if (!compostRound && !sowAfterTill && companion.level() instanceof ServerLevel level && hasSeasonalSeed(level)) {
                companion.tellOwner(Component.translatable("soulfellow.till.not_farmer")); // nhắc: không phải Nông dân thì chỉ cuốc
            }
            if (!compostRound) {
                companion.gainTeamwork(1.0F); // làm ruộng cùng chủ
            }
        }
        tiles.clear();
        sowTiles.clear();
        waterTiles.clear();
        reservoirSources.clear();
        reservoirCells.clear();
        irrigationSources.clear();
        water = null;
        secondWater = null;
        naturalRefillSource = null;
        BlockBreaking.equipBestWeapon(companion);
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
        ticks++;
        // Ưu tiên hoàn tất nguồn nước và toàn bộ ô cuốc; sowTiles chỉ được xử lý sau đó.
        if (water == null && tiles.isEmpty()) {
            // Pha gieo: bỏ qua ngay các ô không còn hạt phù hợp, không đi tới từng ô cho có.
            int checked = 0;
            while (!sowTiles.isEmpty() && checked++ < 16 && selectCrop(level, sowTiles.peekFirst().above(), false) == null) {
                sowTiles.pollFirst();
                sowNoSeed++;
            }
        }
        BlockPos pos = water != null ? water : !tiles.isEmpty() ? tiles.peekFirst() : sowTiles.peekFirst();
        if (pos == null) {
            return;
        }
        if (!BlockBreaking.canHit(companion, level, pos)) {
            if (++tileTicks > TILE_TIMEOUT) {
                skip();
            } else if (tileTicks % 20 == 1) {
                companion.getNavigation().moveTo(pos.getX() + 0.5, pos.getY() + 1, pos.getZ() + 0.5, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (pause > 0) {
            pause--; // mỗi ô một nhát, không cuốc cả ruộng trong một tích tắc
            return;
        }
        pause = 6;
        if (pos.equals(water)) {
            if (!pourWater(level, pos)) {
                // Chưa nạp được xô từ trạm: chờ một lúc (nước trong bể 2x2 cần vài tick để thành nguồn),
                // quá lâu thì bỏ ô nước này, không kẹt cả lượt làm ruộng.
                pause = 20;
                if (++waterFails >= WATER_PATIENCE) {
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Water tile skipped: companion={}, pos={}, waterBuckets={}, reason=NO_BUCKET_OR_REFILL",
                            companion.getUUID(), pos.toShortString(), waterBucketCount());
                    waterFails = 0;
                    skipped++;
                    water = waterTiles.pollFirst();
                }
                return;
            }
            waterFails = 0;
            water = waterTiles.pollFirst();
        } else if (!tiles.isEmpty()) {
            work(level, pos);
            tiles.pollFirst();
        } else {
            // Pha gieo hạt bắt đầu sau khi pha cuốc đất đã kết thúc.
            sow(level, pos.above());
            sowTiles.pollFirst();
        }
        tileTicks = 0;
    }

    private void skip() {
        BlockPos stuck = water != null ? water : !tiles.isEmpty() ? tiles.peekFirst() : sowTiles.peekFirst();
        skipped++;
        com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                "[FarmDebug] Tile skipped (cannot reach): companion={}, pos={}, phase={}",
                companion.getUUID(), stuck != null ? stuck.toShortString() : "-",
                water != null ? "WATER" : !tiles.isEmpty() ? "TILL" : "SOW");
        if (water != null) {
            water = waterTiles.pollFirst();
        } else if (!tiles.isEmpty()) {
            tiles.pollFirst();
        } else {
            sowTiles.pollFirst();
        }
        tileTicks = 0;
    }

    // ---------- Một ô ----------

    private void work(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        BlockBreaking.clearForPlace(companion, level, pos.above()); // cỏ, hoa trên ô: phát đi
        if (!clearAbove(level, pos)) {
            return;
        }
        if (compostLeft > 0 && compostTiles.contains(pos) && tillable(state) && BlockBreaking.mayBreak(companion, level, pos, state)) {
            ItemStack compost = CompanionCrafting.findStack(companion.getBag(), CompanionTillGoal::isCompost);
            if (compost != null && compost.getItem() instanceof BlockItem item) {
                BlockState block = item.getBlock().defaultBlockState();
                compost.shrink(1);
                BlockBreaking.breakBlock(companion, level, pos, state);
                BlockBreaking.place(companion, level, pos, block);
                companion.getCompostField().add(pos.immutable());
                compostLeft--;
                placed++;
                return;
            }
        }
        if (!tillable(state) && !isRichSoil(state)) {
            return;
        }
        if (till(level, pos)) {
            tilled++;
            companion.getCompostField().remove(pos);
            if (sowAfterTill) {
                sowTiles.addLast(pos.immutable());
            }
        }
    }

    // Cầm Cuốc bấm vào ô như người chơi: dùng chính cách game cuốc đất (kể cả đất của mod khác), Cuốc mòn như thường.
    private boolean till(ServerLevel level, BlockPos pos) {
        if (!holdHoe()) {
            return false;
        }
        ItemStack hoe = companion.getMainHandItem();
        Player hand = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        hand.setPos(companion.getX(), companion.getY(), companion.getZ());
        hand.setItemInHand(InteractionHand.MAIN_HAND, hoe);
        try {
            BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0), Direction.UP, pos, false);
            hoe.useOn(new UseOnContext(hand, InteractionHand.MAIN_HAND, hit));
        } finally {
            hand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        }
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return level.getBlockState(pos).getBlock() instanceof FarmlandBlock;
    }

    // Nông dân gieo theo hai mô hình ruộng tách biệt:
    // - Ruộng thường: mỗi hàng một loại cây, luân phiên mọi loại hạt hợp lệ.
    // - Ruộng bí/dưa: chỉ trồng thân bí và/hoặc dưa; để trống ô kề thân cho quả mọc.
    // Chọn loại cây sẽ gieo ở ô này theo vùng và hạt trong túi; null nếu không có hạt phù hợp.
    private Block selectCrop(ServerLevel level, BlockPos pos, boolean logRejects) {
        SimpleContainer bag = companion.getBag();
        List<Block> allCandidates = new ArrayList<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            Block crop = cropBlockFor(stack);
            if (crop == null || !isSeedBlock(crop) || allCandidates.contains(crop)) {
                continue;
            }
            if (!forceSowAll && !com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().canPlant(level, crop, pos)) {
                continue;
            }
            if (!crop.defaultBlockState().canSurvive(level, pos)) {
                if (logRejects && sowAttempts == 1) {
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Crop candidate cannot survive at first sow position: companion={}, item={}, crop={}, pos={}, below={}",
                            companion.getUUID(), BuiltInRegistries.ITEM.getKey(stack.getItem()),
                            BuiltInRegistries.BLOCK.getKey(crop), pos.toShortString(),
                            BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.below()).getBlock()));
                }
                continue;
            }
            allCandidates.add(crop);
        }

        // Ưu tiên cây đúng mùa; giữ thứ tự túi đồ khi cùng mức ưu tiên.
        allCandidates.sort((a, b) -> Integer.compare(
                com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().plantingPriority(level, a),
                com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().plantingPriority(level, b)));

        List<Block> gourds = allCandidates.stream().filter(CompanionTillGoal::isGourd).toList();
        List<Block> regular = allCandidates.stream().filter(crop -> !isGourd(crop)).toList();
        // Lượt cuốc Đất màu mỡ không có tâm ruộng: coi như ruộng thường.
        int dx = farmCenter == null ? 0 : pos.getX() - farmCenter.getX();
        Block selected = null;

        // Ruộng trung tâm: gieo hoa màu thường theo hàng. Hai dải bên ngoài
        // dành riêng cho thân bí (trái) và thân dưa (phải); ô quả mọc không gieo.
        if (Math.abs(dx) <= RADIUS) {
            if (!regular.isEmpty()) {
                // Chốt loại cây cho từng hàng ở lần gieo đầu: thứ tự cố định theo tên, hàng nào cũng giữ một loại.
                if (rowCrops == null || rowCrops.isEmpty()) {
                    rowCrops = new ArrayList<>(regular);
                    rowCrops.sort(java.util.Comparator.comparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info("[FarmDebug] Intercrop rows: companion={}, crops={}",
                            companion.getUUID(), rowCrops.stream().map(b -> BuiltInRegistries.BLOCK.getKey(b).getPath()).toList());
                }
                int rowIndex = farmCenter == null ? pos.getZ() : pos.getZ() - farmCenter.getZ();
                Block preferred = rowCrops.get(Math.floorMod(rowIndex, rowCrops.size()));
                // Hết hạt loại của hàng này thì trồng loại khác còn hạt, không để trống.
                selected = regular.contains(preferred) ? preferred : regular.get(Math.floorMod(rowIndex, regular.size()));
            }
        } else if (dx == -7) {
            selected = gourds.stream().filter(c -> c == Blocks.PUMPKIN_STEM).findFirst().orElse(null);
        } else if (dx == 7) {
            selected = gourds.stream().filter(c -> c == Blocks.MELON_STEM).findFirst().orElse(null);
        }
        return selected;
    }

    private void sow(ServerLevel level, BlockPos pos) {
        sowAttempts++;
        SimpleContainer bag = companion.getBag();
        // Lượt cuốc Đất màu mỡ không có tâm ruộng: coi như ruộng thường.
        int dx = farmCenter == null ? 0 : pos.getX() - farmCenter.getX();
        Block selected = selectCrop(level, pos, true);
        if (selected == null) {
            sowNoCandidate++;
            return;
        }

        BlockState targetState = selected.defaultBlockState();
        if (!targetState.canSurvive(level, pos)) {
            sowNoCandidate++;
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[FarmDebug] Stem/crop rejected before placement: companion={}, block={}, pos={}, below={}, reason=CAN_NOT_SURVIVE",
                    companion.getUUID(), BuiltInRegistries.BLOCK.getKey(selected), pos.toShortString(),
                    BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos.below()).getBlock()));
            return;
        }
        final Block selectedBlock = selected;

        boolean consumed = CompanionCrafting.take(
                bag,
                stack -> cropBlockFor(stack) == selectedBlock,
                1
        );
        if (!consumed) {
            sowNoCandidate++;
            return;
        }

        boolean placedBlock = level.setBlockAndUpdate(pos, targetState);
        if (placedBlock) {
            sowSuccesses++;
            if (Math.abs(dx) <= RADIUS) sowCentral++;
            else if (dx < 0) sowPumpkin++;
            else sowMelon++;
            level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1.0F, 1.0F);
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[FarmDebug] Planted: companion={}, block={}, pos={}, remainingSeeds={}",
                    companion.getUUID(), BuiltInRegistries.BLOCK.getKey(selected), pos.toShortString(), seedInventorySummary());
        } else {
            com.tranquoc.soulfellow.Soulfellow.LOGGER.warn(
                    "[FarmDebug] Placement failed after seed consumption: companion={}, block={}, pos={}, stateNow={}",
                    companion.getUUID(), BuiltInRegistries.BLOCK.getKey(selected), pos.toShortString(),
                    BuiltInRegistries.BLOCK.getKey(level.getBlockState(pos).getBlock()));
        }
    }

    private boolean hasSeasonalGourdSeed(ServerLevel level, Block crop) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (cropBlockFor(stack) == crop && (forceSowAll || com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().canPlant(level, crop, companion.blockPosition()))) {
                return true;
            }
        }
        return false;
    }

    private boolean hasSeasonalSeed(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            Block crop = cropBlockFor(stack);
            if (crop != null && isSeedBlock(crop)
                    && com.tranquoc.soulfellow.api.SoulfellowAddons.cropSeasons().canPlant(level, crop, companion.blockPosition())) {
                return true;
            }
        }
        return false;
    }

    private String seedInventorySummary() {
        SimpleContainer bag = companion.getBag();
        java.util.Map<String, Integer> counts = new java.util.TreeMap<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && cropBlockFor(stack) != null) {
                counts.merge(BuiltInRegistries.ITEM.getKey(stack.getItem()).toString(), stack.getCount(), Integer::sum);
            }
        }
        return counts.toString();
    }

    // Hạt vanilla như cà rốt, khoai tây, bí và dưa không nhất thiết là BlockItem.
    // Ánh xạ trực tiếp item sang block cây để AI nhận diện và tiêu thụ đúng loại hạt.
    static Block cropBlockFor(ItemStack stack) {
        if (stack.isEmpty()) {
            return null;
        }
        if (stack.is(Items.WHEAT_SEEDS)) return Blocks.WHEAT;
        if (stack.is(Items.CARROT)) return Blocks.CARROTS;
        if (stack.is(Items.POTATO)) return Blocks.POTATOES;
        if (stack.is(Items.BEETROOT_SEEDS)) return Blocks.BEETROOTS;
        if (stack.is(Items.PUMPKIN_SEEDS)) return Blocks.PUMPKIN_STEM;
        if (stack.is(Items.MELON_SEEDS)) return Blocks.MELON_STEM;
        return stack.getItem() instanceof BlockItem item ? item.getBlock() : null;
    }

    // Chỉ Nông dân cuốc xong mới gieo luôn (hạt đúng mùa, cả ô Đất canh tác trống sẵn có).
    // Com khác chỉ cuốc, trừ khi chủ bảo "gieo tất cả hạt giống".
    public static boolean sowsAfterTill(boolean sowAllCommand, boolean farmer) {
        return sowAllCommand || farmer;
    }

    private static boolean isGourd(Block block) {
        return block == Blocks.PUMPKIN_STEM || block == Blocks.MELON_STEM;
    }

    static boolean isSeedBlock(Block block) {
        if (SpecialCrops.isSpecial(block)) {
            return false; // Lá lốt gieo ngoài nắng không lớn; cây bám có chỗ trồng riêng (SpecialCrops)
        }
        return block instanceof CropBlock || block instanceof StemBlock
                || BuiltInRegistries.BLOCK.getKey(block).getPath().startsWith("budding_");
    }

    // Đổ nước tại vị trí được chỉ định. Hai nguồn đầu tiên tạo trạm vô hạn
    // nằm ngoài ruộng; các nguồn tưới sau đó được nạp xô lại từ trạm này.
    private boolean pourWater(ServerLevel level, BlockPos pos) {
        if (!hasWaterBucket() && !refillBucketFromReservoir(level)) {
            return false;
        }
        // Khi đào ô nguồn đầu tiên, mở toàn bộ bể 2x2. Nếu chỉ đào hai
        // ô chéo thì hai ô còn lại vẫn là đất, nước không thể tạo nguồn vô hạn.
        if (reservoirSources.contains(pos)) {
            for (BlockPos cell : reservoirCells) {
                if (cell.equals(pos) || level.getBlockState(cell).isAir()
                        || !level.getFluidState(cell).isEmpty()) continue;
                BlockState cellState = level.getBlockState(cell);
                if (BlockBreaking.mayBreak(companion, level, cell, cellState)) {
                    BlockBreaking.clearForPlace(companion, level, cell.above());
                    BlockBreaking.breakBlock(companion, level, cell, cellState);
                }
            }
        }
        BlockState state = level.getBlockState(pos);
        if (!BlockBreaking.mayBreak(companion, level, pos, state)) {
            return false;
        }
        BlockBreaking.clearForPlace(companion, level, pos.above());
        BlockBreaking.breakBlock(companion, level, pos, state);
        level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
        waterPlaced++;
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(Items.WATER_BUCKET)) {
                bag.setItem(i, new ItemStack(Items.BUCKET));
                return true;
            }
        }
        return false;
    }

    private boolean refillBucketFromReservoir(ServerLevel level) {
        boolean stationReady = reservoirSources.size() >= 2
                && reservoirSources.stream().allMatch(pos -> isWaterSource(level, pos));
        boolean naturalSourceReady = naturalRefillSource != null && isWaterSource(level, naturalRefillSource);
        if (!stationReady && !naturalSourceReady) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(Items.BUCKET)) {
                if (stack.getCount() == 1) {
                    bag.setItem(i, new ItemStack(Items.WATER_BUCKET));
                } else {
                    stack.shrink(1);
                    CompanionCrafting.give(companion, new ItemStack(Items.WATER_BUCKET));
                }
                return true;
            }
        }
        return false;
    }

    // ---------- Cuốc ----------

    private boolean ensureHoe(ServerLevel level) {
        if (hasHoe()) {
            return true;
        }
        ItemStack made = CompanionProgression.craftHoeIfMissing(companion, level);
        if (!made.isEmpty()) {
            companion.tellOwner(Component.translatable("soulfellow.till.crafted_hoe", made.getHoverName()));
            return true;
        }
        companion.tellOwner(Component.translatable("soulfellow.till.no_hoe"));
        return false;
    }

    private boolean hasHoe() {
        return companion.getMainHandItem().is(ItemTags.HOES)
                || CompanionCrafting.findStack(companion.getBag(), s -> s.is(ItemTags.HOES)) != null;
    }

    private boolean holdHoe() {
        if (companion.getMainHandItem().is(ItemTags.HOES)) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(ItemTags.HOES)) {
                BlockBreaking.swap(companion, i);
                return true;
            }
        }
        return false;
    }

    private int waterBucketCount() {
        int count = 0;
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(Items.WATER_BUCKET)) {
                count += stack.getCount();
            }
        }
        return count;
    }

    private boolean hasWaterBucket() {
        return waterBucketCount() > 0;
    }

    // ---------- Đất ----------

    // Ô cuốc được: Đất, Khối cỏ, Lối đi đất (như Cuốc của người chơi).
    public static boolean tillable(BlockState state) {
        return state.is(Blocks.DIRT) || state.is(Blocks.GRASS_BLOCK) || state.is(Blocks.DIRT_PATH);
    }

    public static boolean isRichSoil(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("rich_soil");
    }

    private static boolean isCompost(ItemStack stack) {
        return BuiltInRegistries.ITEM.getKey(stack.getItem()).getPath().equals("organic_compost");
    }

    // Trên ô là không khí, hoặc cây cỏ phát được.
    private static boolean clearAbove(ServerLevel level, BlockPos pos) {
        BlockState above = level.getBlockState(pos.above());
        return above.isAir() || above.canBeReplaced() && above.getFluidState().isEmpty();
    }

    // Xác định tâm ruộng cho một lệnh: ruộng đã đăng ký (của mình hoặc Companion
    // cùng chủ) → ruộng cũ có nước giữa nhưng chưa vào sổ → tâm mới tại chỗ chủ đứng.
    // Trả về null khi ruộng mới sẽ chồng lên ruộng đã có (báo chủ, không làm).
    private BlockPos resolvePlot(ServerLevel level, Job job) {
        BlockPos surface = resolveFarmSurface(level, job.center());
        BlockPos anchor;
        FarmPlots.Match match = FarmPlots.find(companion, level, surface);
        if (match != null) {
            anchor = match.center();
            plotSource = match.source();
        } else {
            BlockPos legacy = findLegacyCenter(level, surface);
            if (legacy != null) {
                anchor = legacy;
                plotSource = FarmPlots.Source.LEGACY_WATER;
            } else {
                BlockPos clash = FarmPlots.overlapping(companion, level, surface);
                if (clash != null) {
                    companion.tellOwner(Component.translatable("soulfellow.till.too_close"));
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Farm plot rejected: companion={}, requested={}, surface={}, overlapsPlot={}",
                            companion.getUUID(), job.center().toShortString(), surface.toShortString(), clash.toShortString());
                    return null;
                }
                anchor = surface;
                plotSource = FarmPlots.Source.NEW;
            }
        }
        com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                "[FarmDebug] Farm plot resolved: companion={}, requested={}, surface={}, center={}, source={}",
                companion.getUUID(), job.center().toShortString(), surface.toShortString(), anchor.toShortString(), plotSource);
        if (plotSource != FarmPlots.Source.NEW && !anchor.equals(surface)) {
            companion.tellOwner(Component.translatable("soulfellow.till.reuse_field"));
        }
        return anchor;
    }

    // Ruộng làm từ trước khi có sổ ruộng: nguồn nước (không phải trạm 2x2) có
    // ít nhất 9 ô Đất canh tác quanh nó trong 9x9 thì coi nước đó là tâm ruộng.
    private static BlockPos findLegacyCenter(ServerLevel level, BlockPos surface) {
        BlockPos water = findWaterCenter(level, surface);
        if (water == null || isReservoirCell(level, water)) {
            return null;
        }
        int farmland = 0;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                if (level.getBlockState(water.offset(dx, 0, dz)).getBlock() instanceof FarmlandBlock) {
                    farmland++;
                }
            }
        }
        return farmland >= 9 ? water.immutable() : null;
    }

    // Ô nước thuộc một bể 2x2 toàn nguồn (trạm nước vô hạn).
    public static boolean isReservoirCell(ServerLevel level, BlockPos pos) {
        for (int ox = -1; ox <= 0; ox++) {
            for (int oz = -1; oz <= 0; oz++) {
                BlockPos corner = pos.offset(ox, 0, oz);
                if (isWaterSource(level, corner) && isWaterSource(level, corner.offset(1, 0, 0))
                        && isWaterSource(level, corner.offset(0, 0, 1)) && isWaterSource(level, corner.offset(1, 0, 1))) {
                    return true;
                }
            }
        }
        return false;
    }

    // Ô cho quả bí/dưa mọc: Đất/Cỏ/Đất canh tác với khoảng trống phía trên.
    private static boolean canGrowFruit(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return (tillable(state) || state.getBlock() instanceof FarmlandBlock) && level.getBlockState(pos.above()).isAir();
    }

    // Số ô trên hàng thân (dx = ±7) còn trồng được thân mới: chưa có thân bí / dưa, đất cuốc được hoặc Đất canh tác trống.
    private static int stemRowNeed(ServerLevel level, BlockPos center, int dx) {
        int need = 0;
        for (int dz = -RADIUS; dz <= RADIUS; dz++) {
            BlockPos soil = center.offset(dx, 0, dz);
            BlockState above = level.getBlockState(soil.above());
            if (above.getBlock() instanceof StemBlock || above.is(Blocks.ATTACHED_PUMPKIN_STEM) || above.is(Blocks.ATTACHED_MELON_STEM)) {
                continue;
            }
            BlockState state = level.getBlockState(soil);
            if ((tillable(state) || state.getBlock() instanceof FarmlandBlock) && clearAbove(level, soil)) {
                need++;
            }
        }
        return need;
    }

    // Đếm số ô trong một vùng: zoneDx = 0 là ruộng giữa (|dx| <= 4), ±7 là hàng thân bí/dưa.
    private static int countZone(java.util.Collection<BlockPos> positions, BlockPos center, int zoneDx) {
        int count = 0;
        for (BlockPos pos : positions) {
            int dx = pos.getX() - center.getX();
            if (zoneDx == 0 ? Math.abs(dx) <= RADIUS : dx == zoneDx) {
                count++;
            }
        }
        return count;
    }

    // Lệnh chat có thể lấy blockPosition().below() ở hai tầng Y khác nhau
    // (đứng trên farmland, nhảy, mép block...). Ưu tiên mặt đất/farmland
    // hiện hữu trong cùng cột để lệnh gieo tìm lại đúng ruộng đã làm.
    private static BlockPos resolveFarmSurface(ServerLevel level, BlockPos requested) {
        BlockPos bestFarmland = null;
        BlockPos bestTillable = null;
        int bestFarmlandDelta = Integer.MAX_VALUE;
        int bestTillableDelta = Integer.MAX_VALUE;
        for (int dy = -2; dy <= 2; dy++) {
            BlockPos candidate = requested.offset(0, dy, 0);
            BlockState state = level.getBlockState(candidate);
            int delta = Math.abs(dy);
            if (state.getBlock() instanceof FarmlandBlock && clearAbove(level, candidate) && delta < bestFarmlandDelta) {
                bestFarmland = candidate.immutable();
                bestFarmlandDelta = delta;
            } else if ((tillable(state) || isRichSoil(state) || isWaterSource(level, candidate))
                    && clearAbove(level, candidate) && delta < bestTillableDelta) {
                bestTillable = candidate.immutable();
                bestTillableDelta = delta;
            }
        }
        return bestFarmland != null ? bestFarmland : bestTillable != null ? bestTillable : requested.immutable();
    }

    // Tự phát hiện nguồn nước do chủ vừa đặt gần Companion để bắt đầu làm ruộng.
    private BlockPos findAutoFarmWater(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || companion.distanceToSqr(owner) > 16.0D * 16.0D) {
            return null;
        }
        BlockPos anchor = owner.blockPosition().below();
        BlockPos center = findWaterCenter(level, anchor);
        if (center == null || isReservoirCell(level, center)) {
            return null; // trạm nước vô hạn chỉ để nạp xô, không phải tâm ruộng
        }
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                BlockPos soil = center.offset(dx, 0, dz);
                if (tillable(level.getBlockState(soil)) && clearAbove(level, soil)) {
                    return center;
                }
            }
        }
        return null;
    }

    // Ô này sẽ được tưới sau khi nguồn nước dự kiến được đặt.
    private static boolean nearPlannedWater(BlockPos pos, List<BlockPos> plannedSources) {
        for (BlockPos source : plannedSources) {
            if (Math.abs(pos.getX() - source.getX()) <= RADIUS
                    && Math.abs(pos.getZ() - source.getZ()) <= RADIUS
                    && pos.getY() >= source.getY() - 1
                    && pos.getY() <= source.getY()) {
                return true;
            }
        }
        return false;
    }

    private static boolean isWaterSource(ServerLevel level, BlockPos pos) {
        return level.getFluidState(pos).is(FluidTags.WATER) && level.getFluidState(pos).isSource();
    }

    // Chọn trạm 2x2 nằm ngoài footprint ruộng; không dùng vị trí này làm tâm ruộng.
    private static BlockPos findReservoirCenter(ServerLevel level, BlockPos farmCenter) {
        for (int distance = 12; distance <= 20; distance++) {
            for (Direction direction : List.of(Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST)) {
                BlockPos candidate = farmCenter.relative(direction, distance);
                BlockPos east = candidate.offset(1, 0, 0);
                BlockPos south = candidate.offset(0, 0, 1);
                BlockPos diagonal = candidate.offset(1, 0, 1);
                if (List.of(candidate, east, south, diagonal).stream().allMatch(p ->
                        tillable(level.getBlockState(p)) && clearAbove(level, p))
                        && candidate.distManhattan(farmCenter) > 10 && diagonal.distManhattan(farmCenter) > 10) {
                    return candidate.immutable();
                }
            }
        }
        return null;
    }

    // Tái sử dụng trạm 2x2 từ lần làm ruộng trước; state của Goal không tồn tại
    // qua các lệnh chat nên phải nhận diện lại bằng cặp nguồn chéo nhau.
    private static BlockPos findExistingReservoir(ServerLevel level, BlockPos farmCenter) {
        for (int distance = 12; distance <= 20; distance++) {
            for (Direction direction : List.of(Direction.SOUTH, Direction.NORTH, Direction.EAST, Direction.WEST)) {
                BlockPos candidate = farmCenter.relative(direction, distance);
                BlockPos diagonal = candidate.offset(1, 0, 1);
                if (isWaterSource(level, candidate) && isWaterSource(level, diagonal)) {
                    return candidate.immutable();
                }
            }
        }
        return null;
    }

    // Tìm nguồn nước tự nhiên để nạp xô, không lấy chính ô tưới giữa ruộng làm trạm.
    private static BlockPos findNaturalRefillSource(ServerLevel level, BlockPos requestedCenter) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos candidate = requestedCenter.offset(dx, dy, dz);
                    if (candidate.equals(requestedCenter)) continue;
                    if (isWaterSource(level, candidate)) {
                        double distance = candidate.distSqr(requestedCenter);
                        if (distance < bestDistance) {
                            best = candidate.immutable();
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        return best;
    }

    // Tìm nguồn nước gần tâm khu vực được chỉ định; ô nước tìm được là tâm 9x9.
    // Ưu tiên nguồn nước gần vị trí yêu cầu nhất, chỉ xét khu vực 9x9 và cao hơn tối đa 1 block.
    private static BlockPos findWaterCenter(ServerLevel level, BlockPos requestedCenter) {
        BlockPos best = null;
        double bestDistance = Double.MAX_VALUE;
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                for (int dy = 0; dy <= 1; dy++) {
                    BlockPos candidate = requestedCenter.offset(dx, dy, dz);
                    if (level.getFluidState(candidate).is(FluidTags.WATER)
                            && level.getFluidState(candidate).isSource()) {
                        double distance = candidate.distSqr(requestedCenter);
                        if (distance < bestDistance) {
                            best = candidate.immutable();
                            bestDistance = distance;
                        }
                    }
                }
            }
        }
        return best;
    }

    // Như Đất canh tác của game: có nước trong 4 ô ngang, cùng độ cao hoặc cao hơn 1.
    public static boolean nearWater(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-RADIUS, 0, -RADIUS), pos.offset(RADIUS, 1, RADIUS))) {
            if (level.getFluidState(p).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    // Có nước trong 1 khối quanh (kể cả ô giữa sắp đổ nước): Phân ủ ủ nhanh gấp đôi, như Farmer's Delight tính.
    private static boolean wetFor(ServerLevel level, BlockPos pos, BlockPos water) {
        if (water != null && Math.abs(pos.getX() - water.getX()) <= 1 && Math.abs(pos.getZ() - water.getZ()) <= 1
                && Math.abs(pos.getY() - water.getY()) <= 1) {
            return true;
        }
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-1, -1, -1), pos.offset(1, 1, 1))) {
            if (level.getFluidState(p).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    // Ô Phân ủ đã thành Đất màu mỡ (còn trống bên trên) gần com; ô không còn Phân ủ / Đất màu mỡ thì quên.
    private List<BlockPos> readyRichSoil(ServerLevel level) {
        List<BlockPos> ready = new ArrayList<>();
        Iterator<BlockPos> it = companion.getCompostField().iterator();
        while (it.hasNext()) {
            BlockPos pos = it.next();
            if (!level.isLoaded(pos)) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (isRichSoil(state)) {
                if (companion.distanceToSqr(Vec3.atCenterOf(pos)) <= COMPOST_RANGE * COMPOST_RANGE && clearAbove(level, pos)) {
                    ready.add(pos);
                }
            } else if (!BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().equals("organic_compost")) {
                it.remove();
            }
        }
        return ready;
    }

    // ---------- Phân ủ hữu cơ ----------

    // Hai công thức của Farmer's Delight (không phân biệt thứ tự, ở Bàn chế tạo).
    private static final String[][] COMPOST_RECIPES = {
            {"minecraft:dirt", "farmersdelight:straw", "farmersdelight:straw", "minecraft:bone_meal", "minecraft:bone_meal",
                    "farmersdelight:tree_bark", "farmersdelight:tree_bark", "farmersdelight:tree_bark", "farmersdelight:tree_bark"},
            {"minecraft:dirt", "minecraft:rotten_flesh", "minecraft:rotten_flesh", "farmersdelight:straw", "farmersdelight:straw",
                    "minecraft:bone_meal", "minecraft:bone_meal", "minecraft:bone_meal", "minecraft:bone_meal"}};

    // Chế tối đa `max` khối (cộng số đã có trong túi); trả về số khối đang có.
    private int craftCompost(ServerLevel level, int max) {
        SimpleContainer bag = companion.getBag();
        int have = CompanionCrafting.count(bag, CompanionTillGoal::isCompost);
        boolean tableChecked = false;
        while (have < max) {
            List<ItemStack> grid = null;
            for (String[] recipe : COMPOST_RECIPES) {
                grid = pick(bag, recipe);
                if (grid != null) {
                    break;
                }
            }
            if (grid == null) {
                break;
            }
            if (!tableChecked) {
                tableChecked = true;
                if (!CompanionCrafting.ensureTable(companion, level)) {
                    break;
                }
            }
            ItemStack result = CompanionCrafting.result(level, 3, 3, grid);
            if (!isCompost(result)) {
                break;
            }
            for (ItemStack used : grid) {
                CompanionCrafting.take(bag, s -> ItemStack.isSameItem(s, used), 1);
            }
            CompanionCrafting.give(companion, result);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            have += result.getCount();
        }
        return Math.min(have, max);
    }

    private static List<ItemStack> pick(SimpleContainer bag, String[] ids) {
        java.util.Map<String, Integer> need = new java.util.HashMap<>();
        for (String id : ids) {
            need.merge(id, 1, Integer::sum);
        }
        for (var e : need.entrySet()) {
            if (CompanionCrafting.count(bag, s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(e.getKey())) < e.getValue()) {
                return null;
            }
        }
        List<ItemStack> grid = new ArrayList<>();
        for (String id : ids) {
            ItemStack stack = CompanionCrafting.findStack(bag, s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString().equals(id));
            if (stack == null) {
                return null;
            }
            grid.add(stack.copyWithCount(1));
        }
        return grid;
    }
}
