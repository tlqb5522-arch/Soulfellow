package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.util.Mth;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// A3i: lùi/né (strafe) mà không bước ra mép vực, vào lava, lửa, xương rồng...
// Tìm đường (navigation) đã tự tránh nhờ độ phạt PathType và getMaxFallDistance;
// riêng strafe của MoveControl đi thẳng theo hướng nên phải tự kiểm tra trước.
public final class CompanionFooting {

    private CompanionFooting() {
    }

    // Hướng đi thật ngoài thế giới của strafe(forward, side), cùng công thức LivingEntity.getInputVector.
    public static Vec3 strafeDirection(SoulfellowEntity companion, float forward, float side) {
        float yaw = companion.getYRot() * Mth.DEG_TO_RAD;
        float sin = Mth.sin(yaw);
        float cos = Mth.cos(yaw);
        return new Vec3(side * cos - forward * sin, 0.0, forward * cos + side * sin);
    }

    // Bước 1 block theo hướng này có an toàn không.
    public static boolean isSafeStep(SoulfellowEntity companion, Vec3 direction) {
        if (direction.lengthSqr() < 1.0E-6) {
            return true;
        }
        Vec3 step = direction.normalize();
        BlockPos feet = BlockPos.containing(companion.getX() + step.x, companion.getY() + 0.1, companion.getZ() + step.z);
        if (companion.isFarmSafeMode()) {
            BlockState occupied = companion.level().getBlockState(feet);
            BlockState floor = companion.level().getBlockState(feet.below());
            boolean cropOrFruit = occupied.getBlock() instanceof CropBlock
                    || occupied.getBlock() instanceof StemBlock
                    || occupied.is(Blocks.PUMPKIN) || occupied.is(Blocks.MELON);
            boolean gourdFloor = floor.getBlock() instanceof StemBlock
                    || floor.is(Blocks.PUMPKIN) || floor.is(Blocks.MELON);
            if (cropOrFruit || gourdFloor || floor.getBlock() instanceof FarmlandBlock) {
                return false;
            }
        }
        PathType type = WalkNodeEvaluator.getPathTypeStatic(companion, feet);
        if (isHarmful(type)) {
            return false;
        }
        if (type != PathType.OPEN) {
            return true; // có nền, hoặc là tường (va vào thì đứng lại, không sao)
        }
        // Không có nền: đoán rơi xuống đâu, mất bao nhiêu máu (Beta 1: tính cả nước, Kiện rơm, Khối slime, Mạng nhện...).
        FallSafety.Landing landing = FallSafety.predict(companion, companion.level(), feet, 0.0, 48);
        if (landing.harmful() || landing.stuck()) {
            return false; // dung nham, lửa, Tuyết bột, khoảng trống ra ngoài thế giới
        }
        int drop = feet.getY() - landing.feet().getY();
        int maxFall = companion.getMaxFallDistance();
        if (drop <= maxFall) {
            PathType below = WalkNodeEvaluator.getPathTypeStatic(companion, landing.feet());
            return !isHarmful(below);
        }
        return maxFall > 1 && landing.damage() <= companion.fallDamageAllowance();
    }

    private static boolean isHarmful(PathType type) {
        return type == PathType.LAVA || type == PathType.FIRE || type == PathType.DAMAGING
                || type == PathType.POWDER_SNOW || type == PathType.DAMAGE_CAUTIOUS;
    }

    // Thay cho getMoveControl().strafe: hướng định đi không an toàn thì bỏ phần tiến/lùi, chỉ né ngang;
    // né ngang cũng không an toàn thì đổi phía; cả hai phía đều không được thì đứng yên.
    public static void strafe(SoulfellowEntity companion, float forward, float side) {
        float useForward = forward;
        float useSide = side;
        if (!isSafeStep(companion, strafeDirection(companion, forward, side))) {
            useForward = 0.0F;
            float sideAmount = Math.abs(side) > 0.05F ? side : 0.5F;
            if (isSafeStep(companion, strafeDirection(companion, 0.0F, sideAmount))) {
                useSide = sideAmount;
            } else if (isSafeStep(companion, strafeDirection(companion, 0.0F, -sideAmount))) {
                useSide = -sideAmount;
            } else {
                useSide = 0.0F;
            }
        }
        if (useForward == 0.0F && useSide == 0.0F) {
            companion.getNavigation().stop();
            companion.xxa = 0.0F;
            companion.zza = 0.0F;
            return;
        }
        companion.getMoveControl().strafe(useForward, useSide);
    }
}
