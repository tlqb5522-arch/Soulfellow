package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.SwiftReelCompat;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 2: câu cá. Rảnh rỗi (chủ đứng yên một lúc gần đó), có Cần câu, cạnh có nước lộ thiên, đồ ăn trong túi còn ít
// thì đứng câu: quăng cần, chờ 5–20 giây, cá cắn thì giật lên (Cá tuyết, Cá hồi, Cá nhiệt đới, đôi khi Cá nóc
// — chỉ cá, không câu đồ quý). Cần câu mòn 1 mỗi con. Chủ đi, có quái, đủ đồ ăn hoặc túi đầy thì thôi.
// Có Swift Reel (SwiftReelCompat): cá theo bảng cá của game (có cá của mod khác, Luck of the Sea của cần), chờ ngắn như người chơi.
public class CompanionFishGoal extends Goal {
    private static final int CHECK_INTERVAL = 40;
    private static final double OWNER_RANGE = 12.0;
    private static final int OWNER_IDLE_TICKS = 300;
    private static final int WATER_SEARCH = 5;
    private static final int FOOD_STOCK = 16;

    private final SoulfellowEntity companion;
    private int checkTimer;
    private @Nullable Vec3 ownerStill;
    private long stillSince;
    private @Nullable BlockPos water;
    private int waitTicks;
    private int ticks;

    public CompanionFishGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    private boolean idleOwner(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || companion.distanceToSqr(owner) > OWNER_RANGE * OWNER_RANGE) {
            ownerStill = null;
            return false;
        }
        long now = level.getGameTime();
        if (ownerStill == null || owner.position().distanceToSqr(ownerStill) > 2.0 * 2.0) {
            ownerStill = owner.position();
            stillSince = now;
        }
        return now - stillSince >= OWNER_IDLE_TICKS;
    }

    private int foodCount() {
        return CompanionCrafting.count(companion.getBag(), s -> s.has(DataComponents.FOOD));
    }

    private boolean hasRod() {
        return companion.getMainHandItem().is(Items.FISHING_ROD)
                || CompanionCrafting.count(companion.getBag(), s -> s.is(Items.FISHING_ROD)) > 0;
    }

    private boolean busy() {
        return companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isDowned()
                || companion.isEating() || companion.isPassenger() || companion.isInWater();
    }

    @Override
    public boolean canUse() {
        if (++checkTimer < CHECK_INTERVAL) {
            return false;
        }
        checkTimer = 0;
        if (!(companion.level() instanceof ServerLevel level) || busy() || !hasRod() || foodCount() >= FOOD_STOCK
                || BagKeeper.freeSlots(companion.getBag()) < 1 || !idleOwner(level)) {
            return false;
        }
        water = findWater(level);
        return water != null;
    }

    // Nước nguồn lộ thiên (trên là không khí) trong tầm quăng cần, gần nhất.
    private @Nullable BlockPos findWater(ServerLevel level) {
        BlockPos feet = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(feet.offset(-WATER_SEARCH, -3, -WATER_SEARCH), feet.offset(WATER_SEARCH, 1, WATER_SEARCH))) {
            if (!level.getFluidState(pos).is(FluidTags.WATER) || !level.getFluidState(pos).isSource()
                    || !level.getBlockState(pos.above()).isAir()) {
                continue;
            }
            double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
            if (d >= 2.0 * 2.0 && d < bestDist) {
                best = pos.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        return companion.level() instanceof ServerLevel level && water != null && !busy() && hasRod()
                && foodCount() < FOOD_STOCK && BagKeeper.freeSlots(companion.getBag()) >= 1 && idleOwner(level)
                && level.getFluidState(water).is(FluidTags.WATER);
    }

    @Override
    public void start() {
        companion.getNavigation().stop();
        holdRod();
        cast();
    }

    private void holdRod() {
        if (companion.getMainHandItem().is(Items.FISHING_ROD)) {
            return;
        }
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            if (companion.getBag().getItem(i).is(Items.FISHING_ROD)) {
                BlockBreaking.swap(companion, i);
                return;
            }
        }
    }

    private void cast() {
        ticks = 0;
        int reel = companion.level() instanceof ServerLevel level
                ? SwiftReelCompat.waitTicks(level, companion, companion.getMainHandItem()) : -1;
        waitTicks = reel > 0 ? reel : 100 + companion.getRandom().nextInt(300);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.level().playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.FISHING_BOBBER_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (companion.getRandom().nextFloat() * 0.4F + 0.8F));
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || water == null) {
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(water));
        ticks++;
        if (ticks % 40 == 0) {
            level.sendParticles(ParticleTypes.FISHING, water.getX() + 0.5, water.getY() + 0.9, water.getZ() + 0.5, 1, 0.1, 0.0, 0.1, 0.0);
        }
        if (ticks < waitTicks) {
            return;
        }
        // Cá cắn câu: giật lên.
        level.sendParticles(ParticleTypes.SPLASH, water.getX() + 0.5, water.getY() + 1.0, water.getZ() + 0.5, 12, 0.3, 0.1, 0.3, 0.1);
        level.playSound(null, water, SoundEvents.FISHING_BOBBER_SPLASH, SoundSource.NEUTRAL, 0.25F, 1.0F);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        ItemStack rod = companion.getMainHandItem();
        java.util.List<ItemStack> fish = SwiftReelCompat.catchFish(level, companion, water, rod);
        if (fish == null) {
            CompanionCrafting.give(companion, new ItemStack(catchFish()));
        } else {
            fish.forEach(stack -> CompanionCrafting.give(companion, stack));
        }
        if (rod.is(Items.FISHING_ROD)) {
            rod.hurtAndBreak(1, companion, InteractionHand.MAIN_HAND);
        }
        cast();
    }

    private Item catchFish() {
        int roll = companion.getRandom().nextInt(100);
        return roll < 60 ? Items.COD : roll < 85 ? Items.SALMON : roll < 98 ? Items.TROPICAL_FISH : Items.PUFFERFISH;
    }

    @Override
    public void stop() {
        water = null;
        ticks = 0;
    }
}
