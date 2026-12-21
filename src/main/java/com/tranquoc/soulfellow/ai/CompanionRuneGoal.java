package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.RuneWork;
import com.tranquoc.soulfellow.compat.SpellCompat;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 2 (RPG Series, mod Runes): com lo Rune cho mình và cho chủ.
//  - GIVE: chủ (trong 12 khối) còn dưới 16 Rune loại chủ đang dùng mà com có: tới gần đưa (tới 32).
//  - ALTAR: ở nhà chưa có Bàn chế rune mà đủ 2 Thỏi vàng + 5 Đá (túi hoặc rương nhà): làm Bàn rồi đặt gần nhà.
//  - CRAFT: ở nhà, còn thiếu Rune: lấy Đá cuội và nguyên liệu trong rương, tới Bàn chế rune chế (gấp 4 lần chế tay);
//    chưa có Bàn mà chính com hết Rune thì chế tay. Rune Hồi máu: đổi Thỏi vàng ra Hạt vàng trước (rẻ hơn nhiều).
//  - GATHER: đi theo chủ, rảnh, còn thiếu Rune: đập Cụm thạch anh tím (Rune Bí ẩn), xúc Tuyết (Rune Băng, cần Xẻng)
//    trong 8 khối. Than củi cho Rune Lửa thì lò nung lo (CompanionProgression, RuneWork.wantsCharcoal).
public class CompanionRuneGoal extends Goal {
    private static final int CHECK_INTERVAL = 100;
    private static final int GIVE_UP = 600;
    private static final int RADIUS = 8;

    private enum Phase { GIVE, ALTAR, FETCH, CRAFT, GATHER }

    private final SoulfellowEntity companion;
    private int checkTimer;
    private @Nullable Phase phase;
    private @Nullable BlockPos spot;
    private RuneWork.@Nullable Rune rune;
    private int ticks;
    private float progress;
    private long altarAskedAt = -100000L;

