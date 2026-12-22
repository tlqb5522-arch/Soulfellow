package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.command.ChatCommands;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import com.tranquoc.soulfellow.personality.Trait;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.BedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.entity.BarrelBlockEntity;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.ChestBlockEntity;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.chunk.LevelChunk;
import net.minecraft.world.phys.Vec3;

// Beta 1: chuyến cất đồ vào rương ở nhà, như người chơi về nhà dọn túi.
// - Khi nào: com và chủ đều ở nhà, không đánh nhau; túi còn ít ô trống (Gọn gàng: còn 9 ô; thường: 4; Bừa bộn: đầy hẳn)
//   hoặc lâu rồi chưa cất (5 phút), hoặc vừa đi xa về (trừ com Bừa bộn) mà có đồ cần cất.
//   Nguyên liệu (gỗ, đá, than, quặng, thỏi...) chỉ giữ một ít (SoulfellowEntity.storeKeep), dư thì cất.
// - Cất gì: đồ không dùng: chiến lợi phẩm, đồ linh tinh, quặng / thỏi đã đủ dùng, gỗ dư, khối lót quá 64.
//   Giữ: vũ khí, giáp, công cụ, xô, đồ ăn, đồ quý (Vật tổ...), Đuốc, giường, thuốc, đồ đang cần để chế (wantsForWork / Camp).
// - Cất đâu (rương, thùng trong vùng nhà; không dùng Rương bẫy): rương có Biển gắn kèm ghi nhãn đúng nhóm
//   ("Quặng", "Đồ ăn", "Gỗ", "Đá", "Nông sản", "Đồ quái", "Linh tinh"... tiếng Việt có dấu hay không, tiếng Anh đều được);
//   không có thì Rương đồng không nhãn (để Golem đồng tự xếp); không có thì rương không nhãn còn chỗ.
//   Rương có nhãn nhóm khác thì không bỏ đồ vào.
public class CompanionStoreGoal extends Goal {
    public enum Category { ORE, FOOD, WOOD, STONE, FARM, MOB_LOOT, MISC }

    private static final int CHECK_INTERVAL = 40;
    private boolean awayTrip;
    private static final int TRIP_INTERVAL = 6000;
    private static final int FILLER_KEEP = 64;
    private static final int GIVE_UP_TICKS = 600;
    private static final String[][] LABELS = {
            {"quang", "khoang san", "kim loai", "ore", "ores", "ingot", "ingots", "mine", "minerals"},
            {"do an", "thuc an", "food"},
            {"go", "wood", "log", "logs"},
            {"da", "dat", "stone", "blocks", "block"},
            {"nong san", "hat giong", "hat", "nong trai", "farm", "seeds", "crops"},
            {"do quai", "quai", "loot", "mob drops", "drops"},
            {"linh tinh", "khac", "misc", "other", "junk"}};

    private record Target(BlockPos pos, boolean labeled, boolean copper) {}

    private final SoulfellowEntity companion;
    private int checkTimer;
    private long lastTrip;
    private BlockPos chest;
    private int ticks;
    private boolean finished;
    private int stored;

    public CompanionStoreGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---------- Phân loại ----------

