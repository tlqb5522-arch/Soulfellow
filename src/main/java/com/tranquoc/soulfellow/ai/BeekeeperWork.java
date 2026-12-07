package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.DyeItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import org.jspecify.annotations.Nullable;

// Thợ nuôi ong (nghề nhận ở Tổ ong nhân tạo / Tổ ong). Như người chơi:
//   - tổ đầy mật (mức mật tối đa) thì thu hoạch: thiếu Sáp ong để làm Nến thì dùng Kéo (3 Sáp ong), không thì dùng
//     Chai thủy tinh (1 Chai mật ong); thiếu thì chế Kéo (theo luật giữ Sắt) / Chai thủy tinh (Thủy tinh trong túi / rương);
//   - trước khi thu hoạch: tổ phải có khói Lửa trại bên dưới (trong 5 khối, giữa không có khối chắn) để ong không nổi
//     giận; chưa có thì chế và đặt Lửa trại ngay dưới tổ; không đặt được thì báo chủ, không thu hoạch;
//   - làm Nến: Chỉ trên Sáp ong (Chỉ lấy trong túi, rương nhà, và do com khác chuyển cho); có Thuốc nhuộm trong túi
//     thì nhuộm Nến.
// Chăm mọi tổ trong vùng quanh khối nhận nghề.
public final class BeekeeperWork {
    public static final int SEARCH = 16;
    private static final int WAX_STOCK = 8;      // giữ chừng này Sáp ong để làm Nến
    private static final int CANDLE_STOCK = 16;  // làm Nến tới chừng này cây trong túi
    private static final int SMOKE_DEPTH = 5;

    private BeekeeperWork() {}

    public static boolean isHive(BlockState state) {
        return state.is(Blocks.BEEHIVE) || state.is(Blocks.BEE_NEST);
    }

    // Mức mật của tổ (thuộc tính "honey_level" của game), đọc theo tên để không phụ thuộc hằng số.
    private static @Nullable IntegerProperty honeyProperty(BlockState state) {
        for (Property<?> p : state.getProperties()) {
            if (p instanceof IntegerProperty ip && p.getName().equals("honey_level")) {
                return ip;
            }
        }
        return null;
    }

    public static boolean isFull(BlockState state) {
        IntegerProperty p = honeyProperty(state);
        if (p == null) {
            return false;
        }
        int max = p.getPossibleValues().stream().mapToInt(Integer::intValue).max().orElse(5);
        return state.getValue(p) >= max;
    }

    // Như Lửa trại xông khói tổ ong của game: Lửa trại đang cháy cách dưới tổ 1–5 khối, giữa là khối không chắn khói.
    public static boolean smoked(ServerLevel level, BlockPos hive) {
        for (int i = 1; i <= SMOKE_DEPTH; i++) {
            BlockPos p = hive.below(i);
            BlockState s = level.getBlockState(p);
            if (s.is(BlockTags.CAMPFIRES)) {
                return s.hasProperty(CampfireBlock.LIT) && s.getValue(CampfireBlock.LIT);
            }
            if (!s.getCollisionShape(level, p).isEmpty()) {
                return false;
            }
        }
        return false;
    }

