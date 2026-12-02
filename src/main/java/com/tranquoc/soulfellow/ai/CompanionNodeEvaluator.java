package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;

// A6b: tìm đường như mob đi bộ thường, cộng thêm hiểu biết về bẫy (TrapAwareness).
// WalkNodeEvaluator gọi getPathType cho từng ô thân Companion chiếm, nên chặn ở đây là cả đường đi tự tránh.
// A8a: cửa gỗ đóng, cửa đang mở và Cổng rào đóng đều coi là đi qua được (CompanionDoorGoal mở khi tới gần).
//      Cửa sắt đóng vẫn chặn (game trả DOOR_IRON_CLOSED); có tín hiệu redstone thì nó mở và đi qua được.
public class CompanionNodeEvaluator extends WalkNodeEvaluator {

    @Override
    public PathType getPathType(final PathfindingContext context, final int x, final int y, final int z) {
        PathType base = super.getPathType(context, x, y, z);
        if (base == PathType.BLOCKED) {
            return base;
        }
        BlockPos pos = new BlockPos(x, y, z);
        if (base == PathType.DOOR_WOOD_CLOSED || base == PathType.DOOR_OPEN) {
            return PathType.WALKABLE_DOOR;
        }
        if (base == PathType.FENCE) {
            BlockState state = context.level().getBlockState(pos);
            if (state.getBlock() instanceof FenceGateBlock) {
                return PathType.WALKABLE_DOOR;
            }
        }
        PathType trap = TrapAwareness.trapPathType(context.level(), pos);
        return trap != null ? trap : base;
    }
}
