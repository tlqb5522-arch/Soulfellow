package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.block.PotionCauldronBlock;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModBlocks;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Thợ thuộc da (nghề nhận ở Vạc):
//   - Tẩm Mũi tên: Thuốc có hại (Độc, Yếu ớt, Chậm chạp, Sát thương...) và Mũi tên thừa trong rương nhà → đổ thuốc vào Vạc,
//     nhúng Mũi tên, cất vào rương. Luôn chừa lại 32 Mũi tên thường. Thuốc có lợi của chủ thì không đụng tới.
//   - 4 Da thỏ → 1 Da; có Da thì làm giáp da cho bạn đồng hành nào còn để trống ô giáp.
// Chỉ dùng Vạc rỗng / Vạc thuốc; Vạc nước và vạc mứt của nhà để yên.
public final class TannerWork {
    private static final int SEARCH = 6;
    private static final int ARROW_KEEP = 32;
    private static final int MIN_DIP = 16;

    private TannerWork() {}

    private record LeatherJob(SoulfellowEntity wearer, EquipmentSlot slot, Item item, String pattern, int height, int leather) {}

    public static @Nullable BlockPos findWork(SoulfellowEntity tanner, ServerLevel level, BlockPos site) {
        if (armorWanted(tanner, level) != null) {
            return site;
        }
        return dipSpot(tanner, level, site);
    }

    // Vạc để nhúng tên quanh khối nghề; null nếu không đủ Mũi tên hoặc thuốc.
    private static @Nullable BlockPos dipSpot(SoulfellowEntity tanner, ServerLevel level, BlockPos site) {
        if (total(tanner, level, s -> s.is(Items.ARROW)) < ARROW_KEEP + MIN_DIP) {
            return null;
        }
        boolean potion = total(tanner, level, TannerWork::isArrowPotion) > 0;
        for (BlockPos pos : BlockPos.betweenClosed(site.offset(-SEARCH, -2, -SEARCH), site.offset(SEARCH, 2, SEARCH))) {
            BlockState state = level.getBlockState(pos);
            if (state.is(ModBlocks.POTION_CAULDRON) ? harmful(PotionCauldronBlock.contents(level, pos)) : potion && state.is(Blocks.CAULDRON)) {
                return pos.immutable();
            }
        }
        return null;
    }

    public static void service(SoulfellowEntity tanner, ServerLevel level, BlockPos site) {
        LeatherJob job = armorWanted(tanner, level);
        if (job != null && makeArmor(tanner, level, job)) {
            return;
        }
        // Không may được (chưa có Bàn chế tạo) thì vẫn đi tẩm tên.
        BlockPos pos = dipSpot(tanner, level, site);
        if (pos == null) {
            return;
        }
        int arrows = Math.min(64, total(tanner, level, s -> s.is(Items.ARROW)) - ARROW_KEEP);
        if (arrows < MIN_DIP) {
            return;
        }
        PotionContents potion = PotionCauldronBlock.contents(level, pos);
        // Đổ thêm cho đủ số Mũi tên, chỉ thuốc cùng loại.
        while (PotionCauldronBlock.levelOf(level.getBlockState(pos)) < PotionCauldronBlock.levelsFor(arrows)) {
            PotionContents want = potion;
            Predicate<ItemStack> match = s -> isArrowPotion(s) && (!want.hasEffects() || want.equals(s.get(DataComponents.POTION_CONTENTS)));
            BeekeeperWork.fetch(tanner, level, match, 1);
            ItemStack bottle = CompanionCrafting.findStack(tanner.getBag(), match);
            if (bottle == null) {
                break;
            }
            PotionContents pour = bottle.get(DataComponents.POTION_CONTENTS);
            if (!PotionCauldronBlock.pour(level, pos, pour)) {
                break;
            }
            potion = pour;
            bottle.shrink(1);
            CompanionCrafting.give(tanner, new ItemStack(Items.GLASS_BOTTLE));
        }
        int count = Math.min(arrows, PotionCauldronBlock.arrowsFor(PotionCauldronBlock.levelOf(level.getBlockState(pos))));
        BeekeeperWork.fetch(tanner, level, s -> s.is(Items.ARROW), count);
        count = Math.min(count, BeekeeperWork.count(tanner, s -> s.is(Items.ARROW)));
        if (count <= 0) {
            return;
        }
        ItemStack tipped = PotionCauldronBlock.dip(level, pos, count);
        if (tipped.isEmpty() || !CompanionCrafting.take(tanner.getBag(), s -> s.is(Items.ARROW), tipped.getCount())) {
            return;
        }
        Component name = tipped.getHoverName();
        int made = tipped.getCount();
        ItemStack left = store(tanner, level, tipped);
        if (!left.isEmpty()) {
            CompanionCrafting.give(tanner, left);
        }
        tanner.tellOwner(Component.translatable("soulfellow.job.tanner.dipped", made, name));
    }

