package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.HayBlock;
import net.minecraft.world.level.block.HoneyBlock;
import net.minecraft.world.level.block.PointedDripstoneBlock;
import net.minecraft.world.level.block.PowderSnowBlock;
import net.minecraft.world.level.block.SlimeBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;
import net.minecraft.world.level.block.WebBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.FluidState;

// Beta 1, rơi an toàn: đoán rơi từ một chỗ xuống thì đáp ở đâu và mất bao nhiêu máu, đúng luật game 26.3.
// - Sát thương = floor((quãng rơi - safe_fall_distance) * hệ số khối * fall_damage_multiplier) (LivingEntity.calculateFallDamage).
// - Kiện rơm, Khối mật ong: hệ số 0,2. Khối slime: 0 (com không ngồi). Khối khác: quãng rơi giảm theo
//   Block.getFallDistanceReduction() (Giường, Giường rơm...).
// - Nước: không mất máu. Mạng nhện, Bụi dâu ngọt, Dây leo / Thang (khối CLIMBABLE): quãng rơi về 0 rồi rơi tiếp từ đó.
// - Tuyết bột: không mất máu nhưng bị lún, chịu lạnh (đánh dấu stuck).
// - Có hiệu ứng Rơi chậm, hoặc đủ bộ trang trí Xoắn ốc / Làn gió (Trimlight): không mất máu.
// - Không đáp vào dung nham, lửa, Khối magma, Xương rồng, Lửa trại, Măng đá nhọn, khoảng trống ngoài thế giới.
// Chỉ xét cột khối ngay dưới tâm thân (như người chơi nhìn xuống chân).
public final class FallSafety {

    // feet: ô chân đứng khi đáp (ô nước trên cùng nếu rơi xuống nước). damage: máu mất. harmful: chỗ đáp nguy hiểm.
    // stuck: đáp vào Tuyết bột (không mất máu nhưng lún).
    public record Landing(BlockPos feet, int damage, boolean harmful, boolean stuck) {
        public boolean safeWithin(float allowance) {
            return !harmful && damage <= allowance;
        }
    }

    private FallSafety() {
    }

    // start: ô chân hiện tại (đang trống). fallen: quãng đã rơi sẵn (Entity.fallDistance khi đang rơi, 0 khi đứng ở mép).
    public static Landing predict(LivingEntity entity, BlockGetter level, BlockPos start, double fallen) {
        return predict(entity, level, start, fallen, Integer.MAX_VALUE);
    }

    // maxDepth: dò xuống tối đa chừng này khối; sâu hơn coi như nguy hiểm (tìm đường không nhảy xuống chỗ nhìn không thấy đáy).
    public static Landing predict(LivingEntity entity, BlockGetter level, BlockPos start, double fallen, int maxDepth) {
        double fall = fallen;
        int countFrom = start.getY();
        BlockPos.MutableBlockPos cursor = start.mutable();
        int bottom = (int) Math.max(level.getMinY(), (long) start.getY() - maxDepth);
        for (int y = start.getY(); y >= bottom; y--) {
            cursor.setY(y);
            BlockState state = level.getBlockState(cursor);
            FluidState fluid = state.getFluidState();
            if (fluid.is(FluidTags.LAVA) || state.is(BlockTags.FIRE)) {
                return new Landing(cursor.immutable(), Integer.MAX_VALUE, true, false);
            }
            if (fluid.is(FluidTags.WATER)) {
                return new Landing(cursor.immutable(), 0, false, false);
            }
            if (state.getBlock() instanceof PowderSnowBlock) {
                return new Landing(cursor.immutable(), 0, false, true);
            }
            if (resetsFall(state)) {
                fall = 0.0;
                countFrom = y;
                continue;
            }
            if (!state.getCollisionShape(level, cursor).isEmpty()) {
                int feetY = y + 1;
                double total = fall + (countFrom - feetY);
                BlockPos feet = new BlockPos(start.getX(), feetY, start.getZ());
                boolean harmful = harmfulFloor(state);
                return new Landing(feet, harmful ? Integer.MAX_VALUE : damageOnto(entity, state, total), harmful, false);
            }
        }
        return new Landing(new BlockPos(start.getX(), level.getMinY(), start.getZ()), Integer.MAX_VALUE, true, false); // rơi ra ngoài thế giới
    }

    // Các khối gọi Entity.makeStuckInBlock (đặt lại quãng rơi) hoặc cho bám (thang, dây leo, giàn giáo...).
    public static boolean resetsFall(BlockState state) {
        Block block = state.getBlock();
        return block instanceof WebBlock || block instanceof SweetBerryBushBlock || state.is(BlockTags.CLIMBABLE)
                || CompanionNodeEvaluator.isOtherBerryBush(state);
    }

    private static boolean harmfulFloor(BlockState state) {
        Block block = state.getBlock();
        return state.is(Blocks.MAGMA_BLOCK) || state.is(Blocks.CACTUS) || state.is(BlockTags.CAMPFIRES)
                || block instanceof PointedDripstoneBlock;
    }

    // Máu mất khi rơi `fall` khối xuống khối `floor` (đúng các hàm fallOn của 26.3).
    public static int damageOnto(LivingEntity entity, BlockState floor, double fall) {
        if (entity.hasEffect(MobEffects.SLOW_FALLING) || com.tranquoc.soulfellow.compat.TrimlightCompat.landsSoftly(entity)) {
            return 0;
        }
        Block block = floor.getBlock();
        double distance = fall;
        double multiplier = 1.0;
        if (block instanceof SlimeBlock) {
            multiplier = 0.0;
        } else if (block instanceof HayBlock || block instanceof HoneyBlock) {
            multiplier = 0.2;
        } else {
            distance = fall * (1.0F - block.getFallDistanceReduction());
        }
        double power = distance + 1.0E-6 - entity.getAttributeValue(Attributes.SAFE_FALL_DISTANCE);
        return Math.max(0, Mth.floor(power * multiplier * entity.getAttributeValue(Attributes.FALL_DAMAGE_MULTIPLIER)));
    }
}
