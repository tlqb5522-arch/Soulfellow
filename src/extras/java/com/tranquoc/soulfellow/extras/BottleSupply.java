package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ExtrasItems;
import com.tranquoc.soulfellow.survival.CompanionSurvival;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;

// Chai đựng nước của bạn đồng hành (khát nước): đầu game tự đào Cát (CompanionGatherSandGoal), nung thành Thủy tinh
// (lò làm việc, CompanionAddon.isFurnaceInput), làm Chai thủy tinh (3 Thủy tinh → 3 Chai), đi ngang nước thì múc đầy
// (Chai nước bẩn), rồi đun vài chai thành Chai nước sạch. Giữ tầm TARGET chai (rỗng + nước bẩn + nước sạch).
public final class BottleSupply {
    public static final int TARGET = 10;
    public static final int CLEAN_KEEP = 3;       // chỉ đun sẵn chừng này Chai nước sạch (chai nước không xếp chồng)

    private BottleSupply() {
    }

    public static boolean isWater(ItemStack stack) {
        if (!stack.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        return contents != null && contents.is(Potions.WATER);
    }

    public static boolean isSand(ItemStack stack) {
        return stack.is(Items.SAND) || stack.is(Items.RED_SAND);
    }

    public static int bottles(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        return CompanionCrafting.count(bag, s -> s.is(Items.GLASS_BOTTLE) || s.is(ExtrasItems.DIRTY_WATER) || isWater(s));
    }

    public static int cleanWater(SoulfellowEntity companion) {
        return CompanionCrafting.count(companion.getBag(), BottleSupply::isWater);
    }

    public static ItemStack canteen(SoulfellowEntity companion) {
        ItemStack best = null; // có mấy cái thì dùng cái đựng được nhiều nhất
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            ItemStack stack = companion.getBag().getItem(i);
            if (stack.getItem() instanceof com.tranquoc.soulfellow.survival.CanteenItem
                    && (best == null || com.tranquoc.soulfellow.survival.CanteenItem.capacity(stack) > com.tranquoc.soulfellow.survival.CanteenItem.capacity(best))) {
                best = stack;
            }
        }
        return best;
    }

    // Còn thiếu bao nhiêu chai, tính cả Thủy tinh và Cát đã có (mỗi thứ một chai). Có Bi đông thì không cần chai.
    public static int missing(SoulfellowEntity companion) {
        if (!com.tranquoc.soulfellow.survival.Thirst.enabled() || canteen(companion) != null) {
            return 0;
        }
        SimpleContainer bag = companion.getBag();
        return Math.max(0, TARGET - bottles(companion) - CompanionCrafting.count(bag, s -> s.is(Items.GLASS))
                - CompanionCrafting.count(bag, BottleSupply::isSand));
    }

    // Còn cần nung Cát không (Thủy tinh + chai chưa đủ).
    public static boolean needsGlass(SoulfellowEntity companion) {
        return com.tranquoc.soulfellow.survival.Thirst.enabled() && canteen(companion) == null
                && bottles(companion) + CompanionCrafting.count(companion.getBag(), s -> s.is(Items.GLASS)) < TARGET;
    }

    // Mỗi giây: Thủy tinh → Chai; đứng sát nước thì múc đầy chai rỗng.
    public static void tick(SoulfellowEntity companion, ServerLevel level) {
        if (!com.tranquoc.soulfellow.survival.Thirst.enabled() || companion.isDowned() || companion.getOwnerPlayer() == null) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        // Bi đông: có 3 Thỏi đồng + 1 Da thì tự làm (một ô túi thay cả chồng chai); gặp nước thì múc đầy.
        ItemStack canteen = canteen(companion);
        if (canteen == null && CompanionCrafting.count(bag, s -> s.is(Items.COPPER_INGOT)) >= 3
                && CompanionCrafting.count(bag, s -> s.is(Items.LEATHER)) >= 1) {
            CompanionCrafting.take(bag, s -> s.is(Items.COPPER_INGOT), 3);
            CompanionCrafting.take(bag, s -> s.is(Items.LEATHER), 1);
            ItemStack made = new ItemStack(ExtrasItems.CANTEEN);
            made.setDamageValue(com.tranquoc.soulfellow.survival.CanteenItem.SIPS);
            CompanionCrafting.give(companion, made);
            companion.tellOwner(Component.translatable("soulfellow.canteen.crafted"));
            canteen = canteen(companion);
        }
        if (canteen != null && com.tranquoc.soulfellow.survival.CanteenItem.sips(canteen) < com.tranquoc.soulfellow.survival.CanteenItem.capacity(canteen)
                && !com.tranquoc.soulfellow.survival.CanteenItem.keepsClean(canteen) // còn nước sạch thì uống hết đã
                && (companion.getTarget() == null || !companion.getTarget().isAlive())) {
            BlockPos water = CompanionSurvival.findWater(level, companion.blockPosition(), 2);
            if (water != null) {
                com.tranquoc.soulfellow.survival.CanteenItem.fill(canteen, com.tranquoc.soulfellow.survival.Thirst.dirtyWaterEnabled());
                companion.getLookControl().setLookAt(water.getX() + 0.5, water.getY() + 0.5, water.getZ() + 0.5);
                level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), com.tranquoc.soulfellow.registry.ModSounds.CANTEEN_FILL,
                        SoundSource.NEUTRAL, 1.0F, 1.0F);
            }
            return;
        }
        if (canteen != null) {
            return;
        }
        int made = 0;
        while (bottles(companion) < TARGET && CompanionCrafting.count(bag, s -> s.is(Items.GLASS)) >= 3) {
            CompanionCrafting.take(bag, s -> s.is(Items.GLASS), 3);
            CompanionCrafting.give(companion, new ItemStack(Items.GLASS_BOTTLE, 3));
            made += 3;
        }
        if (made > 0) {
            companion.tellOwner(Component.translatable("soulfellow.bottles.crafted", bottles(companion)));
        }
        int empty = CompanionCrafting.count(bag, s -> s.is(Items.GLASS_BOTTLE));
        if (empty > 0 && (companion.getTarget() == null || !companion.getTarget().isAlive())) {
            BlockPos water = CompanionSurvival.findWater(level, companion.blockPosition(), 2);
            if (water != null) {
                CompanionCrafting.take(bag, s -> s.is(Items.GLASS_BOTTLE), empty);
                CompanionCrafting.give(companion, new ItemStack(ExtrasItems.DIRTY_WATER, empty));
                companion.getLookControl().setLookAt(water.getX() + 0.5, water.getY() + 0.5, water.getZ() + 0.5);
                level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.BOTTLE_FILL,
                        SoundSource.NEUTRAL, 1.0F, 1.0F);
            }
        }
    }
}
