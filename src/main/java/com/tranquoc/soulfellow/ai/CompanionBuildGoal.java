package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.HashSet;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 2: xây theo Bản vẽ, như người chơi xây từng lớp từ dưới lên.
// - Mỗi lớp: dọn trước (ô bản vẽ để trống, ô sắp đặt khối mà đang có khối khác), rồi đặt khối (khối đặc trước, khối
//   bám như Đuốc, Cửa, Thang sau). Dọn được: đất, đá tự nhiên, cát, sỏi, tuyết, lá, cây cỏ, gỗ của cây tự nhiên
//   (theo mob_griefing và khoanh đất). Khối chủ đặt (mọi khối khác) thì không phá: báo chủ, xây chỗ khác trước.
// - Vật liệu: trong túi; thiếu thì tự chế từ đồ trong túi (Ván từ Khúc gỗ, Cầu thang, Phiến, Cửa, Hàng rào...),
//   rồi về rương ở nhà lấy, rồi (đang bật làm việc) tự đi chặt cây / đào đá cho đồ gỗ, đồ đá; còn lại thì xin chủ.
// - Ô quá cao với không tới (bản vẽ cao hơn tầm với) thì để dành, xong hết thì báo chủ làm giúp.
// - Chủ phải ở trong 64 khối (vùng đất còn được tải); lệnh "ở yên", đánh nhau, gục thì tạm dừng; "thôi xây" thì bỏ.
public class CompanionBuildGoal extends Goal {
    private static final double OWNER_RANGE = 64.0;
    private static final int CHECK_INTERVAL = 20;
    private static final int PLACE_DELAY = 4;          // đặt khối nhanh như người chơi (5 khối / giây)
    private static final int TASK_TIMEOUT = 120;       // không tới được ô này thì để dành
    private static final int UNREACHABLE_ROUNDS = 3;   // ô với không tới: thử lại chừng này vòng rồi mới báo chủ
    private static final int ASK_INTERVAL = 2400;      // xin đồ / báo vướng: 2 phút một lần
    private static final int CRAFT_INTERVAL = 100;
    private static final int GATHER_WAIT = 6000;       // đi chặt cây / đào đá tối đa 5 phút rồi xét lại

    private record Task(BlockPos pos, BlockState state, boolean clear) {}

    private final SoulfellowEntity companion;
    private int checkTimer;
    private @Nullable String loadedId;
    private @Nullable BlockPos loadedAnchor;
    private List<Task> tasks = List.of();
    private final Set<Integer> deferred = new HashSet<>();
    private final Set<Integer> unreachable = new HashSet<>();
    private final Map<BlockPos, Long> blockedAsked = new HashMap<>();
    private int current = -1;
    private boolean outOfWork;      // hết việc làm được lúc này (xong, hoặc toàn việc để dành)
    private int unreachableRounds;
    private long sandFailedUntil;
    private final Set<BlockPos> badChests = new HashSet<>(); // rương không có đường tới
    private int placeCooldown;
    private final Map<Item, Long> craftFailed = new HashMap<>();
    private int taskTicks;
    private float breakProgress;
    private @Nullable BlockPos fetchChest;
    private int fetchTicks;
    private long lastNeedAsk = -100000L;
    private long gatherUntil;
    private boolean announced;
    private boolean gathering;     // vừa nhờ đi chặt cây / đào đá: dừng ngay, không lặp lại câu báo

    public CompanionBuildGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    // ---------- Khi nào xây ----------

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!basicOk() || !(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        if (level.getGameTime() < gatherUntil && !CompanionProgression.buildGatherDone(companion)) {
            return false; // đang đi kiếm gỗ / đá cho việc xây (CompanionWorkGoal lo)
        }
        companion.setBuildGatherNeed(0, 0);
        companion.setBuildSmelt(Set.of());
        companion.setBuildSandNeed(0);
        gathering = false;
        if (!load(level)) {
            return false;
        }
        return nextTask(level) >= 0 || fetchChest != null;
    }

