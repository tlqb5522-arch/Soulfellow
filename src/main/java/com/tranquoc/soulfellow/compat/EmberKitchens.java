package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.ai.BlockBreaking;
import com.tranquoc.soulfellow.ai.CompanionStoreGoal;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Ember Delight / Bếp Lửa (mod nấu ăn của cùng tác giả, không bắt buộc, từ bản 0.5.0): Đầu bếp xào trên Chảo, hấp, chiên,
// nướng lò đá, hun khói, quay thịt, tự gói bánh và nặn bột trước khi nấu (RawDishes); com ngồi ăn lẩu cùng chủ. Cách nấu từng dụng cụ nằm ở lớp EmberKitchen của mod đó,
// ở đây chỉ gọi qua reflection và cho biết đồ lấy ở đâu (túi, rương nhà), món nào đã đủ.
public final class EmberKitchens {
    private static final String API = "com.tranquoc.emberdelight.api.EmberKitchen";
    private static final int KEEP = 8;        // túi + rương nhà có từng này phần thì thôi nấu món đó
    private static final int RAW_BATCH = 4;   // chế chừng này món sống cho một lần nấu
    private static final int STAY = 2;        // EmberKitchen.STAY
    private static boolean checked;
    private static boolean broken;
    private static @Nullable Class<?> api;

    private EmberKitchens() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (FabricLoader.getInstance().isModLoaded("emberdelight")) {
                try {
                    api = Class.forName(API);
                    Soulfellow.LOGGER.info("Ember Delight found: cooks use its kitchen, companions share the hot pot");
                } catch (ReflectiveOperationException | LinkageError e) {
                    Soulfellow.LOGGER.warn("Ember Delight is too old for companions (needs 0.5.0)");
                }
            }
        }
        return api != null && !broken;
    }

    private static final java.util.Map<String, Method> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    private static @Nullable Object call(String name, Object... args) {
        try {
            Method method = METHODS.computeIfAbsent(name, n -> {
                for (Method m : api.getMethods()) {
                    if (m.getName().equals(n)) {
                        return m;
                    }
                }
                throw new IllegalStateException("no method " + n);
            });
            return method.invoke(null, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            broken = true; // API đổi: thôi dùng tới khi mở lại game, không báo lỗi mỗi tick
            Soulfellow.LOGGER.warn("Ember Delight call {} failed, companions stop using it", name, e);
            return null;
        }
    }

    private static boolean yes(String name, Object... args) {
        return available() && Boolean.TRUE.equals(call(name, args));
    }

    // ---------- Đầu bếp ----------

    // Dụng cụ của Bếp Lửa, hoặc Chảo của Farmer's Delight (đổ dầu vào xào được).
    public static boolean isStation(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).hasBlockEntity() && yes("isStation", level, pos);
    }

    public static boolean isIngredient(ServerLevel level, ItemStack stack) {
        return yes("isIngredient", level, stack) || available() && RawDishes.uses(level, stack);
    }

    static List<Container> pantry(SoulfellowEntity cook, ServerLevel level) {
        List<Container> out = new ArrayList<>();
        out.add(cook.getBag());
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                out.add(container);
            }
        }
        return out;
    }

    static Predicate<ItemStack> enough(List<Container> pantry) {
        return meal -> {
            int n = 0;
            for (Container container : pantry) {
                n += container.countItem(meal.getItem());
            }
            return n >= KEEP;
        };
    }

    public static boolean hasWork(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        List<Container> pantry = pantry(cook, level);
        return yes("hasWork", level, pos, cook, pantry, enough(pantry)) || rawFor(cook, level, pos, pantry) != null;
    }

    // Dụng cụ đang rảnh mà trong bếp chưa có gì nấu được: tìm món sống chế ra được để nấu ở đây. Hỏi thẳng dụng cụ xem
    // nếu có món đó thì có nhận không (đủ lửa, đủ xẻng, món chín chưa đủ phần...), nên không cần biết món nào nấu ở đâu.
    private static RawDishes.@Nullable Make rawFor(SoulfellowEntity cook, ServerLevel level, BlockPos pos, List<Container> pantry) {
        if (!available()) {
            return null;
        }
        List<RawDishes.Make> makes = RawDishes.craftable(cook, level, pantry);
        java.util.Collections.shuffle(makes, new java.util.Random(cook.getRandom().nextLong()));
        for (RawDishes.Make make : makes) {
            List<Container> with = new ArrayList<>(pantry);
            with.add(new SimpleContainer(make.result().copy()));
            if (yes("hasWork", level, pos, cook, with, enough(pantry))) {
                return make;
            }
        }
        return null;
    }

    // Làm một việc ở dụng cụ. Trả về true nếu phải đứng lại trông (đang xào, đang chiên): tick sau gọi lại.
    public static boolean work(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        if (!available()) {
            return false;
        }
        if (call("tool", level, pos) instanceof TagKey<?> tag) {
            hold(cook, tag);
        }
        List<Container> pantry = pantry(cook, level);
        if (!yes("hasWork", level, pos, cook, pantry, enough(pantry))) {
            RawDishes.Make make = rawFor(cook, level, pos, pantry);
            for (int made = 0; make != null && made < RAW_BATCH; made += make.result().getCount()) {
                if (!RawDishes.craft(cook, level, make, pantry)) {
                    break;
                }
            }
        }
        Consumer<ItemStack> give = stack -> CompanionCrafting.give(cook, stack);
        return available() && call("work", level, pos, cook, pantry, give, enough(pantry)) instanceof Integer done && done == STAY;
    }

    // Cầm dụng cụ (xẻng, dao, xẻng lò) lên tay nếu có trong túi.
    @SuppressWarnings("unchecked")
    private static void hold(SoulfellowEntity cook, TagKey<?> tag) {
        TagKey<Item> tool = (TagKey<Item>) tag;
        if (cook.getMainHandItem().is(tool)) {
            return;
        }
        SimpleContainer bag = cook.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(tool)) {
                BlockBreaking.swap(cook, i);
                return;
            }
        }
    }

    // ---------- Nồi lẩu ----------

    public static boolean isHotPotReady(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).hasBlockEntity() && yes("isHotPotReady", level, pos);
    }

    public static int hotPotPieces(ServerLevel level, BlockPos pos, LivingEntity eater) {
        return available() && call("hotPotPieces", level, pos, eater) instanceof Integer n ? n : 0;
    }

    public static boolean dipInHotPot(ServerLevel level, BlockPos pos, LivingEntity eater, ItemStack stack) {
        return yes("dipInHotPot", level, pos, eater, stack);
    }

    // Đồ còn nguyên (Thịt bò, Cà rốt...) thì thái ngay trên tay bằng dao: trả về các miếng, rỗng nếu không cần thái.
    public static List<ItemStack> slice(ServerLevel level, ItemStack stack) {
        List<ItemStack> out = new ArrayList<>();
        if (available() && call("slice", level, stack) instanceof List<?> pieces) {
            for (Object piece : pieces) {
                if (piece instanceof ItemStack one) {
                    out.add(one);
                }
            }
        }
        return out;
    }

    public static @Nullable FoodProperties eatFromHotPot(ServerLevel level, BlockPos pos, LivingEntity eater) {
        return available() && call("eatFromHotPot", level, pos, eater) instanceof FoodProperties food ? food : null;
    }
}
