package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import com.tranquoc.soulfellow.blueprint.BuildJournal;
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
// - Ô quá cao: dựng giàn giáo (cột khối lót, nhảy đặt dưới chân như người chơi) ngay cạnh để với, xong thì dỡ, nhặt
//   lại khối. Không có khối lót hay chỗ dựng thì để dành, xong hết thì báo chủ làm giúp.
// - Chủ phải ở trong 64 khối (vùng đất còn được tải); lệnh "ở yên", đánh nhau, gục thì tạm dừng; "thôi xây" thì bỏ.
// - "Hoàn tác" (việc "undo:<bản vẽ>"): theo nhật ký BuildJournal, gỡ khối mình đã đặt từ trên xuống (đồ vào túi), rồi lấp
//   lại đất đá đã đào từ dưới lên. Khối chủ đã thay, Rương / Lò còn đồ, chỗ không được phá thì để lại và báo.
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
    private long pausedUntil;
    // Giàn giáo: cột khối lót dựng dưới chân để với chỗ cao (như người chơi nhảy đặt khối), xây xong thì dỡ.
    private final List<BlockPos> scaffold = new ArrayList<>();
    private @Nullable BlockPos scaffoldSpot;      // chỗ dựng cột (ô chân lúc đứng dưới đất)
    private @Nullable BlockPos scaffoldFor;       // ô cao đang cần với tới
    private int scaffoldHeight;                   // cột cần cao bao nhiêu khối
    private @Nullable BlockPos jumpFeet;          // ô chân lúc vừa nhảy (đặt khối vào đây)
    private boolean teardownForFinish;
    private Set<BlockPos> solidTaskPositions = Set.of();
    private Map<BlockPos, BlockState> targetAt = Map.of();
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
    private boolean undoing;                                  // đang hoàn tác, không phải xây
    private final Set<BlockPos> undoKept = new HashSet<>();    // ô để lại (còn đồ bên trong, không được phá, không tới được)
    private final Set<BlockPos> undoUnfilled = new HashSet<>(); // hố không có đất đá để lấp
    private final Map<BlockPos, Integer> undoTries = new HashMap<>();
    private final Set<BlockPos> undoStuck = new HashSet<>();   // trong undoKept: chỉ vì không tới được, dỡ bớt rồi thử lại
    private boolean undoProgress;                             // từ lần thử lại trước có dỡ thêm được khối nào không
    private static final int UNDO_TRIES = 3;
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
        if (level.getGameTime() < pausedUntil) {
            return false; // đang chờ chủ giúp chỗ không tới được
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
            if (undoing || companion.getBuildId().startsWith("auto:")) {
                return; // việc tự nhận (mái kính mùa Đông): đã báo lúc nhận
            }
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
        undoing = BuildJournal.isUndo(id);
        if (undoing) {
            setTasks(undoTasks(), id, anchor);
            solidTaskPositions = Set.of();
            targetAt = Map.of();
            undoKept.clear();
            undoTries.clear();
            undoStuck.clear();
            undoProgress = false;
            undoUnfilled.clear();
            companion.setBuildProgress(0); // danh sách lập lại từ nhật ký, chỉ còn phần chưa làm
            return true;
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
        setTasks(list, id, anchor);
        Set<BlockPos> solid = new HashSet<>();
        Map<BlockPos, BlockState> at = new HashMap<>();
        for (Task t : list) {
            if (!t.clear()) {
                solid.add(t.pos());
                at.put(t.pos(), t.state());
            }
        }
        solidTaskPositions = solid;
        targetAt = at;
        return !tasks.isEmpty();
    }

    private void setTasks(List<Task> list, String id, BlockPos anchor) {
        tasks = list;
        loadedId = id;
        loadedAnchor = anchor;
        deferred.clear();
        unreachable.clear();
        blockedAsked.clear();
        unreachableRounds = 0;
        badChests.clear();
        pausedUntil = 0;
        announced = companion.getBuildProgress() > 0;
    }

    // Gỡ từ trên xuống (cùng lớp thì Đuốc, Cửa, Thang... trước khối đặc), xong mới lấp đất đá từ dưới lên.
    private List<Task> undoTasks() {
        List<Task> remove = new ArrayList<>();
        List<Task> fill = new ArrayList<>();
        companion.getBuildJournal().changes().forEach((pos, c) -> {
            if (!c.after().isAir()) {
                remove.add(new Task(pos, c.after(), true));
            }
            if (!c.before().isAir()) {
                fill.add(new Task(pos, c.before(), false));
            }
        });
        remove.sort(Comparator.<Task>comparingInt(t -> -t.pos().getY()).thenComparing(t -> BuildJournal.solid(t.state())));
        fill.sort(Comparator.comparingInt(t -> t.pos().getY()));
        remove.addAll(fill);
        return remove;
    }

    private void keepUndo(BlockPos pos) {
        undoKept.add(pos.immutable());
    }

    // Gỡ một khối mình đã đặt: đập bằng công cụ như thường, khối vào túi nguyên vẹn (cả Kính), như lúc dỡ giàn giáo.
    private void tickUndoBreak(ServerLevel level, Task t) {
        BlockPos pos = t.pos();
        BlockState here = level.getBlockState(pos);
        if (level.getBlockEntity(pos) instanceof Container c && !c.isEmpty()
                || !BlockBreaking.mayBreak(companion, level, pos, here)) {
            keepUndo(pos);
            return;
        }
        if (!approach(level, pos, false)) { // gỡ từ trên xuống nên mặt trên luôn lộ: chỉ cần với tới, như lúc đặt
            return;
        }
        debug = "undo " + net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(here.getBlock()).getPath();
        breakProgress = BlockBreaking.hit(companion, level, pos, here, breakProgress, taskTicks);
        if (breakProgress < 1.0F) {
            return;
        }
        breakProgress = 0.0F;
        BlockBreaking.clearCrack(companion, level, pos);
        if (!level.destroyBlock(pos, false, companion)) {
            keepUndo(pos);
            return;
        }
        ItemStack tool = companion.getMainHandItem();
        if (!tool.isEmpty()) {
            tool.getItem().mineBlock(tool, level, here, pos, companion);
        }
        ItemStack left = companion.getBag().addItem(new ItemStack(t.state().getBlock().asItem()));
        if (!left.isEmpty()) {
            companion.spawnAtLocation(level, left);
        }
        companion.getBuildJournal().removed(pos);
        undoProgress = true;
    }

    private int earthSlot() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).getItem() instanceof net.minecraft.world.item.BlockItem bi
                    && BuildJournal.earth(bi.getBlock().defaultBlockState())
                    && !(bi.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)) {
                return i;
            }
        }
        return -1;
    }

    // Lấp hố: đúng loại đất đá đã đào (trong túi, trong rương ở nhà), không có thì đất đá loại khác.
    private void tickUndoFill(ServerLevel level, Task t) {
        int slot = findSlot(t.state().getBlock().asItem());
        if (slot < 0) {
            BlockPos chest = chestWith(level, remaining(level));
            if (chest != null && undoTries.merge(chest, 1, Integer::sum) <= UNDO_TRIES) {
                fetchChest = chest;
                fetchTicks = 0;
                return;
            }
            slot = earthSlot(); // đất đá loại khác; không lấp bằng Ván vừa dỡ ra
            if (slot < 0) {
                undoUnfilled.add(t.pos());
                keepUndo(t.pos());
                return;
            }
        }
        if (!approach(level, t.pos(), false)) {
            return;
        }
        if (placeCooldown > 0) {
            placeCooldown--;
            return;
        }
        Item item = companion.getBag().getItem(slot).getItem();
        BlockState state = item == t.state().getBlock().asItem() ? t.state()
                : ((net.minecraft.world.item.BlockItem) item).getBlock().defaultBlockState();
        place(level, new Task(t.pos(), state, false), slot);
        if (current < 0) {
            placeCooldown = PLACE_DELAY;
        }
    }

    private boolean done(ServerLevel level, Task t) {
        BlockState here = level.getBlockState(t.pos());
        if (undoing) {
            return undoKept.contains(t.pos())
                    || (t.clear() ? !BuildJournal.stillThere(t.state(), here) : !here.canBeReplaced());
        }
        if (t.clear()) {
            return here.isAir() || !level.getFluidState(t.pos()).isEmpty() || (here.canBeReplaced() && !BlockBreaking.isPlant(level, t.pos(), here));
        }
        if (t.state().is(Blocks.STRUCTURE_VOID)) {
            // Chỗ đỡ: khối đặc nào cũng được (đất, cỏ, đá sẵn có); trống thì đặt khối lót.
            return here.isFaceSturdy(level, t.pos(), Direction.UP);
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
            finishOrTeardown(level);
            return -1;
        }
        // Còn lại toàn việc để dành: vướng khối chủ đặt, thiếu đồ, hoặc với không tới.
        if (undoing) {
            deferred.clear(); // mỗi ô thử có hạn (UNDO_TRIES), hết lượt thì để lại
            unreachable.clear();
            return -1;
        }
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
                finishOrTeardown(level);
                return -1;
            }
            // Không bỏ việc: báo chủ (kèm một chỗ làm ví dụ), 2 phút sau thử lại.
            BlockPos ex = lastUnreachable != null ? lastUnreachable : tasks.get(unreachable.iterator().next()).pos();
            companion.tellOwner(Component.translatable("soulfellow.build.unreachable",
                    Blueprints.displayName(companion.getBuildId()), left, ex.getX(), ex.getY(), ex.getZ()));
            deferred.clear();
            unreachable.clear();
            unreachableRounds = 0;
            pausedUntil = level.getGameTime() + ASK_INTERVAL;
            return -1;
        }
        deferred.retainAll(unreachable);
        return -1; // lần xét sau làm lại các việc để dành
    }

    private int kind(Task t) {
        if (undoing) {
            return t.clear() ? (BuildJournal.solid(t.state()) ? 11 : 10) : 12;
        }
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
        Component name = Blueprints.displayName(companion.getBuildId());
        if (undoing && undoProgress && !undoStuck.isEmpty()) {
            // Dỡ thêm được chỗ khác rồi, giờ có khi tới được: thử lại mấy ô để dành. Không dỡ thêm được gì nữa thì thôi.
            undoKept.removeAll(undoStuck);
            undoStuck.clear();
            undoTries.clear();
            undoProgress = false;
            companion.setBuildProgress(0);
            return;
        }
        if (undoing) {
            companion.tellOwner(Component.translatable("soulfellow.build.undo.done", name));
            List<BlockPos> kept = undoKept.stream().filter(p -> !undoUnfilled.contains(p)).toList();
            if (!kept.isEmpty()) {
                BlockPos ex = kept.get(0);
                companion.tellOwner(Component.translatable("soulfellow.build.undo.kept", kept.size(), ex.getX(), ex.getY(), ex.getZ()));
            }
            if (!undoUnfilled.isEmpty()) {
                companion.tellOwner(Component.translatable("soulfellow.build.undo.unfilled", undoUnfilled.size()));
            }
            // Chỗ để lại vẫn nhớ, chủ dọn xong bảo "hoàn tác" lần nữa là dỡ nốt.
            companion.getBuildJournal().changes().keySet().retainAll(undoKept);
        } else {
            companion.tellOwner(Component.translatable("soulfellow.build.done", name));
            companion.gainTeamwork(2.0F);
        }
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
        if (teardownForFinish) {
            // Xây xong: dỡ giàn giáo rồi mới báo xong.
            if (scaffold.isEmpty()) {
                teardownForFinish = false;
                finish(level);
                outOfWork = true;
            } else {
                tickTeardown(level);
            }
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
                outOfWork = !teardownForFinish;
                return;
            }
        }
        taskTicks++;
        if (scaffMode == ScaffMode.LADDER && !scaffold.isEmpty() && scaffold.size() >= scaffoldHeight) {
            holdOnLadder(); // đang làm trên thang: bám giữ
        }
        Task t = tasks.get(current);
        if (scaffold.contains(t.pos())) {
            defer(false); // ô đang là giàn giáo của mình: dỡ giàn xong mới làm
            return;
        }
        if (undoing) {
            if (t.clear()) {
                tickUndoBreak(level, t);
            } else {
                tickUndoFill(level, t);
            }
            return;
        }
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
                if (journaled() && level.getBlockState(t.pos()).isAir()) {
                    companion.getBuildJournal().dug(level, companion.getBuildId(), companion.getBuildAnchor(), t.pos(), here);
                }
                breakProgress = 0.0F;
            }
            return;
        }
        if (t.clear()) {
            return; // dọn xong: lần tick sau sang việc kế
        }
        if (t.state().is(Blocks.STRUCTURE_VOID)) {
            ItemStack fill = fillerStack();
            if (fill == null) {
                if (!obtain(level, Items.COBBLESTONE)) {
                    defer(false);
                }
                return;
            }
            if (!approach(level, t.pos(), false)) {
                return;
            }
            Task support = new Task(t.pos(), ((net.minecraft.world.item.BlockItem) fill.getItem()).getBlock().defaultBlockState(), false);
            place(level, support, slotOf(fill));
            return;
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
        if (!scaffold.isEmpty() && !standingOnScaffoldFor(pos)) {
            tickTeardown(level); // đang đứng trên giàn mà ô này với không tới từ đây: xuống trước
            return false;
        }
        if (pos.equals(scaffoldFor) || tooHigh(pos)) {
            return tickScaffold(level, pos);
        }
        if (taskTicks > TASK_TIMEOUT) {
            defer(true);
            return false;
        }
        if (tickLiftOut(level)) {
            debug = "lift out";
            return false;
        }
        debug = "walk " + pos.getX() + " " + pos.getY() + " " + pos.getZ();
        if (taskTicks % 20 == 1 || companion.getNavigation().isDone()) {
            Path path = companion.getNavigation().createPath(pos, 2);
            if (path == null || !path.canReach()) {
                // Không có đường tới sát ô: tìm chỗ đứng nào trong tầm với mà đi tới được (ô bị Khối nhạc,
                // Bộ lặp vây quanh, ô ở mép hố...).
                Path alt = pathToStandSpot(level, pos);
                if (alt != null) {
                    path = alt;
                }
            }
            if (path == null || (!path.canReach() && taskTicks > 20 && companion.getNavigation().isDone())) {
                lastUnreachable = pos.immutable();
                defer(true); // không có đường tới: làm ô khác trước, khỏi đứng chờ
                return false;
            }
            companion.getNavigation().moveTo(path, 1.0);
        }
        return false;
    }

    // ---------- Giàn giáo ----------

    private static final double SCAFFOLD_REACH = 4.2;
    private static final int SCAFFOLD_MAX = 6;

    // Ô cao quá tầm với từ mặt đất (đứng dưới đất mà còn cách từ 4 khối trở lên theo chiều cao).
    private boolean tooHigh(BlockPos pos) {
        return pos.getY() - companion.getBlockY() >= 4;
    }

    // Đang đứng trên giàn mà với được ô này (hoặc cột đang dựng chính là để với ô này).
    private boolean standingOnScaffoldFor(BlockPos pos) {
        return pos.equals(scaffoldFor) || BlockBreaking.canReachToPlace(companion, pos);
    }

    // Cách lên cao: Giàn giáo (khối Giàn giáo, chồng lên rồi đứng trên), Thang (gắn vào tường đã xây, leo lên),
    // hoặc cột khối lót (Đất, Đá cuội...). Có Giàn giáo thì dùng trước, rồi Thang (cạnh có tường), rồi cột đất.
    private enum ScaffMode { SCAFFOLDING, LADDER, PILLAR }

    private ScaffMode scaffMode = ScaffMode.PILLAR;
    private @Nullable Direction ladderWall;       // Thang gắn vào tường phía này của cột

    // Khối lót cho chỗ đỡ (Đá cuội, Đất...; không dùng khối rơi, không dùng đồ của công trình).
    private @Nullable ItemStack fillerStack() {
        SimpleContainer bag = companion.getBag();
        for (int i : com.tranquoc.soulfellow.entity.CompanionPickup.fillerOrder(bag)) {
            ItemStack s = bag.getItem(i);
            if (!s.isEmpty() && com.tranquoc.soulfellow.entity.CompanionPickup.isFillerBlock(s)
                    && s.getItem() instanceof net.minecraft.world.item.BlockItem bi
                    && !(bi.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)
                    && bi.getBlock().defaultBlockState().isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO)) {
                return s;
            }
        }
        return null;
    }

    private int slotOf(ItemStack stack) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i) == stack) {
                return i;
            }
        }
        return -1;
    }

    private int countItem(Item item) {
        return CompanionCrafting.count(companion.getBag(), x -> x.is(item));
    }

    private @Nullable ItemStack scaffoldBlock() {
        SimpleContainer bag = companion.getBag();
        if (scaffMode == ScaffMode.SCAFFOLDING || scaffMode == ScaffMode.LADDER) {
            Item want = scaffMode == ScaffMode.SCAFFOLDING ? Items.SCAFFOLDING : Items.LADDER;
            for (int i = 0; i < bag.getContainerSize(); i++) {
                if (bag.getItem(i).is(want)) {
                    return bag.getItem(i);
                }
            }
            return null;
        }
        for (int i : com.tranquoc.soulfellow.entity.CompanionPickup.fillerOrder(bag)) {
            ItemStack s = bag.getItem(i);
            if (!s.isEmpty() && com.tranquoc.soulfellow.entity.CompanionPickup.isFillerBlock(s)
                    && s.getItem() instanceof net.minecraft.world.item.BlockItem bi
                    && !(bi.getBlock() instanceof net.minecraft.world.level.block.FallingBlock)) {
                return s;
            }
        }
        return null;
    }

    private boolean hasFiller() {
        ScaffMode keep = scaffMode;
        scaffMode = ScaffMode.PILLAR;
        boolean has = scaffoldBlock() != null;
        scaffMode = keep;
        return has;
    }

    // Chọn cột dựng: trong 2 khối quanh ô cần với, có nền đứng được, cả cột trống và không trùng khối của bản vẽ.
    private boolean chooseScaffold(ServerLevel level, BlockPos target) {
        List<BlockPos> cols = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx != 0 || dz != 0) {
                    cols.add(target.offset(dx, 0, dz));
                }
            }
        }
        cols.sort(Comparator.comparingDouble(p -> p.distSqr(companion.blockPosition())));
        // Ô cao vừa đủ thì đứng sát bên dưới là với tới, khỏi dựng gì.
        for (BlockPos col : cols) {
            if (tryColumn(level, target, col, ScaffMode.PILLAR, true)) {
                scaffMode = ScaffMode.PILLAR;
                return true;
            }
        }
        boolean scaffolding = countItem(Items.SCAFFOLDING) > 0;
        if (countItem(Items.LADDER) < 4) {
            CompanionProgression.craftLadders(companion, level); // Thang làm từ Que, như lúc bắc thang
        }
        boolean ladders = countItem(Items.LADDER) > 0;
        boolean filler = hasFiller();
        for (ScaffMode mode : ScaffMode.values()) {
            if ((mode == ScaffMode.SCAFFOLDING && !scaffolding) || (mode == ScaffMode.LADDER && !ladders)
                    || (mode == ScaffMode.PILLAR && !filler)) {
                continue;
            }
            for (BlockPos col : cols) {
                if (tryColumn(level, target, col, mode, false)) {
                    scaffMode = mode;
                    return true;
                }
            }
        }
        return false;
    }

    private boolean tryColumn(ServerLevel level, BlockPos target, BlockPos col, ScaffMode mode, boolean fromGround) {
        int standY = Integer.MIN_VALUE;
        for (int y = target.getY() - 1; y >= target.getY() - 10; y--) {
            BlockPos feet = new BlockPos(col.getX(), y, col.getZ());
            if (level.getBlockState(feet.below()).isFaceSturdy(level, feet.below(), Direction.UP)
                    && level.getBlockState(feet).isAir() && level.getBlockState(feet.above()).isAir()) {
                standY = y;
                break;
            }
        }
        if (standY == Integer.MIN_VALUE) {
            return false;
        }
        double dh = Math.sqrt(Math.pow(col.getX() - target.getX(), 2) + Math.pow(col.getZ() - target.getZ(), 2));
        double needFeet = target.getY() + 0.5 - 1.62 - Math.sqrt(Math.max(0.0, SCAFFOLD_REACH * SCAFFOLD_REACH - dh * dh));
        int height = (int) Math.ceil(needFeet - standY);
        if (fromGround ? height > 0 : height < 1 || height > SCAFFOLD_MAX) {
            return false;
        }
        height = Math.max(0, height);
        int cells = mode == ScaffMode.LADDER ? height + 1 : height; // leo thang thì chân vẫn ở trong ô thang
        for (int y = standY; y <= standY + height + 1; y++) {
            BlockPos p = new BlockPos(col.getX(), y, col.getZ());
            if (!level.getBlockState(p).isAir() || solidTaskPositions.contains(p)) {
                return false;
            }
        }
        Direction wall = null;
        if (mode == ScaffMode.LADDER) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                boolean ok = true;
                for (int y = standY; y < standY + cells && ok; y++) {
                    BlockPos w = new BlockPos(col.getX(), y, col.getZ()).relative(d);
                    ok = level.getBlockState(w).isFaceSturdy(level, w, d.getOpposite());
                }
                if (ok) {
                    wall = d;
                    break;
                }
            }
            if (wall == null) {
                return false; // cạnh đây chưa có tường để gắn Thang
            }
        }
        BlockPos spot = new BlockPos(col.getX(), standY, col.getZ());
        Path path = companion.getNavigation().createPath(spot, 0);
        if (path == null || !path.canReach()) {
            return false;
        }
        scaffoldSpot = spot;
        scaffoldFor = target.immutable();
        scaffoldHeight = cells;
        ladderWall = wall;
        return true;
    }

    // Dựng: tới chỗ dựng, rồi Giàn giáo / cột đất: mỗi lần nhảy đặt một khối dưới chân, đứng lên trên;
    // Thang: đặt Thang ở ô chân, leo lên, đặt tiếp ô trên, tới khi với được.
    private boolean tickScaffold(ServerLevel level, BlockPos pos) {
        if (scaffold.isEmpty() && (scaffoldSpot == null || !pos.equals(scaffoldFor))) {
            if (!chooseScaffold(level, pos)) {
                defer(true); // không có Giàn giáo, Thang, khối lót hay chỗ dựng: để dành, cuối cùng nhờ chủ
                return false;
            }
        }
        if (taskTicks > TASK_TIMEOUT * 3) {
            defer(true);
            return false;
        }
        BlockPos spot = scaffoldSpot;
        BlockPos feet = companion.blockPosition();
        if (scaffold.isEmpty() && (feet.getX() != spot.getX() || feet.getZ() != spot.getZ())) {
            debug = "to scaffold";
            if (taskTicks % 20 == 1 || companion.getNavigation().isDone()) {
                // đúng ô dựng (moveTo theo tọa độ thì dừng cách một ô là coi như tới, đứng chờ mãi)
                companion.getNavigation().moveTo(companion.getNavigation().createPath(spot, 0), 1.0);
            }
            return false;
        }
        debug = scaffMode.name().toLowerCase(java.util.Locale.ROOT) + " " + scaffold.size() + "/" + scaffoldHeight;
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (scaffMode == ScaffMode.LADDER) {
            tickLadder(level, spot);
            return false;
        }
        if (scaffold.size() >= scaffoldHeight) {
            return false; // đủ cao mà vẫn chưa với tới (lệch chỗ): chờ hết giờ rồi để dành
        }
        if (companion.onGround() && jumpFeet == null) {
            jumpFeet = feet;
            companion.setDeltaMovement(0.0, companion.getDeltaMovement().y, 0.0);
            companion.getMoveControl().setWantedPosition(feet.getX() + 0.5, feet.getY(), feet.getZ() + 0.5, 0.5);
            companion.getJumpControl().jump();
            return false;
        }
        if (jumpFeet != null && companion.getY() >= jumpFeet.getY() + 1.0 && level.getBlockState(jumpFeet).isAir()) {
            ItemStack block = scaffoldBlock();
            if (block == null) {
                jumpFeet = null;
                defer(true);
                return false;
            }
            BlockState state = ((net.minecraft.world.item.BlockItem) block.getItem()).getBlock().defaultBlockState();
            if (state.getBlock() instanceof net.minecraft.world.level.block.ScaffoldingBlock) {
                // Giàn giáo: khoảng cách tới chỗ đỡ tính như lúc người chơi đặt (đặt từ dưới lên nên luôn đứng vững).
                state = state.setValue(net.minecraft.world.level.block.ScaffoldingBlock.DISTANCE,
                        net.minecraft.world.level.block.ScaffoldingBlock.getDistance(level, jumpFeet));
            }
            block.shrink(1);
            BlockBreaking.place(companion, level, jumpFeet, state);
            scaffold.add(jumpFeet.immutable());
            jumpFeet = null;
        } else if (jumpFeet != null && companion.onGround() && companion.getY() < jumpFeet.getY() + 0.5) {
            jumpFeet = null; // nhảy hụt: nhảy lại
        }
        return false;
    }

    // Thang: ô kế tiếp (từ dưới lên) ở ngay chân hoặc trên chân thì gắn Thang vào tường, rồi leo (nhảy trên thang).
    private void tickLadder(ServerLevel level, BlockPos spot) {
        int placed = scaffold.size();
        if (placed < scaffoldHeight) {
            BlockPos next = spot.above(placed);
            if (next.getY() <= companion.getBlockY() + 1 && level.getBlockState(next).isAir()) {
                ItemStack ladder = scaffoldBlock();
                if (ladder == null) {
                    defer(true);
                    return;
                }
                ladder.shrink(1);
                BlockBreaking.place(companion, level, next, Blocks.LADDER.defaultBlockState()
                        .setValue(net.minecraft.world.level.block.LadderBlock.FACING, ladderWall.getOpposite()));
                scaffold.add(next.immutable());
                return;
            }
        }
        // Leo: còn thấp hơn chỗ cần thì nhảy trên thang (đi lên), tới nơi thì bám giữ.
        double topFeet = spot.getY() + scaffoldHeight - 1;
        companion.getMoveControl().setWantedPosition(spot.getX() + 0.5, companion.getY(), spot.getZ() + 0.5, 0.3);
        if (companion.getY() < topFeet) {
            companion.setJumping(true);
        } else {
            holdOnLadder();
        }
    }

    // Đứng trên thang thì bám, không tụt (như người chơi giữ phím ngồi).
    private void holdOnLadder() {
        companion.setJumping(false);
        if (companion.onClimbable()) {
            net.minecraft.world.phys.Vec3 v = companion.getDeltaMovement();
            companion.setDeltaMovement(v.x * 0.5, Math.max(0.0, v.y), v.z * 0.5);
        }
    }

    // Dỡ giàn từ trên xuống: đập khối dưới chân, nhặt lại vào túi, rơi xuống khối kế.
    private void tickTeardown(ServerLevel level) {
        if (scaffold.isEmpty()) {
            return;
        }
        debug = "scaffold down " + scaffold.size();
        companion.getNavigation().stop();
        BlockPos top = scaffold.get(scaffold.size() - 1);
        BlockState state = level.getBlockState(top);
        if (state.isAir() || !BlockBreaking.canHit(companion, level, top)) {
            if (state.isAir() || taskTicks % 100 == 99) {
                scaffold.remove(scaffold.size() - 1); // đã mất (hoặc không với tới): bỏ qua
            }
            return;
        }
        if ((!companion.onGround() && !companion.onClimbable()) || taskTicks % 6 != 0) {
            return;
        }
        ItemStack item = new ItemStack(state.getBlock().asItem());
        if (level.destroyBlock(top, false, companion)) {
            companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                    net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
            ItemStack left = companion.getBag().addItem(item);
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
        scaffold.remove(scaffold.size() - 1);
        if (scaffold.isEmpty()) {
            scaffoldSpot = null;
            scaffoldFor = null;
        }
    }

    private void finishOrTeardown(ServerLevel level) {
        if (scaffold.isEmpty()) {
            finish(level);
        } else {
            teardownForFinish = true;
        }
    }

    private @Nullable BlockPos lastUnreachable;

    // Chỗ đứng (nền cứng, chân và đầu trống) trong 3 khối quanh ô, mắt cách ô không quá tầm với, đi tới được.
    private @Nullable Path pathToStandSpot(ServerLevel level, BlockPos target) {
        List<BlockPos> spots = new ArrayList<>();
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-3, -3, -3), target.offset(3, 1, 3))) {
            if (p.equals(target) || solidTaskPositions.contains(p) || solidTaskPositions.contains(p.above())) {
                continue;
            }
            BlockState below = level.getBlockState(p.below());
            if (!below.isFaceSturdy(level, p.below(), Direction.UP) || !level.getBlockState(p).isAir()
                    || !level.getBlockState(p.above()).isAir()) {
                continue;
            }
            Vec3 eye = new Vec3(p.getX() + 0.5, p.getY() + 1.62, p.getZ() + 0.5);
            if (eye.distanceToSqr(Vec3.atCenterOf(target)) <= 4.3 * 4.3) {
                spots.add(p.immutable());
            }
        }
        spots.sort(Comparator.comparingDouble(p -> p.distSqr(companion.blockPosition())));
        int tries = 0;
        for (BlockPos spot : spots) {
            if (tries++ > 8) {
                break;
            }
            Path path = companion.getNavigation().createPath(spot, 0);
            if (path != null && path.canReach()) {
                return path;
            }
        }
        // Không còn chỗ nào: tạm gỡ một khối mình đã xây (Bộ lặp, Khối nhạc...) chắn chỗ đứng hoặc lối vào, đứng đó
        // đặt xong rồi lắp lại (khối gỡ ra thành việc chưa xong, lát nữa tự đặt lại đúng như bản vẽ).
        for (BlockPos p : BlockPos.betweenClosed(target.offset(-2, -2, -2), target.offset(2, 1, 2))) {
            if (p.equals(target)) {
                continue;
            }
            BlockState here = level.getBlockState(p);
            BlockState head = level.getBlockState(p.above());
            boolean ownHere = !here.isAir() && isOwnBuilt(p, here);
            boolean headFree = head.isAir() || isOwnBuilt(p.above(), head);
            if (!ownHere || !headFree || !level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                continue;
            }
            Vec3 eye = new Vec3(p.getX() + 0.5, p.getY() + 1.62, p.getZ() + 0.5);
            if (eye.distanceToSqr(Vec3.atCenterOf(target)) > 4.3 * 4.3) {
                continue;
            }
            // đi tới cạnh chỗ đó được không
            Path path = companion.getNavigation().createPath(p.immutable(), 1);
            if (path != null && (path.canReach() || path.getEndNode() != null
                    && path.getEndNode().asBlockPos().distSqr(p) <= 2)) {
                liftOut = p.immutable();
                return path;
            }
        }
        return null;
    }

    private @Nullable BlockPos liftOut;   // khối mình đã xây đang tạm gỡ để lấy chỗ đứng

    private boolean isOwnBuilt(BlockPos p, BlockState here) {
        BlockState want = targetAt.get(p);
        return want != null && !want.is(Blocks.STRUCTURE_VOID) && here.is(want.getBlock());
    }

    // Gỡ khối đã xây chắn chỗ đứng (và khối trên đầu nếu có): nhặt vào túi, đặt lại sau.
    private boolean tickLiftOut(ServerLevel level) {
        if (liftOut == null) {
            return false;
        }
        for (BlockPos p : new BlockPos[] {liftOut.above(), liftOut}) {
            BlockState s = level.getBlockState(p);
            if (s.isAir() || !isOwnBuilt(p, s)) {
                continue;
            }
            if (!BlockBreaking.canReachToPlace(companion, p)) {
                if (companion.getNavigation().isDone()) {
                    companion.getNavigation().moveTo(p.getX() + 0.5, p.getY(), p.getZ() + 0.5, 1.0);
                }
                return true;
            }
            companion.getLookControl().setLookAt(Vec3.atCenterOf(p));
            ItemStack item = new ItemStack(s.getBlock().asItem());
            if (level.destroyBlock(p, false, companion)) {
                companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                        net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
                ItemStack left = companion.getBag().addItem(item);
                if (!left.isEmpty()) {
                    companion.spawnAtLocation(level, left);
                }
            }
            return true;
        }
        BlockPos spot = liftOut;
        liftOut = null;
        companion.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.0);
        return true;
    }

    private void defer(boolean cantReach) {
        debug = cantReach ? "unreachable" : "deferred";
        jumpFeet = null;
        if (scaffold.isEmpty()) {
            scaffoldSpot = null;
            scaffoldFor = null;
        }
        if (current >= 0) {
            if (companion.level() instanceof ServerLevel level) {
                BlockBreaking.clearCrack(companion, level, tasks.get(current).pos());
            }
            deferred.add(current);
            if (undoing && undoTries.merge(tasks.get(current).pos(), 1, Integer::sum) >= UNDO_TRIES) {
                undoStuck.add(tasks.get(current).pos());
                keepUndo(tasks.get(current).pos()); // thử mãi không được: để lại, báo chủ lúc xong
            }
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
        // Cửa, Giường chưa có nửa kia (hay Đuốc chưa có tường) thì phép tính ra Không khí: giữ nguyên khối, không thì mất đồ.
        BlockState joined = net.minecraft.world.level.block.Block.updateFromNeighbourShapes(state, level, pos);
        if (!joined.isAir()) {
            state = joined;
        }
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
        if (undoing) {
            companion.getBuildJournal().changes().remove(pos);
        } else if (journaled()) {
            companion.getBuildJournal().placed(level, companion.getBuildId(), companion.getBuildAnchor(), pos, state);
        }
        current = -1;
    }

    // Ghi nhật ký để hoàn tác: mọi công trình chủ giao. Mái kính mùa Đông thì không (mọi com cùng làm, tự lợp lại hằng năm).
    private boolean journaled() {
        return !companion.getBuildId().startsWith("auto:winter_roof")
                && com.tranquoc.soulfellow.config.SoulfellowConfig.get().work.undoDays > 0;
    }

    // ---------- Khối được dọn ----------

    // Khối tự nhiên: dọn được. Còn lại coi là khối chủ (hay ai đó) đặt: không phá.
    private static boolean natural(ServerLevel level, BlockPos pos, BlockState s) {
        if (BlockBreaking.isPlant(level, pos, s) || s.is(BlockTags.DIRT) || s.is(Blocks.GRASS_BLOCK) || s.is(Blocks.PODZOL)
                || s.is(Blocks.MYCELIUM) || s.is(Blocks.DIRT_PATH) || s.is(Blocks.COARSE_DIRT) || s.is(Blocks.ROOTED_DIRT)
                || s.is(Blocks.MOSS_BLOCK) || s.is(Blocks.FARMLAND)
                || s.is(BlockTags.SAND) || s.is(BlockTags.LEAVES)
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

    // Báo khối chắn: gộp lại, 2 phút một câu (kèm số chỗ bị chắn và một chỗ làm ví dụ).
    private void askBlocked(ServerLevel level, BlockPos pos, BlockState state) {
        long now = level.getGameTime();
        blockedAsked.put(pos.immutable(), now);
        if (now - lastBlockedAsk < ASK_INTERVAL) {
            return;
        }
        lastBlockedAsk = now;
        int count = (int) blockedAsked.values().stream().filter(t -> now - t < ASK_INTERVAL).count();
        companion.tellOwner(Component.translatable("soulfellow.build.blocked", Blueprints.displayName(companion.getBuildId()),
                state.getBlock().getName(), pos.getX(), pos.getY(), pos.getZ(), count));
    }

    private long lastBlockedAsk = -100000L;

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
            if (item != Items.AIR && item != Items.STRUCTURE_VOID) {
                need.merge(item, 1, Integer::sum);
            }
        }
        return need;
    }

    public static boolean wantsForBuild(SoulfellowEntity companion, ItemStack stack) {
        if (companion.getBuildId() == null) {
            return false;
        }
        String id = companion.getBuildId();
        Blueprint bp = Blueprints.get(BuildJournal.isUndo(id) ? id.substring(BuildJournal.UNDO.length()) : id);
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
            items.remove(Items.STRUCTURE_VOID);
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
            // Bộ lặp cần Đá (nung từ Đá cuội).
            Item input = smeltInputFor(level, item == Items.REPEATER && countMatching(Items.STONE) < 3 ? Items.STONE : item);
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
