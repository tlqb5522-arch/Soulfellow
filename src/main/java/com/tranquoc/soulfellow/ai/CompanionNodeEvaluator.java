package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

// A6b: tìm đường như mob đi bộ thường, cộng thêm hiểu biết về bẫy (TrapAwareness).
// WalkNodeEvaluator gọi getPathType cho từng ô thân Companion chiếm, nên chặn ở đây là cả đường đi tự tránh.
public class CompanionNodeEvaluator extends WalkNodeEvaluator {

    @Override
    public PathType getPathType(final PathfindingContext context, final int x, final int y, final int z) {
        PathType base = super.getPathType(context, x, y, z);
        if (base == PathType.BLOCKED) {
            return base;
        }
        PathType trap = TrapAwareness.trapPathType(context.level(), new BlockPos(x, y, z));
        return trap != null ? trap : base;
    }
}
