package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.network.chat.Component;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.axolotl.Axolotl;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import org.jspecify.annotations.Nullable;

// Beta 1: chủ bảo đi Đền đại dương thì com đi bắt Kỳ nhông trước (Kỳ nhông đánh Guardian, cho người chơi Tái sinh).
// Như người chơi: cầm Xô nước bấm vào Kỳ nhông (Bucketable.bucketMobPickup): Kỳ nhông vào xô, giữ nguyên màu, tuổi, máu.
// Bắt tối đa 2 con, chỉ khi thấy Kỳ nhông gần (Hang tươi tốt) và chủ ở gần; tới đền gặp Guardian thì UnderwaterGear thả ra.
public class CompanionAxolotlGoal extends Goal {
    public static final int WANTED = 2;
    private static final double SEARCH = 16.0;
    private static final double OWNER_RANGE = 24.0;
    private static final int MAX_TICKS = 400;

    private final SoulfellowEntity companion;
    private @Nullable Axolotl axolotl;
    private int ticks;

    public CompanionAxolotlGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (companion.tickCount % 20 != 0 || !companion.getUnderwaterGear().wantsAxolotls()
                || companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isDowned()) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        if (CompanionCrafting.count(bag, s -> s.is(Items.AXOLOTL_BUCKET)) >= WANTED
                || CompanionCrafting.count(bag, s -> s.is(Items.WATER_BUCKET)) == 0) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != companion.level() || owner.distanceTo(companion) > OWNER_RANGE) {
            return false;
        }
        axolotl = nearest();
        return axolotl != null;
    }

    private @Nullable Axolotl nearest() {
        Axolotl best = null;
        double bestDist = Double.MAX_VALUE;
        for (Axolotl a : companion.level().getEntitiesOfClass(Axolotl.class, companion.getBoundingBox().inflate(SEARCH))) {
            if (!a.isAlive() || a.isBaby() || a.isLeashed()) {
                continue;
            }
            double d = companion.distanceToSqr(a);
            if (d < bestDist) {
                bestDist = d;
                best = a;
            }
        }
        return best;
    }

    @Override
    public void start() {
        ticks = 0;
        companion.getNavigation().moveTo(axolotl, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return axolotl != null && axolotl.isAlive() && ticks < MAX_TICKS && companion.getTarget() == null
                && CompanionCrafting.count(companion.getBag(), s -> s.is(Items.WATER_BUCKET)) > 0;
    }

    @Override
    public void tick() {
        ticks++;
        companion.getLookControl().setLookAt(axolotl);
        if (companion.distanceToSqr(axolotl) > 2.5 * 2.5) {
            if (ticks % 10 == 0 || companion.getNavigation().isDone()) {
                companion.getNavigation().moveTo(axolotl, 1.0);
            }
            return;
        }
        scoop();
    }

    private void scoop() {
        SimpleContainer bag = companion.getBag();
        ItemStack water = CompanionCrafting.findStack(bag, s -> s.is(Items.WATER_BUCKET));
        if (water == null || axolotl == null) {
            return;
        }
        axolotl.playSound(axolotl.getPickupSound(), 1.0F, 1.0F);
        ItemStack bucket = axolotl.getBucketItemStack();
        axolotl.saveToBucketTag(bucket);
        if (axolotl.isLeashed()) {
            axolotl.dropLeash();
        }
        axolotl.discard();
        water.shrink(1);
        CompanionCrafting.give(companion, bucket);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.gainTeamwork(1.0F);
        int have = CompanionCrafting.count(bag, s -> s.is(Items.AXOLOTL_BUCKET));
        companion.tellOwner(Component.translatable("soulfellow.water.axolotl_caught", have, WANTED));
        axolotl = null;
    }

    @Override
    public void stop() {
        axolotl = null;
        companion.getNavigation().stop();
    }
}
