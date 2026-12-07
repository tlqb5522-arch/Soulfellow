package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.equipment.Equippable;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

// Tiến trình đầu game như người chơi:
//   1. tay không đấm gỗ → Ván, Que, Bàn chế tạo → Cuốc chim gỗ (không làm Kiếm gỗ);
//   2. đào đá → Cuốc chim đá, Rìu đá (vũ khí tạm), Lò nung (không làm Kiếm đá);
//   3. có đồ đá rồi, thấy quặng thì đào: Đồng (đủ làm Kiếm, Cuốc chim, Rìu và bộ giáp đồng), Sắt (tích trữ, có thỏi là
//      làm Khiên), Than (làm nhiên liệu);
//   4. nung quặng: đặt Lò nung xuống cạnh mình, bỏ quặng + nhiên liệu (Than, không có thì Ván), làm việc khác trong lúc
//      chờ, xong thì lấy thỏi, đập Lò nung mang theo (chủ đi xa thì về lấy ngay). Nhiên liệu: Than → Than củi (hết than
//      thì nung Khúc gỗ dư ra Than củi trước) → Chồi cây (khi có nhiều) → Ván dư.
// Đồ chủ đưa được tính luôn (có Cuốc chim sắt thì bỏ qua cuốc gỗ / đá / đồng...).
// Công thức đọc từ RecipeManager (CompanionCrafting.result), nên đổi theo datapack vẫn đúng.
public final class CompanionProgression {

    public enum Job { NONE, WOOD, STONE, ORE, SMELT, FURNACE, TORCHES, STAIRS, CLEAR }

    public static final int IRON_STOCK = 64;     // tích Sắt (quặng thô + thỏi) tới chừng này thì thôi đào
    public static final int COAL_STOCK = 16;
    public static final int TORCH_STOCK = 32;    // có Than / Than củi là làm Đuốc tới chừng này
    private static final int SMELT_BATCH = 16;   // mỗi lần nung tối đa chừng này quặng (đỡ tốn nhiên liệu Ván)

    private static final BlockState LOG = Blocks.OAK_LOG.defaultBlockState();
    private static final BlockState STONE_BLOCK = Blocks.STONE.defaultBlockState();
    private static final BlockState IRON_ORE = Blocks.IRON_ORE.defaultBlockState();

