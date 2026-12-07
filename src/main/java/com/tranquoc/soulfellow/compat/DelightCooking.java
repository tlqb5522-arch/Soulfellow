package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.ai.CompanionStoreGoal;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Farmer's Delight (Refabricated) và các bản Delight: Đầu bếp nấu bằng Nồi nấu (farmersdelight:cooking_pot).
// Không cần FD lúc build: Nồi được nhận theo id khối, nguyên liệu bỏ vào / lấy món ra qua Fabric Transfer API
// (mặt trên = 6 ô nguyên liệu, mặt khác = ô vật chứa (Bát) và ô món ăn), công thức đọc từ sổ công thức của game
// theo kiểu "farmersdelight:cooking" — nên món của mọi bản Delight dùng Nồi FD đều nấu được.
// Như người chơi: Nồi phải có nhiệt bên dưới (thẻ farmersdelight:heat_sources, hoặc khối dẫn nhiệt đặt trên nguồn nhiệt).
public final class DelightCooking {
    private static final Identifier POT = Identifier.fromNamespaceAndPath("farmersdelight", "cooking_pot");
    private static final Identifier COOKING = Identifier.fromNamespaceAndPath("farmersdelight", "cooking");
    private static final Identifier CUTTING = Identifier.fromNamespaceAndPath("farmersdelight", "cutting");
    private static final int KEEP_CUT = 8;        // nguyên liệu đã thái giữ chừng này phần là đủ
    private static final int CUTS_PER_VISIT = 4;
    private static final TagKey<Block> HEAT_SOURCES = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("farmersdelight", "heat_sources"));
    private static final TagKey<Block> HEAT_CONDUCTORS = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("farmersdelight", "heat_conductors"));
    private static final int INPUT_SLOTS = 6;
    private static final int KEEP_MEALS = 4;      // món nào đã có từ chừng này phần thì nấu món khác
    public static final int SEARCH = 12;

    private DelightCooking() {}

    public static boolean isPot(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(POT);
    }

    public static boolean heated(ServerLevel level, BlockPos pot) {
        BlockState below = level.getBlockState(pot.below());
        return below.is(HEAT_SOURCES) || below.is(HEAT_CONDUCTORS) && level.getBlockState(pot.below(2)).is(HEAT_SOURCES);
    }

    public static boolean isKitchen(ServerLevel level, BlockPos pos) {
        return isPot(level.getBlockState(pos)) || board(level, pos) != null;
    }

    // Nồi hoặc Thớt gần chỗ làm của Đầu bếp đang có việc. Nồi trước (lấy món, bắt đầu nấu), rồi Thớt (thái nguyên liệu).
    public static @Nullable BlockPos findWork(SoulfellowEntity cook, ServerLevel level, BlockPos site) {
        BlockPos board = null;
        boolean cutChecked = false;
        boolean canCut = false;
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-SEARCH, -3, -SEARCH), site.offset(SEARCH, 3, SEARCH))) {
            if (isPot(level.getBlockState(pos))) {
                if (heated(level, pos) && (hasMeal(level, pos) || !busy(level, pos) && pickRecipe(cook, level) != null)) {
                    return pos.immutable();
                }
            } else if (board == null) {
                BlockEntity entity = board(level, pos);
                if (entity != null && stored(entity).isEmpty()) {
                    if (!cutChecked) {
                        cutChecked = true;
                        canCut = pickCut(cook, level) != null;
                    }
                    if (canCut) {
                        board = pos.immutable();
                    }
                }
            }
        }
        return board;
    }

    public static void service(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        if (isPot(level.getBlockState(pos))) {
            servicePot(cook, level, pos);
        } else {
            cut(cook, level, pos);
        }
    }

    // Tới Nồi: lấy món đã nấu, rồi bỏ nguyên liệu cho mẻ mới.
    private static void servicePot(SoulfellowEntity cook, ServerLevel level, BlockPos pot) {
        collectMeals(cook, level, pot);
        if (!heated(level, pot) || busy(level, pot)) {
            return;
        }
        Recipe<?> recipe = pickRecipe(cook, level);
        if (recipe != null) {
            startCooking(cook, level, pot, recipe);
        }
    }

    private static @Nullable Storage<ItemVariant> side(ServerLevel level, BlockPos pot, Direction face) {
        return ItemStorage.SIDED.find(level, pot, face);
    }

    private static boolean hasMeal(ServerLevel level, BlockPos pot) {
        Storage<ItemVariant> out = side(level, pot, Direction.DOWN);
        if (out == null) {
            return false;
        }
        for (StorageView<ItemVariant> view : out) {
            if (!view.isResourceBlank() && view.getAmount() > 0) {
                return true;
            }
        }
        return false;
    }

    // Đang có nguyên liệu trong Nồi (đang nấu hoặc chờ): không bỏ thêm.
    private static boolean busy(ServerLevel level, BlockPos pot) {
        Storage<ItemVariant> in = side(level, pot, Direction.UP);
        if (in == null) {
            return true;
        }
        for (StorageView<ItemVariant> view : in) {
            if (!view.isResourceBlank() && view.getAmount() > 0) {
                return true;
            }
        }
        return false;
    }

    private static void collectMeals(SoulfellowEntity cook, ServerLevel level, BlockPos pot) {
        Storage<ItemVariant> out = side(level, pot, Direction.DOWN);
        if (out == null) {
            return;
        }
        List<ItemStack> taken = new ArrayList<>();
        try (Transaction tx = Transaction.openOuter()) {
            for (StorageView<ItemVariant> view : out) {
                if (view.isResourceBlank()) {
                    continue;
                }
                ItemVariant variant = view.getResource();
                long got = view.extract(variant, view.getAmount(), tx);
                if (got > 0) {
                    taken.add(variant.toStack((int) got));
                }
            }
            tx.commit();
        }
        for (ItemStack stack : taken) {
            CompanionCrafting.give(cook, stack);
        }
        if (!taken.isEmpty()) {
            level.playSound(null, pot, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4F, 1.0F);
        }
    }

    // Món nấu được bằng đồ trong túi + rương ở nhà, ưu tiên món đang có ít.
    private static @Nullable Recipe<?> pickRecipe(SoulfellowEntity cook, ServerLevel level) {
        List<Recipe<?>> candidates = new ArrayList<>();
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            if (!COOKING.equals(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()))) {
                continue;
            }
            ItemStack meal = template(recipe, "result");
            if (!meal.isEmpty() && CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, meal)) >= KEEP_MEALS) {
                continue;
            }
            candidates.add(recipe);
        }
        Collections.shuffle(candidates, new java.util.Random(cook.getRandom().nextLong()));
        for (Recipe<?> recipe : candidates) {
            if (available(cook, level, recipe)) {
                return recipe;
            }
        }
        return null;
    }

    private static List<Recipe<?>> recipes(ServerLevel level, Identifier type) {
        List<Recipe<?>> list = new ArrayList<>();
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            if (type.equals(BuiltInRegistries.RECIPE_TYPE.getKey(holder.value().getType()))) {
                list.add(holder.value());
            }
        }
        return list;
    }

    private static List<Ingredient> ingredients(Recipe<?> recipe) {
        return recipe.placementInfo().ingredients();
    }

    // Đủ từng nguyên liệu (mỗi nguyên liệu một món riêng) và vật chứa (Bát...) nếu món cần.
    private static boolean available(SoulfellowEntity cook, ServerLevel level, Recipe<?> recipe) {
        List<Ingredient> needs = ingredients(recipe);
        if (needs.isEmpty() || needs.size() > INPUT_SLOTS) {
            return false;
        }
        List<ItemStack> pool = new ArrayList<>();
        collect(cook.getBag(), pool);
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                collect(container, pool);
            }
        }
        for (Ingredient need : needs) {
            boolean found = false;
            for (ItemStack stack : pool) {
                if (stack.getCount() > 0 && need.test(stack)) {
                    stack.shrink(1);
                    found = true;
                    break;
                }
            }
            if (!found) {
                return false;
            }
        }
        ItemStack container = template(recipe, "container");
        return container.isEmpty() || CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, container)) > 0;
    }

    private static void collect(Container container, List<ItemStack> pool) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                pool.add(stack.copy());
            }
        }
    }

    // Như người chơi mở Nồi: mỗi nguyên liệu vào một ô (thiếu trong túi thì ra rương nhà lấy), vật chứa vào ô vật chứa.
    private static void startCooking(SoulfellowEntity cook, ServerLevel level, BlockPos pot, Recipe<?> recipe) {
        Storage<ItemVariant> in = side(level, pot, Direction.UP);
        if (!(in instanceof SlottedStorage<ItemVariant> slots) || slots.getSlotCount() < INPUT_SLOTS) {
            return;
        }
        List<Ingredient> needs = ingredients(recipe);
        List<ItemStack> picked = new ArrayList<>();
        for (Ingredient need : needs) {
            ItemStack one = takeOne(cook, level, need);
            if (one.isEmpty()) {
                picked.forEach(s -> CompanionCrafting.give(cook, s)); // thiếu: trả lại túi
                return;
            }
            picked.add(one);
        }
        try (Transaction tx = Transaction.openOuter()) {
            for (int i = 0; i < picked.size(); i++) {
                ItemStack one = picked.get(i);
                if (slots.getSlot(i).insert(ItemVariant.of(one), 1, tx) != 1) {
                    picked.forEach(s -> CompanionCrafting.give(cook, s));
                    return; // giao dịch không commit: Nồi giữ nguyên
                }
            }
            tx.commit();
        }
        ItemStack container = template(recipe, "container");
        if (!container.isEmpty()) {
            Storage<ItemVariant> holder = side(level, pot, Direction.NORTH);
            ItemStack bowls = CompanionCrafting.findStack(cook.getBag(), s -> ItemStack.isSameItem(s, container));
            if (holder != null && bowls != null) {
                try (Transaction tx = Transaction.openOuter()) {
                    long put = holder.insert(ItemVariant.of(bowls), bowls.getCount(), tx);
                    tx.commit();
                    bowls.shrink((int) put);
                }
            }
        }
        level.playSound(null, pot, SoundEvents.BUCKET_FILL, SoundSource.BLOCKS, 0.3F, 1.4F);
    }

    private static ItemStack takeOne(SoulfellowEntity cook, ServerLevel level, Ingredient need) {
        SimpleContainer bag = cook.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && need.test(stack)) {
                return stack.split(1);
            }
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (!stack.isEmpty() && need.test(stack)) {
                        ItemStack one = stack.split(1);
                        container.setChanged();
                        return one;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    // ---------- Thớt (Cutting Board) ----------
    // Như người chơi: đặt một món lên Thớt, cầm đúng công cụ (Dao, Rìu...) bấm vào Thớt, nhặt đồ thái ra.
    // Chỉ thái ra thứ dùng làm nguyên liệu nấu ở Nồi (Lá bắp cải, Thịt bò băm...) và còn ít hơn KEEP_CUT phần,
    // để không thái bừa gỗ, đồ ăn của chủ. Thớt đang có đồ (của người khác) thì không đụng.
    // Nhận Thớt theo hàm của khối FD (processStoredItemUsingTool), nên Thớt các loại gỗ của bản Delight khác cũng dùng được.

    private record Cut(Ingredient input, Ingredient tool) {}

    private static @Nullable BlockEntity board(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.hasBlockEntity() || !BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().contains("cutting_board")) {
            return null;
        }
        BlockEntity entity = level.getBlockEntity(pos);
        return entity != null && method(entity, "processStoredItemUsingTool", ItemStack.class, Player.class) != null ? entity : null;
    }

    private static @Nullable Method method(Object target, String name, Class<?>... args) {
        try {
            return target.getClass().getMethod(name, args);
        } catch (NoSuchMethodException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable Object call(Object target, String name, Class<?>[] types, Object... args) {
        Method m = method(target, name, types);
        if (m == null) {
            return null;
        }
        try {
            return m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static ItemStack stored(BlockEntity board) {
        return call(board, "getStoredItem", new Class<?>[0]) instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    private static @Nullable Cut pickCut(SoulfellowEntity cook, ServerLevel level) {
        List<Ingredient> wanted = new ArrayList<>();
        for (Recipe<?> recipe : recipes(level, COOKING)) {
            wanted.addAll(ingredients(recipe));
        }
        if (wanted.isEmpty()) {
            return null;
        }
        for (Recipe<?> recipe : recipes(level, CUTTING)) {
            if (!(call(recipe, "getInput", new Class<?>[0]) instanceof Ingredient input)
                    || !(call(recipe, "getTool", new Class<?>[0]) instanceof Ingredient tool)) {
                continue;
            }
            boolean useful = false;
            for (ItemStack result : templates(recipe, "getResults")) {
                if (!input.test(result) && wanted.stream().anyMatch(w -> w.test(result))
                        && CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, result)) < KEEP_CUT) {
                    useful = true;
                    break;
                }
            }
            if (useful && hasTool(cook, tool) && hasInput(cook, level, input)) {
                return new Cut(input, tool);
            }
        }
        return null;
    }

    private static boolean hasTool(SoulfellowEntity cook, Ingredient tool) {
        return tool.test(cook.getMainHandItem()) || CompanionCrafting.findStack(cook.getBag(), tool::test) != null;
    }

    private static boolean equipTool(SoulfellowEntity cook, Ingredient tool) {
        if (tool.test(cook.getMainHandItem())) {
            return true;
        }
        SimpleContainer bag = cook.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty() && tool.test(bag.getItem(i))) {
                com.tranquoc.soulfellow.ai.BlockBreaking.swap(cook, i);
                return true;
            }
        }
        return false;
    }

    private static boolean hasInput(SoulfellowEntity cook, ServerLevel level, Ingredient input) {
        if (CompanionCrafting.findStack(cook.getBag(), input::test) != null) {
            return true;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (!stack.isEmpty() && input.test(stack)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static void cut(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        BlockEntity board = board(level, pos);
        if (board == null || !stored(board).isEmpty()) {
            return;
        }
        for (int n = 0; n < CUTS_PER_VISIT; n++) {
            Cut cut = pickCut(cook, level);
            if (cut == null || !equipTool(cook, cut.tool())) {
                break;
            }
            ItemStack one = takeOne(cook, level, cut.input());
            if (one.isEmpty()) {
                break;
            }
            Object left = call(board, "addItem", new Class<?>[] {ItemStack.class}, one);
            if (!(left instanceof ItemStack rest) || !rest.isEmpty()) {
                CompanionCrafting.give(cook, one);
                break;
            }
            Object done = call(board, "processStoredItemUsingTool", new Class<?>[] {ItemStack.class, Player.class},
                    cook.getMainHandItem(), null);
            if (!Boolean.TRUE.equals(done)) {
                // Thớt không nhận công thức này: lấy món lại, thôi.
                if (call(board, "removeItem", new Class<?>[0]) instanceof ItemStack back && !back.isEmpty()) {
                    CompanionCrafting.give(cook, back);
                }
                break;
            }
            // Đồ thái văng ra cạnh Thớt: nhặt luôn như người chơi đứng sát.
            for (ItemEntity drop : level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.0), e -> e.tickCount == 0)) {
                CompanionCrafting.give(cook, drop.getItem().copy());
                drop.discard();
            }
        }
        com.tranquoc.soulfellow.ai.BlockBreaking.equipBestWeapon(cook);
    }

    private static List<ItemStack> templates(Recipe<?> recipe, String method) {
        List<ItemStack> out = new ArrayList<>();
        if (call(recipe, method, new Class<?>[0]) instanceof List<?> list) {
            for (Object template : list) {
                if (template != null && call(template, "create", new Class<?>[0]) instanceof ItemStack stack && !stack.isEmpty()) {
                    out.add(stack);
                }
            }
        }
        return out;
    }

    // CookingPotRecipe.result() / container() trả ItemStackTemplate; đọc qua reflection để không phụ thuộc FD lúc build.
    private static ItemStack template(Recipe<?> recipe, String method) {
        try {
            Object template = recipe.getClass().getMethod(method).invoke(recipe);
            if (template == null) {
                return ItemStack.EMPTY;
            }
            Object stack = template.getClass().getMethod("create").invoke(template);
            return stack instanceof ItemStack item ? item : ItemStack.EMPTY;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return ItemStack.EMPTY;
        }
    }
}
