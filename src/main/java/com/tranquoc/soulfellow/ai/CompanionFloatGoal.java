package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.tags.FluidTags;

// A8b: như FloatGoal của game (nhảy liên tục để nổi), trừ lúc đang lặn: lặn thì không nổi lên.
public class CompanionFloatGoal extends net.minecraft.world.entity.ai.goal.Goal {
    private final SoulfellowEntity companion;

    public CompanionFloatGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (companion.isDiving()) {
            return false;
        }
        return companion.isInFluidDeeperThan(companion.getFluidJumpThreshold(), FluidTags.ENTITY_FLOATABLE) || companion.isInLava();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        // Đang bơi lên lấy hơi thì đạp liên tục; bình thường như game (80%).
        if (companion.isCatchingBreath() || companion.getRandom().nextFloat() < 0.8F) {
            companion.getJumpControl().jump();
        }
    }
}
