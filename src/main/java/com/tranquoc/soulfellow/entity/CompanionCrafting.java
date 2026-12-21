package com.tranquoc.soulfellow.entity;

import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.RecipeType;
import net.minecraft.world.level.block.Blocks;

// Companion tự chế đồ từ túi theo đúng công thức của game (đọc RecipeManager, nên đổi màu / công thức theo bản game
// hay datapack đều đúng). Như người chơi: công thức 2x2 làm được ngay trong túi, công thức 3x3 phải có Bàn chế tạo
// (trong túi hoặc đặt trong 5 block); không có bàn thì tự làm từ Khúc gỗ / Ván như người chơi.
public final class CompanionCrafting {

    private CompanionCrafting() {}

    // Kết quả của một lưới chế tạo (trống nếu không khớp công thức nào).
    public static ItemStack result(ServerLevel level, int width, int height, List<ItemStack> grid) {
        CraftingInput input = CraftingInput.of(width, height, grid);
        return level.recipeAccess().getRecipeFor(RecipeType.CRAFTING, input, level)
                .map(holder -> holder.value().assemble(input))
                .orElse(ItemStack.EMPTY);
    }

    // Có Bàn chế tạo dùng được không; không có thì thử làm một cái (1 Khúc gỗ → 4 Ván → bàn, đều là công thức 2x2).
    public static boolean ensureTable(SoulfellowEntity companion, ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        if (tableNearby(companion, level)) {
            return true;
        }
        if (count(bag, s -> s.is(Items.CRAFTING_TABLE)) > 0) {
            // Beta 2: nhà chưa có Bàn chế tạo thì đặt cái trong túi ở nhà và để luôn đó.
            if (companion.isAtHome()) {
                placeAtHome(companion, level, Items.CRAFTING_TABLE, Blocks.CRAFTING_TABLE);
            }
            return true;
        }
        // Ván: dùng loại có sẵn >= 4, không thì xẻ 1 Khúc gỗ.
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(ItemTags.PLANKS) && stack.getCount() >= 4) {
                return makeTable(companion, level, stack.copyWithCount(1));
            }
        }
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.is(ItemTags.LOGS)) {
                continue;
            }
            ItemStack planks = result(level, 1, 1, List.of(stack.copyWithCount(1)));
            if (planks.isEmpty() || planks.getCount() < 4) {
                continue;
            }
            stack.shrink(1);
            give(companion, planks);
            return makeTable(companion, level, planks.copyWithCount(1));
        }
        return false;
    }

    // ensureTable xong mà ở nhà: bàn vừa làm (trong túi) thì đặt luôn ở nhà.
    private static boolean placeNewTable(SoulfellowEntity companion, ServerLevel level) {
        if (companion.isAtHome()) {
            placeAtHome(companion, level, Items.CRAFTING_TABLE, Blocks.CRAFTING_TABLE);
        }
        return true;
    }

    // Beta 2: đặt một khối làm việc (Bàn chế tạo, Bàn rèn) trong túi xuống cạnh mình ở nhà, để luôn đó.
    public static boolean placeAtHome(SoulfellowEntity companion, ServerLevel level, net.minecraft.world.item.Item item,
                                      net.minecraft.world.level.block.Block block) {
        if (!companion.isAtHome() || count(companion.getBag(), s -> s.is(item)) == 0) {
            return false;
        }
        BlockPos spot = CompanionProgression.findPlaceSpot(companion, level);
        if (spot == null || !take(companion.getBag(), s -> s.is(item), 1)) {
            return false;
        }
        net.minecraft.world.level.block.state.BlockState state = block.defaultBlockState();
        level.setBlock(spot, state, 3);
        level.gameEvent(net.minecraft.world.level.gameevent.GameEvent.BLOCK_PLACE, spot,
                net.minecraft.world.level.gameevent.GameEvent.Context.of(companion, state));
        com.tranquoc.soulfellow.mc.McSounds.playPlace(level, spot, state);
        companion.swing(net.minecraft.world.InteractionHand.MAIN_HAND,
                net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
        com.tranquoc.soulfellow.ai.HomeStations.remember(companion, block, spot);
        return true;
    }

    // Có Bàn chế tạo đặt trong 5 block quanh mình (ở nhà: bàn đặt ở bất cứ đâu trong nhà).
    public static boolean tableNearby(SoulfellowEntity companion, ServerLevel level) {
        if (companion.isAtHome() && com.tranquoc.soulfellow.ai.HomeStations.has(companion, level, Blocks.CRAFTING_TABLE)) {
            return true;
        }
        BlockPos center = companion.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -2, -5), center.offset(5, 2, 5))) {
            if (level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) {
                return true;
            }
        }
        return false;
    }

    private static boolean makeTable(SoulfellowEntity companion, ServerLevel level, ItemStack plank) {
        ItemStack table = result(level, 2, 2, Collections.nCopies(4, plank));
        if (table.isEmpty() || !take(companion.getBag(), s -> ItemStack.isSameItemSameComponents(s, plank), 4)) {
            return false;
        }
        give(companion, table);
        return placeNewTable(companion, level);
    }

    // Làm một cái Đệm: dùng 3 Phiến len cùng màu có sẵn, không thì 3 Len cùng màu → 6 Phiến len → Đệm.
    // Cần Bàn chế tạo (công thức 3 ô một hàng). Trả về true nếu túi đã có Đệm.
    public static boolean craftCushion(SoulfellowEntity companion, ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        if (count(bag, s -> s.is(ItemTags.CUSHIONS)) > 0) {
            return true;
        }
        if (findStack(bag, s -> s.is(ItemTags.WOOL_SLABS) || s.is(ItemTags.WOOL)) == null
                || !ensureTable(companion, level)) {
            return false;
        }
        // 1) Phiến len sẵn có.
        if (cushionFrom(companion, level, s -> s.is(ItemTags.WOOL_SLABS))) {
            return true;
        }
        // 2) Len → Phiến len → Đệm.
        List<ItemStack> wools = new ArrayList<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(ItemTags.WOOL) && wools.stream().noneMatch(w -> ItemStack.isSameItemSameComponents(w, stack))) {
                wools.add(stack.copyWithCount(1));
            }
        }
        for (ItemStack wool : wools) {
            if (count(bag, s -> ItemStack.isSameItemSameComponents(s, wool)) < 3) {
                continue;
            }
            ItemStack slabs = result(level, 3, 1, Collections.nCopies(3, wool));
            if (slabs.isEmpty()) {
                continue;
            }
            take(bag, s -> ItemStack.isSameItemSameComponents(s, wool), 3);
            give(companion, slabs);
            if (cushionFrom(companion, level, s -> ItemStack.isSameItemSameComponents(s, slabs.copyWithCount(1)))) {
                return true;
            }
        }
        return false;
    }

    private static boolean cushionFrom(SoulfellowEntity companion, ServerLevel level, Predicate<ItemStack> slabMatch) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!slabMatch.test(stack) || count(bag, s -> ItemStack.isSameItemSameComponents(s, stack)) < 3) {
                continue;
            }
            ItemStack slab = stack.copyWithCount(1);
            ItemStack cushion = result(level, 3, 1, Collections.nCopies(3, slab));
            if (cushion.isEmpty() || !cushion.is(ItemTags.CUSHIONS)) {
                continue;
            }
            take(bag, s -> ItemStack.isSameItemSameComponents(s, slab), 3);
            give(companion, cushion);
            return true;
        }
        return false;
    }

    // ---------- Bánh mì từ Kiện rơm ----------

    private static final Predicate<ItemStack> WHEAT = s -> s.is(Items.WHEAT);
    private static final Predicate<ItemStack> HAY = s -> s.is(Items.HAY_BLOCK);

    public static final int STRAW_BED_STOCK = 2; // còn ít hơn chừng này Giường rơm thì làm thêm

    // Giường rơm: 3 Kiện rơm một hàng ở Bàn chế tạo → 4 Giường rơm (công thức của game). Làm khi còn ít hơn
    // STRAW_BED_STOCK cái. Trả về true nếu vừa làm.
    public static boolean craftStrawBeds(SoulfellowEntity companion, ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        if (count(bag, s -> s.is(Items.STRAW_BED)) >= STRAW_BED_STOCK || count(bag, HAY) < 3
                || !ensureTable(companion, level)) {
            return false;
        }
        ItemStack beds = result(level, 3, 1, Collections.nCopies(3, new ItemStack(Items.HAY_BLOCK)));
        if (!beds.is(Items.STRAW_BED) || !take(bag, HAY, 3)) {
            return false;
        }
        give(companion, beds);
        return true;
    }

    // Hết đồ ăn (đồ ăn trong túi ít hơn foodStock): tháo Kiện rơm ra Lúa mì (1 ô, làm trong túi), 3 Lúa mì thành
    // Bánh mì ở Bàn chế tạo (3 ô một hàng), như người chơi. Mỗi lần gọi làm một bước; trả về true nếu vừa làm.
    public static boolean makeBread(SoulfellowEntity companion, ServerLevel level, int foodStock) {
        SimpleContainer bag = companion.getBag();
        if (count(bag, s -> com.tranquoc.soulfellow.knowledge.ItemKnowledge.role(s)
                == com.tranquoc.soulfellow.knowledge.ItemKnowledge.Role.FOOD) >= foodStock) {
            return false;
        }
        if (count(bag, WHEAT) >= 3) {
            if (!ensureTable(companion, level)) {
                return false;
            }
            ItemStack bread = result(level, 3, 1, Collections.nCopies(3, new ItemStack(Items.WHEAT)));
            if (bread.isEmpty() || !take(bag, WHEAT, 3)) {
                return false;
            }
            give(companion, bread);
            return true;
        }
        if (count(bag, HAY) > 0) {
            ItemStack wheat = result(level, 1, 1, List.of(new ItemStack(Items.HAY_BLOCK)));
            if (!wheat.is(Items.WHEAT) || !take(bag, HAY, 1)) {
                return false;
            }
            give(companion, wheat);
            return true;
        }
        return false;
    }

    // ---------- Túi ----------

    public static int count(SimpleContainer bag, Predicate<ItemStack> match) {
        int total = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (match.test(bag.getItem(i))) {
                total += bag.getItem(i).getCount();
            }
        }
        return total;
    }

    public static ItemStack findStack(SimpleContainer bag, Predicate<ItemStack> match) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty() && match.test(bag.getItem(i))) {
                return bag.getItem(i);
            }
        }
        return null;
    }

    public static boolean take(SimpleContainer bag, Predicate<ItemStack> match, int amount) {
        if (count(bag, match) < amount) {
            return false;
        }
        for (int i = 0; i < bag.getContainerSize() && amount > 0; i++) {
            ItemStack stack = bag.getItem(i);
            if (match.test(stack)) {
                int n = Math.min(amount, stack.getCount());
                stack.shrink(n);
                amount -= n;
            }
        }
        bag.setChanged();
        return true;
    }

    // Cho vào túi; túi đầy thì rơi xuống chân (như người chơi chế đồ lúc túi đầy).
    public static void give(SoulfellowEntity companion, ItemStack stack) {
        ItemStack rest = companion.getBag().addItem(stack.copy());
        if (!rest.isEmpty() && companion.level() instanceof ServerLevel level) {
            companion.spawnAtLocation(level, rest);
        }
        companion.getBag().setChanged();
    }
}
