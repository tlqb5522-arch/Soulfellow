package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.ref.WeakReference;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ItemStackTemplate;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.CraftingInput;
import net.minecraft.world.item.crafting.CraftingRecipe;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.PlacementInfo;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.item.crafting.ShapedRecipe;
import org.jspecify.annotations.Nullable;

// Đồ sống của Bếp Lửa phải chế trước rồi mới hấp, chiên, nướng (Há cảo sống, Bánh trung thu sống, Pizza sống...): Đầu bếp tự làm
// từ nguyên liệu trong túi và rương nhà theo đúng công thức chế tạo của mod đó. Thiếu bột hay vỏ bánh thì nhào luôn từ Lúa mì.
// Công thức quá 4 món cần Bàn chế tạo, như người chơi.
final class RawDishes {
    private static final Identifier FD_DOUGH = Identifier.fromNamespaceAndPath("farmersdelight", "dough");

    // Một cách chế: nguyên liệu từng ô của lưới (null = ô trống). keepsWater: Xô nước dùng xong vẫn đầy.
    record Make(List<@Nullable Ingredient> grid, int width, int height, ItemStack result, boolean keepsWater) {
        boolean needsTable() {
            return width > 2 || height > 2;
        }
    }

    private static WeakReference<Object> source = new WeakReference<>(null);
    private static List<Make> dishes = List.of();
    private static List<Make> bases = List.of(); // bột, vỏ bánh

    private RawDishes() {}

