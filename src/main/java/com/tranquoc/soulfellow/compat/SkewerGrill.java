package com.tranquoc.soulfellow.compat;

import com.mojang.serialization.Codec;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.attachment.v1.AttachmentRegistry;
import net.fabricmc.fabric.api.attachment.v1.AttachmentType;
import net.fabricmc.fabric.api.entity.FakePlayer;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.crafting.Ingredient;
import net.minecraft.world.item.crafting.Recipe;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Vỉ nướng của Barbeque's Delight (không bắt buộc, chỉ có ở 26.4): Đầu bếp xiên que ở Chậu nguyên liệu, đặt lên vỉ, rắc gia vị,
// lật khi chín một mặt rồi lấy xuống trước khi cháy. Xiên do người chơi đặt thì không đụng: ô nào com đặt thì ghi dấu trên vỉ.
// Gọi qua reflection như Bếp / Chảo của Farmer's Delight.
public final class SkewerGrill {
    private static final String NS = "barbequesdelight";
    private static final Identifier GRILL = Identifier.fromNamespaceAndPath(NS, "grill");
    private static final Identifier BASIN = Identifier.fromNamespaceAndPath(NS, "basin");
    private static final Identifier SKEWERING = Identifier.fromNamespaceAndPath(NS, "skewering");
    private static final Identifier GRILLING = Identifier.fromNamespaceAndPath(NS, "grilling");
    private static final TagKey<Item> RAW = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath(NS, "raw_skewers"));
    private static final TagKey<Item> KNIVES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));
    // Bột ớt và xốt Buffalo làm người ăn bỏng nên com không tự rắc.
    private static final List<Identifier> SEASONINGS = List.of(Identifier.fromNamespaceAndPath(NS, "cumin_powder"),
            Identifier.fromNamespaceAndPath(NS, "pepper_powder"), Identifier.fromNamespaceAndPath(NS, "honey_mustard_sauce"),
            Identifier.fromNamespaceAndPath(NS, "barbeque_sauce"));
    private static final int SLOTS = 2;
    private static final int BASIN_RANGE = 6;
    private static final Class<?>[] SLOT = {int.class};

    // Ô nào của vỉ do com đặt (bit 0, bit 1); lưu cùng khối nên mở lại thế giới vẫn nhớ.
    private static final AttachmentType<Integer> OURS = AttachmentRegistry.create(
            Identifier.fromNamespaceAndPath(Soulfellow.MOD_ID, "cook_skewers"), builder -> builder.persistent(Codec.INT));

    private SkewerGrill() {}

    public static void init() {} // nạp lớp để đăng ký dấu trước khi vào thế giới

    public static boolean isGrill(BlockState state) {
        return state.hasBlockEntity() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(GRILL);
    }

    private static boolean ours(BlockEntity grill, int slot) {
        return (grill.getAttachedOrElse(OURS, 0) >> slot & 1) != 0;
    }

    private static void mark(BlockEntity grill, int slot, boolean ours) {
        int bits = grill.getAttachedOrElse(OURS, 0);
        int next = ours ? bits | 1 << slot : bits & ~(1 << slot);
        if (next != bits) {
            grill.setAttached(OURS, next);
            grill.setChanged();
        }
    }

    private static ItemStack item(BlockEntity grill, int slot) {
        return DelightCooking.call(grill, "item", SLOT, slot) instanceof ItemStack stack ? stack : ItemStack.EMPTY;
    }

    private static boolean yes(BlockEntity grill, String name, Class<?>[] types, Object... args) {
        return Boolean.TRUE.equals(DelightCooking.call(grill, name, types, args));
    }

    // Xiên của com phải lật hoặc lấy xuống ngay, không thì cháy.
    public static boolean urgent(ServerLevel level, BlockPos pos) {
        BlockEntity grill = level.getBlockEntity(pos);
        if (grill == null) {
            return false;
        }
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack stack = item(grill, slot);
            if (!stack.isEmpty() && ours(grill, slot) && (yes(grill, "canFlip", SLOT, slot) || !stack.is(RAW))) {
                return true;
            }
        }
        return false;
    }

    public static boolean hasWork(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        if (urgent(level, pos)) {
            return true;
        }
        BlockEntity grill = level.getBlockEntity(pos);
        if (grill == null || !yes(grill, "isHeated", new Class<?>[0]) || !item(grill, 0).isEmpty() && !item(grill, 1).isEmpty()) {
            return false;
        }
        List<Container> pantry = EmberKitchens.pantry(cook, level);
        return rawSkewer(level, pantry) != null || plan(cook, level, pos, pantry) != null;
    }

    // Trả về true khi xiên đã lật, sắp chín: đứng lại chờ lấy xuống.
    public static boolean work(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        BlockEntity grill = level.getBlockEntity(pos);
        if (grill == null) {
            return false;
        }
        boolean waiting = false;
        boolean free = false;
        for (int slot = 0; slot < SLOTS; slot++) {
            ItemStack stack = item(grill, slot);
            if (stack.isEmpty()) {
                mark(grill, slot, false); // chủ lấy mất rồi thì thôi
                free = true;
            } else if (ours(grill, slot)) {
                if (yes(grill, "canFlip", SLOT, slot)) {
                    DelightCooking.call(grill, "flip", SLOT, slot);
                    swing(cook);
                    waiting = true;
                } else if (!stack.is(RAW)) { // chín (hoặc lỡ cháy)
                    if (DelightCooking.call(grill, "take", SLOT, slot) instanceof ItemStack done && !done.isEmpty()) {
                        CompanionCrafting.give(cook, done);
                        level.playSound(null, pos, SoundEvents.ITEM_PICKUP, SoundSource.BLOCKS, 0.4F, 1.0F);
                        swing(cook);
                    }
                    mark(grill, slot, false);
                    free = true;
                } else if (yes(grill, "isFlipped", SLOT, slot)) {
                    waiting = true;
                }
            }
        }
        if (free && !waiting && yes(grill, "isHeated", new Class<?>[0])) {
            fill(cook, level, pos, grill);
        }
        return waiting && yes(grill, "isHeated", new Class<?>[0]);
    }

    private static void swing(SoulfellowEntity cook) {
        cook.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
    }

    private static void fill(SoulfellowEntity cook, ServerLevel level, BlockPos pos, BlockEntity grill) {
        List<Container> pantry = EmberKitchens.pantry(cook, level);
        Player hand = FakePlayer.get(level);
        for (int slot = 0; slot < SLOTS; slot++) {
            if (!item(grill, slot).isEmpty()) {
                continue;
            }
            Item ready = rawSkewer(level, pantry);
            ItemStack raw = ready != null ? RawDishes.takeOne(pantry, s -> s.is(ready)) : skewer(cook, level, pos, pantry);
            if (raw.isEmpty()) {
                return;
            }
            Class<?>[] types = {ServerLevel.class, int.class, ItemStack.class, Player.class};
            if (!yes(grill, "put", types, level, slot, raw, hand)) {
                CompanionCrafting.give(cook, raw);
                return;
            }
            mark(grill, slot, true);
            season(cook, level, pos, item(grill, slot), pantry, hand);
            grill.setChanged();
            level.sendBlockUpdated(pos, grill.getBlockState(), grill.getBlockState(), 3);
        }
    }

    private static void season(SoulfellowEntity cook, ServerLevel level, BlockPos pos, ItemStack skewer, List<Container> pantry, Player hand) {
        List<ItemStack> jars = new ArrayList<>();
        for (Container container : pantry) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && SEASONINGS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()))) {
                    jars.add(stack);
                }
            }
        }
        if (jars.isEmpty()) {
            return;
        }
        ItemStack jar = jars.get(cook.getRandom().nextInt(jars.size()));
        try {
            Class<?> type = jar.getItem().getClass();
            if (Boolean.TRUE.equals(type.getMethod("canSeason", ItemStack.class).invoke(null, skewer))) {
                type.getMethod("sprinkle", ItemStack.class, ServerLevel.class, Vec3.class, ItemStack.class, Player.class, InteractionHand.class)
                        .invoke(jar.getItem(), jar, level, Vec3.atCenterOf(pos).add(0.0, 0.5, 0.0), skewer, hand, InteractionHand.MAIN_HAND);
                pantry.forEach(Container::setChanged);
            }
        } catch (ReflectiveOperationException | RuntimeException e) {
            // không rắc được thì nướng nhạt
        }
    }

    // ---------- Xiên ----------

    // Xiên chín ra từ xiên sống này; rỗng nếu không có công thức.
    private static ItemStack grilled(ServerLevel level, ItemStack raw) {
        for (Recipe<?> recipe : DelightCooking.recipes(level, GRILLING)) {
            if (DelightCooking.call(recipe, "ingredient", new Class<?>[0]) instanceof Ingredient need && need.test(raw)) {
                return DelightCooking.template(recipe, "result");
            }
        }
        return ItemStack.EMPTY;
    }

    private static boolean wanted(ServerLevel level, ItemStack raw, Predicate<ItemStack> enough) {
        ItemStack meal = grilled(level, raw);
        return !meal.isEmpty() && !enough.test(meal);
    }

    private static @Nullable Item rawSkewer(ServerLevel level, List<Container> pantry) {
        Predicate<ItemStack> enough = EmberKitchens.enough(pantry);
        for (ItemStack stack : totals(pantry).values()) {
            if (stack.is(RAW) && wanted(level, stack, enough)) {
                return stack.getItem();
            }
        }
        return null;
    }

    // Đồ trong bếp gộp theo loại (bản sao, số lượng cộng dồn).
    private static Map<Item, ItemStack> totals(List<Container> pantry) {
        Map<Item, ItemStack> out = new LinkedHashMap<>();
        for (Container container : pantry) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty()) {
                    out.merge(stack.getItem(), stack.copy(), (a, b) -> a.copyWithCount(a.getCount() + b.getCount()));
                }
            }
        }
        return out;
    }

    // Một phần nguyên liệu: loại đồ, số lượng, và phải thái mấy món nguyên (0 = dùng thẳng).
    private record Part(Item item, int count, int slices) {}

    private record Plan(Part main, @Nullable Part side, ItemStack result) {}

    private static @Nullable Plan plan(SoulfellowEntity cook, ServerLevel level, BlockPos pos, List<Container> pantry) {
        Map<Item, ItemStack> have = totals(pantry);
        if (!have.containsKey(Items.STICK)) {
            return null;
        }
        boolean knife = have.values().stream().anyMatch(s -> s.is(KNIVES)) || cook.getMainHandItem().is(KNIVES);
        Predicate<ItemStack> enough = EmberKitchens.enough(pantry);
        List<Recipe<?>> recipes = DelightCooking.recipes(level, SKEWERING);
        Collections.shuffle(recipes, new java.util.Random(cook.getRandom().nextLong()));
        for (Recipe<?> recipe : recipes) {
            ItemStack raw = DelightCooking.template(recipe, "result");
            if (raw.isEmpty() || !wanted(level, raw, enough)
                    || !(DelightCooking.call(recipe, "tool", new Class<?>[0]) instanceof Ingredient tool) || !tool.test(new ItemStack(Items.STICK))
                    || !(DelightCooking.call(recipe, "ingredient", new Class<?>[0]) instanceof Ingredient ingredient)
                    || !(DelightCooking.call(recipe, "count", new Class<?>[0]) instanceof Integer count)
                    || !(DelightCooking.call(recipe, "side", new Class<?>[0]) instanceof Optional<?> side)
                    || !(DelightCooking.call(recipe, "sideCount", new Class<?>[0]) instanceof Integer sideCount)) {
                continue;
            }
            Part main = part(level, have, ingredient, count, knife, null);
            if (main == null) {
                continue;
            }
            Part garnish = null;
            if (side.isPresent()) {
                garnish = side.get() instanceof Ingredient need ? part(level, have, need, sideCount, knife, main.item()) : null;
                if (garnish == null) {
                    continue;
                }
            }
            return hasBasin(level, pos) ? new Plan(main, garnish, raw) : null;
        }
        return null;
    }

    // Xiên thì dùng miếng đã thái trước; đồ còn nguyên mà thái ra được miếng hợp thì thái rồi mới xiên.
    private static @Nullable Part part(ServerLevel level, Map<Item, ItemStack> have, Ingredient need, int count, boolean knife, @Nullable Item used) {
        Part cutting = null;
        for (ItemStack stack : have.values()) {
            if (stack.is(used == null ? Items.AIR : used) || !need.test(stack) || stack.is(Items.GOLDEN_APPLE) || stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
                continue;
            }
            ItemStack piece = EmberKitchens.slice(level, stack.copyWithCount(1)).stream()
                    .filter(p -> need.test(p) && !p.is(stack.getItem())).findFirst().orElse(ItemStack.EMPTY);
            if (piece.isEmpty()) {
                if (stack.getCount() >= count) {
                    return new Part(stack.getItem(), count, 0);
                }
            } else if (knife && cutting == null) {
                ItemStack already = have.get(piece.getItem());
                int missing = count - (already == null ? 0 : already.getCount());
                int slices = (missing + piece.getCount() - 1) / piece.getCount();
                if (slices <= stack.getCount()) {
                    cutting = new Part(stack.getItem(), count, Math.max(1, slices));
                }
            }
        }
        return cutting;
    }

    private static boolean hasBasin(ServerLevel level, BlockPos pos) {
        for (BlockPos near : BlockPos.betweenClosed(pos.offset(-BASIN_RANGE, -2, -BASIN_RANGE), pos.offset(BASIN_RANGE, 2, BASIN_RANGE))) {
            BlockState state = level.getBlockState(near);
            if (state.hasBlockEntity() && BuiltInRegistries.BLOCK.getKey(state.getBlock()).equals(BASIN)) {
                return true;
            }
        }
        return false;
    }

    // Làm một xiên sống. Còn phải thái thì thái trước rồi xem lại.
    private static ItemStack skewer(SoulfellowEntity cook, ServerLevel level, BlockPos pos, List<Container> pantry) {
        for (int tries = 0; tries < 3; tries++) {
            Plan plan = plan(cook, level, pos, pantry);
            if (plan == null) {
                return ItemStack.EMPTY;
            }
            boolean cut = slice(cook, level, plan.main(), pantry);
            cut |= plan.side() != null && slice(cook, level, plan.side(), pantry);
            if (cut) {
                continue;
            }
            take(pantry, Items.STICK, 1);
            take(pantry, plan.main().item(), plan.main().count());
            if (plan.side() != null) {
                take(pantry, plan.side().item(), plan.side().count());
            }
            return plan.result().copy();
        }
        return ItemStack.EMPTY;
    }

    private static boolean slice(SoulfellowEntity cook, ServerLevel level, Part part, List<Container> pantry) {
        for (int n = 0; n < part.slices(); n++) {
            ItemStack whole = RawDishes.takeOne(pantry, s -> s.is(part.item()));
            EmberKitchens.slice(level, whole).forEach(piece -> CompanionCrafting.give(cook, piece));
            ItemStack knife = cook.getMainHandItem().is(KNIVES) ? cook.getMainHandItem() : CompanionCrafting.findStack(cook.getBag(), s -> s.is(KNIVES));
            if (knife != null) {
                knife.hurtAndBreak(1, level, null, item -> { });
            }
        }
        if (part.slices() > 0) {
            cook.playSound(SoundEvents.PUMPKIN_CARVE, 0.5F, 1.4F);
        }
        return part.slices() > 0;
    }

    private static void take(List<Container> pantry, Item item, int count) {
        for (int n = 0; n < count; n++) {
            RawDishes.takeOne(pantry, s -> s.is(item));
        }
    }
}
