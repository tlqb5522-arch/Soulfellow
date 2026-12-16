package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.Blocks;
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
// Beta 1 (tìm đường mới): bò qua khe cao 1 khối (ô kiểu CRAWL, com đổi tư thế bò như người chơi),
//      nhảy qua hố 1–3 khối (GapJump tính trước cú nhảy bằng vật lý người chơi).
public class CompanionNodeEvaluator extends WalkNodeEvaluator {
    // Ô phải bò. Đi bộ thường không dùng loại này nên mượn BREACH; com đặt chi phí riêng.
    public static final PathType CRAWL = PathType.BREACH;
    private static final float JUMP_COST = 1.0F;
    // Lúc làm ruộng: ô Đất canh tác / cây non không chặn hẳn mà rất đắt (chi phí như bụi gai),
    // com đi lối trống khi có, hết đường mới bước vào ruộng (đi bộ không làm nát đất, FarmGuard chặn cú đáp).
    public static final PathType FARM_WALK = PathType.DAMAGE_CAUTIOUS;

    @Override
    public PathType getPathTypeOfMob(final PathfindingContext context, final int x, final int y, final int z, final Mob mob) {
        PathType type = super.getPathTypeOfMob(context, x, y, z, mob);
        if (mob instanceof SoulfellowEntity companion && companion.isFarmSafeMode()) {
            BlockPos feet = new BlockPos(x, y, z);
            BlockState occupied = context.level().getBlockState(feet);
            BlockState floor = context.level().getBlockState(feet.below());
            // Thân bí / dưa và quả: không bước vào, không đứng lên làm bậc.
            boolean gourd = occupied.getBlock() instanceof StemBlock
                    || occupied.is(Blocks.PUMPKIN) || occupied.is(Blocks.MELON)
                    || floor.getBlock() instanceof StemBlock
                    || floor.is(Blocks.PUMPKIN) || floor.is(Blocks.MELON);
            if (gourd) {
                return PathType.BLOCKED;
            }
            // Đất canh tác, cây non: tránh nếu có lối khác (trước đây chặn hẳn khiến com tự nhốt mình giữa ruộng vừa cuốc).
            boolean field = occupied.getBlock() instanceof CropBlock || floor.getBlock() instanceof FarmlandBlock;
            if (field && type != PathType.BLOCKED) {
                return FARM_WALK;
            }
        }
        // Đang đứng (thân cao 2 ô) mà ô trên đầu chặn: xem bò qua được không. Đang bò thì game đã tính thân 1 ô.
        if (type == PathType.BLOCKED && mob instanceof SoulfellowEntity && this.entityHeight > 1 && canCrawlAt(context, x, y, z)) {
            return CRAWL;
        }
        return type;
    }

    private boolean canCrawlAt(final PathfindingContext context, final int x, final int y, final int z) {
        if (this.getPathType(context, x, y, z) != PathType.WALKABLE) {
            return false;
        }
        BlockGetter level = context.level();
        BlockPos pos = new BlockPos(x, y, z);
        if (!level.getBlockState(pos).getCollisionShape(level, pos).isEmpty()) {
            return false;
        }
        BlockPos up = pos.above();
        VoxelShape head = level.getBlockState(up).getCollisionShape(level, up);
        if (head.isEmpty()) {
            return false;
        }
        double room = up.getY() + head.min(Direction.Axis.Y) - WalkNodeEvaluator.getFloorLevel(level, pos);
        return room >= 0.6 + 1.0E-3; // thân lúc bò cao 0,6 như người chơi
    }

    @Override
    public int getNeighbors(final Node[] neighbors, final Node pos) {
        int count = super.getNeighbors(neighbors, pos);
        if (!(this.mob instanceof SoulfellowEntity companion) || this.entityHeight <= 1) {
            return count;
        }
        BlockGetter level = this.currentContext.level();
        BlockPos from = new BlockPos(pos.x, pos.y, pos.z);
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            if (!GapJump.isHole(level, from.relative(dir), from.getY())) {
                continue;
            }
            boolean found = false;
            for (int gap = 1; gap <= GapJump.MAX_GAP && !found && count < neighbors.length; gap++) {
                if (gap > 1 && !GapJump.isHole(level, from.relative(dir, gap), from.getY())) {
                    break;
                }
                for (int dy : GapJump.LANDING_DY) {
                    BlockPos land = from.relative(dir, gap + 1).above(dy);
                    PathType type = this.getCachedPathType(land.getX(), land.getY(), land.getZ());
                    float malus = companion.getPathfindingMalus(type);
                    if (malus < 0.0F || type == PathType.OPEN || type == CRAWL) {
                        continue;
                    }
                    if (GapJump.planFor(companion, level, from, dir, gap, dy) == null) {
                        continue;
                    }
                    Node node = this.getNode(land.getX(), land.getY(), land.getZ());
                    if (node.closed) {
                        continue;
                    }
                    node.type = type;
                    node.costMalus = Math.max(node.costMalus, malus + JUMP_COST + 0.5F * gap);
                    neighbors[count++] = node;
                    found = true;
                    break;
                }
            }
        }
        return count;
    }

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
        if (trap != null) {
            return trap;
        }
        // Bụi quả mọng của mod khác (Bụi quả mọng linh hồn / Wither của Fright's Delight) gây sát thương và làm chậm
        // y như Bụi dâu ngọt, nhưng game chỉ biết Bụi dâu ngọt: coi như nhau để đi vòng.
        if (base != PathType.DAMAGE_OTHER && isOtherBerryBush(context.level().getBlockState(pos))) {
            return PathType.DAMAGE_OTHER;
        }
        return base;
    }

    public static boolean isOtherBerryBush(net.minecraft.world.level.block.state.BlockState state) {
        return !state.isAir() && net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("berry_bush");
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
