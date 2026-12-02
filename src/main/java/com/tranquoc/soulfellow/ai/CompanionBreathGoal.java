package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.level.Level;

// A8b: hơi sắp hết (ngưỡng theo tính cách) thì bơi tới chỗ lấy hơi gần nhất như người chơi:
// mặt nước thông lên trên, hoặc túi khí dưới trần. Thẳng lên được thì nổi lên luôn (CompanionFloatGoal đạp nước).
// Thở đầy rồi mới thôi (SoulfellowEntity.isCatchingBreath).
public class CompanionBreathGoal extends Goal {
    private static final int SCAN_RADIUS = 6;
    private static final int SCAN_UP = 12;
    private static final int RESCAN = 20;

    private final SoulfellowEntity companion;
    private BlockPos spot;
    private int rescan;

    public CompanionBreathGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE));
    }

    @Override
    public boolean canUse() {
        return companion.isCatchingBreath() && companion.isEyeInFluid(FluidTags.WATER) && !companion.isDowned();
    }

    // Đã bắt đầu đi lấy hơi thì giữ tới khi thở đầy, kể cả lúc đầu đã nhô khỏi mặt nước (tránh bật tắt liên tục).
    @Override
    public boolean canContinueToUse() {
        return companion.isCatchingBreath() && companion.isInWater() && !companion.isDowned();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        rescan = 0;
        spot = null;
    }

    @Override
    public void tick() {
        // Đầu đã ở trên mặt nước: đứng yên thở, không tìm đường nữa.
        if (!companion.isEyeInFluid(FluidTags.WATER)) {
            if (!companion.getNavigation().isDone()) {
                companion.getNavigation().stop();
            }
            spot = null;
            rescan = 0;
            return;
        }
        if (--rescan <= 0) {
            rescan = RESCAN;
            spot = findAirSpot(companion.level(), companion.blockPosition());
            if (spot != null) {
                companion.getNavigation().moveTo(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5, 1.3);
            }
        }
        if (spot == null) {
            // Không thấy chỗ nào: cứ bơi thẳng lên.
            companion.getJumpControl().jump();
        }
    }

    @Override
    public void stop() {
        spot = null;
        companion.getNavigation().stop();
    }

    // Ô nước mà ngay trên là không khí (mặt nước hoặc túi khí), gần nhất. Ưu tiên cột thẳng lên.
    public static BlockPos findAirSpot(Level level, BlockPos from) {
        BlockPos best = null;
        double bestScore = Double.MAX_VALUE;
        BlockPos.MutableBlockPos pos = new BlockPos.MutableBlockPos();
        for (int dy = 0; dy <= SCAN_UP; dy++) {
            for (int dx = -SCAN_RADIUS; dx <= SCAN_RADIUS; dx++) {
                for (int dz = -SCAN_RADIUS; dz <= SCAN_RADIUS; dz++) {
                    pos.set(from.getX() + dx, from.getY() + dy, from.getZ() + dz);
                    if (!level.getFluidState(pos).is(FluidTags.WATER)) {
                        continue;
                    }
                    BlockPos above = pos.above();
                    if (!level.getFluidState(above).isEmpty()
                            || !level.getBlockState(above).getCollisionShape(level, above).isEmpty()) {
                        continue;
                    }
                    double score = dx * dx + dz * dz + dy * 0.5;
                    if (score < bestScore) {
                        bestScore = score;
                        best = pos.immutable();
                    }
                }
            }
        }
        return best;
    }
}