    public CompanionRuneGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean idle() {
        return companion.getTarget() == null && !companion.isDowned() && companion.getBuildId() == null
                && !companion.isQuarantined() && companion.getCommand() == Command.FOLLOW;
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!RuneWork.available() || !(companion.level() instanceof ServerLevel level) || !idle()) {
            return false;
        }
        phase = choose(level);
        return phase != null;
    }

    private @Nullable Phase choose(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        Player owner = companion.getOwnerPlayer();
        // 1. Chủ sắp hết Rune.
        if (owner != null && owner.level() == level && companion.distanceToSqr(owner) < 12 * 12) {
            for (RuneWork.Rune r : RuneWork.runes()) {
                if (SpellCompat.ownerRunes(owner).contains(r.rune()) && RuneWork.count(bag, s -> s.is(r.rune())) > 0
                        && SpellCompat.ownerCount(owner, r.rune()) < RuneWork.OWNER_LOW) {
                    rune = r;
                    return Phase.GIVE;
                }
            }
        }
        // 2. Ở nhà: chế Rune (làm Bàn chế rune nếu chưa có).
        if (companion.isAtHome()) {
            RuneWork.Rune shortRune = null;
            for (RuneWork.Rune r : RuneWork.runes()) {
                if (RuneWork.short_(companion, r, homeCount(level, s -> s.is(r.rune())))
                        && (hasMaterials(r) || homeCount(level, s -> s.is(RuneWork.BASE)) > 0
                            && homeCount(level, s -> RuneWork.isReagentFor(r, s) || healingGold(r, s)) > 0)) {
                    shortRune = r;
                    break;
                }
            }
            if (shortRune != null) {
                rune = shortRune;
                Block altar = RuneWork.altar();
                BlockPos at = altar == null ? null : HomeStations.nearest(companion, level, altar, p -> true);
                if (at == null && canMakeAltar(level)) {
                    return Phase.ALTAR;
                }
                if (at == null && level.getGameTime() - altarAskedAt > 12000L) {
                    altarAskedAt = level.getGameTime();
                    companion.tellOwner(Component.translatable("soulfellow.rune.need_altar"));
                }
                if (!hasMaterials(shortRune)) {
                    return Phase.FETCH;
                }
                if (at != null) {
                    spot = at;
                    return Phase.CRAFT;
                }
            }
        }
        // 3. Chính com hết Rune giữa đường: chế tay.
        for (RuneWork.Rune r : RuneWork.runes()) {
            if (RuneWork.mine(companion).contains(r.rune()) && RuneWork.count(bag, s -> s.is(r.rune())) < 4 && hasMaterials(r)) {
                handCraft(r, 8);
            }
        }
        // 4. Đi kiếm nguyên liệu quanh đây.
        if (owner != null && companion.distanceToSqr(owner) < 16 * 16) {
            spot = findReagentBlock(level);
            if (spot != null) {
                return Phase.GATHER;
            }
        }
        return null;
    }

    private boolean healingGold(RuneWork.Rune r, ItemStack s) {
        return r.school().equals("healing") && s.is(Items.GOLD_INGOT);
    }

    private boolean hasMaterials(RuneWork.Rune r) {
        SimpleContainer bag = companion.getBag();
        if (RuneWork.count(bag, s -> s.is(RuneWork.BASE)) <= 0) {
            return false;
        }
        if (r.school().equals("healing") && RuneWork.count(bag, s -> s.is(r.small())) == 0) {
            RuneWork.nuggetsFromGold(companion);
        }
        return RuneWork.count(bag, s -> s.is(r.small()) && !lowFuel(s)) > 0
                || RuneWork.count(bag, s -> s.is(r.medium()) && !s.is(Items.GOLD_INGOT)) > 0;
    }

    // Than / Than củi là nhiên liệu của com: chỉ đem làm Rune phần trên 8 cục.
    private boolean lowFuel(ItemStack s) {
        return s.is(ItemTags.COALS) && RuneWork.count(companion.getBag(), x -> x.is(ItemTags.COALS)) <= 8;
    }

    private int handCraft(RuneWork.Rune r, int limit) {
        int made = 0;
        while (made < limit && hasMaterials(r) && !onlyFuel(r)) {
            int n = RuneWork.craftOnce(companion, r, false);
            if (n <= 0) {
                break;
            }
            made += n;
        }
        return made;
    }

    private boolean onlyFuel(RuneWork.Rune r) {
        SimpleContainer bag = companion.getBag();
        return RuneWork.count(bag, s -> s.is(r.small()) && !s.is(ItemTags.COALS)) == 0
                && RuneWork.count(bag, s -> s.is(r.medium())) == 0 && lowFuel(new ItemStack(Items.COAL));
    }

    private int homeCount(ServerLevel level, Predicate<ItemStack> p) {
        int n = 0;
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (p.test(c.getItem(i))) {
                        n += c.getItem(i).getCount();
                    }
                }
            }
        }
        return n;
    }

    private boolean canMakeAltar(ServerLevel level) {
        if (RuneWork.altarItem() == null) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        int gold = RuneWork.count(bag, s -> s.is(Items.GOLD_INGOT)) + homeCount(level, s -> s.is(Items.GOLD_INGOT));
        int stone = RuneWork.count(bag, s -> s.is(RuneWork.FANCY_STONE)) + homeCount(level, s -> s.is(RuneWork.FANCY_STONE));
        return RuneWork.count(bag, s -> s.is(RuneWork.altarItem())) > 0 || gold >= 2 && stone >= 5;
    }

    @Override
    public boolean canContinueToUse() {
        return phase != null && ticks < GIVE_UP && idle();
    }

    @Override
    public void start() {
        ticks = 0;
        progress = 0.0F;
    }

    @Override
    public void stop() {
        if (spot != null && companion.level() instanceof ServerLevel level) {
            BlockBreaking.clearCrack(companion, level, spot);
        }
        if (phase == Phase.GATHER) {
            BlockBreaking.equipBestWeapon(companion);
        }
        phase = null;
        spot = null;
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        if (!(companion.level() instanceof ServerLevel level) || phase == null) {
            return;
        }
        switch (phase) {
            case GIVE -> tickGive(level);
            case ALTAR -> tickAltar(level);
            case FETCH -> tickFetch(level);
            case CRAFT -> tickCraft(level);
            case GATHER -> tickGather(level);
        }
    }

    // ---------- Đi tới ----------

    private boolean reach(BlockPos pos, double range) {
        if (companion.distanceToSqr(Vec3.atCenterOf(pos)) <= range * range) {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
            return true;
        }
        if (ticks % 20 == 1 || companion.getNavigation().isDone()) {
            Path path = companion.getNavigation().createPath(pos, 1);
            if (path == null || !path.canReach() && ticks > 40) {
                phase = null; // không tới được
                return false;
            }
            companion.getNavigation().moveTo(path, 1.0);
        }
        return false;
    }

    // ---------- Đưa Rune cho chủ ----------

    private void tickGive(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || rune == null) {
            phase = null;
            return;
        }
        if (companion.distanceToSqr(owner) > 2.5 * 2.5) {
            if (ticks % 10 == 1) {
                companion.getNavigation().moveTo(owner, 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(owner);
        SimpleContainer bag = companion.getBag();
        int have = RuneWork.count(bag, s -> s.is(rune.rune()));
        int keep = RuneWork.mine(companion).contains(rune.rune()) ? 8 : 0;
        int give = Math.min(RuneWork.OWNER_GIVE, Math.max(0, have - keep));
        if (give <= 0) {
            give = Math.min(have, RuneWork.OWNER_GIVE / 2); // chủ cần hơn: chia một nửa phần mình
        }
        int left = give;
        for (int i = 0; i < bag.getContainerSize() && left > 0; i++) {
            ItemStack s = bag.getItem(i);
            if (s.is(rune.rune())) {
                int t = Math.min(left, s.getCount());
                s.shrink(t);
                left -= t;
            }
        }
        bag.setChanged();
        give -= left;
        if (give <= 0) {
            phase = null;
            return;
        }
        ItemStack out = new ItemStack(rune.rune(), give);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        if (!owner.getInventory().add(out) && !out.isEmpty()) {
            level.addFreshEntity(new ItemEntity(level, owner.getX(), owner.getY(), owner.getZ(), out));
        }
        companion.tellOwner(Component.translatable("soulfellow.rune.give", give, new ItemStack(rune.rune()).getHoverName()));
        phase = null;
    }

    // ---------- Bàn chế rune ----------

    private void tickAltar(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        var altarItem = RuneWork.altarItem();
        if (altarItem == null) {
            phase = null;
            return;
        }
        if (RuneWork.count(bag, s -> s.is(altarItem)) == 0) {
            // Gom đồ: lấy Vàng, Đá trong rương nhà nếu túi chưa đủ.
            if (RuneWork.count(bag, s -> s.is(Items.GOLD_INGOT)) < 2 || RuneWork.count(bag, s -> s.is(RuneWork.FANCY_STONE)) < 5) {
                BlockPos chest = chestWith(level, s -> s.is(Items.GOLD_INGOT) || s.is(RuneWork.FANCY_STONE));
                if (chest == null) {
                    phase = null;
                    return;
                }
                if (reach(chest, 2.5)) {
                    take(level, chest, s -> s.is(Items.GOLD_INGOT), 2 - RuneWork.count(bag, s -> s.is(Items.GOLD_INGOT)));
                    take(level, chest, s -> s.is(RuneWork.FANCY_STONE), 5 - RuneWork.count(bag, s -> s.is(RuneWork.FANCY_STONE)));
                }
                return;
            }
            // "G#G", " # ", "###": 2 Thỏi vàng + 5 Đá.
            if (!com.tranquoc.soulfellow.entity.CompanionCrafting.take(bag, s -> s.is(Items.GOLD_INGOT), 2)
                    || !com.tranquoc.soulfellow.entity.CompanionCrafting.take(bag, s -> s.is(RuneWork.FANCY_STONE), 5)) {
                phase = null;
                return;
            }
            com.tranquoc.soulfellow.entity.CompanionCrafting.give(companion, new ItemStack(altarItem));
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        if (spot == null) {
            spot = altarSpot(level);
            if (spot == null) {
                phase = null;
                return;
            }
        }
        if (!reach(spot, 3.0)) {
            return;
        }
        Block altar = RuneWork.altar();
        if (altar == null || !com.tranquoc.soulfellow.entity.CompanionCrafting.take(bag, s -> s.is(altarItem), 1)) {
            phase = null;
            return;
        }
        BlockBreaking.place(companion, level, spot, altar.defaultBlockState());
        HomeStations.remember(companion, altar, spot);
        companion.tellOwner(Component.translatable("soulfellow.rune.altar_placed"));
        spot = null;
        phase = null;
        checkTimer = 20; // chế Rune ngay
    }

    // Chỗ đặt Bàn: cạnh Bàn chế tạo / Rương ở nhà, ô trống có nền cứng.
    private @Nullable BlockPos altarSpot(ServerLevel level) {
        BlockPos near = HomeStations.nearest(companion, level, Blocks.CRAFTING_TABLE, p -> true);
        if (near == null) {
            List<BlockPos> chests = CompanionStoreGoal.homeContainers(companion, level);
            near = chests.isEmpty() ? (companion.getHome() == null ? null : companion.getHome().pos()) : chests.get(0);
        }
        if (near == null) {
            return null;
        }
        for (int r = 1; r <= 3; r++) {
            for (Direction d : Direction.Plane.HORIZONTAL) {
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos p = near.relative(d, r).above(dy);
                    if (level.getBlockState(p).isAir() && level.getBlockState(p.above()).isAir()
                            && level.getBlockState(p.below()).isFaceSturdy(level, p.below(), Direction.UP)
                            && !p.equals(companion.blockPosition())) {
                        return p;
                    }
                }
            }
        }
        return null;
    }

    // ---------- Lấy đồ trong rương nhà ----------

    private @Nullable BlockPos chestWith(ServerLevel level, Predicate<ItemStack> p) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (p.test(c.getItem(i))) {
                        double d = pos.distSqr(companion.blockPosition());
                        if (d < bestDist) {
                            best = pos;
                            bestDist = d;
                        }
                        break;
                    }
                }
            }
        }
        return best;
    }

    private void take(ServerLevel level, BlockPos chest, Predicate<ItemStack> p, int amount) {
        if (amount <= 0 || !(level.getBlockEntity(chest) instanceof Container c)) {
            return;
        }
        for (int i = 0; i < c.getContainerSize() && amount > 0; i++) {
            ItemStack s = c.getItem(i);
            if (s.isEmpty() || !p.test(s)) {
                continue;
            }
            ItemStack moved = s.split(Math.min(amount, s.getCount()));
            int n = moved.getCount();
            ItemStack left = companion.getBag().addItem(moved);
            if (!left.isEmpty()) {
                s.grow(left.getCount());
                break;
            }
            amount -= n;
        }
        c.setChanged();
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
    }

    private void tickFetch(ServerLevel level) {
        RuneWork.Rune r = rune;
        if (r == null) {
            phase = null;
            return;
        }
        SimpleContainer bag = companion.getBag();
        boolean needBase = RuneWork.count(bag, s -> s.is(RuneWork.BASE)) < 16;
        boolean needReagent = !hasMaterials(r);
        Predicate<ItemStack> want = s -> needBase && s.is(RuneWork.BASE)
                || needReagent && (RuneWork.isReagentFor(r, s) || healingGold(r, s));
        if (spot == null) {
            spot = chestWith(level, want);
            if (spot == null) {
                phase = null;
                return;
            }
        }
        if (!reach(spot, 2.5)) {
            return;
        }
        if (needBase) {
            take(level, spot, s -> s.is(RuneWork.BASE), 16);
        }
        if (needReagent) {
            take(level, spot, s -> s.is(r.small()) && !s.is(ItemTags.COALS), 16);
            take(level, spot, s -> s.is(r.medium()) && !s.is(Items.GOLD_INGOT), 8);
            take(level, spot, s -> s.is(ItemTags.COALS) && s.is(r.small()), 16);
            if (r.school().equals("healing")) {
                take(level, spot, s -> s.is(Items.GOLD_INGOT), 2);
            }
        }
        spot = null;
        phase = null;
        checkTimer = 10; // chế tiếp
    }

    // ---------- Chế ở Bàn ----------

    private void tickCraft(ServerLevel level) {
        RuneWork.Rune r = rune;
        if (r == null || spot == null || RuneWork.altar() == null || !level.getBlockState(spot).is(RuneWork.altar())) {
            phase = null;
            return;
        }
        if (!reach(spot, 3.0)) {
            return;
        }
        if (ticks % 8 != 0) {
            return;
        }
        if (!RuneWork.short_(companion, r, homeCount(level, s -> s.is(r.rune()))) || !hasMaterials(r) || onlyFuel(r)) {
            phase = null;
            checkTimer = 10; // xét tiếp loại Rune khác / cất Rune vào rương
            return;
        }
        if (RuneWork.craftOnce(companion, r, true) > 0) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            level.playSound(null, spot, SoundEvents.ENCHANTMENT_TABLE_USE, SoundSource.BLOCKS, 0.6F, 1.2F);
        }
    }

    // ---------- Kiếm nguyên liệu ----------

    private @Nullable BlockPos findReagentBlock(ServerLevel level) {
        boolean arcane = false;
        boolean frost = false;
        for (RuneWork.Rune r : RuneWork.runes()) {
            if (!RuneWork.wanted(companion).contains(r.rune())
                    || RuneWork.count(companion.getBag(), s -> s.is(r.rune())) >= RuneWork.COMPANION_KEEP
                    || RuneWork.count(companion.getBag(), s -> RuneWork.isReagentFor(r, s)) >= 16) {
                continue;
            }
            arcane |= r.school().equals("arcane");
            frost |= r.school().equals("frost") && hasShovel();
        }
        if (!arcane && !frost) {
            return null;
        }
        BlockPos base = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(base.offset(-RADIUS, -3, -RADIUS), base.offset(RADIUS, 3, RADIUS))) {
            BlockState s = level.getBlockState(p);
            boolean ok = arcane && s.is(Blocks.AMETHYST_CLUSTER)
                    || frost && (s.is(Blocks.SNOW_BLOCK) || s.is(Blocks.SNOW));
            if (!ok) {
                continue;
            }
            double d = p.distSqr(base);
            if (d < bestDist && BlockBreaking.mayBreak(companion, level, p, s)) {
                best = p.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private boolean hasShovel() {
        if (companion.getMainHandItem().is(ItemTags.SHOVELS)) {
            return true;
        }
        return RuneWork.slotOf(companion.getBag(), s -> s.is(ItemTags.SHOVELS)) >= 0;
    }

    private void tickGather(ServerLevel level) {
        if (spot == null) {
            phase = null;
            return;
        }
        BlockState state = level.getBlockState(spot);
        if (!(state.is(Blocks.AMETHYST_CLUSTER) || state.is(Blocks.SNOW_BLOCK) || state.is(Blocks.SNOW))) {
            phase = null;
            checkTimer = 20; // tìm khối tiếp
            return;
        }
        if (!BlockBreaking.canHit(companion, level, spot)) {
            if (ticks % 20 == 1 || companion.getNavigation().isDone()) {
                Path path = companion.getNavigation().createPath(spot, 1);
                if (path == null) {
                    phase = null;
                    return;
                }
                companion.getNavigation().moveTo(path, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        progress = BlockBreaking.hit(companion, level, spot, state, progress, ticks);
        if (progress >= 1.0F) {
            BlockBreaking.breakBlock(companion, level, spot, state);
            progress = 0.0F;
            phase = null;
            checkTimer = 20;
        }
    }
}