    public static Category category(ItemStack stack) {
        // Nông sản thô luôn thuộc FARM, kể cả khi Minecraft cũng đánh dấu chúng là FOOD.
        // Phải kiểm tra trước DataComponents.FOOD để dưa hấu/cà rốt/khoai tây không bị
        // chuyển nhầm sang rương Đồ ăn.
        if (stack.is(Items.WHEAT_SEEDS) || stack.is(Items.BEETROOT_SEEDS) || stack.is(Items.MELON_SEEDS)
                || stack.is(Items.PUMPKIN_SEEDS) || stack.is(Items.WHEAT) || stack.is(Items.BONE_MEAL)
                || stack.is(Items.SUGAR_CANE) || stack.is(Items.MELON) || stack.is(Items.PUMPKIN)
                || stack.is(Items.CARROT) || stack.is(Items.POTATO) || stack.is(Items.BEETROOT)
                || stack.is(Items.SWEET_BERRIES) || stack.is(Items.MELON_SLICE)) {
            return Category.FARM;
        }
        if (stack.has(DataComponents.FOOD)) {
            return Category.FOOD;
        }
        if (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS) || stack.is(ItemTags.SAPLINGS) || stack.is(Items.STICK)) {
            return Category.WOOD;
        }
        if (stack.is(Items.RAW_IRON) || stack.is(Items.RAW_COPPER) || stack.is(Items.RAW_GOLD) || stack.is(Items.IRON_INGOT)
                || stack.is(Items.COPPER_INGOT) || stack.is(Items.GOLD_INGOT) || stack.is(Items.COAL) || stack.is(Items.CHARCOAL)
                || stack.is(Items.DIAMOND) || stack.is(Items.EMERALD) || stack.is(Items.LAPIS_LAZULI) || stack.is(Items.REDSTONE)
                || stack.is(Items.QUARTZ) || stack.is(Items.IRON_NUGGET) || stack.is(Items.GOLD_NUGGET)
                || stack.is(Items.NETHERITE_SCRAP) || stack.is(Items.AMETHYST_SHARD)
                || com.tranquoc.soulfellow.entity.CompanionProgression.COPPER_BLOCK.test(stack) || stack.is(Items.IRON_BLOCK) || stack.is(Items.GOLD_BLOCK)
                || stack.is(Items.RAW_COPPER_BLOCK) || stack.is(Items.RAW_IRON_BLOCK) || stack.is(Items.RAW_GOLD_BLOCK)
                || stack.is(Items.COAL_BLOCK) || stack.is(Items.REDSTONE_BLOCK) || stack.is(Items.LAPIS_BLOCK)
                || stack.is(Items.DIAMOND_BLOCK) || stack.is(Items.EMERALD_BLOCK)) {
            return Category.ORE;
        }
        if (CompanionPickup.isFillerBlock(stack)) {
            return Category.STONE;
        }
        if (stack.is(CompanionPickup.MOB_LOOT)) {
            return Category.MOB_LOOT;
        }
        return Category.MISC;
    }

    // Nhãn trên biển → nhóm (null nếu không phải nhãn nào).
    public static Category labelCategory(String text) {
        String padded = " " + ChatCommands.normalize(text) + " ";
        for (int i = 0; i < LABELS.length; i++) {
            for (String word : LABELS[i]) {
                if (padded.contains(" " + word + " ")) {
                    return Category.values()[i];
                }
            }
        }
        return null;
    }

    // Đồ nên cất (không đụng đồ đang dùng).
    public static boolean storable(SoulfellowEntity companion, ItemStack stack) {
        if (stack.isEmpty() || stack.is(Items.TORCH) || stack.is(Items.POTION) || stack.is(Items.SPLASH_POTION)
                || stack.is(Items.LINGERING_POTION) || Block.byItem(stack.getItem()) instanceof BedBlock
                || Block.byItem(stack.getItem()) == net.minecraft.world.level.block.Blocks.STRAW_BED) {
            return false;
        }
        // Nông sản thu hoạch được phép cất dù đồng thời có vai trò FOOD (ví dụ dưa hấu).
        // Các thực phẩm khác vẫn được giữ lại cho Companion sử dụng.
        if (category(stack) != Category.FARM) {
            switch (ItemKnowledge.role(stack)) {
                case WEAPON, ARMOR, TOOL, FOOD, EMERGENCY_FOOD, REVIVAL_ITEM, RESERVED, DANGEROUS, HARMFUL_FOOD -> {
                    return false;
                }
                default -> {
                }
            }
        }
        // Nông dân: cất mọi hạt giống và nông sản vào rương (chỉ giữ Bột xương để bón);
        // cần gieo thì ra rương lấy vừa đủ (FarmSeeds), không ôm hạt trong túi.
        if (companion.getProfession() == com.tranquoc.soulfellow.entity.CompanionProfession.FARMER
                && com.tranquoc.soulfellow.entity.CompanionPickup.isFarmItem(stack)) {
            return !stack.is(Items.BONE_MEAL);
        }
        if (companion.storeKeep(stack) >= 0) {
            return true; // nguyên liệu: cất phần dư (xem allowance)
        }
        return !companion.wantsForWork(stack) && !companion.wantsForCamp(stack);
    }

    // Mỗi món nguyên liệu được cất bao nhiêu: tổng trong túi trừ phần giữ lại. Món không có giới hạn thì không có trong bảng.
    private java.util.Map<net.minecraft.world.item.Item, Integer> allowance() {
        java.util.Map<net.minecraft.world.item.Item, Integer> total = new java.util.HashMap<>();
        java.util.Map<net.minecraft.world.item.Item, Integer> keep = new java.util.HashMap<>();
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            int k = stack.isEmpty() ? -1 : companion.storeKeep(stack);
            if (k >= 0) {
                total.merge(stack.getItem(), stack.getCount(), Integer::sum);
                keep.put(stack.getItem(), k);
            }
        }
        java.util.Map<net.minecraft.world.item.Item, Integer> out = new java.util.HashMap<>();
        total.forEach((item, n) -> out.put(item, Math.max(0, n - keep.get(item))));
        return out;
    }

    // ---------- Xét ----------

    private boolean hasFarmItems() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && category(stack) == Category.FARM && storable(companion, stack)) {
                return true;
            }
        }
        return false;
    }

    private int freeSlotsTrigger() {
        if (companion.strength(Trait.TIDY) > 0.0F) {
            return 9;
        }
        return companion.strength(Trait.MESSY) > 0.0F ? 0 : 4;
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!companion.isAtHome()) {
            awayTrip = true; // đi xa về thì dọn túi ngay
            return false;
        }
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.isQuarantined()
                || companion.isPassenger() || companion.getTarget() != null || companion.isEating()
                || companion.getCommand() != Command.FOLLOW) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || !CompanionHome.isInHome(companion, level, owner.position())) {
            return false;
        }
        int free = BagKeeper.freeSlots(companion.getBag());
        boolean due = companion.strength(Trait.MESSY) <= 0.0F
                && (awayTrip || level.getGameTime() - lastTrip >= TRIP_INTERVAL);
        boolean hasHarvest = hasFarmItems();
        // Nông sản vừa thu hoạch được cất theo chuyến riêng, không phải chờ túi gần đầy/đến hạn.
        if (free > freeSlotsTrigger() && !due && !hasHarvest) {
            return false;
        }
        chest = nextChest(level);
        if (awayTrip && chest == null) {
            tidy(companion.getBag()); // về tới nhà, không có gì phải cất: vẫn xếp lại túi
        }
        awayTrip = false;
        if (chest == null) {
            lastTrip = level.getGameTime(); // không có chỗ cất: thôi một lúc
            return false;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && ticks < GIVE_UP_TICKS && companion.getTarget() == null && !companion.isDowned()
                && companion.getCommand() == Command.FOLLOW;
    }

    @Override
    public void start() {
        ticks = 0;
        finished = false;
        stored = 0;
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        tidy(companion.getBag()); // cất xong thì xếp lại túi cho gọn
        if (companion.level() instanceof ServerLevel level) {
            lastTrip = level.getGameTime();
        }
        chest = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || chest == null) {
            finished = true;
            return;
        }
        ticks++;
        if (BlockBreaking.canHit(companion, level, chest)) {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(Vec3.atCenterOf(chest));
            deposit(level, chest);
            chest = nextChest(level);
            if (chest == null) {
                finished = true;
            }
            return;
        }
        if (ticks % 20 == 1) {
            net.minecraft.world.level.pathfinder.Path path = companion.getNavigation().createPath(chest, 1);
            if (path == null || (!path.canReach() && ticks > 20)) {
                // Rương không có đường tới (sau tường, cửa khóa...): bỏ qua rương này một lúc, sang rương khác.
                unreachableChests.put(chest.immutable(), level.getGameTime() + UNREACHABLE_TICKS);
                chest = nextChest(level);
                if (chest == null) {
                    finished = true;
                }
                return;
            }
            companion.getNavigation().moveTo(path, 1.0);
        }
    }

    private static final long UNREACHABLE_TICKS = 6000L;
    private final java.util.Map<BlockPos, Long> unreachableChests = new java.util.HashMap<>();

    private boolean chestUnreachable(ServerLevel level, BlockPos pos) {
        Long until = unreachableChests.get(pos);
        if (until == null) {
            return false;
        }
        if (level.getGameTime() >= until) {
            unreachableChests.remove(pos);
            return false;
        }
        return true;
    }

    // Xếp túi như người chơi dọn đồ: gộp các chồng cùng món, rồi xếp theo nhóm (đồ để dành, đồ ăn, vũ khí, công cụ,
    // nguyên liệu...) và tên món; ô trống dồn về cuối.
    public static void tidy(SimpleContainer bag) {
        List<ItemStack> items = new ArrayList<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            ItemStack rest = stack.copy();
            for (ItemStack have : items) {
                if (ItemStack.isSameItemSameComponents(have, rest) && have.getCount() < have.getMaxStackSize()) {
                    int move = Math.min(rest.getCount(), have.getMaxStackSize() - have.getCount());
                    have.grow(move);
                    rest.shrink(move);
                    if (rest.isEmpty()) {
                        break;
                    }
                }
            }
            if (!rest.isEmpty()) {
                items.add(rest);
            }
        }
        items.sort(java.util.Comparator.<ItemStack>comparingInt(s -> ItemKnowledge.role(s).ordinal())
                .thenComparing(s -> BuiltInRegistries.ITEM.getKey(s.getItem()).toString())
                .thenComparingInt(s -> -s.getCount()));
        for (int i = 0; i < bag.getContainerSize(); i++) {
            bag.setItem(i, i < items.size() ? items.get(i) : ItemStack.EMPTY);
        }
        bag.setChanged();
    }

    // ---------- Dùng chung cho nghề (CompanionJobGoal) ----------

    // Rương, thùng trong vùng nhà (không Rương bẫy).
    public static List<BlockPos> homeContainers(SoulfellowEntity companion, ServerLevel level) {
        List<BlockPos> list = new ArrayList<>();
        GlobalPos home = companion.getHome();
        if (home == null) {
            return list;
        }
        int r = com.tranquoc.soulfellow.config.SoulfellowConfig.get().base.radius;
        BlockPos c = home.pos();
        for (int cx = (c.getX() - r) >> 4; cx <= (c.getX() + r) >> 4; cx++) {
            for (int cz = (c.getZ() - r) >> 4; cz <= (c.getZ() + r) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                for (BlockEntity be : level.getChunk(cx, cz).getBlockEntities().values()) {
                    if (isStorage(be)
                            && !BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath().contains("trapped")
                            && be.getBlockPos().distSqr(c) <= (double) r * r) {
                        list.add(be.getBlockPos().immutable());
                    }
                }
            }
        }
        return list;
    }

    public static Category chestLabel(ServerLevel level, BlockPos chest) {
        return label(level, chest);
    }

    public static boolean chestHasAnyLabel(ServerLevel level, BlockPos chest) {
        return hasAnyLabel(level, chest);
    }

    public static ItemStack insertInto(Container container, ItemStack stack) {
        ItemStack left = insert(container, stack);
        container.setChanged();
        return left;
    }

    // ---------- Rương ----------

    // Rương cho món cần cất đầu tiên còn chỗ để; null nếu hết đồ cần cất hoặc không có chỗ.
    private BlockPos nextChest(ServerLevel level) {
        List<Target> targets = null;
        SimpleContainer bag = companion.getBag();
        int filler = fillerCount();
        java.util.Map<net.minecraft.world.item.Item, Integer> allow = allowance();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!storable(companion, stack) || (CompanionPickup.isFillerBlock(stack) && filler - stack.getCount() < FILLER_KEEP)
                    || allow.getOrDefault(stack.getItem(), 1) <= 0) {
                continue;
            }
            if (targets == null) {
                targets = chests(level);
            }
            Target t = chestFor(level, targets, stack);
            if (t != null) {
                return t.pos();
            }
        }
        return null;
    }

    private Target chestFor(ServerLevel level, List<Target> targets, ItemStack stack) {
        Category cat = category(stack);
        Target copper = null;
        Target plain = null;
        for (Target t : targets) {
            if (!(level.getBlockEntity(t.pos()) instanceof Container container) || !hasRoom(container, stack)) {
                continue;
            }
            if (t.labeled()) {
                if (label(level, t.pos()) == cat) {
                    return t;
                }
                continue;
            }
            if (t.copper() && copper == null) {
                copper = t;
            } else if (plain == null) {
                plain = t;
            }
        }
        return copper != null ? copper : plain;
    }

    // Rương, thùng trong vùng nhà (quét theo khối thực thể của các chunk quanh nhà), gần mình trước.
    private List<Target> chests(ServerLevel level) {
        List<Target> list = new ArrayList<>();
        GlobalPos home = companion.getHome();
        if (home == null) {
            return list;
        }
        int r = com.tranquoc.soulfellow.config.SoulfellowConfig.get().base.radius;
        BlockPos c = home.pos();
        for (int cx = (c.getX() - r) >> 4; cx <= (c.getX() + r) >> 4; cx++) {
            for (int cz = (c.getZ() - r) >> 4; cz <= (c.getZ() + r) >> 4; cz++) {
                if (!level.hasChunk(cx, cz)) {
                    continue;
                }
                LevelChunk chunk = level.getChunk(cx, cz);
                for (BlockEntity be : chunk.getBlockEntities().values()) {
                    if (!isStorage(be)) {
                        continue;
                    }
                    BlockPos pos = be.getBlockPos();
                    String id = BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath();
                    if (id.contains("trapped") || pos.distSqr(c) > (double) r * r || chestUnreachable(level, pos)) {
                        continue;
                    }
                    list.add(new Target(pos.immutable(), hasAnyLabel(level, pos),
                            id.contains("copper")));
                }
            }
        }
        list.sort((a, b) -> Double.compare(a.pos().distSqr(companion.blockPosition()), b.pos().distSqr(companion.blockPosition())));
        return list;
    }

    // Rương, Thùng, và Tủ (Cabinet) của Farmer's Delight / bản Delight khác (khối có kho đồ, tên có "cabinet").
    public static boolean isStorage(BlockEntity be) {
        return be instanceof ChestBlockEntity || be instanceof BarrelBlockEntity
                || be instanceof Container && BuiltInRegistries.BLOCK.getKey(be.getBlockState().getBlock()).getPath().contains("cabinet");
    }

    // Nhãn của rương: chữ trên Biển gắn sát rương (trong 1 khối quanh, kể cả trên nắp).
    private static Category label(ServerLevel level, BlockPos chest) {
        for (String text : signTexts(level, chest)) {
            Category cat = labelCategory(text);
            if (cat != null) {
                return cat;
            }
        }
        return null;
    }

    private static boolean hasAnyLabel(ServerLevel level, BlockPos chest) {
        for (String text : signTexts(level, chest)) {
            if (!text.isBlank()) {
                return true; // có chữ mà không khớp nhóm nào: rương riêng của chủ, không bỏ đồ vào
            }
        }
        return false;
    }

    private static List<String> signTexts(ServerLevel level, BlockPos chest) {
        List<String> texts = new ArrayList<>();
        for (BlockPos pos : BlockPos.betweenClosed(chest.offset(-1, -1, -1), chest.offset(1, 1, 1))) {
            if (level.getBlockEntity(pos) instanceof SignBlockEntity sign) {
                StringBuilder text = new StringBuilder();
                for (net.minecraft.world.level.block.entity.SignTextSlot slot
                        : net.minecraft.world.level.block.entity.SignTextSlot.values()) { // mặt trước, mặt sau
                    for (net.minecraft.network.chat.Component line : sign.getText(slot).getMessages(false)) {
                        text.append(line.getString()).append(' ');
                    }
                }
                texts.add(text.toString());
            }
        }
        return texts;
    }

    private static boolean hasRoom(Container container, ItemStack stack) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack in = container.getItem(i);
            if (in.isEmpty() || (ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize())) {
                return true;
            }
        }
        return false;
    }

    // Mở rương, bỏ mọi món cần cất hợp với rương này, đóng rương.
    private void deposit(ServerLevel level, BlockPos pos) {
        if (!(level.getBlockEntity(pos) instanceof Container container)) {
            return;
        }
        boolean barrel = !(container instanceof ChestBlockEntity); // Thùng, Tủ: tiếng mở Thùng
        level.playSound(null, pos, barrel ? SoundEvents.BARREL_OPEN : SoundEvents.CHEST_OPEN, SoundSource.BLOCKS, 0.5F, 1.0F);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        List<Target> targets = chests(level);
        SimpleContainer bag = companion.getBag();
        int filler = fillerCount();
        java.util.Map<net.minecraft.world.item.Item, Integer> allow = allowance();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!storable(companion, stack)) {
                continue;
            }
            Integer limit = allow.get(stack.getItem());
            if (limit != null && limit <= 0) {
                continue; // giữ lại phần cần dùng
            }
            boolean isFiller = CompanionPickup.isFillerBlock(stack);
            if (isFiller && filler - stack.getCount() < FILLER_KEEP) {
                continue;
            }
            Target t = chestFor(level, targets, stack);
            if (t == null || !t.pos().equals(pos)) {
                continue;
            }
            net.minecraft.world.item.Item item = stack.getItem();
            int offer = limit == null ? stack.getCount() : Math.min(stack.getCount(), limit);
            ItemStack left = insert(container, stack.copyWithCount(offer));
            int moved = offer - left.getCount();
            stack.shrink(moved);
            if (limit != null) {
                allow.put(item, limit - moved);
            }
            if (isFiller) {
                filler -= moved;
            }
            if (moved > 0) {
                stored += moved;
            }
        }
        container.setChanged();
        bag.setChanged();
        level.playSound(null, pos, barrel ? SoundEvents.BARREL_CLOSE : SoundEvents.CHEST_CLOSE, SoundSource.BLOCKS, 0.5F, 1.0F);
    }

    private static ItemStack insert(Container container, ItemStack stack) {
        for (int i = 0; i < container.getContainerSize() && !stack.isEmpty(); i++) {
            ItemStack in = container.getItem(i);
            if (!in.isEmpty() && ItemStack.isSameItemSameComponents(in, stack) && container.canPlaceItem(i, stack)) {
                int move = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                if (move > 0) {
                    in.grow(move);
                    stack.shrink(move);
                }
            }
        }
        for (int i = 0; i < container.getContainerSize() && !stack.isEmpty(); i++) {
            if (container.getItem(i).isEmpty() && container.canPlaceItem(i, stack)) {
                container.setItem(i, stack.copy());
                stack.setCount(0);
            }
        }
        return stack.isEmpty() ? ItemStack.EMPTY : stack;
    }

    private int fillerCount() {
        SimpleContainer bag = companion.getBag();
        int n = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (CompanionPickup.isFillerBlock(bag.getItem(i))) {
                n += bag.getItem(i).getCount();
            }
        }
        return n;
    }
}
