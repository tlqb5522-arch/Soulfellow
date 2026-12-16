package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.ai.CompanionStoreGoal;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidConstants;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidStorage;
import net.fabricmc.fabric.api.transfer.v1.fluid.FluidVariant;
import net.fabricmc.fabric.api.transfer.v1.item.ItemStorage;
import net.fabricmc.fabric.api.transfer.v1.item.ItemVariant;
import net.fabricmc.fabric.api.transfer.v1.storage.SlottedStorage;
import net.fabricmc.fabric.api.transfer.v1.storage.Storage;
import net.fabricmc.fabric.api.transfer.v1.storage.StorageView;
import net.fabricmc.fabric.api.transfer.v1.storage.base.SingleSlotStorage;
import net.fabricmc.fabric.api.transfer.v1.transaction.Transaction;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.item.crafting.RecipeHolder;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluid;
import net.minecraft.world.level.material.Fluids;
import org.jspecify.annotations.Nullable;

// Brewin' And Chewin': Đầu bếp ủ đồ uống bằng Thùng ủ (brewinandchewin:keg). Không cần Brewin' lúc build:
// Thùng ủ nhận theo id khối; nguyên liệu bỏ vào mặt trên, Cốc vại vào mặt bên, đồ uống rót sẵn lấy ra từ mặt bên
// (Fabric Transfer API, như phễu); nước đổ vào bằng Xô nước qua FluidStorage. Công thức đọc theo kiểu
// "brewinandchewin:fermenting", chỉ chọn món nền Nước và đúng nhiệt độ Thùng đang có (Đầu bếp không chỉnh nhiệt).
// Thùng ủ lớn để người chơi tự lo.
public final class KegBrewing {
    private static final Identifier KEG = Identifier.fromNamespaceAndPath("brewinandchewin", "keg");
    private static final Identifier FERMENTING = Identifier.fromNamespaceAndPath("brewinandchewin", "fermenting");
    private static final Identifier TANKARD = Identifier.fromNamespaceAndPath("brewinandchewin", "tankard");
    private static final Identifier BEER = Identifier.fromNamespaceAndPath("brewinandchewin", "beer");
    private static final int INPUT_SLOTS = 4;
    public static final int KEEP_DRINKS = 8;   // mỗi loại đồ uống giữ chừng này cốc (để dành cho tiệc)

    private KegBrewing() {}

    public static boolean isKeg(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(KEG);
    }

    // Có việc ở Thùng ủ: lấy đồ uống đã rót, rót thêm vào Cốc vại, hoặc ủ mẻ mới.
    public static boolean hasWork(SoulfellowEntity cook, ServerLevel level, BlockPos keg) {
        if (hasOutput(level, keg)) {
            return true;
        }
        Fluid fluid = fluid(level, keg);
        if (isDrink(fluid)) {
            var holder = sideSlot(level, keg, CONTAINER_SLOT);
            boolean holderFree = holder != null && (holder.isResourceBlank() || holder.getAmount() == 0);
            return holderFree && wantsMore(cook, fluid) && tankards(cook, level) > 0 && !hasInputs(level, keg);
        }
        return !hasInputs(level, keg) && (fluid == Fluids.EMPTY) && pickBrew(cook, level, keg) != null;
    }

    public static void service(SoulfellowEntity cook, ServerLevel level, BlockPos keg) {
        collectOutput(cook, level, keg);
        Fluid fluid = fluid(level, keg);
        if (isDrink(fluid)) {
            if (!hasInputs(level, keg) && wantsMore(cook, fluid)) {
                giveTankards(cook, level, keg);
            }
            return;
        }
        if (fluid == Fluids.EMPTY && !hasInputs(level, keg)) {
            Recipe<?> recipe = pickBrew(cook, level, keg);
            if (recipe != null) {
                startBrew(cook, level, keg, recipe);
            }
        }
    }

    // ---------- Đọc Thùng ủ ----------

    private static @Nullable Storage<ItemVariant> items(ServerLevel level, BlockPos keg, Direction face) {
        return ItemStorage.SIDED.find(level, keg, face);
    }

    private static Fluid fluid(ServerLevel level, BlockPos keg) {
        Storage<FluidVariant> tank = FluidStorage.SIDED.find(level, keg, Direction.UP);
        if (tank != null) {
            for (StorageView<FluidVariant> view : tank) {
                if (!view.isResourceBlank() && view.getAmount() > 0) {
                    return view.getResource().getFluid();
                }
            }
        }
        return Fluids.EMPTY;
    }

