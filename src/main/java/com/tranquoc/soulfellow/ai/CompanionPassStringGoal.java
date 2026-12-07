package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;

// Com có Chỉ (đồ rơi của Nhện) mà gần đó có Thợ nuôi ong của cùng chủ thì mang Chỉ tới đưa tận tay
// để Thợ nuôi ong làm Nến, thay vì đưa chủ như đồ thừa khác.
public class CompanionPassStringGoal extends Goal {
    private static final int CHECK_INTERVAL = 40;
    private static final double KEEPER_RANGE = 24.0;
    private static final double HAND_RANGE = 2.5;
    private static final int TIMEOUT = 200;

    private final SoulfellowEntity companion;
    private SoulfellowEntity keeper;
    private int checkTimer;
    private int ticks;

    public CompanionPassStringGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (++checkTimer < CHECK_INTERVAL) {
            return false;
        }
        checkTimer = 0;
        if (companion.getProfession() == CompanionProfession.BEEKEEPER || companion.getTarget() != null
                || companion.isDowned() || companion.isEating() || companion.isPassenger()
                || companion.getCommand() != Command.FOLLOW
                || CompanionCrafting.count(companion.getBag(), s -> s.is(Items.STRING)) == 0) {
            return false;
        }
        keeper = BeekeeperWork.nearbyKeeper(companion, KEEPER_RANGE);
        return keeper != null;
    }

    @Override
    public boolean canContinueToUse() {
        return keeper != null && keeper.isAlive() && ticks < TIMEOUT && companion.getTarget() == null && !companion.isDowned();
    }

    @Override
    public void start() {
        ticks = 0;
        companion.getNavigation().moveTo(keeper, 1.0);
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        keeper = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        companion.getLookControl().setLookAt(keeper, 30.0F, 30.0F);
        if (companion.distanceToSqr(keeper) > HAND_RANGE * HAND_RANGE) {
            if (ticks % 10 == 0) {
                companion.getNavigation().moveTo(keeper, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(Items.STRING)) {
                CompanionCrafting.give(keeper, bag.removeItemNoUpdate(i));
            }
        }
        bag.setChanged();
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        if (companion.level() instanceof ServerLevel level) {
            level.playSound(null, keeper.blockPosition(), SoundEvents.ITEM_PICKUP, SoundSource.NEUTRAL, 0.4F, 1.2F);
        }
        keeper = null;
    }
}