    private static void read(ServerLevel level) {
        if (source.get() == level.recipeAccess()) {
            return;
        }
        List<Make> raw = new ArrayList<>();
        List<Make> doughs = new ArrayList<>();
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            if (!(holder.value() instanceof CraftingRecipe recipe)) {
                continue;
            }
            Identifier id = holder.id().identifier();
            boolean dish = id.getNamespace().equals("emberdelight") && id.getPath().startsWith("raw_");
            if (dish || id.getPath().contains("dough") || id.getPath().endsWith("pie_crust")) {
                Make make = FD_DOUGH.equals(BuiltInRegistries.RECIPE_SERIALIZER.getKey(recipe.getSerializer())) ? fdDough(recipe) : make(recipe);
                if (make != null && !make.result().isEmpty()) {
                    (dish ? raw : doughs).add(make);
                }
            }
        }
        doughs.sort(java.util.Comparator.comparing(make -> !make.keepsWater())); // nhào bằng nước trước, để dành trứng
        dishes = raw;
        bases = doughs;
        source = new WeakReference<>(level.recipeAccess()); // nạp lại dữ liệu thì sổ công thức là cái mới
    }

    // Công thức nhào bột riêng của Farmer's Delight: 1 Lúa mì + Xô nước (Xô nước còn nguyên).
    private static Make fdDough(CraftingRecipe recipe) {
        List<@Nullable Ingredient> grid = new ArrayList<>(List.of(Ingredient.of(Items.WHEAT), Ingredient.of(Items.WATER_BUCKET)));
        return new Make(grid, 2, 1, recipe.assemble(CraftingInput.EMPTY), true);
    }

    private static @Nullable Make make(CraftingRecipe recipe) {
        PlacementInfo info = recipe.placementInfo();
        if (info.isImpossibleToPlace()) {
            return null;
        }
        List<@Nullable Ingredient> grid = new ArrayList<>();
        for (int index : info.slotsToIngredientIndex()) {
            grid.add(index < 0 ? null : info.ingredients().get(index));
        }
        int width;
        int height;
        if (recipe instanceof ShapedRecipe shaped) {
            width = shaped.getWidth();
            height = shaped.getHeight();
        } else {
            width = Math.min(grid.size(), grid.size() <= 4 ? 2 : 3);
            height = (grid.size() + width - 1) / width;
            while (grid.size() < width * height) {
                grid.add(null);
            }
        }
        return new Make(grid, width, height, recipe.assemble(CraftingInput.EMPTY), false);
    }

    // Đồ này dùng để chế một món sống nào đó (để Đầu bếp biết mà thái sẵn).
    static boolean uses(ServerLevel level, ItemStack stack) {
        read(level);
        return dishes.stream().anyMatch(make -> make.grid().stream().anyMatch(need -> need != null && need.test(stack)));
    }

    // Những món sống chế được bằng đồ đang có.
    static List<Make> craftable(SoulfellowEntity cook, ServerLevel level, List<Container> pantry) {
        read(level);
        List<Make> out = new ArrayList<>();
        if (dishes.isEmpty()) {
            return out;
        }
        List<ItemStack> have = new ArrayList<>();
        for (Container container : pantry) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                if (!container.getItem(i).isEmpty()) {
                    have.add(container.getItem(i));
                }
            }
        }
        boolean table = canUseTable(cook, level);
        for (Make make : dishes) {
            if (enough(make, copy(have), table, true)) {
                out.add(make);
            }
        }
        return out;
    }

    private static List<ItemStack> copy(List<ItemStack> stacks) {
        List<ItemStack> out = new ArrayList<>(stacks.size());
        stacks.forEach(s -> out.add(s.copy()));
        return out;
    }

    private static boolean canUseTable(SoulfellowEntity cook, ServerLevel level) {
        SimpleContainer bag = cook.getBag();
        return CompanionCrafting.findStack(bag, s -> s.is(Items.CRAFTING_TABLE) || s.is(ItemTags.LOGS) || s.is(ItemTags.PLANKS) && s.getCount() >= 4) != null
                || CompanionCrafting.tableNearby(cook, level);
    }

    // Trừ dần vào "pool" (bản sao); được phép nhào thêm bột nếu knead.
    private static boolean enough(Make make, List<ItemStack> pool, boolean table, boolean knead) {
        if (make.needsTable() && !table) {
            return false;
        }
        for (Ingredient need : make.grid()) {
            if (need == null || shrinkOne(pool, need)) {
                continue;
            }
            Make base = knead ? base(need, pool, table) : null;
            if (base == null) {
                return false;
            }
            enough(base, pool, table, false);
            pool.add(base.result().copy());
            if (base.keepsWater()) {
                pool.add(new ItemStack(Items.WATER_BUCKET));
            }
            shrinkOne(pool, need);
        }
        return true;
    }

    private static @Nullable Make base(Ingredient need, List<ItemStack> pool, boolean table) {
        for (Make base : bases) {
            if (need.test(base.result()) && enough(base, copy(pool), table, false)) {
                return base;
            }
        }
        return null;
    }

    private static boolean shrinkOne(List<ItemStack> pool, Ingredient need) {
        for (ItemStack stack : pool) {
            if (!stack.isEmpty() && need.test(stack)) {
                stack.shrink(1);
                return true;
            }
        }
        return false;
    }

    // Chế thật một mẻ, thành phẩm vào túi. Thiếu giữa chừng thì trả đồ lại túi.
    static boolean craft(SoulfellowEntity cook, ServerLevel level, Make make, List<Container> pantry) {
        return craft(cook, level, make, pantry, true);
    }

    private static boolean craft(SoulfellowEntity cook, ServerLevel level, Make make, List<Container> pantry, boolean knead) {
        if (make.needsTable() && !CompanionCrafting.ensureTable(cook, level)) {
            return false;
        }
        List<ItemStack> grid = new ArrayList<>();
        for (Ingredient need : make.grid()) {
            ItemStack one = need == null ? ItemStack.EMPTY : takeOne(pantry, need);
            if (need != null && one.isEmpty() && knead) {
                List<ItemStack> have = new ArrayList<>();
                pantry.forEach(c -> c.forEach(have::add));
                Make base = base(need, have, true);
                one = base != null && craft(cook, level, base, pantry, false) ? takeOne(pantry, need) : ItemStack.EMPTY;
            }
            if (need != null && one.isEmpty()) {
                grid.forEach(s -> giveBack(cook, s));
                return false;
            }
            grid.add(one);
        }
        ItemStack result = CompanionCrafting.result(level, make.width(), make.height(), grid);
        if (result.isEmpty()) {
            grid.forEach(s -> giveBack(cook, s));
            return false;
        }
        for (ItemStack used : grid) {
            ItemStackTemplate rest = used.isEmpty() ? null : used.getItem().getCraftingRemainder();
            if (used.is(Items.WATER_BUCKET) && make.keepsWater()) {
                CompanionCrafting.give(cook, used);
            } else if (rest != null) {
                CompanionCrafting.give(cook, rest.create());
            }
        }
        CompanionCrafting.give(cook, result);
        cook.playSound(SoundEvents.ITEM_PICKUP, 0.3F, 0.8F);
        return true;
    }

    private static void giveBack(SoulfellowEntity cook, ItemStack stack) {
        if (!stack.isEmpty()) {
            CompanionCrafting.give(cook, stack);
        }
    }

    static ItemStack takeOne(List<Container> pantry, java.util.function.Predicate<ItemStack> match) {
        for (Container container : pantry) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && match.test(stack)) {
                    ItemStack one = stack.split(1);
                    container.setChanged();
                    return one;
                }
            }
        }
        return ItemStack.EMPTY;
    }
}