    private static boolean isDrink(Fluid fluid) {
        return fluid != Fluids.EMPTY && fluid != Fluids.WATER && fluid != Fluids.FLOWING_WATER;
    }

    private static boolean hasInputs(ServerLevel level, BlockPos keg) {
        return notEmpty(items(level, keg, Direction.UP));
    }

    // Mặt bên của Thùng ủ có 2 ô: 4 = vật chứa (Cốc vại chờ rót), 5 = đồ uống đã rót. Truy cập thẳng từng ô
    // (bộ lọc ô của Brewin' không cho bỏ vào ô vật chứa đang trống qua insert chung).
    private static final int CONTAINER_SLOT = 4;
    private static final int OUTPUT_SLOT = 5;

    private static @Nullable SingleSlotStorage<ItemVariant> sideSlot(ServerLevel level, BlockPos keg, int slot) {
        Storage<ItemVariant> side = items(level, keg, Direction.NORTH);
        return side instanceof SlottedStorage<ItemVariant> slots && slots.getSlotCount() > slot ? slots.getSlot(slot) : null;
    }

    private static boolean hasOutput(ServerLevel level, BlockPos keg) {
        var out = sideSlot(level, keg, OUTPUT_SLOT);
        return out != null && !out.isResourceBlank() && out.getAmount() > 0;
    }

    private static boolean notEmpty(@Nullable Storage<ItemVariant> storage) {
        if (storage == null) {
            return false;
        }
        for (StorageView<ItemVariant> view : storage) {
            if (!view.isResourceBlank() && view.getAmount() > 0) {
                return true;
            }
        }
        return false;
    }

    // Đồ uống rót ra là vật phẩm cùng id với chất lỏng (Bia lỏng → Cốc vại Bia...).
    private static boolean wantsMore(SoulfellowEntity cook, Fluid fluid) {
        Item drink = BuiltInRegistries.ITEM.getValue(BuiltInRegistries.FLUID.getKey(fluid));
        return drink == Items.AIR || drinksOwned(cook, drink) < KEEP_DRINKS;
    }

