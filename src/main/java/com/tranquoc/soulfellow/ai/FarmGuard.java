package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;

// Đất canh tác của game chỉ bị giẫm nát khi rơi / nhảy xuống (FarmlandBlock.fallOn dùng quãng đã rơi),
// đi bộ thì không sao. Companion không bao giờ làm nát ruộng: khi sắp đáp xuống Đất canh tác mà cú rơi
// vốn không gây sát thương (tổng quãng rơi <= 3 khối), xóa quãng đã rơi để fallOn không có gì để tính.
// Cú rơi cao hơn vẫn tính bình thường (vẫn mất máu, vẫn có thể làm nát đất như người chơi).
public final class FarmGuard {
    // Quãng rơi lớn nhất không mất máu (game trừ máu từ trên 3 khối).
    public static final double SAFE_FALL = 3.0;
    // Chiều cao mặt Đất canh tác (15/16 khối).
    private static final double FARMLAND_TOP = 0.9375;
    private static final int SCAN_DOWN = 4;

    private FarmGuard() {}

    // Gọi mỗi tick phía server, trước khi thực thể di chuyển.
    public static void preventTrample(SoulfellowEntity companion) {
        if (companion.onGround() || companion.fallDistance <= 0.0) {
            return;
        }
        BlockPos farmland = farmlandBelow(companion.level(), companion.blockPosition());
        if (farmland == null) {
            return;
        }
        if (shouldCancel(companion.fallDistance, companion.getY(), farmland.getY() + FARMLAND_TOP)) {
            companion.resetFallDistance();
        }
    }

    // Tổng quãng rơi khi đáp (đã rơi + còn lại) vẫn trong mức không mất máu.
    public static boolean shouldCancel(double fallen, double feetY, double landingY) {
        double remaining = Math.max(0.0, feetY - landingY);
        return fallen > 0.0 && fallen + remaining <= SAFE_FALL;
    }

    // Khối đặc đầu tiên bên dưới chân là Đất canh tác (trong vài khối).
    private static BlockPos farmlandBelow(Level level, BlockPos feet) {
        for (int i = 0; i <= SCAN_DOWN; i++) {
            BlockPos pos = feet.below(i);
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof FarmlandBlock) {
                return pos;
            }
            if (!state.getCollisionShape(level, pos).isEmpty()) {
                return null;
            }
        }
        return null;
    }
}
