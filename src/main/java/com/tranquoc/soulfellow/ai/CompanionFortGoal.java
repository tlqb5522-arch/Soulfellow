package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;

// A5b4: cố thủ trong hộp. Không giữ cờ nào nên cận chiến / bắn cung vẫn chạy song song (ở chế độ không rời chỗ);
// goal này chỉ trông chừng: lấp cửa sổ khi creeper tới, nhảy lên lấp hố khi quái lại gần, hết quái thì thôi cố thủ.
public class CompanionFortGoal extends net.minecraft.world.entity.ai.goal.Goal {
    private final SoulfellowEntity companion;
    private final CompanionRecoverGoal recoverGoal;

    public CompanionFortGoal(SoulfellowEntity companion, CompanionRecoverGoal recoverGoal) {
        this.companion = companion;
        this.recoverGoal = recoverGoal;
    }

    @Override
    public boolean canUse() {
        return companion.isFortified() && !companion.isDowned();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        recoverGoal.tickFortified();
    }
}
