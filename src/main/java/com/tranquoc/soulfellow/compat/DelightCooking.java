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
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.item.ItemStackTemplate;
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

    // Nồi nấu của FD, và nồi của mod khác dựng trên CookingPotBlock của FD (Nồi nấu bằng gốm của Trail&Tales...):
    // dùng chung block entity Nồi nấu nên bỏ nguyên liệu / lấy món y như nhau.
    public static boolean isPot(BlockState state) {
        Block block = state.getBlock();
        return BuiltInRegistries.BLOCK.getKey(block).equals(POT) || POT_BLOCKS.computeIfAbsent(block.getClass(), DelightCooking::isFdPotClass);
    }

    private static final java.util.Map<Class<?>, Boolean> POT_BLOCKS = new java.util.concurrent.ConcurrentHashMap<>();

    private static boolean isFdPotClass(Class<?> type) {
        for (Class<?> c = type; c != null && c != Block.class; c = c.getSuperclass()) {
            if (c.getName().equals("vectorwing.farmersdelight.common.block.CookingPotBlock")) {
                return true;
            }
        }
        return false;
    }

    public static boolean heated(ServerLevel level, BlockPos pot) {
        BlockState below = level.getBlockState(pot.below());
        return below.is(HEAT_SOURCES) || below.is(HEAT_CONDUCTORS) && level.getBlockState(pot.below(2)).is(HEAT_SOURCES);
    }

    public static boolean isKitchen(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return isPot(state) || board(level, pos) != null || isFeast(state) || stove(level, pos) != null || skillet(level, pos) != null
                || KegBrewing.isKeg(state) || FruitCauldrons.isCauldron(state) || EmberKitchens.isStation(level, pos)
                || SkewerGrill.isGrill(state);
    }

    // Đồ bếp gần chỗ làm của Đầu bếp đang có việc. Thứ tự: Nồi (lấy món, nấu mới), món đặt thành khối (múc ra Bát),
    // Bếp / Chảo (nhặt đồ chín, đặt đồ sống), rồi Thớt (thái nguyên liệu).
    public static @Nullable BlockPos findWork(SoulfellowEntity cook, ServerLevel level, BlockPos site) {
        BlockPos board = null;
        BlockPos feast = null;
        BlockPos griddle = null;
        BlockPos keg = null;
        BlockPos cauldron = null;
        BlockPos pot = null;
        List<BlockPos> ember = new ArrayList<>();
        boolean cutChecked = false;
        boolean canCut = false;
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-SEARCH, -3, -SEARCH), site.offset(SEARCH, 3, SEARCH))) {
            BlockState state = level.getBlockState(pos);
            if (isPot(state)) {
                if (pot == null && heated(level, pos) && (hasMeal(level, pos) || !busy(level, pos) && pickRecipe(cook, level) != null)) {
                    pot = pos.immutable();
                }
            } else if (SkewerGrill.isGrill(state)) {
                if (SkewerGrill.urgent(level, pos)) {
                    return pos.immutable(); // xiên chờ lật hoặc đã chín: ra ngay kẻo cháy
                }
                if (pot == null && SkewerGrill.hasWork(cook, level, pos)) {
                    ember.add(pos.immutable());
                }
            } else if (isFeast(state)) {
                if (feast == null && !com.tranquoc.soulfellow.ai.CompanionParty.isPartyFeast(level, pos) && feastWork(cook, state)) {
                    feast = pos.immutable();
                }
            } else if (KegBrewing.isKeg(state)) {
                if (keg == null && KegBrewing.hasWork(cook, level, pos)) {
                    keg = pos.immutable();
                }
            } else if (FruitCauldrons.isCauldron(state)) {
                if (cauldron == null && FruitCauldrons.hasWork(cook, level, pos)) {
                    cauldron = pos.immutable();
                }
            } else if (pot == null && EmberKitchens.isStation(level, pos) && EmberKitchens.hasWork(cook, level, pos)) {
                ember.add(pos.immutable()); // Bếp Lửa: xào trên Chảo, xửng, nồi chiên, lò đá, giá hun khói, trục quay
            } else if (stove(level, pos) != null || skillet(level, pos) != null) {
                if (griddle == null && griddleWork(cook, level, pos)) {
                    griddle = pos.immutable();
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
        if (pot != null) {
            return pot;
        }
        if (!ember.isEmpty() && (board == null || cook.getRandom().nextInt(3) > 0)) { // thỉnh thoảng thái đồ, có đồ thái mới xào được
            return ember.get(cook.getRandom().nextInt(ember.size())); // chọn ngẫu nhiên để dụng cụ nào cũng tới lượt
        }
        if (!ember.isEmpty()) {
            return board;
        }
        return feast != null ? feast : griddle != null ? griddle : keg != null ? keg : cauldron != null ? cauldron : board;
    }

    // Trả về true nếu phải đứng lại trông (đang xào, đang chiên của Bếp Lửa): tick sau gọi lại.
    public static boolean service(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        if (EmberKitchens.isStation(level, pos) && EmberKitchens.hasWork(cook, level, pos)) {
            return EmberKitchens.work(cook, level, pos);
        }
        if (SkewerGrill.isGrill(level.getBlockState(pos))) {
            return SkewerGrill.work(cook, level, pos);
        }
        serviceOthers(cook, level, pos);
        return false;
    }

    private static void serviceOthers(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (isPot(state)) {
            servicePot(cook, level, pos);
        } else if (isFeast(state)) {
            serveFeast(cook, level, pos);
        } else if (KegBrewing.isKeg(state)) {
            KegBrewing.service(cook, level, pos);
        } else if (FruitCauldrons.isCauldron(state)) {
            FruitCauldrons.service(cook, level, pos);
        } else if (stove(level, pos) != null || skillet(level, pos) != null) {
            serviceGriddle(cook, level, pos);
        } else {
            cut(cook, level, pos);
        }
    }

    // ---------- Món đặt thành khối (Gà quay, Bánh nhồi bí ngô, Cơm cuộn...) ----------
    // Như người chơi cầm Bát bấm vào: mỗi lần một phần, trừ một Bát, khối bớt một phần; hết phần thì khối biến mất
    // (món có xương / vỏ thừa thì com dọn luôn). Đầu bếp múc tới khi đủ KEEP_MEALS phần, phần dư cất rương "Đồ ăn".

    private static boolean isFeast(BlockState state) {
        return method(state.getBlock(), "getServingsProperty") != null
                && method(state.getBlock(), "getServingItem", BlockState.class) != null;
    }

    private static @Nullable IntegerProperty servingsProperty(BlockState state) {
        return call(state.getBlock(), "getServingsProperty", new Class<?>[0]) instanceof IntegerProperty p && state.hasProperty(p) ? p : null;
    }

    private static ItemStack servingOf(BlockState state) {
        return call(state.getBlock(), "getServingItem", new Class<?>[] {BlockState.class}, state) instanceof ItemStack s ? s : ItemStack.EMPTY;
    }

    private static boolean feastWork(SoulfellowEntity cook, BlockState state) {
        IntegerProperty prop = servingsProperty(state);
        if (prop == null) {
            return false;
        }
        if (state.getValue(prop) == 0) {
            return true; // chỉ còn xương / đĩa: dọn
        }
        ItemStack serving = servingOf(state);
        if (serving.isEmpty() || CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, serving)) >= KEEP_MEALS) {
            return false;
        }
        ItemStackTemplate container = serving.getCraftingRemainder();
        if (container == null) {
            return true;
        }
        ItemStack bowl = container.create();
        return CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, bowl)) > 0;
    }

    private static void serveFeast(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        for (int n = 0; n < KEEP_MEALS; n++) {
            BlockState state = level.getBlockState(pos);
            if (!isFeast(state) || servingsProperty(state) == null || !feastWork(cook, state) || !serveOne(cook, level, pos)) {
                return;
            }
        }
    }

    // Múc một phần món tiệc (đặt thành khối) vào túi, như người chơi cầm Bát bấm vào. Hết phần thì dọn đĩa / xương.
    // Trả về false nếu không múc được (đã hết, thiếu Bát...). Dùng cho Đầu bếp và cho tiệc (CompanionParty).
    public static boolean serveOne(SoulfellowEntity who, ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        IntegerProperty prop = isFeast(state) ? servingsProperty(state) : null;
        if (prop == null) {
            return false;
        }
        int servings = state.getValue(prop);
        if (servings == 0) {
            com.tranquoc.soulfellow.mc.McSounds.woodBreak(level, pos, SoundSource.BLOCKS, 0.8F, 0.8F);
            level.destroyBlock(pos, true);
            return false;
        }
        ItemStack serving = servingOf(state);
        ItemStackTemplate container = serving.getCraftingRemainder();
        ItemStack bowl = container != null ? container.create() : ItemStack.EMPTY;
        // Món có cách múc riêng (Trứng Sniffer chín / nhồi của Trail&Tales để lại vỏ...): để chính khối xử lý.
        Method own = ownTakeServing(state.getBlock());
        if (own != null) {
            if (!bowl.isEmpty() && !CompanionCrafting.take(who.getBag(), s -> ItemStack.isSameItem(s, bowl), 1)) {
                return false;
            }
            return takeByBlock(who, level, pos, state, own, bowl); // Bát chưa dùng được trả lại túi trong takeByBlock
        }
        if (!bowl.isEmpty() && !CompanionCrafting.take(who.getBag(), s -> ItemStack.isSameItem(s, bowl), 1)) {
            return false;
        }
        level.setBlock(pos, state.setValue(prop, servings - 1), 3);
        CompanionCrafting.give(who, serving.copy());
        level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
        if (servings - 1 == 0 && !hasLeftovers(state.getBlock())) {
            level.destroyBlock(pos, true);
        }
        return true;
    }

    // Món tiệc đặt thành khối: vật phẩm là khối có số phần ăn (Gà nướng, Bí ngô nhồi, Trứng Sniffer nhồi...).
    public static boolean isFeastItem(ItemStack stack) {
        return stack.getItem() instanceof net.minecraft.world.item.BlockItem item && isFeast(item.getBlock().defaultBlockState());
    }

    // Một phần ăn của món tiệc này.
    public static ItemStack servingFor(BlockState feast) {
        return isFeast(feast) ? servingOf(feast) : ItemStack.EMPTY;
    }

    public static boolean isFeastBlock(BlockState state) {
        return isFeast(state) && servingsProperty(state) != null;
    }

    // Bát / vật chứa cần để múc một phần món tiệc này (rỗng nếu không cần).
    public static ItemStack containerFor(BlockState feast) {
        ItemStack serving = servingOf(feast);
        ItemStackTemplate container = serving.getCraftingRemainder();
        return container != null ? container.create() : ItemStack.EMPTY;
    }

    // takeServing(LevelAccessor, BlockPos, BlockState, Player, InteractionHand) mà lớp con của FeastBlock tự viết lại
    // (FeastBlock gốc thì dùng cách múc chung ở trên).
    private static final java.util.Map<Class<?>, java.util.Optional<Method>> OWN_TAKE = new java.util.concurrent.ConcurrentHashMap<>();

    private static @Nullable Method ownTakeServing(Block block) {
        return OWN_TAKE.computeIfAbsent(block.getClass(), type -> {
            for (Class<?> c = type; c != null && c != Block.class; c = c.getSuperclass()) {
                if (c.getName().equals("vectorwing.farmersdelight.common.block.FeastBlock")) {
                    return java.util.Optional.empty();
                }
                try {
                    Method m = c.getDeclaredMethod("takeServing", net.minecraft.world.level.LevelAccessor.class, BlockPos.class,
                            BlockState.class, Player.class, net.minecraft.world.InteractionHand.class);
                    m.setAccessible(true);
                    return java.util.Optional.of(m);
                } catch (NoSuchMethodException | RuntimeException e) {
                    // xem lớp cha
                }
            }
            return java.util.Optional.empty();
        }).orElse(null);
    }

    // Người chơi giả cầm Bát (nếu cần) bấm vào khối; món múc được và vỏ / Bát thừa chuyển vào túi Đầu bếp.
    private static boolean takeByBlock(SoulfellowEntity cook, ServerLevel level, BlockPos pos, BlockState state, Method take, ItemStack bowl) {
        Player hand = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        hand.setPos(cook.getX(), cook.getY(), cook.getZ());
        hand.getInventory().clearContent();
        hand.setItemInHand(net.minecraft.world.InteractionHand.MAIN_HAND, bowl.copy());
        boolean took;
        try {
            Object result = take.invoke(state.getBlock(), level, pos, state, hand, net.minecraft.world.InteractionHand.MAIN_HAND);
            took = result instanceof net.minecraft.world.InteractionResult r && r.consumesAction();
        } catch (ReflectiveOperationException | RuntimeException e) {
            took = false;
        }
        // Gom hết những gì người chơi giả đang có (món, Bát chưa dùng) về túi Đầu bếp.
        net.minecraft.world.entity.player.Inventory inventory = hand.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!stack.isEmpty()) {
                CompanionCrafting.give(cook, stack.copy());
            }
        }
        inventory.clearContent();
        if (took) {
            level.playSound(null, pos, SoundEvents.ARMOR_EQUIP_GENERIC.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
        }
        return took;
    }

    private static boolean hasLeftovers(Block block) {
        try {
            return block.getClass().getField("hasLeftovers").getBoolean(block);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return false;
        }
    }

    // ---------- Bếp (Stove) và Chảo (Skillet) đặt trên nguồn nhiệt ----------
    // Như Lửa trại: đặt đồ sống lên, chín thì đồ tự bật ra; com nhặt đồ chín quanh đó (chỉ đồ ăn) rồi đặt mẻ mới.
    // Bếp phải đang cháy, Chảo phải có nhiệt bên dưới.

    private static @Nullable BlockEntity stove(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity != null && method(entity, "getNextEmptySlot") != null && method(entity, "getCookingRecipe", ItemStack.class) != null
                ? entity : null;
    }

    private static @Nullable BlockEntity skillet(ServerLevel level, BlockPos pos) {
        BlockEntity entity = level.getBlockEntity(pos);
        return entity != null && method(entity, "addItemToCook", ItemStack.class, Player.class, ServerLevel.class) != null
                ? entity : null;
    }

    private static boolean lit(BlockState state) {
        return !state.hasProperty(BlockStateProperties.LIT) || state.getValue(BlockStateProperties.LIT);
    }

    private static List<ItemEntity> cookedAround(ServerLevel level, BlockPos pos) {
        return level.getEntitiesOfClass(ItemEntity.class, new AABB(pos).inflate(1.5),
                e -> e.isAlive() && e.getItem().has(net.minecraft.core.component.DataComponents.FOOD));
    }

    private static boolean griddleWork(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        if (!cookedAround(level, pos).isEmpty()) {
            return true;
        }
        BlockEntity stove = stove(level, pos);
        if (stove != null) {
            return lit(level.getBlockState(pos)) && call(stove, "getNextEmptySlot", new Class<?>[0]) instanceof Integer slot && slot >= 0
                    && rawFor(cook, level, s -> recipeOn(stove, s) != null) != null;
        }
        BlockEntity skillet = skillet(level, pos);
        return skillet != null && Boolean.TRUE.equals(call(skillet, "isHeated", new Class<?>[0]))
                && call(skillet, "getStoredStack", new Class<?>[0]) instanceof ItemStack held && held.isEmpty()
                && rawFor(cook, level, s -> campfireCooks(level, s)) != null;
    }

    private static @Nullable Object recipeOn(BlockEntity stove, ItemStack stack) {
        return call(stove, "getCookingRecipe", new Class<?>[] {ItemStack.class}, stack) instanceof java.util.Optional<?> o && o.isPresent()
                ? o.get() : null;
    }

    private static boolean campfireCooks(ServerLevel level, ItemStack stack) {
        for (Recipe<?> recipe : recipes(level, Identifier.withDefaultNamespace("campfire_cooking"))) {
            if (ingredients(recipe).stream().anyMatch(i -> i.test(stack))) {
                return true;
            }
        }
        return false;
    }

    // Đồ sống trong túi nấu được (chỉ đồ ăn, không nướng gỗ / quặng).
    private static @Nullable ItemStack rawFor(SoulfellowEntity cook, ServerLevel level, java.util.function.Predicate<ItemStack> cooks) {
        return CompanionCrafting.findStack(cook.getBag(),
                s -> s.has(net.minecraft.core.component.DataComponents.FOOD) && cooks.test(s));
    }

    private static void serviceGriddle(SoulfellowEntity cook, ServerLevel level, BlockPos pos) {
        for (ItemEntity drop : cookedAround(level, pos)) {
            CompanionCrafting.give(cook, drop.getItem().copy());
            drop.discard();
        }
        BlockEntity stove = stove(level, pos);
        if (stove != null) {
            if (!lit(level.getBlockState(pos))) {
                return;
            }
            Method place = method(stove, "placeFood", net.minecraft.world.entity.Entity.class, ItemStack.class, RecipeHolder.class);
            if (place == null) {
                return;
            }
            for (int n = 0; n < 6; n++) {
                ItemStack raw = rawFor(cook, level, s -> recipeOn(stove, s) != null);
                Object recipe = raw == null ? null : recipeOn(stove, raw);
                if (recipe == null) {
                    return;
                }
                try {
                    if (!Boolean.TRUE.equals(place.invoke(stove, cook, raw, recipe))) { // đặt 1 món, tự trừ khỏi chồng
                        return;
                    }
                } catch (ReflectiveOperationException | RuntimeException e) {
                    return;
                }
            }
            return;
        }
        BlockEntity skillet = skillet(level, pos);
        if (skillet == null || !(call(skillet, "getStoredStack", new Class<?>[0]) instanceof ItemStack held) || !held.isEmpty()) {
            return;
        }
        ItemStack raw = rawFor(cook, level, s -> campfireCooks(level, s));
        if (raw == null) {
            return;
        }
        // Chảo cần người chơi để báo lỗi trên màn hình: dùng người chơi giả của Fabric, đồ vẫn lấy từ túi com.
        Player hand = net.fabricmc.fabric.api.entity.FakePlayer.get(level);
        if (call(skillet, "addItemToCook", new Class<?>[] {ItemStack.class, Player.class, ServerLevel.class}, raw, hand, level)
                instanceof ItemStack left) {
            raw.setCount(left.getCount());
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

    static List<Recipe<?>> recipes(ServerLevel level, Identifier type) {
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

    static ItemStack takeOne(SoulfellowEntity cook, ServerLevel level, Ingredient need) {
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

    // Tra hàm theo lớp, có nhớ (quét cả vùng bếp mỗi lần, không tra lại từng khối).
    private static final java.util.Map<String, java.util.Optional<Method>> METHODS = new java.util.concurrent.ConcurrentHashMap<>();

    private static @Nullable Method method(Object target, String name, Class<?>... args) {
        Class<?> type = target.getClass();
        String key = type.getName() + '#' + name + java.util.Arrays.toString(args);
        return METHODS.computeIfAbsent(key, k -> {
            try {
                return java.util.Optional.of(type.getMethod(name, args));
            } catch (NoSuchMethodException | RuntimeException e) {
                return java.util.Optional.empty();
            }
        }).orElse(null);
    }

    static @Nullable Object call(Object target, String name, Class<?>[] types, Object... args) {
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
        net.minecraft.world.item.Item slice = FruitCauldrons.wantedSlice(cook, level);
        if (slice != null) {
            wanted.add(Ingredient.of(slice)); // Lát chanh vàng để nấu mứt ở vạc (Fruits Delight)
        }
        if (wanted.isEmpty()) {
            return null;
        }
        Cut best = null;
        int fewest = Integer.MAX_VALUE; // thái thứ đang có ít nhất trước, để đủ loại chứ không chỉ một món
        List<Recipe<?>> cuts = recipes(level, CUTTING);
        Collections.shuffle(cuts, new java.util.Random(cook.getRandom().nextLong()));
        for (Recipe<?> recipe : cuts) {
            if (!(call(recipe, "getInput", new Class<?>[0]) instanceof Ingredient input)
                    || !(call(recipe, "getTool", new Class<?>[0]) instanceof Ingredient tool)) {
                continue;
            }
            if (cutEnough(cook, level, input)) {
                continue;
            }
            int have = Integer.MAX_VALUE;
            for (ItemStack result : templates(recipe, "getResults")) {
                if (!input.test(result) && (wanted.stream().anyMatch(w -> w.test(result)) || EmberKitchens.isIngredient(level, result))
                        && CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, result)) < KEEP_CUT) {
                    have = Math.min(have, CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, result)));
                }
            }
            if (have < fewest && hasTool(cook, tool) && hasInput(cook, level, input)) {
                best = new Cut(input, tool);
                fewest = have;
            }
        }
        return best;
    }

    // Một món có thể có nhiều cách thái (Thịt bò: băm, thái lát...) mà Thớt chỉ ra một: có kiểu thái nào đủ rồi thì thôi,
    // không thì com cứ thái mãi để chờ kiểu kia.
    private static boolean cutEnough(SoulfellowEntity cook, ServerLevel level, Ingredient input) {
        ItemStack sample = findInput(cook, level, input);
        if (sample == null) {
            return false;
        }
        for (Recipe<?> other : recipes(level, CUTTING)) {
            if (call(other, "getInput", new Class<?>[0]) instanceof Ingredient same && same.test(sample)) {
                for (ItemStack result : templates(other, "getResults")) {
                    if (result.has(net.minecraft.core.component.DataComponents.FOOD)
                            && CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, result)) >= KEEP_CUT) {
                        return true;
                    }
                }
            }
        }
        return false;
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
        return findInput(cook, level, input) != null;
    }

    // Món để thái trong túi, rồi trong rương nhà (chỉ xem, không lấy).
    private static @Nullable ItemStack findInput(SoulfellowEntity cook, ServerLevel level, Ingredient input) {
        ItemStack inBag = CompanionCrafting.findStack(cook.getBag(), input::test);
        if (inBag != null) {
            return inBag;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (!stack.isEmpty() && input.test(stack)) {
                        return stack;
                    }
                }
            }
        }
        return null;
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
    static ItemStack template(Recipe<?> recipe, String method) {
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
