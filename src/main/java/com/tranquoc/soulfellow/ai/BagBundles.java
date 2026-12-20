package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModComponents;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.BundleContents;

// Beta 2: Túi (Bundle) cho gọn túi đồ.
// Đi xa mà túi đồ sắp đầy (còn ≤ 2 ô) thì gom các chồng nhỏ (≤ 16 cái) của đồ mang về cất nhà vào Túi:
// nhiều loại lặt vặt chỉ chiếm một ô. Không gom đồ đang dùng (công cụ, đồ ăn, nguyên liệu làm việc), không gom
// khối lót chân. Chưa có Túi còn chỗ thì làm (1 Sợi chỉ + 1 Da), tối đa 4 Túi.
// Về tới nhà thì mỗi giây dỡ một món ra túi đồ (khi còn ≥ 3 ô) để việc cất rương xếp vào đúng rương.
public final class BagBundles {
    private static final int PACK_WHEN_FREE = 2;
    private static final int UNPACK_WHEN_FREE = 3;
    private static final int SMALL_STACK = 16;
    private static final int PACKS_PER_SECOND = 4;

    private BagBundles() {
    }

    public static void tickSecond(SoulfellowEntity companion, ServerLevel level) {
        if (companion.isDowned() || companion.getTarget() != null) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        if (companion.isAtHome()) {
            if (BagKeeper.freeSlots(bag) >= UNPACK_WHEN_FREE) {
                unpackOne(companion);
            }
            return;
        }
        if (BagKeeper.freeSlots(bag) <= PACK_WHEN_FREE) {
            pack(companion, level);
        }
    }

    private static boolean packable(SoulfellowEntity companion, ItemStack stack) {
        return !stack.isEmpty() && stack.getMaxStackSize() > 1 && stack.getCount() <= SMALL_STACK
                && !stack.has(DataComponents.BUNDLE_CONTENTS) && stack.get(ModComponents.BOND_TIER) == null
                && !CompanionPickup.isFillerBlock(stack) && CompanionStoreGoal.storable(companion, stack);
    }

    private static void pack(SoulfellowEntity companion, ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        List<ItemStack> small = new ArrayList<>();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (packable(companion, bag.getItem(i))) {
                small.add(bag.getItem(i));
            }
        }
        if (small.size() < 2) {
            return; // một chồng thì bỏ vào Túi cũng chẳng gọn hơn
        }
        small.sort(Comparator.comparingInt(ItemStack::getCount));
        int packed = 0;
        for (ItemStack stack : small) {
            if (packed >= PACKS_PER_SECOND) {
                break;
            }
            if (insert(companion, stack) || (!CompanionProgression.craftBundle(companion, level).isEmpty() && insert(companion, stack))) {
                packed++;
            }
        }
        if (packed > 0) {
            bag.setChanged();
        }
    }

    // Bỏ cả chồng (hoặc phần vừa) vào Túi đầu tiên còn chỗ; true nếu bỏ được ít nhất một cái.
    private static boolean insert(SoulfellowEntity companion, ItemStack stack) {
        SimpleContainer bag = companion.getBag();
        boolean any = false;
        for (int i = 0; i < bag.getContainerSize() && !stack.isEmpty(); i++) {
            ItemStack bundle = bag.getItem(i);
            BundleContents contents = bundle.get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null || bundle == stack) {
                continue;
            }
            BundleContents.Mutable mutable = new BundleContents.Mutable(contents);
            if (mutable.tryInsert(stack) > 0) {
                bundle.set(DataComponents.BUNDLE_CONTENTS, mutable.toImmutable());
                any = true;
            }
        }
        return any;
    }

    private static void unpackOne(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack bundle = bag.getItem(i);
            BundleContents contents = bundle.get(DataComponents.BUNDLE_CONTENTS);
            if (contents == null || contents.isEmpty()) {
                continue;
            }
            BundleContents.Mutable mutable = new BundleContents.Mutable(contents);
            ItemStack out = mutable.removeOne();
            if (out == null || out.isEmpty()) {
                continue;
            }
            bundle.set(DataComponents.BUNDLE_CONTENTS, mutable.toImmutable());
            CompanionCrafting.give(companion, out);
            bag.setChanged();
            return;
        }
    }
}
