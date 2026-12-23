package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.ai.CompanionStoreGoal;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.fabricmc.fabric.api.event.player.UseBlockCallback;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LayeredCauldronBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Fruits Delight: Đầu bếp nấu mứt bằng vạc như người chơi (bản port 26.3, xem CauldronLogic của FD):
// Vạc nước đầy đang đun + Lát chanh vàng → vạc nước chanh; bỏ quả cùng loại tới độ đậm 12; thêm Đường → vạc mứt;
// múc bằng Chai thủy tinh ra 3 hũ mứt (vạc thạch thì múc bằng Bát). Không cần FD lúc build: nhận vạc theo id khối,
// bấm vào vạc bằng người chơi giả của Fabric (đồ lấy từ túi / rương nhà, đồ múc ra cho vào túi).
// Chỉ bắt đầu mẻ mới khi có đủ quả cho cả mẻ và Đường; mỗi loại mứt giữ chừng KEEP_JAMS hũ.
public final class FruitCauldrons {
    private static final String FD = "fruitsdelight";
    private static final Identifier LEMON_SLICE = Identifier.fromNamespaceAndPath(FD, "lemon_slice");
    private static final TagKey<Block> HEAT = TagKey.create(Registries.BLOCK, Identifier.fromNamespaceAndPath("farmersdelight", "heat_sources"));
    private static final TagKey<Item> FRUIT = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods/fruit"));
    private static final TagKey<Item> FRUITS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods/fruits"));
    private static final TagKey<Item> BERRY = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "foods/berry"));
    private static final int FULL = 12;        // độ đậm vạc nước quả để thêm Đường
    private static final int BATCH_FRUITS = 6; // quả tối thiểu cho một mẻ (quả lớn 6, quả nhỏ cần 12)
    public static final int KEEP_JAMS = 6;
    private static final int TRIES = 16;       // mỗi lần tới vạc bấm tối đa chừng này lần
    private static final long FAIL_TICKS = 2400;
    private static final Map<BlockPos, Long> FAILED = new HashMap<>();

    private FruitCauldrons() {}

    private static Identifier id(BlockState state) {
        return BuiltInRegistries.BLOCK.getKey(state.getBlock());
    }

    public static boolean isCauldron(BlockState state) {
        if (state.is(Blocks.WATER_CAULDRON)) {
            return BuiltInRegistries.ITEM.containsKey(LEMON_SLICE); // chỉ khi có Fruits Delight
        }
        Identifier id = id(state);
        return id.getNamespace().equals(FD) && id.getPath().endsWith("_cauldron");
    }

    private static boolean heated(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos.below()).is(HEAT);
    }

    private static int level(BlockState state) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty ints && property.getName().equals("level")) {
                return state.getValue(ints);
            }
        }
        return 0;
    }

    private enum Kind { WATER, LEMONADE, FRUIT, JAM, JELLO }

    private static @Nullable Kind kind(BlockState state) {
        if (state.is(Blocks.WATER_CAULDRON)) {
            return Kind.WATER;
        }
        String path = id(state).getPath();
        if (!id(state).getNamespace().equals(FD)) {
            return null;
        }
        if (path.equals("lemonade_cauldron")) {
            return Kind.LEMONADE;
        }
        if (path.endsWith("_jello_cauldron")) {
            return Kind.JELLO;
        }
        if (path.endsWith("_jam_cauldron")) {
            return Kind.JAM;
        }
        return path.endsWith("_cauldron") ? Kind.FRUIT : null;
    }

    // Quả bỏ vạc được: thẻ quả / quả mọng của mod, vài quả của game, lát quả của Fruits Delight.
    static boolean isFruit(ItemStack stack) {
        if (stack.isEmpty()) {
            return false;
        }
        if (stack.is(FRUIT) || stack.is(FRUITS) || stack.is(BERRY) || stack.is(Items.SWEET_BERRIES) || stack.is(Items.GLOW_BERRIES)
                || stack.is(Items.MELON_SLICE) || stack.is(Items.CHORUS_FRUIT)) {
            return true;
        }
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        if (id.getNamespace().equals(FD)) {
            String path = id.getPath();
            return !path.equals("lemon_slice") && (path.endsWith("_slice") || path.endsWith("_pulp"));
        }
        return stack.typeHolder().tags().anyMatch(tag -> tag.location().getNamespace().equals("c")
                && tag.location().getPath().startsWith("foods/fruits/"));
    }

    private static boolean isJam(ItemStack stack) {
        Identifier id = BuiltInRegistries.ITEM.getKey(stack.getItem());
        return id.getNamespace().equals(FD) && id.getPath().endsWith("_jam");
    }

    // ---------- Đếm / lấy đồ ở túi và rương nhà ----------

    private static List<Container> stores(SoulfellowEntity cook, ServerLevel level) {
        List<Container> out = new ArrayList<>();
        out.add(cook.getBag());
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                out.add(container);
            }
        }
        return out;
    }

    private static int count(List<Container> stores, Predicate<ItemStack> match) {
        int n = 0;
        for (Container container : stores) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (!stack.isEmpty() && match.test(stack)) {
                    n += stack.getCount();
                }
            }
        }
        return n;
    }

    private static ItemStack takeOne(List<Container> stores, Predicate<ItemStack> match) {
        for (Container container : stores) {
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

    // Số quả theo loại (túi + rương nhà), loại nhiều nhất trước.
    private static List<Item> fruitsByCount(List<Container> stores) {
        Map<Item, Integer> counts = new LinkedHashMap<>();
        for (Container container : stores) {
            for (int i = 0; i < container.getContainerSize(); i++) {
                ItemStack stack = container.getItem(i);
                if (isFruit(stack)) {
                    counts.merge(stack.getItem(), stack.getCount(), Integer::sum);
                }
            }
        }
        List<Item> out = new ArrayList<>(counts.keySet());
        out.sort((a, b) -> Integer.compare(counts.get(b), counts.get(a)));
        return out;
    }

    private static boolean failed(ServerLevel level, BlockPos pos) {
        Long until = FAILED.get(pos);
        if (until == null || until <= level.getGameTime()) {
            FAILED.remove(pos);
            return false;
        }
        return true;
    }

    private static void fail(ServerLevel level, BlockPos pos) {
        if (FAILED.size() > 256) {
            FAILED.clear();
        }
        FAILED.put(pos.immutable(), level.getGameTime() + FAIL_TICKS);
    }

    // ---------- Có việc ở vạc không ----------

    public static boolean hasWork(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Kind kind = kind(state);
        if (kind == null || failed(level, pos)) {
            return false;
        }
        List<Container> stores = stores(cook, level);
        boolean heat = heated(level, pos);
        return switch (kind) {
            case JAM -> count(stores, s -> s.is(Items.GLASS_BOTTLE)) > 0;
            case JELLO -> count(stores, s -> s.is(Items.BOWL)) > 0;
            case FRUIT -> heat && (level(state) >= FULL ? count(stores, s -> s.is(Items.SUGAR)) > 0 : count(stores, FruitCauldrons::isFruit) > 0);
            case LEMONADE -> heat && level(state) >= 3 && count(stores, FruitCauldrons::isFruit) > 0;
            case WATER -> heat && state.getValue(LayeredCauldronBlock.LEVEL) == LayeredCauldronBlock.MAX_FILL_LEVEL
                    && canStartBatch(stores);
        };
    }

    // Mẻ mới: có Lát chanh vàng, Đường, đủ quả một loại, và chưa có nhiều mứt.
    private static boolean canStartBatch(List<Container> stores) {
        Item slice = BuiltInRegistries.ITEM.getValue(LEMON_SLICE);
        if (count(stores, s -> s.is(slice)) == 0 || count(stores, s -> s.is(Items.SUGAR)) == 0
                || count(stores, FruitCauldrons::isJam) >= KEEP_JAMS * 3) {
            return false;
        }
        List<Item> fruits = fruitsByCount(stores);
        return !fruits.isEmpty() && count(stores, s -> s.is(fruits.get(0))) >= BATCH_FRUITS;
    }

    // Cần thái Lát chanh vàng: có Đường, đủ quả cho một mẻ mứt, mứt chưa nhiều, mà túi / rương chưa có lát nào.
    public static @Nullable Item wantedSlice(SoulfellowEntity cook, ServerLevel level) {
        if (!BuiltInRegistries.ITEM.containsKey(LEMON_SLICE)) {
            return null;
        }
        Item slice = BuiltInRegistries.ITEM.getValue(LEMON_SLICE);
        List<Container> stores = stores(cook, level);
        if (count(stores, s -> s.is(slice)) > 0 || count(stores, s -> s.is(Items.SUGAR)) == 0
                || count(stores, FruitCauldrons::isJam) >= KEEP_JAMS * 3) {
            return null;
        }
        List<Item> fruits = fruitsByCount(stores);
        return !fruits.isEmpty() && count(stores, s -> s.is(fruits.get(0))) >= BATCH_FRUITS ? slice : null;
    }

    // ---------- Làm ----------

    public static void service(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        List<Container> stores = stores(cook, level);
        boolean any = false;
        Item lastFruit = null;
        for (int n = 0; n < TRIES; n++) {
            BlockState state = level.getBlockState(pos);
            Kind kind = kind(state);
            if (kind == null) {
                break;
            }
            boolean heat = heated(level, pos);
            boolean done;
            switch (kind) {
                case WATER -> {
                    if (!heat || state.getValue(LayeredCauldronBlock.LEVEL) != LayeredCauldronBlock.MAX_FILL_LEVEL || !canStartBatch(stores)) {
                        done = false;
                    } else {
                        Item slice = BuiltInRegistries.ITEM.getValue(LEMON_SLICE);
                        done = use(cook, level, pos, stores, s -> s.is(slice));
                    }
                }
                case LEMONADE, FRUIT -> {
                    if (!heat) {
                        done = false;
                    } else if (kind == Kind.FRUIT && level(state) >= FULL) {
                        done = use(cook, level, pos, stores, s -> s.is(Items.SUGAR));
                    } else {
                        // Quả đã bỏ lúc nãy dùng tiếp; vạc mới thì thử từ loại nhiều nhất (vạc tự biết quả nào hợp).
                        done = false;
                        if (lastFruit != null) {
                            Item fruit = lastFruit;
                            done = use(cook, level, pos, stores, s -> s.is(fruit));
                        }
                        if (!done) {
                            for (Item fruit : fruitsByCount(stores)) {
                                if (fruit != lastFruit && use(cook, level, pos, stores, s -> s.is(fruit))) {
                                    lastFruit = fruit;
                                    done = true;
                                    break;
                                }
                            }
                        }
                    }
                }
                case JAM -> done = use(cook, level, pos, stores, s -> s.is(Items.GLASS_BOTTLE));
                case JELLO -> done = use(cook, level, pos, stores, s -> s.is(Items.BOWL));
                default -> done = false;
            }
            if (!done) {
                break;
            }
            any = true;
        }
        if (!any) {
            fail(level, pos); // không bỏ được gì: thôi một lúc (vd. quả không hợp vạc)
        }
    }

    // Cầm một món bấm vào vạc bằng người chơi giả; được thì đồ trả ra (hũ mứt, chai rỗng...) vào túi.
    private static boolean use(SoulfellowEntity cook, ServerLevel level, BlockPos pos, List<Container> stores, Predicate<ItemStack> match) {
        ItemStack one = takeOne(stores, match);
        if (one.isEmpty()) {
            return false;
        }
        BlockState before = level.getBlockState(pos);
        Player hand = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        hand.getInventory().clearContent();
        hand.setPos(cook.getX(), cook.getY(), cook.getZ());
        hand.setItemInHand(InteractionHand.MAIN_HAND, one);
        BlockHitResult hit = new BlockHitResult(Vec3.atCenterOf(pos).add(0, 0.5, 0), Direction.UP, pos, false);
        InteractionResult result = UseBlockCallback.EVENT.invoker().interact(hand, level, InteractionHand.MAIN_HAND, hit);
        if (result == InteractionResult.PASS) {
            before.useItemOn(hand.getMainHandItem(), level, hand, InteractionHand.MAIN_HAND, hit);
        }
        boolean changed = level.getBlockState(pos) != before;
        // Đồ còn trên tay (không dùng được thì vẫn là món đó) và đồ vạc trả ra: cho vào túi.
        ItemStack held = hand.getMainHandItem();
        hand.setItemInHand(InteractionHand.MAIN_HAND, ItemStack.EMPTY);
        if (!held.isEmpty()) {
            CompanionCrafting.give(cook, held);
        }
        for (int i = 0; i < hand.getInventory().getContainerSize(); i++) {
            ItemStack got = hand.getInventory().removeItemNoUpdate(i);
            if (!got.isEmpty()) {
                CompanionCrafting.give(cook, got);
            }
        }
        return changed;
    }
}