    public static final Predicate<ItemStack> PLANK = s -> s.is(ItemTags.WOODEN_TOOL_MATERIALS);
    public static final Predicate<ItemStack> STICK = s -> s.is(Items.STICK);
    public static final Predicate<ItemStack> STONE = s -> s.is(ItemTags.STONE_TOOL_MATERIALS);
    public static final Predicate<ItemStack> FURNACE_STONE = s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS);
    public static final Predicate<ItemStack> COPPER = s -> s.is(Items.COPPER_INGOT);
    public static final Predicate<ItemStack> IRON = s -> s.is(Items.IRON_INGOT);
    public static final Predicate<ItemStack> COAL = s -> s.is(ItemTags.COALS);
    public static final Predicate<ItemStack> SAPLING = s -> s.is(ItemTags.SAPLINGS);
    public static final int SAPLINGS_FOR_FUEL = 8;   // có từ chừng này Chồi cây thì mới đem đốt
    public static final Predicate<ItemStack> RAW_ORE = s -> s.is(Items.RAW_COPPER) || s.is(Items.RAW_IRON);

    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.HEAD, EquipmentSlot.FEET};

    private CompanionProgression() {}

    // ---------- Đánh giá đồ đang có (túi + tay) ----------

    private static List<ItemStack> allItems(SoulfellowEntity companion) {
        List<ItemStack> items = new ArrayList<>();
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            items.add(companion.getItemBySlot(slot));
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            items.add(bag.getItem(i));
        }
        return items;
    }

    // 0 = không có, 1 = cuốc gỗ / vàng, 2 = đào được Quặng sắt (đá), 3 = bằng cuốc đồng trở lên.
    public static int pickaxeLevel(SoulfellowEntity companion) {
        float copper = new ItemStack(Items.COPPER_PICKAXE).getDestroySpeed(STONE_BLOCK);
        int best = 0;
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.PICKAXES)) {
                int level = !stack.isCorrectToolForDrops(IRON_ORE) ? 1 : stack.getDestroySpeed(STONE_BLOCK) >= copper ? 3 : 2;
                best = Math.max(best, level);
            }
        }
        return best;
    }

    // 0 = không có, 1 = chậm hơn rìu đá, 2 = rìu đá, 3 = bằng rìu đồng trở lên.
    public static int axeLevel(SoulfellowEntity companion) {
        float stone = new ItemStack(Items.STONE_AXE).getDestroySpeed(LOG);
        float copper = new ItemStack(Items.COPPER_AXE).getDestroySpeed(LOG);
        int best = 0;
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.AXES)) {
                float speed = stack.getDestroySpeed(LOG);
                best = Math.max(best, speed >= copper ? 3 : speed >= stone ? 2 : 1);
            }
        }
        return best;
    }

    // Có kiếm từ đồng trở lên chưa (Kiếm gỗ, đá, vàng không tính: chưa có thì đánh bằng Rìu đá).
    public static boolean hasGoodSword(SoulfellowEntity companion) {
        ItemStack copper = new ItemStack(Items.COPPER_SWORD);
        double copperBonus = attackBonus(copper);
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.SWORDS) && attackBonus(stack) >= copperBonus
                    && stack.getMaxDamage() >= copper.getMaxDamage()) {
                return true;
            }
        }
        return false;
    }

    private static double attackBonus(ItemStack stack) {
        return modifierSum(stack, EquipmentSlot.MAINHAND, true);
    }

    private static double modifierSum(ItemStack stack, EquipmentSlot slot, boolean attack) {
        if (stack.isEmpty()) {
            return 0.0;
        }
        double[] sum = {0.0};
        stack.forEachModifier(slot, (attribute, modifier) -> {
            if (attribute.is(attack ? Attributes.ATTACK_DAMAGE : Attributes.ARMOR)) {
                sum[0] += modifier.amount();
            }
        });
        return sum[0];
    }

    private static ItemStack copperArmor(EquipmentSlot slot) {
        return new ItemStack(switch (slot) {
            case HEAD -> Items.COPPER_HELMET;
            case CHEST -> Items.COPPER_CHESTPLATE;
            case LEGS -> Items.COPPER_LEGGINGS;
            default -> Items.COPPER_BOOTS;
        });
    }

    private static int copperArmorCost(EquipmentSlot slot) {
        return switch (slot) {
            case HEAD -> 5;
            case CHEST -> 8;
            case LEGS -> 7;
            default -> 4;
        };
    }

    // Ô giáp này đã có món (đang mặc hoặc trong túi) tốt bằng giáp đồng chưa.
    // Có sẵn chính món giáp đồng đó thì luôn tính là đủ (không so chỉ số, tránh làm trùng khi mod khác đổi chỉ số giáp).
    public static boolean armorCovered(SoulfellowEntity companion, EquipmentSlot slot) {
        Item copperPiece = copperArmor(slot).getItem();
        double copper = modifierSum(copperArmor(slot), slot, false);
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(copperPiece)) {
                return true;
            }
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (equippable != null && equippable.slot() == slot && modifierSum(stack, slot, false) >= copper - 1.0E-3) {
                return true;
            }
        }
        return false;
    }

    // Trong túi đã có món mặc được vào ô này chưa (để chờ tự mặc, không làm thêm).
    private static boolean spareArmorInBag(SoulfellowEntity companion, EquipmentSlot slot) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            Equippable equippable = bag.getItem(i).get(DataComponents.EQUIPPABLE);
            if (equippable != null && equippable.slot() == slot) {
                return true;
            }
        }
        return false;
    }

    // Beta 1: Khiên vỡ thì làm lại (mọi com, kể cả Hộ vệ không làm việc ban ngày): 1 thỏi Sắt + 6 Ván, cần Bàn chế tạo.
    public static ItemStack craftShieldIfMissing(SoulfellowEntity companion, ServerLevel level) {
        if (hasShield(companion) || count(companion, IRON) < 1) {
            return ItemStack.EMPTY;
        }
        return craft(companion, level, "MIMMMM M ", 3, 3, PLANK, IRON, s -> s.has(DataComponents.BLOCKS_ATTACKS));
    }

    // Xô rỗng, Xô nước hoặc Xô tuyết bột.
    public static boolean hasBucket(SoulfellowEntity companion) {
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(Items.BUCKET) || stack.is(Items.WATER_BUCKET) || stack.is(Items.POWDER_SNOW_BUCKET)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasShield(SoulfellowEntity companion) {
        for (ItemStack stack : allItems(companion)) {
            if (stack.has(DataComponents.BLOCKS_ATTACKS)) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasFurnaceItem(SoulfellowEntity companion) {
        return count(companion, s -> s.is(Items.FURNACE)) > 0;
    }

    public static boolean hasFurnace(SoulfellowEntity companion) {
        return hasFurnaceItem(companion) || companion.getWorkFurnace() != null;
    }

    private static boolean hasTable(SoulfellowEntity companion) {
        return count(companion, s -> s.is(Items.CRAFTING_TABLE)) > 0;
    }

    private static int count(SoulfellowEntity companion, Predicate<ItemStack> match) {
        return CompanionCrafting.count(companion.getBag(), match);
    }

    // Đồ đá xong: Cuốc chim đá, Rìu đá, Lò nung.
    public static boolean stoneAgeDone(SoulfellowEntity companion) {
        return pickaxeLevel(companion) >= 2 && axeLevel(companion) >= 2 && hasFurnace(companion);
    }

    // ---------- Còn thiếu gì ----------

    // Số thỏi Đồng còn cần cho Kiếm, Cuốc chim, Rìu và bộ giáp đồng.
    public static int copperNeeded(SoulfellowEntity companion) {
        int n = 0;
        if (!hasGoodSword(companion)) n += 2;
        if (pickaxeLevel(companion) < 3) n += 3;
        if (axeLevel(companion) < 3) n += 3;
        for (EquipmentSlot slot : ARMOR) {
            if (!armorCovered(companion, slot)) {
                n += copperArmorCost(slot);
            }
        }
        return n;
    }

    // Đồng còn thiếu sau khi tính cả thỏi, quặng thô và đồ đang nung.
    public static int copperShort(SoulfellowEntity companion) {
        int have = count(companion, COPPER) + count(companion, s -> s.is(Items.RAW_COPPER))
                + inFurnace(companion, Items.RAW_COPPER) + inFurnace(companion, Items.COPPER_INGOT);
        return Math.max(0, copperNeeded(companion) - have);
    }

    public static int ironStock(SoulfellowEntity companion) {
        return count(companion, IRON) + count(companion, s -> s.is(Items.RAW_IRON))
                + inFurnace(companion, Items.RAW_IRON) + inFurnace(companion, Items.IRON_INGOT);
    }

    private static int inFurnace(SoulfellowEntity companion, Item item) {
        AbstractFurnaceBlockEntity furnace = placedFurnace(companion);
        if (furnace == null) {
            return 0;
        }
        int n = 0;
        for (int slot = 0; slot < 3; slot++) {
            if (furnace.getItem(slot).is(item)) {
                n += furnace.getItem(slot).getCount();
            }
        }
        return n;
    }

    public static boolean wantsCopper(SoulfellowEntity companion) {
        return copperShort(companion) > 0;
    }

    public static boolean wantsIron(SoulfellowEntity companion) {
        return ironStock(companion) < IRON_STOCK;
    }

    public static boolean wantsCoal(SoulfellowEntity companion) {
        return count(companion, COAL) < COAL_STOCK;
    }

    private static int sticksNeeded(SoulfellowEntity companion) {
        int pick = pickaxeLevel(companion);
        int axe = axeLevel(companion);
        int n = 0;
        if (pick < 1) n += 2;
        if (pick < 2) n += 2;
        if (axe < 2) n += 2;
        if (!hasGoodSword(companion)) n += 1;
        if (pick < 3) n += 2;
        if (axe < 3) n += 2;
        return n;
    }

    // Ván cần cho đồ (kể cả Ván xẻ Que, làm Bàn, làm Khiên khi đã có Sắt), trừ Que đã có.
    public static int planksForTools(SoulfellowEntity companion) {
        int n = hasTable(companion) ? 0 : 4;
        if (pickaxeLevel(companion) < 1) n += 3;
        if (!hasShield(companion) && ironStock(companion) > 0) n += 6;
        int sticks = Math.max(0, sticksNeeded(companion) - count(companion, STICK));
        n += (sticks + 3) / 4 * 2; // 2 Ván → 4 Que
        return n;
    }

    // Ván làm nhiên liệu cho mẻ nung kế (khi không đủ Than): mỗi Ván nung được 1,5 món.
    private static int planksForFuel(SoulfellowEntity companion) {
        int raw = Math.min(SMELT_BATCH, count(companion, RAW_ORE));
        int saplings = count(companion, SAPLING) >= SAPLINGS_FOR_FUEL ? count(companion, SAPLING) / 2 : 0;
        int coveredByCoal = count(companion, COAL) * 8 + saplings;
        int left = raw - coveredByCoal;
        return left <= 0 ? 0 : (left * 2 + 2) / 3;
    }

    private static int woodAvailable(SoulfellowEntity companion) {
        return count(companion, PLANK) + 4 * count(companion, s -> s.is(ItemTags.LOGS));
    }

    public static int stoneNeeded(SoulfellowEntity companion) {
        int n = 0;
        if (pickaxeLevel(companion) < 2) n += 3;
        if (axeLevel(companion) < 2) n += 3;
        if (!hasFurnace(companion)) n += 8;
        return n;
    }

    // Việc cần làm tiếp. ORE chỉ là "đang muốn quặng": CompanionWorkGoal chỉ đào quặng nhìn thấy được.
    public static Job nextJob(SoulfellowEntity companion) {
        if (furnaceNeedsService(companion)) {
            return Job.FURNACE;
        }
        if (woodAvailable(companion) < planksForTools(companion) + planksForFuel(companion)) {
            return Job.WOOD;
        }
        if (pickaxeLevel(companion) >= 1 && count(companion, STONE) < stoneNeeded(companion)) {
            return Job.STONE;
        }
        if (hasFurnaceItem(companion) && companion.getWorkFurnace() == null && count(companion, RAW_ORE) > 0
                && fuelCapacity(companion) >= 1) {
            return Job.SMELT;
        }
        if (stoneAgeDone(companion) && (wantsCopper(companion) || wantsIron(companion) || wantsCoal(companion))) {
            return Job.ORE;
        }
        return Job.NONE;
    }

    // Đủ cả bộ: đồ đá, đồ đồng (kiếm, cuốc, rìu, giáp) và Khiên.
    public static boolean isDone(SoulfellowEntity companion) {
        return stoneAgeDone(companion) && copperNeeded(companion) == 0 && hasShield(companion);
    }

    // ---------- Chế đồ ----------

    // Làm món kế tiếp làm được ngay, theo thứ tự người chơi hay làm. Trả về món vừa làm (để báo chủ), hoặc trống.
    public static ItemStack craftNext(SoulfellowEntity companion, ServerLevel level) {
        ItemStack made;
        // Đuốc trước hết: có Than / Than củi là làm ngay (trước cả khi đem than đi nung).
        if (!(made = craftTorches(companion, level)).isEmpty()) {
            return made;
        }
        if (pickaxeLevel(companion) < 1
                && !(made = craft(companion, level, "MMM S  S ", 3, 3, PLANK, null, s -> s.is(ItemTags.PICKAXES))).isEmpty()) {
            return made;
        }
        if (pickaxeLevel(companion) < 2
                && !(made = craft(companion, level, "MMM S  S ", 3, 3, STONE, null, s -> s.is(ItemTags.PICKAXES))).isEmpty()) {
            return made;
        }
        if (axeLevel(companion) < 2
                && !(made = craft(companion, level, "MMMS S", 2, 3, STONE, null, s -> s.is(ItemTags.AXES))).isEmpty()) {
            return made;
        }
        if (!hasFurnace(companion)
                && !(made = craft(companion, level, "MMMM MMMM", 3, 3, FURNACE_STONE, null, s -> s.is(Items.FURNACE))).isEmpty()) {
            return made;
        }
        if (!hasGoodSword(companion)
                && !(made = craft(companion, level, "MMS", 1, 3, COPPER, null, s -> s.is(ItemTags.SWORDS))).isEmpty()) {
            return made;
        }
        if (pickaxeLevel(companion) < 3
                && !(made = craft(companion, level, "MMM S  S ", 3, 3, COPPER, null, s -> s.is(ItemTags.PICKAXES))).isEmpty()) {
            return made;
        }
        if (axeLevel(companion) < 3
                && !(made = craft(companion, level, "MMMS S", 2, 3, COPPER, null, s -> s.is(ItemTags.AXES))).isEmpty()) {
            return made;
        }
        for (EquipmentSlot slot : ARMOR) {
            if (armorCovered(companion, slot) || spareArmorInBag(companion, slot)) {
                continue;
            }
            Item piece = copperArmor(slot).getItem();
            String pattern = switch (slot) {
                case CHEST -> "M MMMMMMM";
                case LEGS -> "MMMM MM M";
                case HEAD -> "MMMM M";
                default -> "M MM M";
            };
            int h = slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS ? 3 : 2;
            if (!(made = craft(companion, level, pattern, 3, h, COPPER, null, s -> s.is(piece))).isEmpty()) {
                return made;
            }
        }
        if (!hasShield(companion)
                && !(made = craft(companion, level, "MIMMMM M ", 3, 3, PLANK, IRON, s -> s.has(DataComponents.BLOCKS_ATTACKS))).isEmpty()) {
            return made;
        }
        // Beta 1: có Khiên rồi, dư 3 thỏi Sắt thì làm Xô (múc nước để dập lửa, chống rơi).
        if (hasShield(companion) && !hasBucket(companion) && count(companion, IRON) >= 3
                && !(made = craft(companion, level, "M M M ", 3, 2, IRON, null, s -> s.is(Items.BUCKET))).isEmpty()) {
            return made;
        }
        // Beta 1: công cụ Sắt rồi Kim cương cho chính com (giáp thì để Thợ rèn giáp ở nhà làm).
        // Luôn chừa Sắt cho Khiên (1) và Xô (3) nếu còn thiếu.
        if (!(made = craftToolUpgrades(companion, level)).isEmpty()) {
            return made;
        }
        // Beta 1: luôn giữ 1 Thuyền (chống rơi, theo chủ qua sông biển) khi gỗ còn dư.
        if (countBoats(companion) == 0 && woodAvailable(companion) - planksForTools(companion) >= 5
                && !(made = craft(companion, level, "M MMMM", 3, 2, PLANK, null,
                        st -> st.getItem() instanceof net.minecraft.world.item.BoatItem)).isEmpty()) {
            return made;
        }
        return ItemStack.EMPTY;
    }

    // Kéo chỉ làm khi cần (cần Len mà có Cừu gần): 2 Sắt, làm trong túi.
    // Sắt ưu tiên cho đồ cần thiết trước: Khiên (1), Xô (3), Cuốc chim sắt (3), Kiếm sắt (2), Rìu sắt (3) còn thiếu.
    public static ItemStack craftShearsIfNeeded(SoulfellowEntity companion, ServerLevel level) {
        if (count(companion, st -> st.is(Items.SHEARS)) > 0) {
            return ItemStack.EMPTY;
        }
        int keep = (hasShield(companion) ? 0 : 1) + (hasBucket(companion) ? 0 : 3)
                + (hasAtLeast(companion, ItemTags.PICKAXES, Items.IRON_PICKAXE) ? 0 : 3)
                + (hasAtLeast(companion, ItemTags.SWORDS, Items.IRON_SWORD) ? 0 : 2)
                + (hasAtLeast(companion, ItemTags.AXES, Items.IRON_AXE) ? 0 : 3);
        if (count(companion, IRON) < 2 + keep) {
            return ItemStack.EMPTY;
        }
        return craft(companion, level, " MM ", 2, 2, IRON, null, st -> st.is(Items.SHEARS));
    }

    // Thợ nuôi ong: 3 Thủy tinh hình chữ V → 3 Chai thủy tinh (cần Bàn chế tạo).
    public static ItemStack craftGlassBottles(SoulfellowEntity companion, ServerLevel level) {
        return craft(companion, level, "M M M ", 3, 2, st -> st.is(Items.GLASS), null, st -> st.is(Items.GLASS_BOTTLE));
    }

    // Cuốc làm ruộng khi được nhờ: chưa có Cuốc nào thì chế Cuốc đá (có Đá cuội), không thì Cuốc gỗ.
    public static ItemStack craftHoeIfMissing(SoulfellowEntity companion, ServerLevel level) {
        if (companion.getMainHandItem().is(ItemTags.HOES) || companion.getOffhandItem().is(ItemTags.HOES)
                || count(companion, st -> st.is(ItemTags.HOES)) > 0) {
            return ItemStack.EMPTY;
        }
        ItemStack made = craft(companion, level, "MM S S", 2, 3, STONE, null, st -> st.is(ItemTags.HOES));
        if (made.isEmpty()) {
            made = craft(companion, level, "MM S S", 2, 3, PLANK, null, st -> st.is(ItemTags.HOES));
        }
        return made;
    }

    private static int countBoats(SoulfellowEntity companion) {
        return count(companion, st -> st.getItem() instanceof net.minecraft.world.item.BoatItem);
    }

    private static final Predicate<ItemStack> DIAMOND = st -> st.is(Items.DIAMOND);

    private static ItemStack craftToolUpgrades(SoulfellowEntity companion, ServerLevel level) {
        int reserve = (hasShield(companion) ? 0 : 1) + (hasBucket(companion) ? 0 : 3);
        ItemStack made;
        Object[][] tiers = {
                {IRON, Items.IRON_PICKAXE, Items.IRON_SWORD, Items.IRON_AXE, reserve},
                {DIAMOND, Items.DIAMOND_PICKAXE, Items.DIAMOND_SWORD, Items.DIAMOND_AXE, 0}};
        for (Object[] tier : tiers) {
            @SuppressWarnings("unchecked")
            Predicate<ItemStack> mat = (Predicate<ItemStack>) tier[0];
            int keep = (int) tier[4];
            if (!hasAtLeast(companion, ItemTags.PICKAXES, (Item) tier[1]) && count(companion, mat) >= 3 + keep
                    && !(made = craft(companion, level, "MMM S  S ", 3, 3, mat, null, st -> st.is((Item) tier[1]))).isEmpty()) {
                return made;
            }
            if (!hasAtLeast(companion, ItemTags.SWORDS, (Item) tier[2]) && count(companion, mat) >= 2 + keep
                    && !(made = craft(companion, level, "MMS", 1, 3, mat, null, st -> st.is((Item) tier[2]))).isEmpty()) {
                return made;
            }
            if (!hasAtLeast(companion, ItemTags.AXES, (Item) tier[3]) && count(companion, mat) >= 3 + keep
                    && !(made = craft(companion, level, "MMMS S", 2, 3, mat, null, st -> st.is((Item) tier[3]))).isEmpty()) {
                return made;
            }
        }
        return ItemStack.EMPTY;
    }

    // Đã có công cụ loại này tốt bằng món mẫu chưa (cuốc, rìu so tốc độ đào; kiếm so sát thương).
    private static boolean hasAtLeast(SoulfellowEntity companion, net.minecraft.tags.TagKey<Item> tag, Item reference) {
        ItemStack ref = new ItemStack(reference);
        for (ItemStack stack : allItems(companion)) {
            if (!stack.is(tag)) {
                continue;
            }
            boolean good = tag == ItemTags.SWORDS ? attackBonus(stack) >= attackBonus(ref) - 1.0E-3
                    : stack.getDestroySpeed(tag == ItemTags.AXES ? LOG : STONE_BLOCK)
                            >= ref.getDestroySpeed(tag == ItemTags.AXES ? LOG : STONE_BLOCK) - 1.0E-3;
            if (good) {
                return true;
            }
        }
        return false;
    }

    public static int torchCount(SoulfellowEntity companion) {
        int n = count(companion, s -> s.is(Items.TORCH));
        return companion.getOffhandItem().is(Items.TORCH) ? n + companion.getOffhandItem().getCount() : n;
    }

    // 1 Than / Than củi trên 1 Que → 4 Đuốc (công thức 1x2, làm trong túi). Que dùng Que sẵn có hoặc Ván dư,
    // không đụng phần gỗ để làm đồ.
    private static ItemStack craftTorches(SoulfellowEntity companion, ServerLevel level) {
        if (torchCount(companion) >= TORCH_STOCK || count(companion, COAL) == 0) {
            return ItemStack.EMPTY;
        }
        boolean stickSpare = count(companion, STICK) > sticksNeeded(companion);
        if (!stickSpare) {
            int spare = woodAvailable(companion) - planksForTools(companion);
            if (spare < 2 || !makeSticks(companion, level, count(companion, STICK) + 1)) {
                return ItemStack.EMPTY;
            }
        }
        ItemStack coal = CompanionCrafting.findStack(companion.getBag(), COAL).copyWithCount(1);
        ItemStack torches = CompanionCrafting.result(level, 1, 2, List.of(coal, new ItemStack(Items.STICK)));
        if (!torches.is(Items.TORCH)
                || !CompanionCrafting.take(companion.getBag(), s -> ItemStack.isSameItemSameComponents(s, coal), 1)
                || !CompanionCrafting.take(companion.getBag(), STICK, 1)) {
            return ItemStack.EMPTY;
        }
        CompanionCrafting.give(companion, torches);
        return torches.copy();
    }

    // Lửa trại: 3 Que, 1 Than / Than củi, 3 Khúc gỗ đốt được. Cần Bàn chế tạo. Đã có trong túi thì thôi.
    public static boolean craftCampfire(SoulfellowEntity companion, ServerLevel level) {
        if (count(companion, s -> s.is(Items.CAMPFIRE)) > 0) {
            return true;
        }
        return !craft(companion, level, " S SISMMM", 3, 3, s -> s.is(ItemTags.LOGS_THAT_BURN), COAL,
                s -> s.is(Items.CAMPFIRE)).isEmpty();
    }

    // pattern: M = vật liệu chính, I = vật liệu phụ, S = Que, dấu cách = ô trống; đọc theo hàng.
    private static ItemStack craft(SoulfellowEntity companion, ServerLevel level, String pattern, int w, int h,
                                   Predicate<ItemStack> main, Predicate<ItemStack> extra, Predicate<ItemStack> expect) {
        SimpleContainer bag = companion.getBag();
        Map<Character, Predicate<ItemStack>> keys = new LinkedHashMap<>();
        keys.put('M', main);
        if (extra != null) {
            keys.put('I', extra);
        }
        keys.put('S', STICK);
        int mats = (int) pattern.chars().filter(c -> c == 'M').count();
        int extras = (int) pattern.chars().filter(c -> c == 'I').count();
        int sticks = (int) pattern.chars().filter(c -> c == 'S').count();
        boolean big = w > 2 || h > 2;
        // Kiểm tra vật liệu không phải gỗ trước, để không xẻ gỗ vô ích.
        if (main != PLANK && count(companion, main) < mats) {
            return ItemStack.EMPTY;
        }
        if (extra != null && count(companion, extra) < extras) {
            return ItemStack.EMPTY;
        }
        // Ván xẻ từ Khúc gỗ khi thiếu (công thức 1x1, làm trong túi được).
        int plankNeed = (main == PLANK ? mats : 0)
                + (sticks > count(companion, STICK) ? 2 : 0)
                + (big && !hasTable(companion) && !CompanionCrafting.tableNearby(companion, level) ? 4 : 0);
        if (plankNeed > 0 && !makePlanks(companion, level, plankNeed)) {
            return ItemStack.EMPTY;
        }
        if (sticks > 0 && !makeSticks(companion, level, sticks)) {
            return ItemStack.EMPTY;
        }
        if (big && !CompanionCrafting.ensureTable(companion, level)) {
            return ItemStack.EMPTY;
        }
        if (count(companion, main) < mats) {
            return ItemStack.EMPTY;
        }
        List<ItemStack> grid = new ArrayList<>(w * h);
        List<ItemStack> used = new ArrayList<>();
        for (char c : pattern.toCharArray()) {
            Predicate<ItemStack> match = keys.get(c);
            ItemStack cell = match == null ? ItemStack.EMPTY : pickOne(bag, match, used);
            if (match != null && cell.isEmpty()) {
                return ItemStack.EMPTY;
            }
            grid.add(cell);
        }
        ItemStack result = CompanionCrafting.result(level, w, h, grid);
        if (result.isEmpty() || !expect.test(result)) {
            return ItemStack.EMPTY;
        }
        for (ItemStack u : used) {
            CompanionCrafting.take(bag, s -> ItemStack.isSameItemSameComponents(s, u), 1);
        }
        CompanionCrafting.give(companion, result);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return result.copy();
    }

    // Chọn 1 món cho một ô, ưu tiên chồng đã dùng (công thức theo thẻ nên trộn loại cũng được).
    private static ItemStack pickOne(SimpleContainer bag, Predicate<ItemStack> match, List<ItemStack> used) {
        ItemStack fallback = ItemStack.EMPTY;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || !match.test(stack)) {
                continue;
            }
            int total = CompanionCrafting.count(bag, s -> ItemStack.isSameItemSameComponents(s, stack));
            long taken = used.stream().filter(u -> ItemStack.isSameItemSameComponents(u, stack)).count();
            if (taken >= total) {
                continue;
            }
            if (taken > 0) {
                fallback = stack; // cùng loại với ô trước: dùng luôn
                break;
            }
            if (fallback.isEmpty()) {
                fallback = stack;
            }
        }
        if (fallback.isEmpty()) {
            return ItemStack.EMPTY;
        }
        ItemStack one = fallback.copyWithCount(1);
        used.add(one);
        return one.copy();
    }

    // Xẻ Khúc gỗ đến khi có ít nhất `amount` Ván.
    public static boolean makePlanks(SoulfellowEntity companion, ServerLevel level, int amount) {
        SimpleContainer bag = companion.getBag();
        while (CompanionCrafting.count(bag, PLANK) < amount) {
            ItemStack log = CompanionCrafting.findStack(bag, s -> s.is(ItemTags.LOGS));
            if (log == null) {
                return false;
            }
            ItemStack planks = CompanionCrafting.result(level, 1, 1, List.of(log.copyWithCount(1)));
            if (planks.isEmpty() || !PLANK.test(planks)) {
                return false;
            }
            log.shrink(1);
            CompanionCrafting.give(companion, planks);
        }
        return true;
    }

    // Que: 2 Ván dọc → 4 Que (công thức 1x2, làm trong túi được).
    public static boolean makeSticks(SoulfellowEntity companion, ServerLevel level, int amount) {
        SimpleContainer bag = companion.getBag();
        while (CompanionCrafting.count(bag, STICK) < amount) {
            if (!makePlanks(companion, level, 2)) {
                return false;
            }
            List<ItemStack> used = new ArrayList<>();
            ItemStack a = pickOne(bag, PLANK, used);
            ItemStack b = pickOne(bag, PLANK, used);
            ItemStack sticks = CompanionCrafting.result(level, 1, 2, List.of(a, b));
            if (a.isEmpty() || b.isEmpty() || !sticks.is(Items.STICK)) {
                return false;
            }
            for (ItemStack u : used) {
                CompanionCrafting.take(bag, s -> ItemStack.isSameItemSameComponents(s, u), 1);
            }
            CompanionCrafting.give(companion, sticks);
        }
        return true;
    }

    // ---------- Nung quặng ----------

    // Số món nung được bằng nhiên liệu đang có: Than / Than củi 8 món, Chồi cây 0,5 món (khi có nhiều), Ván 1,5 món
    // (chỉ tính Ván dư sau khi chừa cho đồ).
    public static int fuelCapacity(SoulfellowEntity companion) {
        int spare = Math.max(0, woodAvailable(companion) - planksForTools(companion));
        int saplings = count(companion, SAPLING) >= SAPLINGS_FOR_FUEL ? count(companion, SAPLING) / 2 : 0;
        return count(companion, COAL) * 8 + saplings + spare * 3 / 2;
    }

    public static AbstractFurnaceBlockEntity placedFurnace(SoulfellowEntity companion) {
        BlockPos pos = companion.getWorkFurnace();
        Level level = companion.level();
        if (pos == null || !level.isLoaded(pos)) {
            return null;
        }
        return level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity furnace ? furnace : null;
    }

    // Lò đã đặt: xong hết, hết nhiên liệu, ô ra đầy, hoặc chủ đang đi xa lò thì phải tới lấy.
    public static boolean furnaceNeedsService(SoulfellowEntity companion) {
        BlockPos pos = companion.getWorkFurnace();
        if (pos == null || companion.distanceToSqr(Vec3.atCenterOf(pos)) > 32.0 * 32.0
                || !companion.level().isLoaded(pos)) {
            return false;
        }
        AbstractFurnaceBlockEntity furnace = placedFurnace(companion);
        if (furnace == null) {
            companion.setWorkFurnace(null); // ai đó đã đập lò
            return false;
        }
        return furnaceDone(furnace) || ownerLeavingFurnace(companion);
    }

    public static boolean furnaceDone(AbstractFurnaceBlockEntity furnace) {
        ItemStack input = furnace.getItem(0);
        boolean lit = furnace.getBlockState().hasProperty(AbstractFurnaceBlock.LIT)
                && furnace.getBlockState().getValue(AbstractFurnaceBlock.LIT);
        boolean stalled = !input.isEmpty() && furnace.getItem(1).isEmpty() && !lit;
        return input.isEmpty() || stalled || furnace.getItem(2).getCount() >= furnace.getItem(2).getMaxStackSize();
    }

    public static boolean ownerLeavingFurnace(SoulfellowEntity companion) {
        Player owner = companion.getOwnerPlayer();
        BlockPos pos = companion.getWorkFurnace();
        double range = SoulfellowConfig.get().work.ownerRange - 4.0;
        return owner != null && pos != null && (owner.level() != companion.level()
                || owner.distanceToSqr(Vec3.atCenterOf(pos)) > range * range);
    }

    // Đặt Lò nung ở ô trống cạnh mình rồi bỏ quặng và nhiên liệu vào. Trả về true nếu đã đặt.
    public static boolean placeFurnace(SoulfellowEntity companion, ServerLevel level) {
        BlockPos spot = findFurnaceSpot(companion, level);
        if (spot == null || !CompanionCrafting.take(companion.getBag(), s -> s.is(Items.FURNACE), 1)) {
            return false;
        }
        BlockState state = Blocks.FURNACE.defaultBlockState()
                .setValue(AbstractFurnaceBlock.FACING, companion.getDirection().getOpposite());
        level.setBlock(spot, state, 3);
        level.gameEvent(GameEvent.BLOCK_PLACE, spot, GameEvent.Context.of(companion, state));
        level.playSound(null, spot, state.getSoundType().getPlaceSound(), SoundSource.BLOCKS,
                (state.getSoundType().getVolume() + 1.0F) / 2.0F, state.getSoundType().getPitch() * 0.8F);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.setWorkFurnace(spot);
        AbstractFurnaceBlockEntity furnace = placedFurnace(companion);
        if (furnace != null) {
            loadFurnace(companion, level, furnace);
        }
        return true;
    }

    private static BlockPos findFurnaceSpot(SoulfellowEntity companion, ServerLevel level) {
        BlockPos feet = companion.blockPosition();
        Player owner = companion.getOwnerPlayer();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-2, -1, -2), feet.offset(2, 1, 2))) {
            if (pos.getX() == feet.getX() && pos.getZ() == feet.getZ()) {
                continue; // không đặt vào chỗ mình đứng
            }
            if (owner != null && (pos.equals(owner.blockPosition()) || pos.equals(owner.blockPosition().above()))) {
                continue;
            }
            // Trống, hoặc cỏ / hoa (đặt Lò nung thì cỏ mất, hoa đập đi trước như người chơi).
            if (!com.tranquoc.soulfellow.ai.BlockBreaking.freeToPlace(level, pos)
                    || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    // Bỏ quặng (Đồng trước nếu còn thiếu đồ đồng) và đủ nhiên liệu cho mẻ đó. Hết Than / Than củi mà còn gỗ dư thì
    // nung Khúc gỗ ra Than củi trước (1 khúc → 1 Than củi nung được 8 món, lợi hơn đốt Ván). Trả về true nếu có bỏ gì vào.
    public static boolean loadFurnace(SoulfellowEntity companion, ServerLevel level, AbstractFurnaceBlockEntity furnace) {
        SimpleContainer bag = companion.getBag();
        ItemStack input = furnace.getItem(0);
        int rawOre = count(companion, RAW_ORE);
        Item chosen;
        int room;
        if (!input.isEmpty()) {
            chosen = input.getItem();
            room = input.is(ItemTags.LOGS) ? 0 : Math.max(0, SMELT_BATCH - input.getCount());
        } else if (rawOre > 0 && count(companion, COAL) == 0 && charcoalLogs(companion) > 0) {
            ItemStack log = CompanionCrafting.findStack(bag, s -> s.is(ItemTags.LOGS));
            chosen = log.getItem();
            room = charcoalLogs(companion);
        } else if (count(companion, s -> s.is(Items.RAW_COPPER)) > 0
                && (wantsCopper(companion) || count(companion, s -> s.is(Items.RAW_IRON)) == 0)) {
            chosen = Items.RAW_COPPER;
            room = SMELT_BATCH;
        } else if (count(companion, s -> s.is(Items.RAW_IRON)) > 0) {
            chosen = Items.RAW_IRON;
            room = SMELT_BATCH;
        } else {
            return false;
        }
        final Item raw = chosen;
        int amount = Math.min(count(companion, s -> s.is(raw)), room);
        // Khúc gỗ đem nung lấy ra khỏi túi trước, để phần nhiên liệu Ván không xẻ mất.
        if (amount > 0 && !CompanionCrafting.take(bag, s -> s.is(raw), amount)) {
            amount = 0;
        }
        int covered = fuelHalves(furnace.getItem(1));
        int toCover = (input.getCount() + amount) * 2 - covered;
        boolean changed = false;
        if (toCover > 0) {
            int added = addFuel(companion, level, furnace, toCover);
            changed = added > 0;
            if (added < toCover) {
                int cut = Math.min(amount, (toCover - added + 1) / 2);
                if (cut > 0) {
                    CompanionCrafting.give(companion, new ItemStack(raw, cut)); // không đủ nhiên liệu: cất lại
                    amount -= cut;
                }
            }
        }
        if (amount > 0) {
            furnace.setItem(0, new ItemStack(raw, input.getCount() + amount));
            changed = true;
        }
        if (changed) {
            furnace.setChanged();
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        return changed;
    }

    // Số Khúc gỗ (cùng loại) nên đốt ra Than củi: đủ Than củi cho mẻ quặng kế, không đụng phần gỗ để làm đồ.
    public static int charcoalLogs(SoulfellowEntity companion) {
        ItemStack log = CompanionCrafting.findStack(companion.getBag(), s -> s.is(ItemTags.LOGS));
        if (log == null) {
            return 0;
        }
        int need = (Math.min(SMELT_BATCH, count(companion, RAW_ORE)) + 7) / 8;
        int spare = Math.max(0, woodAvailable(companion) - planksForTools(companion));
        int sameType = count(companion, s -> s.is(log.getItem()));
        // mỗi khúc: 4 Ván mất đi + chừng 1 Ván (hoặc 2 Chồi cây) để nung nó
        int bySpare = count(companion, SAPLING) >= SAPLINGS_FOR_FUEL ? spare / 4 : spare / 5;
        return Math.max(0, Math.min(need, Math.min(sameType, bySpare)));
    }

    // Nhiên liệu tính theo nửa món: Than / Than củi 16, Ván / Khúc gỗ 3, Chồi cây 1.
    public static int fuelHalves(ItemStack stack) {
        if (stack.isEmpty()) {
            return 0;
        }
        int per = COAL.test(stack) ? 16 : SAPLING.test(stack) ? 1 : 3;
        return stack.getCount() * per;
    }

    // Thêm nhiên liệu theo thứ tự: Than → Than củi → Chồi cây (khi có nhiều) → Ván dư. Ô nhiên liệu đang có loại nào
    // thì chỉ thêm đúng loại đó (một ô một loại như người chơi). Trả về số nửa món đã thêm.
    public static int addFuel(SoulfellowEntity companion, ServerLevel level, AbstractFurnaceBlockEntity furnace, int halves) {
        ItemStack slot = furnace.getItem(1);
        int added = 0;
        for (FuelKind kind : FuelKind.values()) {
            if (added >= halves) {
                break;
            }
            if (!slot.isEmpty() && !kind.match.test(slot)) {
                continue;
            }
            if (kind == FuelKind.SAPLING && slot.isEmpty() && count(companion, SAPLING) < SAPLINGS_FOR_FUEL) {
                continue; // vài chồi lẻ thì thôi, chưa đáng
            }
            if (kind == FuelKind.PLANK) {
                int spare = Math.max(0, woodAvailable(companion) - planksForTools(companion));
                if (spare <= 0) {
                    continue;
                }
                makePlanks(companion, level, planksForTools(companion) + Math.min(spare, (halves - added + 2) / 3));
            }
            ItemStack source = slot.isEmpty() ? CompanionCrafting.findStack(companion.getBag(), kind.match) : slot;
            if (source == null) {
                continue;
            }
            ItemStack one = source.copyWithCount(1);
            int per = fuelHalves(one);
            int want = (halves - added + per - 1) / per;
            int have = count(companion, s -> ItemStack.isSameItemSameComponents(s, one));
            if (kind == FuelKind.PLANK) {
                have = Math.min(have, Math.max(0, count(companion, PLANK) - planksForTools(companion)));
            }
            int n = Math.min(want, Math.min(have, one.getMaxStackSize() - slot.getCount()));
            if (n <= 0 || !CompanionCrafting.take(companion.getBag(), s -> ItemStack.isSameItemSameComponents(s, one), n)) {
                continue;
            }
            slot = one.copyWithCount(slot.getCount() + n);
            furnace.setItem(1, slot);
            added += n * per;
        }
        return added;
    }

    private enum FuelKind {
        COAL(s -> s.is(Items.COAL)),
        CHARCOAL(s -> s.is(Items.CHARCOAL)),
        SAPLING(s -> s.is(ItemTags.SAPLINGS)),
        PLANK(s -> s.is(ItemTags.WOODEN_TOOL_MATERIALS));

        final Predicate<ItemStack> match;

        FuelKind(Predicate<ItemStack> match) {
            this.match = match;
        }
    }

    // Lấy thỏi ra (như người chơi lấy ở ô kết quả). all = lấy cả quặng và nhiên liệu còn lại (trước khi đập lò).
    public static void takeFromFurnace(SoulfellowEntity companion, AbstractFurnaceBlockEntity furnace, boolean all) {
        for (int slot = all ? 0 : 2; slot < 3; slot++) {
            ItemStack stack = furnace.getItem(slot);
            if (!stack.isEmpty()) {
                CompanionCrafting.give(companion, stack.copy());
                furnace.setItem(slot, ItemStack.EMPTY);
            }
        }
        furnace.setChanged();
    }

    public static Component craftedMessage(ItemStack made) {
        return Component.translatable("soulfellow.work.crafted", made.getHoverName());
    }
}