    // Đếm cả trong túi lẫn rương nhà (đồ uống có thể đã được cất đi).
    private static int drinksOwned(SoulfellowEntity cook, Item drink) {
        int n = CompanionCrafting.count(cook.getBag(), s -> s.is(drink));
        if (cook.level() instanceof ServerLevel level) {
            for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
                if (level.getBlockEntity(pos) instanceof Container container) {
                    for (int i = 0; i < container.getContainerSize(); i++) {
                        if (container.getItem(i).is(drink)) {
                            n += container.getItem(i).getCount();
                        }
                    }
                }
            }
        }
        return n;
    }

    private static Item tankardItem() {
        return BuiltInRegistries.ITEM.getValue(TANKARD);
    }

    private static int tankards(SoulfellowEntity cook, ServerLevel level) {
        Item tankard = tankardItem();
        if (tankard == Items.AIR) {
            return 0;
        }
        int n = CompanionCrafting.count(cook.getBag(), s -> s.is(tankard));
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    if (container.getItem(i).is(tankard)) {
                        n += container.getItem(i).getCount();
                    }
                }
            }
        }
        return n;
    }

    // ---------- Lấy đồ uống ----------

    private static void collectOutput(SoulfellowEntity cook, ServerLevel level, BlockPos keg) {
        var out = sideSlot(level, keg, OUTPUT_SLOT);
        if (out == null || out.isResourceBlank() || out.getAmount() <= 0) {
            return;
        }
        ItemVariant variant = out.getResource();
        long got;
        try (Transaction tx = Transaction.openOuter()) {
            got = out.extract(variant, out.getAmount(), tx);
            tx.commit();
        }
        if (got > 0) {
            CompanionCrafting.give(cook, variant.toStack((int) got));
            level.playSound(null, keg, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 0.6F, 0.9F);
        }
    }

    // Bỏ Cốc vại vào ô vật chứa: Thùng ủ tự rót đầy rồi đẩy sang ô đồ uống, lần sau tới lấy.
    private static void giveTankards(SoulfellowEntity cook, ServerLevel level, BlockPos keg) {
        var holder = sideSlot(level, keg, CONTAINER_SLOT);
        if (holder == null || !holder.isResourceBlank() && holder.getAmount() > 0) {
            return; // đã có Cốc vại chờ rót
        }
        Ingredient tankard = Ingredient.of(tankardItem());
        List<ItemStack> picked = new ArrayList<>();
        for (int i = 0; i < 4; i++) {
            ItemStack one = DelightCooking.takeOne(cook, level, tankard);
            if (one.isEmpty()) {
                break;
            }
            picked.add(one);
        }
        if (picked.isEmpty()) {
            return;
        }
        long put;
        try (Transaction tx = Transaction.openOuter()) {
            put = holder.insert(ItemVariant.of(picked.getFirst()), picked.size(), tx);
            tx.commit();
        }
        for (int i = (int) put; i < picked.size(); i++) {
            CompanionCrafting.give(cook, picked.get(i));
        }
    }

    // ---------- Ủ mẻ mới ----------

    // Món nền Nước, đúng nhiệt độ Thùng đang có, đủ nguyên liệu (túi + rương nhà) và đủ Xô nước. Ưu tiên Bia.
    private static @Nullable Recipe<?> pickBrew(SoulfellowEntity cook, ServerLevel level, BlockPos keg) {
        BlockEntity entity = level.getBlockEntity(keg);
        Object kegTemp = entity == null ? null : call(entity, "getTemperature", new Class<?>[0]);
        if (!(kegTemp instanceof Integer temperature)) {
            return null;
        }
        Recipe<?> best = null;
        for (RecipeHolder<?> holder : level.getServer().getRecipeManager().getRecipes()) {
            Recipe<?> recipe = holder.value();
            if (!FERMENTING.equals(BuiltInRegistries.RECIPE_TYPE.getKey(recipe.getType()))) {
                continue;
            }
            Fluid result = resultFluid(recipe);
            if (result == null || !wantsMore(cook, result)) {
                continue;
            }
            int buckets = waterBuckets(recipe);
            if (buckets <= 0 || !temperatureOk(entity, recipe, temperature)) {
                continue;
            }
            List<Ingredient> needs = recipe.placementInfo().ingredients();
            if (needs.isEmpty() || needs.size() > INPUT_SLOTS || !available(cook, level, needs, buckets)) {
                continue;
            }
            if (BEER.equals(BuiltInRegistries.FLUID.getKey(result))) {
                return recipe; // Bia trước
            }
            if (best == null) {
                best = recipe;
            }
        }
        return best;
    }

    private static void startBrew(SoulfellowEntity cook, ServerLevel level, BlockPos keg, Recipe<?> recipe) {
        Storage<ItemVariant> in = items(level, keg, Direction.UP);
        Storage<FluidVariant> tank = FluidStorage.SIDED.find(level, keg, Direction.UP);
        if (!(in instanceof SlottedStorage<ItemVariant> slots) || slots.getSlotCount() < INPUT_SLOTS || tank == null) {
            return;
        }
        int buckets = waterBuckets(recipe);
        List<ItemStack> water = new ArrayList<>();
        List<ItemStack> picked = new ArrayList<>();
        Ingredient waterBucket = Ingredient.of(Items.WATER_BUCKET);
        for (int i = 0; i < buckets; i++) {
            ItemStack one = DelightCooking.takeOne(cook, level, waterBucket);
            if (one.isEmpty()) {
                giveBack(cook, water, picked);
                return;
            }
            water.add(one);
        }
        for (Ingredient need : recipe.placementInfo().ingredients()) {
            ItemStack one = DelightCooking.takeOne(cook, level, need);
            if (one.isEmpty()) {
                giveBack(cook, water, picked);
                return;
            }
            picked.add(one);
        }
        try (Transaction tx = Transaction.openOuter()) {
            long amount = (long) buckets * FluidConstants.BUCKET;
            if (tank.insert(FluidVariant.of(Fluids.WATER), amount, tx) != amount) {
                giveBack(cook, water, picked);
                return; // không commit: Thùng giữ nguyên
            }
            for (int i = 0; i < picked.size(); i++) {
                if (slots.getSlot(i).insert(ItemVariant.of(picked.get(i)), 1, tx) != 1) {
                    giveBack(cook, water, picked);
                    return;
                }
            }
            tx.commit();
        }
        for (int i = 0; i < buckets; i++) {
            CompanionCrafting.give(cook, new ItemStack(Items.BUCKET));
        }
        level.playSound(null, keg, SoundEvents.BUCKET_EMPTY, SoundSource.BLOCKS, 0.8F, 1.0F);
    }

    private static void giveBack(SoulfellowEntity cook, List<ItemStack> water, List<ItemStack> picked) {
        water.forEach(s -> CompanionCrafting.give(cook, s));
        picked.forEach(s -> CompanionCrafting.give(cook, s));
    }

    private static boolean available(SoulfellowEntity cook, ServerLevel level, List<Ingredient> needs, int buckets) {
        List<ItemStack> pool = new ArrayList<>();
        collect(cook.getBag(), pool);
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                collect(container, pool);
            }
        }
        int waterFound = 0;
        for (ItemStack stack : pool) {
            if (stack.is(Items.WATER_BUCKET)) {
                waterFound += stack.getCount();
                stack.setCount(0);
            }
        }
        if (waterFound < buckets) {
            return false;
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
        return true;
    }

    private static void collect(Container container, List<ItemStack> pool) {
        for (int i = 0; i < container.getContainerSize(); i++) {
            ItemStack stack = container.getItem(i);
            if (!stack.isEmpty()) {
                pool.add(stack.copy());
            }
        }
    }

    // ---------- Đọc công thức (phản chiếu, không cần Brewin' lúc build) ----------

    // Kết quả là chất lỏng (Bia, Rượu mật ong...), không phải vật phẩm (Phô mai...).
    private static @Nullable Fluid resultFluid(Recipe<?> recipe) {
        Object either = call(recipe, "getResult", new Class<?>[0]);
        if (either == null) {
            return null;
        }
        Object left = call(either, "left", new Class<?>[0]);
        if (left instanceof Optional<?> opt && opt.isPresent()) {
            Object fluid = call(opt.get(), "fluid", new Class<?>[0]);
            return fluid instanceof Fluid f ? f : null;
        }
        return null;
    }

    // Số Xô nước nền cần (0 nếu nền không phải Nước hoặc không tròn Xô).
    private static int waterBuckets(Recipe<?> recipe) {
        Object opt = call(recipe, "getFluidIngredient", new Class<?>[0]);
        if (!(opt instanceof Optional<?> o) || o.isEmpty()) {
            return 0;
        }
        Object withAmount = o.get();
        Object amount = call(withAmount, "loaderAmount", new Class<?>[0]);
        Object ingredient = call(withAmount, "ingredient", new Class<?>[0]);
        if (!(amount instanceof Long droplets) || ingredient == null || droplets <= 0 || droplets % FluidConstants.BUCKET != 0) {
            return 0;
        }
        Object water = waterStack(droplets);
        if (water == null) {
            return 0;
        }
        Method matches = findMethod(ingredient.getClass(), "matches", water.getClass());
        try {
            return matches != null && Boolean.TRUE.equals(matches.invoke(ingredient, water)) ? (int) (droplets / FluidConstants.BUCKET) : 0;
        } catch (ReflectiveOperationException | RuntimeException e) {
            return 0;
        }
    }

    private static @Nullable Object waterStack(long droplets) {
        try {
            Class<?> type = Class.forName("umpaz.brewinandchewin.common.utility.AbstractedFluidStack");
            return type.getConstructor(Fluid.class, long.class).newInstance(Fluids.WATER, droplets);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static boolean temperatureOk(BlockEntity keg, Recipe<?> recipe, int kegTemperature) {
        Object want = call(recipe, "getTemperature", new Class<?>[0]);
        if (!(want instanceof Integer w)) {
            return false;
        }
        Method valid = findMethod(keg.getClass(), "isValidTemp", int.class, int.class);
        try {
            return valid != null && Boolean.TRUE.equals(valid.invoke(null, kegTemperature, w));
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    private static @Nullable Object call(Object target, String name, Class<?>[] types, Object... args) {
        Method m = findMethod(target.getClass(), name, types);
        if (m == null) {
            return null;
        }
        try {
            return m.invoke(target, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static final java.util.Map<String, Optional<Method>> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    // Tìm hàm public theo tên và kiểu tham số (tham số là lớp cha / interface của kiểu truyền vào cũng nhận).
    private static @Nullable Method findMethod(Class<?> type, String name, Class<?>... args) {
        String key = type.getName() + '#' + name + java.util.Arrays.toString(args);
        return METHODS.computeIfAbsent(key, k -> {
            for (Method m : type.getMethods()) {
                if (!m.getName().equals(name) || m.getParameterCount() != args.length) {
                    continue;
                }
                Class<?>[] params = m.getParameterTypes();
                boolean ok = true;
                for (int i = 0; i < args.length; i++) {
                    if (!params[i].isAssignableFrom(args[i]) && !(params[i].isPrimitive() && args[i].isPrimitive() && params[i] == args[i])) {
                        ok = false;
                        break;
                    }
                }
                if (ok) {
                    m.setAccessible(true);
                    return Optional.of(m);
                }
            }
            return Optional.empty();
        }).orElse(null);
    }
}
