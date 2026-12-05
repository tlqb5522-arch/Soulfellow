package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.PathfindingContext;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import org.jspecify.annotations.Nullable;

// A6b: tìm đường như mob đi bộ thường, cộng thêm hiểu biết về bẫy (TrapAwareness).
// WalkNodeEvaluator gọi getPathType cho từng ô thân Companion chiếm, nên chặn ở đây là cả đường đi tự tránh.
// A8a: cửa gỗ đóng, cửa đang mở và Cổng rào đóng đều coi là đi qua được (CompanionDoorGoal mở khi tới gần).
//      Cửa sắt đóng vẫn chặn (game trả DOOR_IRON_CLOSED); có tín hiệu redstone thì nó mở và đi qua được.
// Beta 1 (rơi an toàn): game chặn mọi cú nhảy cao hơn getMaxFallDistance mà không xem bên dưới là gì.
//      Com xem như người chơi: dưới là nước, Kiện rơm, Khối slime, Mạng nhện... mà đáp xuống không mất quá
//      lượng máu cho phép (SoulfellowEntity.fallDamageAllowance) thì vẫn nhảy được. Mỗi khối rơi cộng thêm chút chi phí
//      để com vẫn chuộng đường đi bộ khi có.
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

    private static final float DROP_COST_PER_BLOCK = 0.3F;
    private static final int MAX_DROP_SCAN = 48;      // không nhảy xuống chỗ sâu hơn chừng này (như người chơi không thấy đáy)

    @Override
    protected @Nullable Node findAcceptedNode(final int x, final int y, final int z, final int jumpSize, final double nodeHeight,
                                              final Direction travelDirection, final PathType blockPathTypeCurrent) {
        Node best = super.findAcceptedNode(x, y, z, jumpSize, nodeHeight, travelDirection, blockPathTypeCurrent);
        if ((best == null || best.costMalus < 0.0F) && this.mob instanceof SoulfellowEntity companion
                && this.getCachedPathType(x, y, z) == PathType.OPEN) {
            // Có thang gần (getMaxFallDistance = 1, A8d): chỉ nhảy khi đáp xuống nước không mất máu,
            // như người chơi thấy chủ nhảy xuống nước thì nhảy theo luôn chứ không leo thang.
            Node soft = softLanding(companion, x, y, z, companion.getMaxFallDistance() <= 1);
            if (soft != null) {
                return soft;
            }
        }
        return best;
    }

    private @Nullable Node softLanding(SoulfellowEntity companion, int x, int y, int z, boolean painlessOnly) {
        FallSafety.Landing landing = FallSafety.predict(companion, this.currentContext.level(), new BlockPos(x, y, z), 0.0, MAX_DROP_SCAN);
        if (landing.stuck() || !landing.safeWithin(painlessOnly ? 0.0F : companion.fallDamageAllowance())) {
            return null;
        }
        if (painlessOnly && this.currentContext.level().getFluidState(landing.feet()).isEmpty()) {
            return null; // gần thang mà dưới là đất: vẫn leo xuống như A8d
        }
        int landY = landing.feet().getY();
        if (landY >= y) {
            return null;
        }
        PathType type = this.getCachedPathType(x, landY, z);
        float malus = companion.getPathfindingMalus(type);
        if (malus < 0.0F) {
            return null;
        }
        Node node = this.getNode(x, landY, z);
        node.type = type;
        node.costMalus = Math.max(node.costMalus, malus + DROP_COST_PER_BLOCK * (y - landY));
        return node;
    }
}