    private boolean basicOk() {
        Player owner = companion.getOwnerPlayer();
        return companion.getBuildId() != null && companion.getBuildAnchor() != null && owner != null
                && owner.level() == companion.level() && !owner.isSpectator()
                && companion.distanceToSqr(owner) <= OWNER_RANGE * OWNER_RANGE
                && companion.getCommand() == Command.FOLLOW && companion.getTarget() == null
                && !companion.isDowned() && !companion.isPassenger() && !companion.isWorkPaused()
                && !companion.isEating() && !companion.isResting();
    }

    @Override
    public boolean canContinueToUse() {
        // Giữa hai khối không dừng việc (trước đây dừng rồi chờ xét lại 2 giây mỗi khối nên xây rất chậm).
        return !gathering && !outOfWork && basicOk();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        outOfWork = false;
        taskTicks = 0;
        breakProgress = 0.0F;
        if (!announced) {
            announced = true;
            companion.tellOwner(Component.translatable("soulfellow.build.start", Blueprints.displayName(companion.getBuildId())));
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        if (current >= 0 && companion.level() instanceof ServerLevel level) {
            BlockBreaking.clearCrack(companion, level, tasks.get(current).pos());
        }
        current = -1;
        fetchChest = null;
    }

    // ---------- Danh sách việc ----------

    private boolean load(ServerLevel level) {
        String id = companion.getBuildId();
        BlockPos anchor = companion.getBuildAnchor();
        if (id.equals(loadedId) && anchor.equals(loadedAnchor)) {
            return !tasks.isEmpty();
        }
        Blueprint bp = Blueprints.get(id);
        if (bp == null) {
            companion.clearBuild();
            return false;
        }
        Rotation rot = companion.getBuildRotation();
        // Từng lớp từ dưới lên: dọn ô trống của lớp, rồi đặt khối của lớp (thứ tự trong bản vẽ: đặc trước, bám sau).
        java.util.TreeMap<Integer, List<Task>> layers = new java.util.TreeMap<>();
        for (BlockPos local : bp.empty()) {
            layers.computeIfAbsent(local.getY(), y -> new ArrayList<>())
                    .add(new Task(bp.worldPos(anchor, rot, local), Blocks.AIR.defaultBlockState(), true));
        }
        for (Blueprint.Entry e : bp.blocks()) {
            layers.computeIfAbsent(e.pos().getY(), y -> new ArrayList<>())
                    .add(new Task(bp.worldPos(anchor, rot, e.pos()), bp.worldState(rot, e.state()), false));
        }
        List<Task> list = new ArrayList<>();
        for (List<Task> layer : layers.values()) {
            list.addAll(layer);
        }
        tasks = list;
        loadedId = id;
        loadedAnchor = anchor;
        deferred.clear();
        unreachable.clear();
        blockedAsked.clear();
        unreachableRounds = 0;
        badChests.clear();
        announced = companion.getBuildProgress() > 0;
        return !tasks.isEmpty();
    }

    private boolean done(ServerLevel level, Task t) {
        BlockState here = level.getBlockState(t.pos());
        if (t.clear()) {
            return here.isAir() || !level.getFluidState(t.pos()).isEmpty() || (here.canBeReplaced() && !BlockBreaking.isPlant(level, t.pos(), here));
        }
        if (here.is(t.state().getBlock())) {
            return true;
        }
        Item wantItem = t.state().getBlock().asItem();
        if (woodGroup(wantItem) != null && matches(wantItem, new ItemStack(here.getBlock().asItem()))) {
            return true; // đã xây bằng gỗ loại khác
        }
        if (t.state().hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && t.state().getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.UPPER) {
            return true; // nửa trên (Cửa, Hoa cao...) đặt cùng nửa dưới
        }
        if (t.state().getBlock() instanceof BedBlock && t.state().getValue(BedBlock.PART) == BedPart.HEAD) {
            return true; // đầu giường đặt cùng chân giường
        }
        return t.state().getBlock().asItem() == Items.AIR; // Nước, Lửa...: không đặt
    }

    // Việc kế: việc đầu tiên chưa xong, chưa để dành. Hết việc thường thì xét lại việc để dành.
    private int nextTask(ServerLevel level) {
        int progress = Math.max(0, companion.getBuildProgress());
        while (progress < tasks.size() && done(level, tasks.get(progress))) {
            progress++;
        }
        companion.setBuildProgress(progress);
        // Việc kế: trong cùng lớp và cùng loại (dọn / khối đặc / khối bám) với việc đầu tiên còn lại, chọn ô gần
        // mình nhất, để đi vòng lần lượt chứ không chạy qua chạy lại hai bên công trình.
        int first = -1;
        for (int i = progress; i < tasks.size(); i++) {
            if (!deferred.contains(i) && !done(level, tasks.get(i))) {
                first = i;
                break;
            }
        }
        if (first >= 0) {
            Task f = tasks.get(first);
            int y = f.pos().getY();
            int kind = kind(f);
            int best = first;
            double bestDist = companion.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(f.pos()));
            for (int i = first + 1; i < tasks.size(); i++) {
                Task t = tasks.get(i);
                if (t.pos().getY() != y || kind(t) != kind) {
                    if (t.pos().getY() != y) {
                        break;
                    }
                    continue;
                }
                if (deferred.contains(i) || done(level, t)) {
                    continue;
                }
                double d = companion.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(t.pos()));
                if (d < bestDist) {
                    bestDist = d;
                    best = i;
                }
            }
            debug = "y" + y + " " + (tasks.size() - progress) + " left";
            return best;
        }
        if (progress >= tasks.size()) {
            finish(level);
            return -1;
        }
        // Còn lại toàn việc để dành: vướng khối chủ đặt, thiếu đồ, hoặc với không tới.
        if (!unreachable.isEmpty() && deferred.size() == unreachable.size() && ++unreachableRounds < UNREACHABLE_ROUNDS) {
            deferred.clear(); // xây thêm được chỗ khác rồi, có khi giờ đã tới được: thử lại
            unreachable.clear();
            return -1;
        }
        if (!unreachable.isEmpty() && deferred.size() == unreachable.size()) {
            int left = 0;
            for (int i : unreachable) {
                if (!done(level, tasks.get(i))) {
                    left++;
                }
            }
            if (left == 0) {
                finish(level);
                return -1;
            }
            companion.tellOwner(Component.translatable("soulfellow.build.unreachable",
                    Blueprints.displayName(companion.getBuildId()), left));
            companion.clearBuild();
            loadedId = null;
            return -1;
        }
        deferred.retainAll(unreachable);
        return -1; // lần xét sau làm lại các việc để dành
    }

    private static int kind(Task t) {
        if (t.clear()) {
            return 0;
        }
        return t.state().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO) ? 1 : 2;
    }

    private String debug = "";

    public String debugReason() {
        return companion.getBuildId() == null ? "" : debug;
    }

    private void finish(ServerLevel level) {
        companion.tellOwner(Component.translatable("soulfellow.build.done", Blueprints.displayName(companion.getBuildId())));
        companion.gainTeamwork(2.0F);
        companion.clearBuild();
        loadedId = null;
        tasks = List.of();
    }

    // ---------- Chạy ----------

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || gathering) {
            return;
        }
        if (fetchChest != null) {
            tickFetch(level);
            return;
        }
        if (current < 0 || done(level, tasks.get(current))) {
            if (current >= 0) {
                BlockBreaking.clearCrack(companion, level, tasks.get(current).pos());
            }
            current = nextTask(level);
            taskTicks = 0;
            breakProgress = 0.0F;
            if (current < 0) {
                outOfWork = true;
                return;
            }
        }
        taskTicks++;
        Task t = tasks.get(current);
        BlockState here = level.getBlockState(t.pos());
        boolean needsClear = !here.isAir() && level.getFluidState(t.pos()).isEmpty()
                && !(here.canBeReplaced() && !BlockBreaking.isPlant(level, t.pos(), here));
        if (needsClear) {
            if (!natural(level, t.pos(), here) || !BlockBreaking.mayBreak(companion, level, t.pos(), here)) {
                askBlocked(level, t.pos(), here);
                defer(false);
                return;
            }
            if (!approach(level, t.pos(), true)) {
                return;
            }
            debug = "break " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(here.getBlock()).getPath();
            breakProgress = BlockBreaking.hit(companion, level, t.pos(), here, breakProgress, taskTicks);
            if (breakProgress >= 1.0F) {
                BlockBreaking.breakBlock(companion, level, t.pos(), here);
                breakProgress = 0.0F;
            }
            return;
        }
        if (t.clear()) {
            return; // dọn xong: lần tick sau sang việc kế
        }
        Item item = t.state().getBlock().asItem();
        int slot = findSlot(item);
        if (slot < 0) {
            if (!obtain(level, item)) {
                defer(false);
            }
            return;
        }
        if (!approach(level, t.pos(), false)) {
            return;
        }
        if (placeCooldown > 0) {
            placeCooldown--;
            return;
        }
        place(level, t, slot);
        if (current < 0) {
            placeCooldown = PLACE_DELAY;
            debug = "place, " + (tasks.size() - companion.getBuildProgress()) + " left";
        }
    }

    // Đi tới chỗ với được ô (đập thì phải nhìn thấy). Không tới được sau một lúc thì để dành.
    private boolean approach(ServerLevel level, BlockPos pos, boolean hit) {
        boolean reach = hit ? BlockBreaking.canHit(companion, level, pos) : BlockBreaking.canReachToPlace(companion, pos);
        if (reach) {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
            return true;
        }
        if (taskTicks > TASK_TIMEOUT) {
            defer(true);
            return false;
        }
        debug = "walk " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        if (taskTicks % 20 == 1 || companion.getNavigation().isDone()) {
            Path path = companion.getNavigation().createPath(pos, 2);
            if (path == null || (!path.canReach() && taskTicks > 20 && companion.getNavigation().isDone())) {
                defer(true); // không có đường tới: làm ô khác trước, khỏi đứng chờ
                return false;
            }
            companion.getNavigation().moveTo(path, 1.0);
        }
        return false;
    }

    private void defer(boolean cantReach) {
        debug = cantReach ? "unreachable" : "deferred";
        if (current >= 0) {
            if (companion.level() instanceof ServerLevel level) {
                BlockBreaking.clearCrack(companion, level, tasks.get(current).pos());
            }
            deferred.add(current);
            if (cantReach) {
                unreachable.add(current);
            }
        }
        current = -1;
        taskTicks = 0;
        breakProgress = 0.0F;
    }

    private void place(ServerLevel level, Task t, int slot) {
        BlockState state = t.state();
        Item have = companion.getBag().getItem(slot).getItem();
        if (have != state.getBlock().asItem()
                && have instanceof net.minecraft.world.item.BlockItem blockItem) {
            state = blockItem.getBlock().withPropertiesOf(state); // gỗ loại khác, giữ hướng, nửa, kiểu...
        }
        BlockPos pos = t.pos();
        // Nối với khối xung quanh như người chơi đặt (Tấm kính, Hàng rào, Tường, Cầu thang góc...): bản vẽ lưu
        // kiểu nối lúc chụp, xây theo thứ tự khác thì phải tính lại, không thì Tấm kính đứng trơ một cột.
        state = net.minecraft.world.level.block.Block.updateFromNeighbourShapes(state, level, pos);
        boolean full = state.isCollisionShapeFullBlock(level, pos);
        if (!BlockBreaking.mayPlace(companion, level, pos, state, full)) {
            if (companion.getBoundingBox().intersects(new net.minecraft.world.phys.AABB(pos))) {
                // đang đứng ngay chỗ đặt: bước ra rồi đặt
                BlockPos away = pos.relative(Direction.from2DDataValue(companion.getRandom().nextInt(4)), 2);
                companion.getNavigation().moveTo(away.getX() + 0.5, away.getY(), away.getZ() + 0.5, 1.0);
                return;
            }
            debug = "can't place here";
            if (taskTicks > 20) {
                defer(false); // có người / vật đứng chắn, chưa có chỗ bám (vd. Đuốc chưa có tường): làm sau
            }
            return;
        }
        ItemStack stack = companion.getBag().getItem(slot);
        stack.shrink(1);
        // Khối hai nửa: đặt nửa kia cùng lúc (như người chơi đặt Cửa, Giường).
        if (state.hasProperty(BlockStateProperties.DOUBLE_BLOCK_HALF)
                && state.getValue(BlockStateProperties.DOUBLE_BLOCK_HALF) == DoubleBlockHalf.LOWER) {
            BlockPos up = pos.above();
            if (BlockBreaking.freeToPlace(level, up)) {
                BlockBreaking.place(companion, level, pos, state);
                level.setBlock(up, state.setValue(BlockStateProperties.DOUBLE_BLOCK_HALF, DoubleBlockHalf.UPPER), 3);
            } else {
                stack.grow(1);
                defer(false);
                return;
            }
        } else if (state.getBlock() instanceof BedBlock && state.getValue(BedBlock.PART) == BedPart.FOOT) {
            BlockPos head = pos.relative(state.getValue(BedBlock.FACING));
            if (BlockBreaking.freeToPlace(level, head)) {
                level.setBlock(head, state.setValue(BedBlock.PART, BedPart.HEAD), 18);
                BlockBreaking.place(companion, level, pos, state);
            } else {
                stack.grow(1);
                defer(false);
                return;
            }
        } else {
            BlockBreaking.place(companion, level, pos, state);
        }
        current = -1;
    }

    // ---------- Khối được dọn ----------

    // Khối tự nhiên: dọn được. Còn lại coi là khối chủ (hay ai đó) đặt: không phá.
    private static boolean natural(ServerLevel level, BlockPos pos, BlockState s) {
        if (BlockBreaking.isPlant(level, pos, s) || s.is(BlockTags.DIRT) || s.is(BlockTags.SAND) || s.is(BlockTags.LEAVES)
                || s.is(BlockTags.SAPLINGS) || s.is(Blocks.SNOW) || s.is(Blocks.GRAVEL)
                || s.is(Blocks.CLAY) || s.is(Blocks.ICE) || s.is(Blocks.MUD) || s.is(Blocks.SNOW_BLOCK)
                || s.is(BlockTags.BASE_STONE_OVERWORLD) || s.is(BlockTags.BASE_STONE_NETHER) || s.is(Blocks.END_STONE)
                || s.is(Blocks.SUGAR_CANE) || s.is(Blocks.CACTUS) || s.is(Blocks.BAMBOO)
                || s.is(Blocks.PUMPKIN) || s.is(Blocks.MELON) || s.is(Blocks.SWEET_BERRY_BUSH) || s.is(Blocks.VINE)) {
            return true;
        }
        if (s.is(BlockTags.LOGS)) {
            // Gỗ của cây tự nhiên: có Lá gần đó.
            for (BlockPos p : BlockPos.betweenClosed(pos.offset(-2, -1, -2), pos.offset(2, 3, 2))) {
                if (level.getBlockState(p).is(BlockTags.LEAVES)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void askBlocked(ServerLevel level, BlockPos pos, BlockState state) {
        long now = level.getGameTime();
        if (now - blockedAsked.getOrDefault(pos, -100000L) < ASK_INTERVAL) {
            return;
        }
        blockedAsked.put(pos.immutable(), now);
        companion.tellOwner(Component.translatable("soulfellow.build.blocked", Blueprints.displayName(companion.getBuildId()),
                state.getBlock().getName(), pos.getX(), pos.getY(), pos.getZ()));
    }

    // ---------- Vật liệu ----------

    // Đồ gỗ thay được cho nhau (gỗ Sồi, Vân sam, Bạch dương...): bản vẽ ghi Hàng rào gỗ Sồi mà túi có Hàng rào
    // gỗ Vân sam thì dùng luôn, như người chơi xây bằng gỗ có sẵn.
    private static final List<net.minecraft.tags.TagKey<Item>> WOOD_GROUPS = List.of(ItemTags.PLANKS, ItemTags.LOGS,
            ItemTags.WOODEN_STAIRS, ItemTags.WOODEN_SLABS, ItemTags.WOODEN_FENCES, ItemTags.FENCE_GATES,
            ItemTags.WOODEN_DOORS, ItemTags.WOODEN_TRAPDOORS, ItemTags.WOODEN_BUTTONS, ItemTags.WOODEN_PRESSURE_PLATES);

    private static net.minecraft.tags.@Nullable TagKey<Item> woodGroup(Item item) {
        ItemStack probe = new ItemStack(item);
        for (net.minecraft.tags.TagKey<Item> tag : WOOD_GROUPS) {
            if (probe.is(tag)) {
                return tag;
            }
        }
        return null;
    }

    public static boolean matches(Item wanted, ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(wanted)) {
            return true;
        }
        net.minecraft.tags.TagKey<Item> group = woodGroup(wanted);
        return group != null && stack.is(group);
    }

    private int countMatching(Item wanted) {
        return CompanionCrafting.count(companion.getBag(), s -> matches(wanted, s));
    }

    private int findSlot(Item item) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(item)) {
                return i; // đúng món trước
            }
        }
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (matches(item, bag.getItem(i))) {
                return i; // gỗ loại khác
            }
        }
        return -1;
    }

    // Số khối mỗi loại còn phải đặt (trừ việc đã xong).
    private Map<Item, Integer> remaining(ServerLevel level) {
        Map<Item, Integer> need = new LinkedHashMap<>();
        for (Task t : tasks) {
            if (t.clear() || done(level, t)) {
                continue;
            }
            Item item = t.state().getBlock().asItem();
            if (item != Items.AIR) {
                need.merge(item, 1, Integer::sum);
            }
        }
        return need;
    }

    public static boolean wantsForBuild(SoulfellowEntity companion, ItemStack stack) {
        if (companion.getBuildId() == null) {
            return false;
        }
        Blueprint bp = Blueprints.get(companion.getBuildId());
        if (bp == null) {
            return false;
        }
        for (Item item : itemsOf(bp)) {
            if (matches(item, stack)) {
                return true;
            }
        }
        return false;
    }

    private static @Nullable Blueprint cachedBp;
    private static Set<Item> cachedItems = Set.of();

    // Các món một bản vẽ dùng (nhớ bản gần nhất, vì hỏi rất nhiều lần khi nhặt đồ).
    private static synchronized Set<Item> itemsOf(Blueprint bp) {
        if (bp != cachedBp) {
            Set<Item> items = new HashSet<>();
            for (Blueprint.Entry e : bp.blocks()) {
                items.add(e.state().getBlock().asItem());
            }
            items.remove(Items.AIR);
            cachedItems = items;
            cachedBp = bp;
        }
        return cachedItems;
    }

    // Thiếu món này: tự chế → rương ở nhà → đi chặt cây / đào đá → xin chủ. Trả false nếu phải để dành việc này.
    private boolean obtain(ServerLevel level, Item item) {
        long now = level.getGameTime();
        Map<Item, Integer> need = remaining(level);
        int want = need.getOrDefault(item, 1);
        // Tự chế: chế được thì làm ngay; món nào vừa chế không ra thì 5 giây sau mới thử lại.
        if (now - craftFailed.getOrDefault(item, -100000L) >= CRAFT_INTERVAL) {
            if (CompanionProgression.craftForBuild(companion, level, s -> matches(item, s), want)) {
                return true;
            }
            craftFailed.put(item, now);
        }
        BlockPos chest = chestWith(level, need);
        if (chest != null) {
            fetchChest = chest;
            fetchTicks = 0;
            return true;
        }
        if (companion.getWorkMode() == SoulfellowEntity.WorkMode.WORK) {
            int planks = 0;
            int stone = 0;
            for (Map.Entry<Item, Integer> e : need.entrySet()) {
                int have = countMatching(e.getKey());
                int missing = Math.max(0, e.getValue() - have);
                if (missing == 0) {
                    continue;
                }
                ItemStack probe = new ItemStack(e.getKey());
                if (woodItem(probe)) {
                    // quy ra Ván: Khúc gỗ 4, Ván 1, đồ làm từ Ván chừng 2
                    planks += missing * (probe.is(ItemTags.LOGS) ? 4 : probe.is(ItemTags.PLANKS) ? 1 : 2);
                } else if (probe.is(Items.COBBLESTONE) || probe.is(ItemTags.STONE_TOOL_MATERIALS) || stoneItem(probe)) {
                    stone += missing;
                }
            }
            ItemStack probe = new ItemStack(item);
            boolean woodShort = woodItem(probe) && planks > 0
                    && CompanionProgression.woodAvailable(companion) < planks; // có đủ gỗ mà chế không ra thì đi chặt cũng vô ích
            boolean stoneShort = stoneItem(probe) && stone > 0
                    && CompanionCrafting.count(companion.getBag(), CompanionProgression.STONE) < stone;
            if (woodShort || stoneShort) {
                companion.setBuildGatherNeed(planks, stone);
                gatherUntil = now + GATHER_WAIT;
                companion.tellOwner(Component.translatable(woodItem(probe) ? "soulfellow.build.gather_wood"
                        : "soulfellow.build.gather_stone"));
                current = -1;
                gathering = true;
                return true; // canContinueToUse sẽ dừng; việc làm (chặt cây, đào đá) chạy
            }
        }
        // Đồ phải nung (Thủy tinh, Tấm kính từ Cát; Đá, Gạch đá từ Đá cuội...): có nguyên liệu và lò thì đem nung.
        if (companion.getWorkMode() == SoulfellowEntity.WorkMode.WORK) {
            Item input = smeltInputFor(level, item);
            if (input != null) {
                companion.setBuildSmelt(Set.of(input));
                gatherUntil = now + GATHER_WAIT;
                companion.tellOwner(Component.translatable("soulfellow.build.smelt", new ItemStack(input).getHoverName()));
                current = -1;
                gathering = true;
                return true;
            }
        }
        // Đồ làm từ Cát (Thủy tinh, Tấm kính) mà không có Cát: đi đào Cát gần đó (rồi nung, chế như trên).
        if (companion.getWorkMode() == SoulfellowEntity.WorkMode.WORK && CompanionProgression.canSmeltSomewhere(companion)) {
            ItemStack glass = Cookery.smeltResult(level, new ItemStack(Items.SAND));
            boolean fromSand = matches(item, glass) || CompanionProgression.canCraftFrom(level, glass, x -> matches(item, x));
            if (fromSand && sandFailedUntil <= now) {
                int missing = Math.max(1, need.getOrDefault(item, 1) - countMatching(item));
                int sand = matches(item, glass) ? missing : (missing * 3 + 7) / 8; // 6 Thủy tinh ra 16 Tấm kính
                companion.setBuildSandNeed(sand);
                gatherUntil = now + GATHER_WAIT;
                sandFailedUntil = now + GATHER_WAIT * 2; // đào không ra (quanh đây không có Cát) thì thôi, xin chủ
                companion.tellOwner(Component.translatable("soulfellow.build.gather_sand"));
                current = -1;
                gathering = true;
                return true;
            }
        }
        debug = "need " + net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(item).getPath();
        if (now - lastNeedAsk >= ASK_INTERVAL) {
            lastNeedAsk = now;
            // Trước khi xin: chế thử mọi món còn thiếu, để không xin những thứ tự làm được (Ván, Phiến...).
            for (Map.Entry<Item, Integer> e : need.entrySet()) {
                if (countMatching(e.getKey()) < e.getValue()
                        && now - craftFailed.getOrDefault(e.getKey(), -100000L) >= CRAFT_INTERVAL) {
                    Item key = e.getKey();
                    if (!CompanionProgression.craftForBuild(companion, level, s -> matches(key, s), e.getValue())) {
                        craftFailed.put(key, now);
                    }
                }
            }
            need = remaining(level);
            companion.tellOwner(Component.translatable("soulfellow.build.need", Blueprints.displayName(companion.getBuildId()),
                    needList(need)));
        }
        return false;
    }

    // Món trong túi đem nung ra được món cần (hoặc ra thứ chế tiếp thành món cần: Cát → Thủy tinh → Tấm kính).
    private @Nullable Item smeltInputFor(ServerLevel level, Item wanted) {
        if (!CompanionProgression.canSmeltSomewhere(companion)) {
            return null;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            if (s.isEmpty() || s.has(net.minecraft.core.component.DataComponents.FOOD)) {
                continue;
            }
            ItemStack out = Cookery.smeltResult(level, s);
            if (out.isEmpty()) {
                continue;
            }
            if (matches(wanted, out) || CompanionProgression.canCraftFrom(level, out, x -> matches(wanted, x))) {
                return s.getItem();
            }
        }
        return null;
    }

    // Đồ gỗ (Ván, Khúc gỗ, Cầu thang / Phiến / Cửa / Hàng rào gỗ...): tính quy ra Ván.
    private static boolean woodItem(ItemStack s) {
        String path = net.minecraft.core.registries.BuiltInRegistries.ITEM.getKey(s.getItem()).getPath();
        return s.is(ItemTags.PLANKS) || s.is(ItemTags.LOGS) || s.is(ItemTags.WOODEN_STAIRS) || s.is(ItemTags.WOODEN_SLABS)
                || s.is(ItemTags.WOODEN_DOORS) || s.is(ItemTags.WOODEN_TRAPDOORS) || s.is(ItemTags.WOODEN_FENCES)
                || s.is(ItemTags.FENCE_GATES) || s.is(Items.CRAFTING_TABLE) || s.is(Items.CHEST) || s.is(Items.LADDER)
                || path.endsWith("_wood");
    }

    // Đồ đá cuội: Đá cuội, Cầu thang / Phiến / Tường đá cuội, Lò nung.
    private static boolean stoneItem(ItemStack s) {
        return s.is(Items.COBBLESTONE) || s.is(Items.COBBLESTONE_STAIRS) || s.is(Items.COBBLESTONE_SLAB)
                || s.is(Items.COBBLESTONE_WALL) || s.is(Items.FURNACE);
    }

    private Component needList(Map<Item, Integer> need) {
        MutableComponent out = Component.empty();
        int shown = 0;
        for (Map.Entry<Item, Integer> e : need.entrySet()) {
            int have = countMatching(e.getKey());
            int missing = e.getValue() - have;
            if (missing <= 0) {
                continue;
            }
            if (shown > 0) {
                out.append(", ");
            }
            if (shown == 6) {
                out.append("…");
                break;
            }
            out.append(missing + " ").append(new ItemStack(e.getKey()).getHoverName());
            shown++;
        }
        return out;
    }

    // Rương ở nhà có món đang thiếu (công trình trong 64 khối quanh nhà, cùng thế giới).
    private @Nullable BlockPos chestWith(ServerLevel level, Map<Item, Integer> need) {
        if (companion.getHome() == null || companion.getHome().dimension() != level.dimension()
                || companion.getHome().pos().distSqr(companion.getBuildAnchor()) > 64 * 64) {
            return null;
        }
        List<BlockPos> chests = CompanionStoreGoal.homeContainers(companion, level);
        chests.sort(Comparator.comparingDouble(p -> p.distSqr(companion.blockPosition())));
        for (BlockPos pos : chests) {
            if (badChests.contains(pos) || !(level.getBlockEntity(pos) instanceof Container c)) {
                continue;
            }
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                if (s.isEmpty()) {
                    continue;
                }
                for (Map.Entry<Item, Integer> e : need.entrySet()) {
                    if (matches(e.getKey(), s) && countMatching(e.getKey()) < e.getValue()) {
                        return pos;
                    }
                }
            }
        }
        return null;
    }

    // Về rương: lấy đủ mọi món còn thiếu có trong rương (một chuyến), rồi quay lại xây.
    private void tickFetch(ServerLevel level) {
        BlockPos chest = fetchChest;
        fetchTicks++;
        debug = "fetch chest";
        if (fetchTicks > 600) {
            fetchChest = null;
            return;
        }
        if (companion.distanceToSqr(Vec3.atCenterOf(chest)) > 6.25) {
            if (fetchTicks % 20 == 1 || companion.getNavigation().isDone()) {
                Path path = companion.getNavigation().createPath(chest, 1);
                if (path == null || (!path.canReach() && fetchTicks > 20)) {
                    badChests.add(chest.immutable()); // không có đường tới rương này: thôi, dùng rương khác / xin chủ
                    fetchChest = null;
                    return;
                }
                companion.getNavigation().moveTo(path, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(chest));
        if (level.getBlockEntity(chest) instanceof Container c) {
            Map<Item, Integer> need = remaining(level);
            for (int i = 0; i < c.getContainerSize(); i++) {
                ItemStack s = c.getItem(i);
                Item want = null;
                for (Item key : need.keySet()) {
                    if (matches(key, s)) {
                        want = key;
                        break;
                    }
                }
                if (s.isEmpty() || want == null) {
                    continue;
                }
                int take = Math.min(s.getCount(), need.get(want) - countMatching(want));
                if (take <= 0) {
                    continue;
                }
                ItemStack moved = s.split(take);
                ItemStack left = companion.getBag().addItem(moved);
                if (!left.isEmpty()) {
                    s.grow(left.getCount()); // túi đầy: trả lại rương
                    break;
                }
            }
            c.setChanged();
            companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
        }
        fetchChest = null;
        deferred.clear();
    }
}
