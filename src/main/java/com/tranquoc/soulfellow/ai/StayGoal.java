package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.world.entity.ai.goal.Goal;

// Khi lệnh là STAY: giữ đứng yên, chặn mọi goal di chuyển khác.
public class StayGoal extends Goal {

    private final SoulfellowEntity mob;

    public StayGoal(SoulfellowEntity mob) {
        this.mob = mob;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return mob.getCommand() == Command.STAY;
    }

    @Override
    public void start() {
        mob.getNavigation().stop();
    }

    @Override
    public void tick() {
        mob.getNavigation().stop();
    }
}