    public static boolean isArrowPotion(ItemStack stack) {
        return PotionCauldronBlock.canPour(stack) && harmful(stack.get(DataComponents.POTION_CONTENTS));
    }

    private static boolean harmful(PotionContents potion) {
        boolean any = false;
        for (MobEffectInstance effect : potion.getAllEffects()) {
            if (effect.getEffect().value().getCategory() != MobEffectCategory.HARMFUL) {
                return false;
            }
            any = true;
        }
        return any;
    }

    // ---------- Giáp da ----------

    private static @Nullable LeatherJob armorWanted(SoulfellowEntity tanner, ServerLevel level) {
        int leather = total(tanner, level, s -> s.is(Items.LEATHER)) + total(tanner, level, s -> s.is(Items.RABBIT_HIDE)) / 4;
        if (leather < 4) {
            return null;
        }
        for (SoulfellowEntity mate : level.getEntitiesOfClass(SoulfellowEntity.class, tanner.getBoundingBox().inflate(24.0),
                m -> m.isAlive() && m.getOwnerUuid() != null && m.getOwnerUuid().equals(tanner.getOwnerUuid()))) {
            LeatherJob[] jobs = {
                    new LeatherJob(mate, EquipmentSlot.CHEST, Items.LEATHER_CHESTPLATE, "L LLLLLLL", 3, 8),
                    new LeatherJob(mate, EquipmentSlot.LEGS, Items.LEATHER_LEGGINGS, "LLLL LL L", 3, 7),
                    new LeatherJob(mate, EquipmentSlot.HEAD, Items.LEATHER_HELMET, "LLLL L", 2, 5),
                    new LeatherJob(mate, EquipmentSlot.FEET, Items.LEATHER_BOOTS, "L LL L", 2, 4)};
            for (LeatherJob job : jobs) {
                if (leather >= job.leather() && mate.getItemBySlot(job.slot()).isEmpty()
                        && CompanionCrafting.findStack(mate.getBag(), s -> s.is(job.item())) == null) {
                    return job;
                }
            }
        }
        return null;
    }

    private static boolean makeArmor(SoulfellowEntity tanner, ServerLevel level, LeatherJob job) {
        BeekeeperWork.fetch(tanner, level, s -> s.is(Items.LEATHER), job.leather());
        int missing = job.leather() - BeekeeperWork.count(tanner, s -> s.is(Items.LEATHER));
        if (missing > 0) {
            BeekeeperWork.fetch(tanner, level, s -> s.is(Items.RABBIT_HIDE), missing * 4);
            for (; missing > 0; missing--) {
                ItemStack hide = new ItemStack(Items.RABBIT_HIDE);
                ItemStack leather = CompanionCrafting.result(level, 2, 2, List.of(hide, hide.copy(), hide.copy(), hide.copy()));
                if (!leather.is(Items.LEATHER) || !CompanionCrafting.take(tanner.getBag(), s -> s.is(Items.RABBIT_HIDE), 4)) {
                    return false;
                }
                CompanionCrafting.give(tanner, leather);
            }
        }
        if (!CompanionCrafting.ensureTable(tanner, level)) {
            return false;
        }
        List<ItemStack> grid = new ArrayList<>();
        for (char c : job.pattern().toCharArray()) {
            grid.add(c == 'L' ? new ItemStack(Items.LEATHER) : ItemStack.EMPTY);
        }
        ItemStack result = CompanionCrafting.result(level, 3, job.height(), grid);
        if (!result.is(job.item()) || !CompanionCrafting.take(tanner.getBag(), s -> s.is(Items.LEATHER), job.leather())) {
            return false;
        }
        SoulfellowEntity mate = job.wearer();
        CompanionCrafting.give(mate, result);
        mate.autoEquip(false);
        if (mate != tanner) {
            tanner.tellOwner(Component.translatable("soulfellow.job.tanner.armor_given", mate.getName()));
        }
        return true;
    }

    // ---------- Rương nhà ----------

    static int total(SoulfellowEntity companion, ServerLevel level, Predicate<ItemStack> match) {
        int n = BeekeeperWork.count(companion, match);
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (match.test(c.getItem(i))) {
                        n += c.getItem(i).getCount();
                    }
                }
            }
        }
        return n;
    }

    // Cất vào rương nhà: rương có nhãn đúng nhóm trước, rồi rương không nhãn. Trả lại phần không còn chỗ.
    static ItemStack store(SoulfellowEntity companion, ServerLevel level, ItemStack stack) {
        CompanionStoreGoal.Category category = CompanionStoreGoal.category(stack);
        for (int pass = 0; pass < 2 && !stack.isEmpty(); pass++) {
            for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
                boolean fits = pass == 0 ? CompanionStoreGoal.chestLabel(level, pos) == category : !CompanionStoreGoal.chestHasAnyLabel(level, pos);
                if (fits && level.getBlockEntity(pos) instanceof Container c) {
                    stack = CompanionStoreGoal.insertInto(c, stack);
                    if (stack.isEmpty()) {
                        break;
                    }
                }
            }
        }
        return stack;
    }
}
