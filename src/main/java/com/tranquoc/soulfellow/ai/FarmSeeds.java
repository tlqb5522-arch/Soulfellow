package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import java.util.LinkedHashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

// Hạt giống của Nông dân: nhận diện hạt, hạt đúng mùa, và ra rương nhà lấy hạt khi túi không đủ
// (như người chơi thiếu hạt thì ra rương lấy). Lấy chia đều mọi loại hạt có trong rương để trồng xen canh:
// mỗi hàng ruộng giữa một loại cây. Hạt bí / dưa lấy riêng, đủ một hàng thân (9 hạt) mỗi loại.
public final class FarmSeeds {
    // Một lần lấy tối đa chừng này hạt cây thường (ruộng giữa 80 ô).
    public static final int FETCH_MAX = 80;
    // Một hàng thân bí / dưa.
    public static final int GOURD_ROW = 9;

    private FarmSeeds() {}

    // Hạt thuần (không ăn được): Hạt lúa mì, Hạt củ dền, Hạt bí, Hạt dưa, hạt cây của mod khác.
    // Cà rốt / Khoai tây vừa là đồ ăn vừa là hạt nên không tính: cất rương, cần trồng thì lấy ra.
    public static boolean isPureSeed(ItemStack stack) {
        Block crop = CompanionTillGoal.cropBlockFor(stack);
        return crop != null && CompanionTillGoal.isSeedBlock(crop) && !stack.has(DataComponents.FOOD);
    }

    // Trồng được (kể cả Cà rốt, Khoai tây) và đúng mùa hiện tại.
    public static boolean isSeasonalSeed(ServerLevel level, ItemStack stack, BlockPos at) {
        return isSeed(level, stack, at, false);
    }

    // Trồng được; anySeason = lệnh "gieo tất cả hạt giống" (cả hạt trái mùa).
    public static boolean isSeed(ServerLevel level, ItemStack stack, BlockPos at, boolean anySeason) {
        Block crop = CompanionTillGoal.cropBlockFor(stack);
        return crop != null && CompanionTillGoal.isSeedBlock(crop)
                && (anySeason || CropSeasonRegistry.canPlant(level, crop, at));
    }

    public static boolean isGourdSeed(ItemStack stack) {
        return stack.is(Items.PUMPKIN_SEEDS) || stack.is(Items.MELON_SEEDS);
    }

    public static boolean bagHasSeasonalSeed(SoulfellowEntity companion, ServerLevel level) {
        return countInBag(companion, level, false, false) > 0;
    }

    // Số hạt cây thường (gourd = false) hoặc hạt bí / dưa (gourd = true) trong túi.
    public static int countInBag(SoulfellowEntity companion, ServerLevel level, boolean anySeason, boolean gourd) {
        int n = 0;
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (isGourdSeed(stack) == gourd && isSeed(level, stack, companion.blockPosition(), anySeason)) {
                n += stack.getCount();
            }
        }
        return n;
    }

    // Lấy hạt bí / dưa vừa đủ số ô còn trống trên hàng thân mỗi bên (hàng đã có thân thì không lấy).
    public static int fetchGourdSeeds(SoulfellowEntity companion, ServerLevel level, boolean anySeason,
                                      int pumpkinNeed, int melonNeed) {
        if (!companion.isAtHome()) {
            return 0;
        }
        int taken = 0;
        for (Item seed : new Item[]{Items.PUMPKIN_SEEDS, Items.MELON_SEEDS}) {
            ItemStack probe = new ItemStack(seed);
            if (!isSeed(level, probe, companion.blockPosition(), anySeason)) {
                continue;
            }
            int need = seed == Items.PUMPKIN_SEEDS ? pumpkinNeed : melonNeed;
            int missing = Math.min(need, GOURD_ROW) - countItem(companion.getBag(), seed);
            if (missing > 0) {
                taken += take(companion, level, seed, missing);
            }
        }
        return report(companion, taken);
    }

    // Lấy hạt cây thường cho đủ `need` ô, chia đều mọi loại hạt có trong rương để trồng xen canh.
    public static int fetchRegularSeeds(SoulfellowEntity companion, ServerLevel level, int need, boolean anySeason) {
        if (!companion.isAtHome() || need <= 0) {
            return 0;
        }
        need = Math.min(need, FETCH_MAX);
        // Các loại hạt có trong rương nhà và số lượng.
        Map<Item, Integer> available = new LinkedHashMap<>();
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (!stack.isEmpty() && !isGourdSeed(stack) && isSeed(level, stack, companion.blockPosition(), anySeason)) {
                        available.merge(stack.getItem(), stack.getCount(), Integer::sum);
                    }
                }
            }
        }
        if (available.isEmpty()) {
            return 0;
        }
        // Thứ tự cố định theo tên để lần nào cũng chia giống nhau.
        java.util.List<Item> kinds = new java.util.ArrayList<>(available.keySet());
        kinds.sort(java.util.Comparator.comparing(item -> BuiltInRegistries.ITEM.getKey(item).toString()));
        int share = (need + kinds.size() - 1) / kinds.size();
        int taken = 0;
        // Vòng 1: mỗi loại tối đa một phần chia đều. Vòng 2: loại nào còn thì bù cho đủ.
        for (int round = 0; round < 2 && taken < need; round++) {
            for (Item kind : kinds) {
                if (taken >= need) {
                    break;
                }
                int want = round == 0 ? Math.min(share, need - taken) : need - taken;
                int got = take(companion, level, kind, want);
                taken += got;
                if (got < want && bagFull(companion)) {
                    return report(companion, taken); // túi đầy
                }
            }
        }
        return report(companion, taken);
    }

    private static boolean bagFull(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isEmpty()) {
                return false;
            }
        }
        return true;
    }

    // Lấy tối đa `max` món `item` từ rương nhà vào túi; chỉ phần túi chứa được, phần thừa trả lại đúng ô rương.
    private static int take(SoulfellowEntity companion, ServerLevel level, Item item, int max) {
        int taken = 0;
        SimpleContainer bag = companion.getBag();
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (taken >= max) {
                break;
            }
            if (!(level.getBlockEntity(pos) instanceof Container container)) {
                continue;
            }
            boolean changed = false;
            for (int i = 0; i < container.getContainerSize() && taken < max; i++) {
                ItemStack stack = container.getItem(i);
                if (stack.isEmpty() || !stack.is(item)) {
                    continue;
                }
                ItemStack moving = stack.split(Math.min(stack.getCount(), max - taken));
                int wanted = moving.getCount();
                ItemStack rest = bag.addItem(moving);
                if (!rest.isEmpty()) {
                    stack.grow(rest.getCount());
                }
                int moved = wanted - rest.getCount();
                taken += moved;
                changed |= moved > 0 || !rest.isEmpty();
                if (!rest.isEmpty()) {
                    container.setChanged();
                    bag.setChanged();
                    return taken; // túi đầy
                }
            }
            if (changed) {
                container.setChanged();
            }
        }
        bag.setChanged();
        return taken;
    }

    private static int countItem(SimpleContainer bag, Item item) {
        int n = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(item)) {
                n += bag.getItem(i).getCount();
            }
        }
        return n;
    }

    private static int report(SoulfellowEntity companion, int taken) {
        if (taken > 0) {
            companion.tellOwner(Component.translatable("soulfellow.job.farmer.fetched_seeds", taken));
            com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                    "[FarmDebug] Fetched seeds from home chests: companion={}, count={}",
                    companion.getUUID(), taken);
        }
        return taken;
    }
}
