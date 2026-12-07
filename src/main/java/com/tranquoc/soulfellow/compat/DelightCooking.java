package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.ai.CompanionStoreGoal;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Collections;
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

    // Nồi gần chỗ làm của Đầu bếp đang có việc (lấy món, hoặc bắt đầu nấu được).
    public static @Nullable BlockPos findWork(SoulfellowEntity cook, ServerLevel level, BlockPos site) {
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-SEARCH, -3, -SEARCH), site.offset(SEARCH, 3, SEARCH))) {
            if (isPot(level.getBlockState(pos)) && heated(level, pos)
                    && (hasMeal(level, pos) || !busy(level, pos) && pickRecipe(cook, level) != null)) {
                return pos.immutable();
            }
        }
        return null;
    }

    // Tới nơi: lấy món đã nấu, rồi bỏ nguyên liệu cho mẻ mới.
    public static void service(SoulfellowEntity cook, ServerLevel level, BlockPos pot) {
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