    // Chỗ đặt Lửa trại dưới tổ: ô trống đầu tiên đi xuống (tối đa 5) có nền cứng, giữa tổ và ô đó trống.
    private static @Nullable BlockPos campfireSpot(ServerLevel level, BlockPos hive) {
        for (int i = 1; i <= SMOKE_DEPTH; i++) {
            BlockPos p = hive.below(i);
            BlockState s = level.getBlockState(p);
            if (!s.getCollisionShape(level, p).isEmpty()) {
                return null;
            }
            if ((s.isAir() || s.canBeReplaced()) && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)) {
                return p.immutable();
            }
        }
        return null;
    }

    // Tổ đầy cần thu hoạch gần khối nghề.
    public static @Nullable BlockPos findWork(SoulfellowEntity keeper, ServerLevel level, BlockPos site) {
        makeCandles(keeper, level);
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-SEARCH, -4, -SEARCH), site.offset(SEARCH, 8, SEARCH))) {
            BlockState state = level.getBlockState(pos);
            if (!isHive(state) || !isFull(state) || !(smoked(level, pos) || campfireSpot(level, pos) != null)) {
                continue;
            }
            double d = keeper.distanceToSqr(pos.getX() + 0.5, pos.getY() + 0.5, pos.getZ() + 0.5);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    public static void service(SoulfellowEntity keeper, ServerLevel level, BlockPos hive) {
        BlockState state = level.getBlockState(hive);
        if (!isHive(state) || !isFull(state)) {
            return;
        }
        if (!smoked(level, hive) && !placeCampfire(keeper, level, hive)) {
            keeper.tellOwner(Component.translatable("soulfellow.bee.no_campfire"));
            return;
        }
        boolean wantWax = count(keeper, s -> s.is(Items.HONEYCOMB)) < WAX_STOCK && hasString(keeper, level);
        boolean harvested = wantWax ? shear(keeper, level, hive) || bottle(keeper, level, hive)
                : bottle(keeper, level, hive) || shear(keeper, level, hive);
        if (!harvested) {
            keeper.tellOwner(Component.translatable("soulfellow.bee.no_tool"));
            return;
        }
        // Như game: lấy mật xong thì tổ về mức 0; có khói nên ong không nổi giận.
        IntegerProperty p = honeyProperty(state);
        if (p != null) {
            level.setBlock(hive, state.setValue(p, 0), 3);
        }
        keeper.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        makeCandles(keeper, level);
    }

    private static boolean placeCampfire(SoulfellowEntity keeper, ServerLevel level, BlockPos hive) {
        BlockPos spot = campfireSpot(level, hive);
        if (spot == null || !CompanionProgression.craftCampfire(keeper, level)
                || !CompanionCrafting.take(keeper.getBag(), s -> s.is(Items.CAMPFIRE), 1)) {
            return false;
        }
        BlockBreaking.place(keeper, level, spot, Blocks.CAMPFIRE.defaultBlockState());
        return smoked(level, hive);
    }

    // Kéo: 3 Sáp ong, Kéo mòn 1.
    private static boolean shear(SoulfellowEntity keeper, ServerLevel level, BlockPos hive) {
        ItemStack shears = CompanionCrafting.findStack(keeper.getBag(), s -> s.is(Items.SHEARS));
        if (shears == null) {
            CompanionProgression.craftShearsIfNeeded(keeper, level);
            shears = CompanionCrafting.findStack(keeper.getBag(), s -> s.is(Items.SHEARS));
        }
        if (shears == null) {
            return false;
        }
        shears.hurtAndBreak(1, level, null, item -> { });
        CompanionCrafting.give(keeper, new ItemStack(Items.HONEYCOMB, 3));
        level.playSound(null, hive, SoundEvents.BEEHIVE_SHEAR, SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    // Chai thủy tinh → Chai mật ong.
    private static boolean bottle(SoulfellowEntity keeper, ServerLevel level, BlockPos hive) {
        if (count(keeper, s -> s.is(Items.GLASS_BOTTLE)) == 0) {
            fetch(keeper, level, s -> s.is(Items.GLASS_BOTTLE), 16);
        }
        if (count(keeper, s -> s.is(Items.GLASS_BOTTLE)) == 0) {
            fetch(keeper, level, s -> s.is(Items.GLASS), 3);
            CompanionProgression.craftGlassBottles(keeper, level);
        }
        if (!CompanionCrafting.take(keeper.getBag(), s -> s.is(Items.GLASS_BOTTLE), 1)) {
            return false;
        }
        CompanionCrafting.give(keeper, new ItemStack(Items.HONEY_BOTTLE));
        level.playSound(null, hive, SoundEvents.BOTTLE_FILL, SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    // ---------- Nến ----------

    private static boolean hasString(SoulfellowEntity keeper, ServerLevel level) {
        if (count(keeper, s -> s.is(Items.STRING)) > 0) {
            return true;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(keeper, level)) {
            if (level.getBlockEntity(pos) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (c.getItem(i).is(Items.STRING)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    // Nến = Chỉ trên Sáp ong (làm trong túi, ô 1x2); có Thuốc nhuộm trong túi thì nhuộm (Nến + Thuốc nhuộm).
    public static void makeCandles(SoulfellowEntity keeper, ServerLevel level) {
        if (count(keeper, s -> s.is(Items.HONEYCOMB)) == 0) {
            fetch(keeper, level, s -> s.is(Items.HONEYCOMB), 16);
        }
        if (count(keeper, s -> s.is(Items.HONEYCOMB)) == 0) {
            return;
        }
        if (count(keeper, s -> s.is(Items.STRING)) == 0) {
            fetch(keeper, level, s -> s.is(Items.STRING), 16);
        }
        SimpleContainer bag = keeper.getBag();
        while (count(keeper, s -> s.is(net.minecraft.tags.ItemTags.CANDLES)) < CANDLE_STOCK) {
            ItemStack string = CompanionCrafting.findStack(bag, s -> s.is(Items.STRING));
            ItemStack wax = CompanionCrafting.findStack(bag, s -> s.is(Items.HONEYCOMB));
            if (string == null || wax == null) {
                return;
            }
            ItemStack candle = CompanionCrafting.result(level, 1, 2, List.of(string.copyWithCount(1), wax.copyWithCount(1)));
            if (!candle.is(Items.CANDLE)) {
                return;
            }
            string.shrink(1);
            wax.shrink(1);
            ItemStack dye = CompanionCrafting.findStack(bag, s -> s.getItem() instanceof DyeItem);
            if (dye != null) {
                ItemStack colored = CompanionCrafting.result(level, 2, 1, List.of(candle.copy(), dye.copyWithCount(1)));
                if (colored.is(net.minecraft.tags.ItemTags.CANDLES) && !colored.is(Items.CANDLE)) {
                    dye.shrink(1);
                    candle = colored;
                }
            }
            CompanionCrafting.give(keeper, candle);
        }
    }

    // Lấy từ rương / Tủ ở nhà cho tới khi túi có `amount` món.
    private static void fetch(SoulfellowEntity keeper, ServerLevel level, java.util.function.Predicate<ItemStack> match, int amount) {
        for (BlockPos pos : CompanionStoreGoal.homeContainers(keeper, level)) {
            if (!(level.getBlockEntity(pos) instanceof Container c)) {
                continue;
            }
            for (int i = 0; i < c.getContainerSize() && count(keeper, match) < amount; i++) {
                ItemStack stack = c.getItem(i);
                if (!stack.isEmpty() && match.test(stack)) {
                    int take = Math.min(stack.getCount(), amount - count(keeper, match));
                    CompanionCrafting.give(keeper, stack.split(take));
                    c.setChanged();
                }
            }
        }
    }

    private static int count(SoulfellowEntity keeper, java.util.function.Predicate<ItemStack> match) {
        return CompanionCrafting.count(keeper.getBag(), match);
    }

    // ---------- Com khác chuyển Chỉ thừa ----------

    // Thợ nuôi ong của cùng chủ ở gần (để com khác đưa Chỉ thay vì đưa chủ).
    public static @Nullable SoulfellowEntity nearbyKeeper(SoulfellowEntity companion, double range) {
        if (companion.getOwnerUuid() == null) {
            return null;
        }
        List<SoulfellowEntity> keepers = companion.level().getEntitiesOfClass(SoulfellowEntity.class,
                companion.getBoundingBox().inflate(range),
                o -> o != companion && o.isAlive() && !o.isDowned() && o.getProfession() == CompanionProfession.BEEKEEPER
                        && companion.getOwnerUuid().equals(o.getOwnerUuid()));
        return keepers.isEmpty() ? null : keepers.get(0);
    }
}
