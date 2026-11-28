package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;

// Goal gắn vào mob thù địch: nhắm Companion gần nhất, giống cách mob đó nhắm người chơi.
public class TargetCompanionGoal extends NearestAttackableTargetGoal<SoulfellowEntity> {
    // Nhện chỉ chủ động tấn công trong bóng tối, giữ đúng luật đó với Companion.
    private final boolean onlyInDark;

    public TargetCompanionGoal(Mob mob, boolean onlyInDark) {
        super(mob, SoulfellowEntity.class, true);
        this.onlyInDark = onlyInDark;
    }

    @Override
    public boolean canUse() {
        if (this.onlyInDark && this.mob.getLightLevelDependentMagicValue() >= 0.5F) {
            return false;
        }
        return super.canUse();
    }
}
