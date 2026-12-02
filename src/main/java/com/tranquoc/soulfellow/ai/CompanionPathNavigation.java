package com.tranquoc.soulfellow.ai;

import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.navigation.GroundPathNavigation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathFinder;

// A6b: tìm đường mặt đất của Companion, giống GroundPathNavigation của 26.3 nhưng dùng CompanionNodeEvaluator.
public class CompanionPathNavigation extends GroundPathNavigation {

    public CompanionPathNavigation(final Mob mob, final Level level) {
        super(mob, level);
    }

    @Override
    protected PathFinder createPathFinder(final int maxVisitedNodes) {
        this.nodeEvaluator = new CompanionNodeEvaluator();
        return new PathFinder(this.nodeEvaluator, maxVisitedNodes);
    }
}
