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

    public enum Job { NONE, WOOD, STONE, ORE, SMELT, FURNACE, TORCHES, STAIRS, CLEAR, TUNNEL }

    public static final int IRON_STOCK = 64;     // tích Sắt (quặng thô + thỏi) tới chừng này thì thôi đào
    public static final int COAL_STOCK = 16;
    // Đuốc: còn dưới TORCH_REFILL mới làm thêm, mỗi lần 4 cây, tới chừng TORCH_STOCK là thôi (đuốc cắm lúc làm việc
    // xong việc com nhổ lại, nên chừng này là đủ; trước đây 32 cây làm tốn Than và chật túi).
    public static final int TORCH_STOCK = 12;
    public static final int TORCH_REFILL = 6;
    private static final int SMELT_BATCH = 16;   // mỗi lần nung tối đa chừng này quặng (đỡ tốn nhiên liệu Ván)
    // Lò luyện kim (chỉ nung quặng, vanilla nhanh gấp đôi Lò nung): 5 Thỏi sắt + Lò nung + 3 Đá nhẵn. Có Sắt là ưu tiên làm.
    public static final int BLAST_IRON = 5;
    public static final int BLAST_SMOOTH_STONE = 3;
    public static final Predicate<ItemStack> SMOOTH_STONE = s -> s.is(Items.SMOOTH_STONE);

    private static final BlockState LOG = Blocks.OAK_LOG.defaultBlockState();
    private static final BlockState STONE_BLOCK = Blocks.STONE.defaultBlockState();
    private static final BlockState IRON_ORE = Blocks.IRON_ORE.defaultBlockState();

    public static final Predicate<ItemStack> PLANK = s -> s.is(ItemTags.WOODEN_TOOL_MATERIALS);
    public static final Predicate<ItemStack> STICK = s -> s.is(Items.STICK);
    public static final Predicate<ItemStack> STONE = s -> s.is(ItemTags.STONE_TOOL_MATERIALS);
    public static final Predicate<ItemStack> FURNACE_STONE = s -> s.is(ItemTags.STONE_CRAFTING_MATERIALS);
    public static final Predicate<ItemStack> COPPER = s -> s.is(Items.COPPER_INGOT);
    // Khối đồng: trong 26.3 hằng Khối đồng của Items là cả bộ các mức gỉ (WeatheringCopperCollection), nên so theo id.
    private static final net.minecraft.resources.ResourceKey<Item> COPPER_BLOCK_KEY = net.minecraft.resources.ResourceKey.create(
            net.minecraft.core.registries.Registries.ITEM, net.minecraft.resources.Identifier.withDefaultNamespace("copper_block"));
    public static final Predicate<ItemStack> COPPER_BLOCK = s -> s.is(COPPER_BLOCK_KEY);
    public static final Predicate<ItemStack> IRON = s -> s.is(Items.IRON_INGOT);
    public static final Predicate<ItemStack> COAL = s -> s.is(ItemTags.COALS);
    public static final Predicate<ItemStack> SAPLING = s -> s.is(ItemTags.SAPLINGS);
    public static final int FUEL_ASK_ORE = 8;        // còn từ chừng này quặng thô mà hết nhiên liệu thì xin chủ
    public static final int SAPLINGS_FOR_FUEL = 8;   // có từ chừng này Chồi cây thì mới đem đốt
    public static final Predicate<ItemStack> RAW_ORE = s -> s.is(Items.RAW_COPPER) || s.is(Items.RAW_IRON) || s.is(Items.RAW_GOLD);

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

    // Có cuốc đào được khối này ra đồ không (vd. Quặng kim cương cần cuốc sắt trở lên).
    public static boolean canHarvest(SoulfellowEntity companion, BlockState state) {
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.PICKAXES) && stack.isCorrectToolForDrops(state)) {
                return true;
            }
        }
        return false;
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
        return count(companion, s -> s.is(Items.FURNACE) || s.is(Items.BLAST_FURNACE)) > 0;
    }

    // ---------- Lò luyện kim ----------

    public static boolean hasBlastFurnace(SoulfellowEntity companion) {
        if (count(companion, s -> s.is(Items.BLAST_FURNACE)) > 0) {
            return true;
        }
        if (companion.level() instanceof ServerLevel level
                && com.tranquoc.soulfellow.ai.HomeStations.has(companion, level, Blocks.BLAST_FURNACE)) {
            return true; // Beta 2: nhà có Lò luyện kim rồi thì không làm thêm
        }
        AbstractFurnaceBlockEntity placed = placedFurnace(companion);
        return placed != null && placed.getBlockState().is(Blocks.BLAST_FURNACE);
    }

    // Đã có Sắt (đủ 5 thỏi, tính cả quặng thô và đồ đang nung) mà chưa có Lò luyện kim: ưu tiên làm.
    public static boolean wantsBlastFurnace(SoulfellowEntity companion) {
        return stoneAgeDone(companion) && !hasBlastFurnace(companion) && ironStock(companion) >= BLAST_IRON;
    }

    // Sắt chừa lại cho Lò luyện kim (Xô, công cụ sắt, Kéo chờ sau).
    public static int blastReserve(SoulfellowEntity companion) {
        return wantsBlastFurnace(companion) ? BLAST_IRON : 0;
    }

    // Đá nhẵn còn thiếu cho Lò luyện kim (tính cả đang nung).
    public static int smoothStoneShort(SoulfellowEntity companion) {
        if (!wantsBlastFurnace(companion)) {
            return 0;
        }
        return Math.max(0, BLAST_SMOOTH_STONE - count(companion, SMOOTH_STONE) - inFurnace(companion, Items.SMOOTH_STONE));
    }

    // Thứ đem nung để ra Đá nhẵn: Đá → Đá nhẵn, Đá cuội → Đá (nung hai lần). null nếu không cần / không có.
    public static Item stoneToSmelt(SoulfellowEntity companion) {
        if (smoothStoneShort(companion) <= 0) {
            return null;
        }
        if (count(companion, s -> s.is(Items.STONE)) > 0) {
            return Items.STONE;
        }
        return count(companion, s -> s.is(Items.COBBLESTONE)) > 0 ? Items.COBBLESTONE : null;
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
                + 9 * count(companion, s -> COPPER_BLOCK.test(s) || s.is(Items.RAW_COPPER_BLOCK))
                + inFurnace(companion, Items.RAW_COPPER) + inFurnace(companion, Items.COPPER_INGOT);
        return Math.max(0, copperNeeded(companion) - have);
    }

    public static int ironStock(SoulfellowEntity companion) {
        return count(companion, IRON) + count(companion, s -> s.is(Items.RAW_IRON))
                + 9 * count(companion, s -> s.is(Items.IRON_BLOCK) || s.is(Items.RAW_IRON_BLOCK))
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

    // Than để dành, cộng thêm đủ Than cho đống quặng thô đang mang (1 Than nung 8 món, tối đa thêm 1 chồng).
    public static boolean wantsCoal(SoulfellowEntity companion) {
        int forOre = Math.min(64, (count(companion, RAW_ORE) + 9 * rawBlocks(companion) + 7) / 8);
        return count(companion, COAL) + 9 * count(companion, s -> s.is(Items.COAL_BLOCK)) < COAL_STOCK + forOre;
    }

    // Còn quặng thô mà hết sạch nhiên liệu (không Than, không gỗ dư, chưa đặt lò): xin chủ ít Than / gỗ.
    public static boolean outOfFuel(SoulfellowEntity companion) {
        return count(companion, RAW_ORE) >= FUEL_ASK_ORE && hasFurnaceItem(companion)
                && companion.getWorkFurnace() == null && fuelCapacity(companion) < 1;
    }

    // ---------- Beta 2: đồ gỗ thừa làm nhiên liệu ----------

    public static final Predicate<ItemStack> WOOD_TOOL = s -> s.is(Items.WOODEN_PICKAXE) || s.is(Items.WOODEN_AXE)
            || s.is(Items.WOODEN_SHOVEL) || s.is(Items.WOODEN_HOE) || s.is(Items.WOODEN_SWORD);

    // Đồ gỗ thừa: đã có món cùng loại bằng vật liệu tốt hơn (đá trở lên) trong túi hoặc trên tay.
    public static boolean spareWoodTool(SoulfellowEntity companion, ItemStack stack) {
        if (!WOOD_TOOL.test(stack)) {
            return false;
        }
        net.minecraft.tags.TagKey<Item> kind = stack.is(ItemTags.PICKAXES) ? ItemTags.PICKAXES
                : stack.is(ItemTags.AXES) ? ItemTags.AXES : stack.is(ItemTags.SHOVELS) ? ItemTags.SHOVELS
                : stack.is(ItemTags.HOES) ? ItemTags.HOES : ItemTags.SWORDS;
        return count(companion, s -> s.is(kind) && !WOOD_TOOL.test(s)) > 0
                || (companion.getMainHandItem().is(kind) && !WOOD_TOOL.test(companion.getMainHandItem()))
                || (companion.getOffhandItem().is(kind) && !WOOD_TOOL.test(companion.getOffhandItem()));
    }

    // Món còn thiếu để xin chủ (khóa lời nhắn + số lượng), khi việc đang làm không tìm thấy gì quanh đây.
    public record Need(String key, int amount) {}

    public static Need missing(SoulfellowEntity companion, Job blocked) {
        if (outOfFuel(companion)) {
            return new Need("fuel", count(companion, RAW_ORE));
        }
        if (blocked == Job.WOOD) {
            int planks = planksForTools(companion) + planksForFuel(companion) + companion.getBuildPlanksNeed()
                    - woodAvailable(companion);
            return planks > 0 ? new Need("wood", (planks + 3) / 4) : null;
        }
        if (blocked == Job.STONE) {
            int stone = stoneNeeded(companion) + companion.getBuildStoneNeed() - count(companion, STONE);
            return stone > 0 ? new Need("stone", stone) : null;
        }
        if (blocked == Job.ORE) {
            if (copperShort(companion) > 0) {
                return new Need("copper", copperShort(companion));
            }
            if (!hasShield(companion) && ironStock(companion) == 0) {
                return new Need("iron", 1);
            }
            if (count(companion, COAL) == 0 && torchCount(companion) < TORCH_ASK) {
                return new Need("coal", 4);
            }
        }
        if (blocked == Job.NONE) {
            return homeKitNeed(companion); // Beta 2: đồ chuẩn bị ở nhà
        }
        return null;
    }

    private static final int TORCH_ASK = 8;

    private static boolean isAddonFurnaceInput(SoulfellowEntity companion, ItemStack stack) {
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            if (addon.isFurnaceInput(companion, stack)) {
                return true;
            }
        }
        return false;
    }

    // Còn quặng thô (hoặc đá cần nung) và có nhiên liệu cho ít nhất 1 món: nung được ngay, dù gỗ chưa đủ cả mẻ.
    // Beta 2: lò rảnh đặt sẵn ở nhà (trống, không phải khối nghề hay lò đang nung của bạn đồng hành khác).
    // Quặng thì ưu tiên Lò luyện kim; nung Đá làm Đá nhẵn thì chỉ Lò nung.
    public static BlockPos freeHomeFurnace(SoulfellowEntity companion, ServerLevel level) {
        if (!companion.isAtHome()) {
            return null;
        }
        Predicate<BlockPos> free = pos -> level.getBlockEntity(pos) instanceof AbstractFurnaceBlockEntity f
                && f.getItem(0).isEmpty() && f.getItem(2).isEmpty()
                && !com.tranquoc.soulfellow.ai.HomeStations.claimedByOther(companion, level, pos);
        BlockPos pos = null;
        if (stoneToSmelt(companion) == null && count(companion, RAW_ORE) > 0) {
            pos = com.tranquoc.soulfellow.ai.HomeStations.nearest(companion, level, Blocks.BLAST_FURNACE, free);
        }
        return pos != null ? pos : com.tranquoc.soulfellow.ai.HomeStations.nearest(companion, level, Blocks.FURNACE, free);
    }

    // Beta 2: còn cần Da làm Túi (đủ 4 Túi thì thôi).
    public static boolean wantsLeather(SoulfellowEntity companion) {
        return bundleCount(companion) + count(companion, s -> s.is(Items.LEATHER)) < BUNDLE_MAX;
    }

    private static Predicate<ItemStack> cookable(SoulfellowEntity companion) {
        boolean leather = wantsLeather(companion);
        java.util.Set<Item> forBuild = companion.getBuildSmelt();
        boolean charcoal = com.tranquoc.soulfellow.compat.RuneWork.wantsCharcoal(companion);
        return s -> forBuild.contains(s.getItem()) // Beta 2: nung cho công trình (Cát ra Thủy tinh...)
                || charcoal && s.is(ItemTags.LOGS) // Beta 2: Than củi làm Rune Lửa
                || com.tranquoc.soulfellow.ai.Cookery.shouldCook(companion.level(), s, leather);
    }

    // Có lò (mang theo, hoặc lò rảnh ở nhà) và có nhiên liệu.
    public static boolean canSmeltSomewhere(SoulfellowEntity companion) {
        boolean homeFurnace = companion.level() instanceof ServerLevel level && freeHomeFurnace(companion, level) != null;
        return (hasFurnaceItem(companion) || homeFurnace) && fuelCapacity(companion) >= 1;
    }

    public static boolean canSmeltNow(SoulfellowEntity companion) {
        boolean homeFurnace = companion.level() instanceof ServerLevel level && freeHomeFurnace(companion, level) != null;
        return (hasFurnaceItem(companion) || homeFurnace) && companion.getWorkFurnace() == null
                && (count(companion, RAW_ORE) > 0 || stoneToSmelt(companion) != null
                || count(companion, s -> isAddonFurnaceInput(companion, s)) > 0
                || count(companion, cookable(companion)) > 0)
                && fuelCapacity(companion) >= 1;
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

    public static int woodAvailable(SoulfellowEntity companion) {
        return count(companion, PLANK) + 4 * count(companion, s -> s.is(ItemTags.LOGS));
    }

    public static int stoneNeeded(SoulfellowEntity companion) {
        int n = 0;
        if (pickaxeLevel(companion) < 2) n += 3;
        if (axeLevel(companion) < 2) n += 3;
        if (!hasFurnace(companion)) n += 8;
        n += smoothStoneShort(companion); // Đá cuội để nung ra Đá nhẵn cho Lò luyện kim
        return n;
    }

    // Việc cần làm tiếp. ORE chỉ là "đang muốn quặng": CompanionWorkGoal chỉ đào quặng nhìn thấy được.
    public static Job nextJob(SoulfellowEntity companion) {
        if (furnaceNeedsService(companion)) {
            return Job.FURNACE;
        }
        if (woodAvailable(companion) < planksForTools(companion) + planksForFuel(companion) + companion.getBuildPlanksNeed()) {
            return Job.WOOD;
        }
        if (pickaxeLevel(companion) >= 1 && count(companion, STONE) < stoneNeeded(companion) + companion.getBuildStoneNeed()) {
            return Job.STONE;
        }
        if (canSmeltNow(companion)) {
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
        if (!(made = craftBlastFurnace(companion, level)).isEmpty()) {
            return made; // ưu tiên: Lò riêng cho quặng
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
        if (hasShield(companion) && !hasBucket(companion) && count(companion, IRON) >= 3 + blastReserve(companion)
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
        // Beta 2: đồ đi đường (Bật lửa, Mắt Ender, Cần câu), làm ở đâu cũng được.
        if (!(made = craftTravelTools(companion, level)).isEmpty()) {
            return made;
        }
        // Beta 2: ở nhà thì chuẩn bị đồ trước khi đi xa (Xẻng, Cung, Mũi tên, giáp Sắt / Kim cương, nâng Netherite).
        if (companion.isAtHome() && !(made = craftHomeKit(companion, level)).isEmpty()) {
            return made;
        }
        return ItemStack.EMPTY;
    }

    // ---------- Beta 2: đồ chuẩn bị ở nhà ----------
    // Chỉ làm khi ở nhà (chủ đã đặt nhà), dùng đồ đang mang trong túi; Sắt / Kim cương chừa đủ cho công cụ trước.
    //   Xẻng: tốt nhất làm được (Kim cương → Sắt → Đồng → Đá).
    //   Cung: 3 Sợi chỉ + 3 Que. Mũi tên: Đá lửa + Que + Lông vũ → 4, giữ tới ARROW_STOCK (có Thợ làm tên ở nhà thì thôi).
    //   Giáp Sắt (nhà không có Thợ rèn giáp) rồi Kim cương cho chính mình.
    //   Netherite: Bàn rèn (của nhà, không có thì làm rồi đặt ở nhà) + Mẫu nâng cấp Netherite + Thỏi Netherite (4 Mảnh vụn + 4 Thỏi vàng),
    //   nâng lần lượt Kiếm, Cuốc chim, giáp, Rìu, Xẻng kim cương.

    public static final int ARROW_STOCK = 32;
    private static final BlockState DIRT_BLOCK = Blocks.DIRT.defaultBlockState();
    public static final Predicate<ItemStack> STRING = s -> s.is(Items.STRING);
    public static final Predicate<ItemStack> FLINT = s -> s.is(Items.FLINT);
    public static final Predicate<ItemStack> FEATHER = s -> s.is(Items.FEATHER);

    private static ItemStack craftHomeKit(SoulfellowEntity companion, ServerLevel level) {
        ItemStack made;
        if (!(made = craftShovel(companion, level)).isEmpty()) {
            return made;
        }
        if (!hasRangedWeapon(companion) && count(companion, STRING) >= 3
                && !(made = craft(companion, level, " SMS M SM", 3, 3, STRING, null,
                        st -> st.getItem() instanceof net.minecraft.world.item.BowItem)).isEmpty()) {
            return made;
        }
        if (hasRangedWeapon(companion) && arrowCount(companion) < ARROW_STOCK && !mateAtHome(companion, level, CompanionProfession.FLETCHER)
                && !(made = craft(companion, level, "MSI", 1, 3, FLINT, FEATHER, st -> st.is(Items.ARROW))).isEmpty()) {
            return made;
        }
        if (!(made = craftHomeArmor(companion, level)).isEmpty()) {
            return made;
        }
        return upgradeNetherite(companion, level);
    }

    private static boolean hasRangedWeapon(SoulfellowEntity companion) {
        for (ItemStack stack : allItems(companion)) {
            if (stack.getItem() instanceof net.minecraft.world.item.BowItem
                    || stack.getItem() instanceof net.minecraft.world.item.CrossbowItem) {
                return true;
            }
        }
        return false;
    }

    public static int arrowCount(SoulfellowEntity companion) {
        int n = 0;
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.ARROWS)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    // Có bạn đồng hành cùng chủ làm nghề này ở nhà không.
    private static boolean mateAtHome(SoulfellowEntity companion, ServerLevel level, CompanionProfession profession) {
        java.util.UUID owner = companion.getOwnerUuid();
        return owner != null && !level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(64.0),
                m -> owner.equals(m.getOwnerUuid()) && m.getProfession() == profession && m.isAtHome()).isEmpty();
    }

    // Số món tính cả khối (1 khối = 9), để xét đủ Sắt / Kim cương trước khi tách khối ra.
    private static int withBlocks(SoulfellowEntity companion, Item small, Item block) {
        return count(companion, s -> s.is(small)) + 9 * count(companion, s -> s.is(block));
    }

    private static boolean hasShovelAtLeast(SoulfellowEntity companion, Item reference) {
        float speed = new ItemStack(reference).getDestroySpeed(DIRT_BLOCK);
        for (ItemStack stack : allItems(companion)) {
            if (stack.is(ItemTags.SHOVELS) && stack.getDestroySpeed(DIRT_BLOCK) >= speed - 1.0E-3) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack craftShovel(SoulfellowEntity companion, ServerLevel level) {
        if (hasShovelAtLeast(companion, Items.DIAMOND_SHOVEL)) {
            return ItemStack.EMPTY;
        }
        if (withBlocks(companion, Items.DIAMOND, Items.DIAMOND_BLOCK) >= 1 + diamondToKeep(companion)) {
            unpack(companion, level, Items.DIAMOND, 1 + diamondToKeep(companion));
            ItemStack made = craft(companion, level, "MSS", 1, 3, DIAMOND, null, st -> st.is(Items.DIAMOND_SHOVEL));
            if (!made.isEmpty()) {
                return made;
            }
        }
        if (hasShovelAtLeast(companion, Items.IRON_SHOVEL)) {
            return ItemStack.EMPTY;
        }
        if (withBlocks(companion, Items.IRON_INGOT, Items.IRON_BLOCK) >= 1 + ironToKeep(companion)) {
            unpack(companion, level, Items.IRON_INGOT, 1 + ironToKeep(companion));
            ItemStack made = craft(companion, level, "MSS", 1, 3, IRON, null, st -> st.is(Items.IRON_SHOVEL));
            if (!made.isEmpty()) {
                return made;
            }
        }
        if (hasShovelAtLeast(companion, Items.COPPER_SHOVEL)) {
            return ItemStack.EMPTY;
        }
        if (count(companion, COPPER) >= 1 + copperNeeded(companion)) {
            ItemStack made = craft(companion, level, "MSS", 1, 3, COPPER, null, st -> st.is(Items.COPPER_SHOVEL));
            if (!made.isEmpty()) {
                return made;
            }
        }
        if (hasShovelAtLeast(companion, Items.STONE_SHOVEL)) {
            return ItemStack.EMPTY;
        }
        return craft(companion, level, "MSS", 1, 3, STONE, null, st -> st.is(Items.STONE_SHOVEL));
    }

    private static Item armorPiece(EquipmentSlot slot, boolean diamond) {
        return switch (slot) {
            case HEAD -> diamond ? Items.DIAMOND_HELMET : Items.IRON_HELMET;
            case CHEST -> diamond ? Items.DIAMOND_CHESTPLATE : Items.IRON_CHESTPLATE;
            case LEGS -> diamond ? Items.DIAMOND_LEGGINGS : Items.IRON_LEGGINGS;
            default -> diamond ? Items.DIAMOND_BOOTS : Items.IRON_BOOTS;
        };
    }

    // Giáp tốt nhất đang có cho ô này (mặc hoặc trong túi).
    private static double bestArmor(SoulfellowEntity companion, EquipmentSlot slot) {
        double best = 0.0;
        for (ItemStack stack : allItems(companion)) {
            Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
            if (equippable != null && equippable.slot() == slot) {
                best = Math.max(best, modifierSum(stack, slot, false));
            }
        }
        return best;
    }

    private static ItemStack craftHomeArmor(SoulfellowEntity companion, ServerLevel level) {
        boolean armorer = mateAtHome(companion, level, CompanionProfession.ARMORER);
        for (boolean diamond : new boolean[] {true, false}) {
            if (!diamond && armorer) {
                continue; // giáp Sắt: nhường Thợ rèn giáp ở nhà
            }
            Item small = diamond ? Items.DIAMOND : Items.IRON_INGOT;
            Item block = diamond ? Items.DIAMOND_BLOCK : Items.IRON_BLOCK;
            int keep = diamond ? diamondToKeep(companion) : ironToKeep(companion);
            for (EquipmentSlot slot : ARMOR) {
                Item piece = armorPiece(slot, diamond);
                int cost = copperArmorCost(slot);
                if (bestArmor(companion, slot) >= modifierSum(new ItemStack(piece), slot, false) - 1.0E-3
                        || withBlocks(companion, small, block) < cost + keep) {
                    continue;
                }
                unpack(companion, level, small, cost + keep);
                String pattern = switch (slot) {
                    case CHEST -> "M MMMMMMM";
                    case LEGS -> "MMMM MM M";
                    case HEAD -> "MMMM M";
                    default -> "M MM M";
                };
                int h = slot == EquipmentSlot.CHEST || slot == EquipmentSlot.LEGS ? 3 : 2;
                ItemStack made = craft(companion, level, pattern, 3, h, diamond ? DIAMOND : IRON, null, st -> st.is(piece));
                if (!made.isEmpty()) {
                    companion.autoEquip(false);
                    return made;
                }
            }
        }
        return ItemStack.EMPTY;
    }

    private static final List<Item> NETHERITE_ORDER = List.of(Items.DIAMOND_SWORD, Items.DIAMOND_PICKAXE,
            Items.DIAMOND_CHESTPLATE, Items.DIAMOND_LEGGINGS, Items.DIAMOND_HELMET, Items.DIAMOND_BOOTS,
            Items.DIAMOND_AXE, Items.DIAMOND_SHOVEL);

    private static boolean smithingTableNearby(SoulfellowEntity companion, ServerLevel level) {
        if (com.tranquoc.soulfellow.ai.HomeStations.has(companion, level, Blocks.SMITHING_TABLE)) {
            return true; // có Bàn rèn đặt sẵn ở nhà
        }
        if (count(companion, s -> s.is(Items.SMITHING_TABLE)) > 0) {
            CompanionCrafting.placeAtHome(companion, level, Items.SMITHING_TABLE, Blocks.SMITHING_TABLE);
            return true;
        }
        BlockPos center = companion.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -2, -5), center.offset(5, 2, 5))) {
            if (level.getBlockState(pos).is(Blocks.SMITHING_TABLE)) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack upgradeNetherite(SoulfellowEntity companion, ServerLevel level) {
        Predicate<ItemStack> template = s -> s.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE);
        if (count(companion, template) == 0) {
            return ItemStack.EMPTY;
        }
        // Món kim cương cần nâng (đang mặc / cầm, hoặc trong túi).
        ItemStack base = ItemStack.EMPTY;
        for (Item item : NETHERITE_ORDER) {
            for (ItemStack stack : allItems(companion)) {
                if (stack.is(item)) {
                    base = stack;
                    break;
                }
            }
            if (!base.isEmpty()) {
                break;
            }
        }
        if (base.isEmpty()) {
            return ItemStack.EMPTY;
        }
        // Thỏi Netherite: 4 Mảnh vụn Netherite + 4 Thỏi vàng (không theo thứ tự).
        if (count(companion, s -> s.is(Items.NETHERITE_INGOT)) == 0) {
            unpack(companion, level, Items.GOLD_INGOT, 4);
            if (craft(companion, level, "MMMMIIII ", 3, 3, s -> s.is(Items.NETHERITE_SCRAP), s -> s.is(Items.GOLD_INGOT),
                    s -> s.is(Items.NETHERITE_INGOT)).isEmpty()) {
                return ItemStack.EMPTY;
            }
        }
        // Bàn rèn: đặt gần hoặc trong túi; chưa có thì làm (2 Thỏi sắt trên 4 Ván).
        if (!smithingTableNearby(companion, level)) {
            if (withBlocks(companion, Items.IRON_INGOT, Items.IRON_BLOCK) < 2 + ironToKeep(companion)) {
                return ItemStack.EMPTY;
            }
            unpack(companion, level, Items.IRON_INGOT, 2 + ironToKeep(companion));
            if (craft(companion, level, "IIMMMM", 2, 3, PLANK, IRON, s -> s.is(Items.SMITHING_TABLE)).isEmpty()) {
                return ItemStack.EMPTY;
            }
            CompanionCrafting.placeAtHome(companion, level, Items.SMITHING_TABLE, Blocks.SMITHING_TABLE); // để luôn ở nhà
        }
        net.minecraft.world.item.crafting.SmithingRecipeInput input = new net.minecraft.world.item.crafting.SmithingRecipeInput(
                new ItemStack(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE), base.copy(), new ItemStack(Items.NETHERITE_INGOT));
        ItemStack result = level.recipeAccess()
                .getRecipeFor(net.minecraft.world.item.crafting.RecipeType.SMITHING, input, level)
                .map(holder -> holder.value().assemble(input))
                .orElse(ItemStack.EMPTY);
        if (result.isEmpty() || !CompanionCrafting.take(companion.getBag(), template, 1)
                || !CompanionCrafting.take(companion.getBag(), s -> s.is(Items.NETHERITE_INGOT), 1)) {
            return ItemStack.EMPTY;
        }
        // Thay món cũ ngay tại chỗ (giữ phù phép, độ mòn: công thức Bàn rèn tự chép sang).
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            if (companion.getItemBySlot(slot) == base) {
                companion.setItemSlot(slot, result);
                return result.copy();
            }
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i) == base) {
                bag.setItem(i, result);
                return result.copy();
            }
        }
        return ItemStack.EMPTY;
    }

    // Nguyên liệu cho đồ chuẩn bị ở nhà và đồ đi đường: giữ lại, không cất vào rương.
    public static boolean wantsForKit(SoulfellowEntity companion, ItemStack stack) {
        if (stack.is(Items.STRING)) {
            return !hasRangedWeapon(companion) || count(companion, s -> s.is(Items.FISHING_ROD)) == 0
                    || bundleCount(companion) < BUNDLE_MAX; // Túi: 1 Sợi chỉ + 1 Da
        }
        if (stack.is(Items.ROTTEN_FLESH)) {
            return wantsLeather(companion) && com.tranquoc.soulfellow.ai.Cookery.fleshToLeather(companion.level())
                    && count(companion, s -> s.is(Items.ROTTEN_FLESH)) < 16;
        }
        if (stack.is(Items.FLINT)) {
            return (hasRangedWeapon(companion) && arrowCount(companion) < ARROW_STOCK)
                    || com.tranquoc.soulfellow.ai.TravelTools.findFlint(companion).isEmpty();
        }
        if (stack.is(Items.FEATHER)) {
            return hasRangedWeapon(companion) && arrowCount(companion) < ARROW_STOCK;
        }
        if (stack.has(DataComponents.BUNDLE_CONTENTS)) {
            return true; // Túi đựng đồ: mang theo, tới nhà thì dỡ đồ ra cất
        }
        if (stack.is(Items.LEATHER)) {
            return wantsLeather(companion);
        }
        return stack.is(Items.NETHERITE_UPGRADE_SMITHING_TEMPLATE) || stack.is(Items.NETHERITE_SCRAP)
                || stack.is(Items.NETHERITE_INGOT) || stack.is(Items.ENDER_PEARL) || stack.is(Items.BLAZE_ROD)
                || stack.is(Items.BLAZE_POWDER) || stack.is(Items.ENDER_EYE);
    }

    public static final int EYE_STOCK = 12;
    public static final int BUNDLE_MAX = 4;

    public static int bundleCount(SoulfellowEntity companion) {
        return count(companion, s -> s.has(DataComponents.BUNDLE_CONTENTS));
    }

    // Beta 2: Túi (1 Sợi chỉ trên 1 Da). Sợi chỉ chừa cho Cung (3) và Cần câu (2) trước.
    public static ItemStack craftBundle(SoulfellowEntity companion, ServerLevel level) {
        int keep = (hasRangedWeapon(companion) ? 0 : 3) + (count(companion, s -> s.is(Items.FISHING_ROD)) == 0 ? 2 : 0);
        if (bundleCount(companion) >= BUNDLE_MAX || count(companion, STRING) < 1 + keep) {
            return ItemStack.EMPTY;
        }
        return craft(companion, level, "IM", 1, 2, s -> s.is(Items.LEATHER), STRING, s -> s.is(Items.BUNDLE));
    }

    // Beta 2: Thang (7 Que → 3).
    public static ItemStack craftLadders(SoulfellowEntity companion, ServerLevel level) {
        return craft(companion, level, "S SSSSS S", 3, 3, STICK, null, s -> s.is(Items.LADDER));
    }

    // Bật lửa (Thỏi sắt + Đá lửa), Bột Blaze (Que Blaze), Mắt Ender (Ngọc Ender + Bột Blaze, giữ tới 12),
    // Cần câu (3 Que + 2 Sợi chỉ; chưa có Cung thì chừa 3 Sợi chỉ cho Cung trước).
    public static ItemStack craftTravelTools(SoulfellowEntity companion, ServerLevel level) {
        ItemStack made;
        Predicate<ItemStack> pearl = s -> s.is(Items.ENDER_PEARL);
        Predicate<ItemStack> powder = s -> s.is(Items.BLAZE_POWDER);
        if (com.tranquoc.soulfellow.ai.TravelTools.findFlint(companion).isEmpty() && count(companion, FLINT) > 0
                && withBlocks(companion, Items.IRON_INGOT, Items.IRON_BLOCK) >= 1 + ironToKeep(companion)) {
            unpack(companion, level, Items.IRON_INGOT, 1 + ironToKeep(companion));
            if (!(made = craft(companion, level, "MI", 2, 1, IRON, FLINT, s -> s.is(Items.FLINT_AND_STEEL))).isEmpty()) {
                return made;
            }
        }
        // Mắt Ender làm một lượt tới đủ (báo chủ một lần).
        int eyes = count(companion, s -> s.is(Items.ENDER_EYE));
        ItemStack eyesMade = ItemStack.EMPTY;
        while (eyes < EYE_STOCK && count(companion, pearl) > 0) {
            if (count(companion, powder) == 0
                    && craft(companion, level, "M", 1, 1, s -> s.is(Items.BLAZE_ROD), null, powder).isEmpty()) {
                break;
            }
            made = craft(companion, level, "MI", 2, 1, pearl, powder, s -> s.is(Items.ENDER_EYE));
            if (made.isEmpty()) {
                break;
            }
            if (eyesMade.isEmpty()) {
                eyesMade = made.copy();
            } else {
                eyesMade.grow(made.getCount());
            }
            eyes += made.getCount();
        }
        if (!eyesMade.isEmpty()) {
            return eyesMade;
        }
        int stringKeep = hasRangedWeapon(companion) ? 0 : 3;
        if (count(companion, s -> s.is(Items.FISHING_ROD)) == 0 && !companion.getMainHandItem().is(Items.FISHING_ROD)
                && count(companion, STRING) >= 2 + stringKeep
                && !(made = craft(companion, level, "  S SMS M", 3, 3, STRING, null, s -> s.is(Items.FISHING_ROD))).isEmpty()) {
            return made;
        }
        return ItemStack.EMPTY;
    }

    // Ở nhà còn thiếu gì cho đồ đi xa mà không tự kiếm được: xin chủ.
    private static Need homeKitNeed(SoulfellowEntity companion) {
        if (!companion.isAtHome()) {
            return null;
        }
        if (!hasRangedWeapon(companion) && count(companion, STRING) < 3) {
            return new Need("string", 3 - count(companion, STRING));
        }
        if (hasRangedWeapon(companion) && arrowCount(companion) < ARROW_STOCK / 4
                && (count(companion, FLINT) == 0 || count(companion, FEATHER) == 0)) {
            return new Need("arrow_parts", (ARROW_STOCK - arrowCount(companion) + 3) / 4);
        }
        return null;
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
                + (hasAtLeast(companion, ItemTags.AXES, Items.IRON_AXE) ? 0 : 3) + blastReserve(companion);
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
        int reserve = (hasShield(companion) ? 0 : 1) + (hasBucket(companion) ? 0 : 3) + blastReserve(companion);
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
        if (torchCount(companion) >= TORCH_REFILL || count(companion, COAL) == 0) {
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
    // ---------- Beta 2: chế đồ cho việc xây ----------

    // Đi kiếm gỗ / đá cho việc xây đã đủ chưa.
    public static boolean buildGatherDone(SoulfellowEntity companion) {
        java.util.Set<Item> smelt = companion.getBuildSmelt();
        return woodAvailable(companion) >= companion.getBuildPlanksNeed()
                && count(companion, STONE) >= companion.getBuildStoneNeed()
                && (smelt.isEmpty() || count(companion, s -> smelt.contains(s.getItem())) == 0) // nung hết rồi
                && count(companion, s -> s.is(Items.SAND) || s.is(Items.RED_SAND)) >= companion.getBuildSandNeed();
    }

    // Các khuôn hay gặp khi xây: 1×1 (Ván từ Khúc gỗ), 2×2 (Gạch đá...), 3×3, Cầu thang, Phiến, Cửa (2×3),
    // Cửa sập / Tường / Kính tấm (3×2), Hàng rào, Cổng rào, Đuốc (1×2).
    private static final Object[][] BUILD_SHAPES = {
            {"M", 1, 1}, {"MMMM", 2, 2}, {"M  MM MMM", 3, 3}, {"MMM", 3, 1}, {"MMMMMM", 2, 3}, {"MMMMMM", 3, 2},
            {"MSMMSM", 3, 2}, {"SMSSMS", 3, 2}, {"MMMMMMMMM", 3, 3}, {"MS", 1, 2}};

    // Chế món `wanted` từ đồ trong túi cho tới khi đủ `amount` (hay hết làm được). Thử từng khuôn với từng loại đồ
    // trong túi làm nguyên liệu chính; thiếu Ván thì xẻ Khúc gỗ. Trả true nếu đã chế được ít nhất một lần.
    // Công thức nhiều nguyên liệu (Khối nhạc, Bộ lặp...): mỗi ký tự trong khuôn một loại; ' ' là ô trống.
    private static ItemStack craftKeyed(SoulfellowEntity companion, ServerLevel level, String pattern, int w, int h,
                                        Map<Character, Predicate<ItemStack>> keys, Predicate<ItemStack> expect) {
        SimpleContainer bag = companion.getBag();
        if ((w > 2 || h > 2) && !CompanionCrafting.ensureTable(companion, level)) {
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
        if (result.isEmpty() || !expect.test(result) || !roomFor(companion, result, used)) {
            return ItemStack.EMPTY;
        }
        for (ItemStack u : used) {
            CompanionCrafting.take(bag, s -> ItemStack.isSameItemSameComponents(s, u), 1);
        }
        CompanionCrafting.give(companion, result);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return result.copy();
    }

    // Máy nhạc: Khối nhạc (8 Ván + 1 Bụi đỏ), Đuốc đỏ (Bụi đỏ + Que), Bộ lặp (2 Đuốc đỏ + 1 Bụi đỏ + 3 Đá).
    private static ItemStack craftRedstonePart(SoulfellowEntity companion, ServerLevel level, Predicate<ItemStack> expect) {
        Predicate<ItemStack> dust = s -> s.is(Items.REDSTONE);
        Predicate<ItemStack> torch = s -> s.is(Items.REDSTONE_TORCH);
        if (expect.test(new ItemStack(Items.NOTE_BLOCK))) {
            if (count(companion, PLANK) < 8) {
                makePlanks(companion, level, 8);
            }
            return craftKeyed(companion, level, "PPPPRPPPP", 3, 3, Map.of('P', PLANK, 'R', dust), expect);
        }
        if (expect.test(new ItemStack(Items.REPEATER))) {
            while (count(companion, torch) < 2 && count(companion, dust) >= 3) {
                if (craft(companion, level, "MS", 1, 2, dust, null, torch).isEmpty()) {
                    break;
                }
            }
            return craftKeyed(companion, level, "TRTSSS", 3, 2,
                    Map.of('T', torch, 'R', dust, 'S', s -> s.is(Items.STONE)), expect);
        }
        return ItemStack.EMPTY;
    }

    public static boolean craftForBuild(SoulfellowEntity companion, ServerLevel level, Predicate<ItemStack> expect, int amount) {
        if (expect.test(new ItemStack(Items.NOTE_BLOCK)) || expect.test(new ItemStack(Items.REPEATER))) {
            boolean any = false;
            for (int round = 0; round < 32 && count(companion, expect) < amount; round++) {
                if (craftRedstonePart(companion, level, expect).isEmpty()) {
                    break;
                }
                any = true;
            }
            return any;
        }
        boolean any = false;
        for (int round = 0; round < 16 && count(companion, expect) < amount; round++) {
            ItemStack made = craftOnceForBuild(companion, level, expect);
            if (made.isEmpty() && round == 0 && count(companion, s -> s.is(ItemTags.LOGS)) > 0
                    && count(companion, PLANK) < 6 && makePlanks(companion, level, 6)) {
                made = craftOnceForBuild(companion, level, expect); // chưa có Ván: xẻ gỗ rồi thử lại
            }
            if (made.isEmpty()) {
                break;
            }
            any = true;
        }
        return any;
    }

    // Từ món `mat` có chế ra được món mong muốn bằng một khuôn hay gặp không (chỉ thử, không chế).
    public static boolean canCraftFrom(ServerLevel level, ItemStack mat, Predicate<ItemStack> expect) {
        for (Object[] shape : BUILD_SHAPES) {
            String pattern = (String) shape[0];
            List<ItemStack> probe = new ArrayList<>();
            for (char ch : pattern.toCharArray()) {
                probe.add(ch == 'M' ? mat.copyWithCount(1) : ch == 'S' ? new ItemStack(Items.STICK) : ItemStack.EMPTY);
            }
            if (expect.test(CompanionCrafting.result(level, (Integer) shape[1], (Integer) shape[2], probe))) {
                return true;
            }
        }
        return false;
    }

    private static ItemStack craftOnceForBuild(SoulfellowEntity companion, ServerLevel level, Predicate<ItemStack> expect) {
        SimpleContainer bag = companion.getBag();
        java.util.Set<Item> tried = new java.util.HashSet<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack mat = bag.getItem(i);
            if (mat.isEmpty() || expect.test(mat) || !tried.add(mat.getItem()) || mat.isDamageableItem()) {
                continue;
            }
            Item matItem = mat.getItem();
            for (Object[] shape : BUILD_SHAPES) {
                String pattern = (String) shape[0];
                // Thử trước bằng lưới giả: khớp công thức mới chế thật (không xẻ gỗ, đặt Bàn chế tạo vô ích).
                List<ItemStack> probe = new ArrayList<>();
                for (char ch : pattern.toCharArray()) {
                    probe.add(ch == 'M' ? mat.copyWithCount(1) : ch == 'S' ? new ItemStack(Items.STICK) : ItemStack.EMPTY);
                }
                if (!expect.test(CompanionCrafting.result(level, (Integer) shape[1], (Integer) shape[2], probe))) {
                    continue;
                }
                ItemStack made = craft(companion, level, pattern, (Integer) shape[1], (Integer) shape[2],
                        s -> s.is(matItem), null, expect);
                if (!made.isEmpty()) {
                    return made;
                }
            }
        }
        return ItemStack.EMPTY;
    }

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
        if (result.isEmpty() || !expect.test(result) || !roomFor(companion, result, used)) {
            return ItemStack.EMPTY;
        }
        for (ItemStack u : used) {
            CompanionCrafting.take(bag, s -> ItemStack.isSameItemSameComponents(s, u), 1);
        }
        CompanionCrafting.give(companion, result);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return result.copy();
    }

    // Túi còn chỗ cho món sắp làm không (tính cả ô sẽ trống ra khi lấy hết nguyên liệu). Túi đầy mà vẫn làm thì món đó
    // rơi xuống đất, lần sau lại tưởng chưa có rồi làm tiếp (từng làm cả chục Khiên).
    private static boolean roomFor(SoulfellowEntity companion, ItemStack result, List<ItemStack> used) {
        SimpleContainer bag = companion.getBag();
        if (bag.canAddItem(result)) {
            return true;
        }
        for (ItemStack u : used) {
            int total = CompanionCrafting.count(bag, s -> ItemStack.isSameItemSameComponents(s, u));
            long taken = used.stream().filter(o -> ItemStack.isSameItemSameComponents(o, u)).count();
            if (taken >= total) {
                return true; // nguyên liệu này dùng hết: ô của nó trống ra
            }
        }
        return false;
    }

    // ---------- Ép quặng, thỏi thành khối ----------

    // Đồ nhiều ép thành khối cho đỡ chật túi (9 món → 1 khối; Hạt sắt / Hạt vàng → Thỏi), chừa lại `keep` món chưa ép;
    // xuống dưới `low` món mà còn khối thì tách khối ra. Không báo chủ.
    // Quặng thô (Đồng, Sắt, Vàng): chừa 1 chồng để nung, nung bớt còn dưới 16 thì tách Khối quặng thô ra nung tiếp.
    // Than: chừa đủ làm Đuốc và nung đống quặng thô đang mang. Thỏi: chừa đủ cho đồ còn thiếu.
    // Không ép đồ ép rồi không tách lại được (Thạch anh, Mảnh thạch anh tím).
    private record Pack(Item small, Predicate<ItemStack> big, java.util.function.ToIntFunction<SoulfellowEntity> keep,
                        java.util.function.ToIntFunction<SoulfellowEntity> low) {}

    private static final java.util.function.ToIntFunction<SoulfellowEntity> NONE_KEPT = c -> 0;
    private static final java.util.function.ToIntFunction<SoulfellowEntity> RAW_KEEP = c -> 64;
    private static final java.util.function.ToIntFunction<SoulfellowEntity> RAW_LOW = c -> SMELT_BATCH;

    private static final List<Pack> PACKS = List.of(
            new Pack(Items.RAW_COPPER, st -> st.is(Items.RAW_COPPER_BLOCK), RAW_KEEP, RAW_LOW),
            new Pack(Items.RAW_IRON, st -> st.is(Items.RAW_IRON_BLOCK), RAW_KEEP, RAW_LOW),
            new Pack(Items.RAW_GOLD, st -> st.is(Items.RAW_GOLD_BLOCK), RAW_KEEP, RAW_LOW),
            new Pack(Items.IRON_NUGGET, st -> st.is(Items.IRON_INGOT), NONE_KEPT, NONE_KEPT),
            new Pack(Items.GOLD_NUGGET, st -> st.is(Items.GOLD_INGOT), NONE_KEPT, NONE_KEPT),
            new Pack(Items.COPPER_INGOT, COPPER_BLOCK, c -> copperNeeded(c) + 3, c -> copperNeeded(c) + 3),
            new Pack(Items.IRON_INGOT, st -> st.is(Items.IRON_BLOCK), CompanionProgression::ironToKeep, CompanionProgression::ironToKeep),
            new Pack(Items.GOLD_INGOT, st -> st.is(Items.GOLD_BLOCK), NONE_KEPT, NONE_KEPT),
            new Pack(Items.COAL, st -> st.is(Items.COAL_BLOCK), CompanionProgression::coalToKeep, CompanionProgression::coalToKeep),
            new Pack(Items.REDSTONE, st -> st.is(Items.REDSTONE_BLOCK), NONE_KEPT, NONE_KEPT),
            new Pack(Items.LAPIS_LAZULI, st -> st.is(Items.LAPIS_BLOCK), NONE_KEPT, NONE_KEPT),
            new Pack(Items.DIAMOND, st -> st.is(Items.DIAMOND_BLOCK), CompanionProgression::diamondToKeep, CompanionProgression::diamondToKeep),
            new Pack(Items.EMERALD, st -> st.is(Items.EMERALD_BLOCK), NONE_KEPT, NONE_KEPT));

    public static boolean packIngots(SoulfellowEntity companion, ServerLevel level) {
        boolean changed = false;
        for (Pack pack : PACKS) {
            Item small = pack.small();
            Predicate<ItemStack> big = pack.big();
            int have = count(companion, s -> s.is(small));
            int low = pack.low().applyAsInt(companion);
            if (have < low) {
                changed |= unpack(companion, level, small, low);
                continue;
            }
            int keep = pack.keep().applyAsInt(companion);
            for (int i = 0; i < 8 && count(companion, s -> s.is(small)) - keep >= 9; i++) {
                if (craft(companion, level, "MMMMMMMMM", 3, 3, s -> s.is(small), null, big).isEmpty()) {
                    break;
                }
                changed = true;
            }
        }
        return changed;
    }

    // Tách khối ra cho tới khi có ít nhất `need` món `small` (hoặc hết khối).
    public static boolean unpack(SoulfellowEntity companion, ServerLevel level, Item small, int need) {
        Predicate<ItemStack> big = null;
        for (Pack pack : PACKS) {
            if (pack.small() == small) {
                big = pack.big();
            }
        }
        if (big == null) {
            return false;
        }
        final Predicate<ItemStack> from = big;
        boolean changed = false;
        while (count(companion, s -> s.is(small)) < need && count(companion, from) > 0) {
            if (craft(companion, level, "M", 1, 1, from, null, s -> s.is(small)).isEmpty()) {
                break;
            }
            changed = true;
        }
        return changed;
    }

    // Thỏi sắt giữ lại: Khiên, Xô, cuốc / kiếm / rìu sắt, Kéo, Lò luyện kim còn thiếu, cộng chút dư.
    private static int ironToKeep(SoulfellowEntity companion) {
        return (hasShield(companion) ? 0 : 1) + (hasBucket(companion) ? 0 : 3)
                + (hasAtLeast(companion, ItemTags.PICKAXES, Items.IRON_PICKAXE) ? 0 : 3)
                + (hasAtLeast(companion, ItemTags.SWORDS, Items.IRON_SWORD) ? 0 : 2)
                + (hasAtLeast(companion, ItemTags.AXES, Items.IRON_AXE) ? 0 : 3)
                + (count(companion, st -> st.is(Items.SHEARS)) > 0 ? 0 : 2) + blastReserve(companion) + 3;
    }

    // Than giữ lại: đủ làm Đuốc và nung đống quặng thô đang mang (như wantsCoal).
    private static int coalToKeep(SoulfellowEntity companion) {
        return COAL_STOCK + Math.min(64, (count(companion, RAW_ORE) + 9 * rawBlocks(companion) + 7) / 8);
    }

    // Kim cương giữ lại cho cuốc / kiếm / rìu kim cương còn thiếu.
    private static int diamondToKeep(SoulfellowEntity companion) {
        return (hasAtLeast(companion, ItemTags.PICKAXES, Items.DIAMOND_PICKAXE) ? 0 : 3)
                + (hasAtLeast(companion, ItemTags.SWORDS, Items.DIAMOND_SWORD) ? 0 : 2)
                + (hasAtLeast(companion, ItemTags.AXES, Items.DIAMOND_AXE) ? 0 : 3);
    }

    private static int rawBlocks(SoulfellowEntity companion) {
        return count(companion, s -> s.is(Items.RAW_COPPER_BLOCK) || s.is(Items.RAW_IRON_BLOCK) || s.is(Items.RAW_GOLD_BLOCK));
    }

    // Lò luyện kim: 5 Thỏi sắt quanh Lò nung, hàng dưới 3 Đá nhẵn (cần Bàn chế tạo). Lò nung đang đặt thì chờ lấy về.
    private static ItemStack craftBlastFurnace(SoulfellowEntity companion, ServerLevel level) {
        if (!wantsBlastFurnace(companion) || count(companion, IRON) < BLAST_IRON
                || count(companion, SMOOTH_STONE) < BLAST_SMOOTH_STONE || count(companion, s -> s.is(Items.FURNACE)) < 1
                || !CompanionCrafting.ensureTable(companion, level)) {
            return ItemStack.EMPTY;
        }
        ItemStack iron = new ItemStack(Items.IRON_INGOT);
        ItemStack smooth = new ItemStack(Items.SMOOTH_STONE);
        List<ItemStack> grid = List.of(iron, iron, iron, iron, new ItemStack(Items.FURNACE), iron, smooth, smooth, smooth);
        ItemStack result = CompanionCrafting.result(level, 3, 3, grid);
        if (!result.is(Items.BLAST_FURNACE) || !companion.getBag().canAddItem(result)) {
            return ItemStack.EMPTY;
        }
        CompanionCrafting.take(companion.getBag(), IRON, BLAST_IRON);
        CompanionCrafting.take(companion.getBag(), SMOOTH_STONE, BLAST_SMOOTH_STONE);
        CompanionCrafting.take(companion.getBag(), s -> s.is(Items.FURNACE), 1);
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
        return count(companion, COAL) * 8 + saplings + spare * 3 / 2 + count(companion, s -> spareWoodTool(companion, s));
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

    // Đặt lò ở ô trống cạnh mình rồi bỏ quặng và nhiên liệu vào. Quặng thì dùng Lò luyện kim nếu có;
    // nung Đá / Đá cuội (làm Đá nhẵn) hoặc không có Lò luyện kim thì dùng Lò nung. Trả về true nếu đã đặt.
    public static boolean placeFurnace(SoulfellowEntity companion, ServerLevel level) {
        // Beta 2: ở nhà có sẵn lò rảnh thì dùng lò của nhà (tới nơi mới bỏ quặng vào, xong để lò lại đó).
        BlockPos homeFurnace = freeHomeFurnace(companion, level);
        if (homeFurnace != null) {
            companion.setWorkFurnace(homeFurnace);
            return true;
        }
        BlockPos spot = findFurnaceSpot(companion, level);
        if (spot == null) {
            return false;
        }
        boolean blast = count(companion, s -> s.is(Items.BLAST_FURNACE)) > 0 && count(companion, RAW_ORE) > 0
                && (stoneToSmelt(companion) == null || count(companion, s -> s.is(Items.FURNACE)) == 0);
        Item item = blast ? Items.BLAST_FURNACE : Items.FURNACE;
        if (!CompanionCrafting.take(companion.getBag(), s -> s.is(item), 1)) {
            return false;
        }
        BlockState state = (blast ? Blocks.BLAST_FURNACE : Blocks.FURNACE).defaultBlockState()
                .setValue(AbstractFurnaceBlock.FACING, companion.getDirection().getOpposite());
        level.setBlock(spot, state, 3);
        level.gameEvent(GameEvent.BLOCK_PLACE, spot, GameEvent.Context.of(companion, state));
        com.tranquoc.soulfellow.mc.McSounds.playPlace(level, spot, state);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.setWorkFurnace(spot);
        AbstractFurnaceBlockEntity furnace = placedFurnace(companion);
        if (furnace != null) {
            loadFurnace(companion, level, furnace);
        }
        return true;
    }

    public static BlockPos findPlaceSpot(SoulfellowEntity companion, ServerLevel level) {
        return findFurnaceSpot(companion, level);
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
        boolean blast = furnace.getBlockState().is(Blocks.BLAST_FURNACE); // Lò luyện kim chỉ nung quặng
        Item stone = blast ? null : stoneToSmelt(companion);
        if (!input.isEmpty()) {
            chosen = input.getItem();
            room = input.is(ItemTags.LOGS) || input.is(Items.STONE) || input.is(Items.COBBLESTONE)
                    ? 0 : Math.max(0, SMELT_BATCH - input.getCount());
        } else if (stone != null) {
            chosen = stone; // Đá nhẵn cho Lò luyện kim trước (Đá cuội → Đá → Đá nhẵn)
            room = smoothStoneShort(companion);
        } else if (!blast && rawOre > 0 && count(companion, COAL) == 0 && charcoalLogs(companion) > 0) {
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
        } else if (count(companion, s -> s.is(Items.RAW_GOLD)) > 0) {
            chosen = Items.RAW_GOLD; // Vàng không dùng làm đồ: nung sau cùng, Thỏi vàng để dành cho chủ
            room = SMELT_BATCH;
        } else if (!blast && count(companion, cookable(companion)) > 0) {
            // Beta 2: nướng chín đồ ăn sống; Thịt thối ra Da (khi có công thức) để làm Túi.
            chosen = CompanionCrafting.findStack(companion.getBag(), cookable(companion)).getItem();
            room = SMELT_BATCH;
        } else if (!blast && count(companion, s -> isAddonFurnaceInput(companion, s)) > 0) {
            // Đồ mod cài thêm muốn nung (vd. đun Chai nước bẩn thành Chai nước của Soulfellow Extras).
            chosen = CompanionCrafting.findStack(companion.getBag(), s -> isAddonFurnaceInput(companion, s)).getItem();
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
        int per = COAL.test(stack) ? 16 : SAPLING.test(stack) ? 1 : WOOD_TOOL.test(stack) ? 2 : 3;
        return stack.getCount() * per;
    }

    // Thêm nhiên liệu theo thứ tự: Than → Than củi → Chồi cây (khi có nhiều) → Ván dư. Ô nhiên liệu đang có loại nào
    // thì chỉ thêm đúng loại đó (một ô một loại như người chơi). Trả về số nửa món đã thêm.
    public static int addFuel(SoulfellowEntity companion, ServerLevel level, AbstractFurnaceBlockEntity furnace, int halves) {
        ItemStack slot = furnace.getItem(1);
        int added = 0;
        // Beta 2: đồ gỗ thừa (đã có đồ đá trở lên cùng loại) đốt trước, mỗi lần một món (1 món nung).
        if (slot.isEmpty() && halves > 0) {
            ItemStack tool = CompanionCrafting.findStack(companion.getBag(), s -> spareWoodTool(companion, s));
            if (tool != null) {
                furnace.setItem(1, tool.copyWithCount(1));
                tool.shrink(1);
                return 2;
            }
        }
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
