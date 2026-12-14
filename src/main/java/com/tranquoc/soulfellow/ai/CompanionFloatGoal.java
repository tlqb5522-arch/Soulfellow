package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.mc.McEntity;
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
        if (companion.isDiving() || companion.isDescending()) { // Beta 1: đang theo thác nước xuống vực thì để chìm
            return false;
        }
        return McEntity.inFloatableFluidDeeperThan(companion, companion.getFluidJumpThreshold()) || companion.isInLava();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        // Đi lấy hơi mà đầu còn dưới nước: đạp mạnh lên. Đầu đã lên khỏi mặt nước: đạp nhẹ như game (80%) để giữ nổi.
        // Đang bơi dưới nước thì bộ điều khiển bơi đã lo việc lên xuống, không đạp thêm.
        boolean pushUp = companion.isCatchingBreath() && companion.isEyeInFluid(FluidTags.WATER) && !companion.isSwimmingUnderwater();
        if (pushUp || companion.getRandom().nextFloat() < 0.8F) {
            companion.getJumpControl().jump();
        }
    }
}
