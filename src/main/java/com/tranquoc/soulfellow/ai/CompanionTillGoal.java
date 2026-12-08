package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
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
    public record Job(BlockPos center, boolean rich) {}

    private static final int RADIUS = 4;
    private static final int GIVE_UP_TICKS = 2400;
    private static final int TILE_TIMEOUT = 200;
    private static final int COMPOST_CHECK = 200;
    private static final double COMPOST_RANGE = 32.0;

    private final SoulfellowEntity companion;
    private final Deque<BlockPos> tiles = new ArrayDeque<>();
    private final java.util.Set<BlockPos> compostTiles = new java.util.HashSet<>();
    private BlockPos water;
    private int compostLeft;
    private int placed;
    private int tilled;
    private boolean compostRound;
    private int ticks;
    private int tileTicks;
    private int compostTimer;
    private int pause;

    public CompanionTillGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.getTarget() != null
                || companion.isEating() || companion.isPassenger()) {
            return false;
        }
        if (companion.getTillJob() != null) {
            return true;
        }
        if (companion.getCompostField().isEmpty() || ++compostTimer < COMPOST_CHECK) {
            return false;
        }
        compostTimer = 0;
        return !readyRichSoil(level).isEmpty();
    }

    @Override
    public boolean canContinueToUse() {
        return (!tiles.isEmpty() || water != null) && ticks < GIVE_UP_TICKS && companion.getTarget() == null
                && !companion.isDowned();
    }

    @Override
    public void start() {
        ServerLevel level = (ServerLevel) companion.level();
        ticks = 0;
        tileTicks = 0;
        placed = 0;
        tilled = 0;
        water = null;
        compostLeft = 0;
        tiles.clear();
        compostTiles.clear();
        Job job = companion.getTillJob();
        companion.setTillJob(null);
        compostRound = job == null;
        if (!ensureHoe(level)) {
            return;
        }
        if (compostRound) {
            tiles.addAll(readyRichSoil(level));
            return;
        }
        List<BlockPos> plan = new ArrayList<>();
        for (int dx = -RADIUS; dx <= RADIUS; dx++) {
            for (int dz = -RADIUS; dz <= RADIUS; dz++) {
                BlockPos pos = job.center().offset(dx, 0, dz);
                if (tillable(level.getBlockState(pos)) && clearAbove(level, pos)) {
                    plan.add(pos);
                }
            }
        }
        if (plan.isEmpty()) {
            return;
        }
        if (!nearWater(level, job.center())) {
            if (hasWaterBucket() && tillable(level.getBlockState(job.center()))) {
                water = job.center();
                plan.remove(water);
                companion.tellOwner(Component.translatable("soulfellow.till.water"));
            } else {
                plan.removeIf(p -> !nearWater(level, p));
                if (plan.isEmpty()) {
                    companion.tellOwner(Component.translatable("soulfellow.till.no_water"));
                    return;
                }
            }
        }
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
                BlockPos c = wet != null ? wet : job.center();
                return Double.compare(a.distSqr(c), b.distSqr(c));
            });
            compostTiles.addAll(order.subList(0, Math.min(compostLeft, order.size())));
        }
        // Gần trước, đi một vòng như người chơi.
        plan.sort((a, b) -> Double.compare(a.distSqr(companion.blockPosition()), b.distSqr(companion.blockPosition())));
        tiles.addAll(plan);
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        if (!compostRound && placed > 0) {
            companion.tellOwner(Component.translatable("soulfellow.till.compost", placed));
        }
        if (tilled > 0) {
            companion.tellOwner(Component.translatable(compostRound ? "soulfellow.till.rich_done" : "soulfellow.till.done", tilled));
            if (!compostRound) {
                companion.gainTeamwork(1.0F); // làm ruộng cùng chủ
            }
        }
        tiles.clear();
        water = null;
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
        BlockPos pos = water != null ? water : tiles.peekFirst();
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
            pourWater(level, pos);
            water = null;
        } else {
            work(level, pos);
            tiles.pollFirst();
        }
        tileTicks = 0;
    }

    private void skip() {
        if (water != null) {
            water = null;
        } else {
            tiles.pollFirst();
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
            if (companion.getProfession() == CompanionProfession.FARMER) {
                sow(level, pos.above());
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

    // Nông dân: gieo hạt có trong túi (Lúa mì, Cà rốt, hạt của Farmer's Delight...).
    private void sow(ServerLevel level, BlockPos pos) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.getItem() instanceof BlockItem item && isSeedBlock(item.getBlock())
                    && CropSeasonRegistry.canPlant(level, item.getBlock(), pos)
                    && item.getBlock().defaultBlockState().canSurvive(level, pos)) {
                level.setBlockAndUpdate(pos, item.getBlock().defaultBlockState());
                level.playSound(null, pos, SoundEvents.CROP_PLANTED, SoundSource.BLOCKS, 1.0F, 1.0F);
                stack.shrink(1);
                return;
            }
        }
    }

    private static boolean isSeedBlock(Block block) {
        return block instanceof CropBlock || BuiltInRegistries.BLOCK.getKey(block).getPath().startsWith("budding_");
    }

    // Đào ô giữa, đổ Xô nước như người chơi; Xô nước thành Xô.
    private void pourWater(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!hasWaterBucket() || !BlockBreaking.mayBreak(companion, level, pos, state)) {
            return;
        }
        BlockBreaking.clearForPlace(companion, level, pos.above());
        BlockBreaking.breakBlock(companion, level, pos, state);
        level.setBlockAndUpdate(pos, Blocks.WATER.defaultBlockState());
        level.playSound(null, pos, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 1.0F, 1.0F);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(Items.WATER_BUCKET)) {
                bag.setItem(i, new ItemStack(Items.BUCKET));
                return;
            }
        }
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

    private boolean hasWaterBucket() {
        return CompanionCrafting.findStack(companion.getBag(), s -> s.is(Items.WATER_BUCKET)) != null;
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
