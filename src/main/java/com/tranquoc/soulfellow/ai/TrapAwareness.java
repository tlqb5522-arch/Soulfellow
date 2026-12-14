package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.DispenserBlock;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.pathfinder.PathType;
import org.jspecify.annotations.Nullable;

// A6b: tránh bẫy như người chơi có kinh nghiệm.
// - Dây bẫy: không bao giờ dẫm.
// - Tấm áp lực: không dẫm, trừ tấm đặt cạnh cửa (chủ dùng để mở cửa). Tấm trong đền sa mạc không có cửa nên bị tránh.
// - Đứng trước Máy phân phát đang hướng về phía mình (trong 3 block, ngang chân hoặc ngang đầu): đi vòng nếu có lối khác.
public final class TrapAwareness {
    private static final int DOOR_RADIUS = 2;
    private static final int DISPENSER_RANGE = 3;

    private TrapAwareness() {
    }

    // Loại đường đi thay thế cho ô (chân đứng) có bẫy; null nếu ô không có bẫy.
    public static @Nullable PathType trapPathType(BlockGetter level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (state.is(Blocks.TRIPWIRE)) {
            return PathType.BLOCKED;
        }
        if (state.is(BlockTags.PRESSURE_PLATES) && !hasDoorNearby(level, pos)) {
            return PathType.BLOCKED;
        }
        if (inDispenserLine(level, pos) || inDispenserLine(level, pos.above())) {
            return PathType.DAMAGE_CAUTIOUS;
        }
        // 26.4: Băng giòn vỡ khi có người / quái đứng lên (rơi xuống khe nứt): không bước lên.
        if (DeepFreeze.isBrittleIce(level.getBlockState(pos.below())) || DeepFreeze.isBrittleIce(state)) {
            return PathType.BLOCKED;
        }
        // 26.4: Nhũ băng treo phía trên có thể rơi trúng: tránh nếu có lối khác.
        if (DeepFreeze.underIcicle(level, pos.above())) {
            return PathType.DAMAGE_CAUTIOUS;
        }
        return null;
    }

    public static boolean isTrap(BlockGetter level, BlockPos pos) {
        return trapPathType(level, pos) != null;
    }

    private static boolean hasDoorNearby(BlockGetter level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-DOOR_RADIUS, -1, -DOOR_RADIUS), pos.offset(DOOR_RADIUS, 1, DOOR_RADIUS))) {
            if (level.getBlockState(p).getBlock() instanceof DoorBlock) {
                return true;
            }
        }
        return false;
    }

    // Có Máy phân phát cách tối đa 3 block theo một hướng ngang, mặt bắn quay về phía ô này.
    private static boolean inDispenserLine(BlockGetter level, BlockPos pos) {
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int k = 1; k <= DISPENSER_RANGE; k++) {
                BlockPos p = pos.relative(dir, k);
                BlockState state = level.getBlockState(p);
                if (state.is(Blocks.DISPENSER)) {
                    if (state.getValue(DispenserBlock.FACING) == dir.getOpposite()) {
                        return true;
                    }
                    break;
                }
                if (state.isSolid()) {
                    break; // tường chắn giữa: không bắn tới
                }
            }
        }
        return false;
    }
}
