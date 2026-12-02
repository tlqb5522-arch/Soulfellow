package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.registry.ModBlocks;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.RandomSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityTicker;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;

// A4c1: Bàn tế linh hồn — nền đá hai bậc, trụ thô khắc phù văn, mặt bàn cao chứa "hồ linh hồn",
// bốn cụm nến xương cháy lửa linh hồn ở bốn góc. Đặt Vòng liên kết vào chậu: vòng lơ lửng, xoay.
// A4c2: Bàn tế tick phía server để chạy nghi lễ hồi sinh (SoulRitual).
public class SoulAltarBlock extends Block implements EntityBlock {
    // Khớp mô hình trùng tu: mặt bàn cao tới 21.5/16 (giống hàng rào cao hơn 1 khối).
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 5, 16),
            Block.box(2.5, 5, 2.5, 13.5, 16, 13.5),
            Block.box(1, 16, 1, 15, 18.5, 15),
            Block.box(0.5, 18.5, 0.5, 15.5, 21.5, 15.5));

    // Đỉnh ngọn lửa của các cây nến đang cháy: {x, y, z} theo pixel (khớp soul_altar.json).
    private static final double[][] CANDLE_TIPS = {
            {0.2, 8.4, 0.2}, {15.8, 9.2, 0.2}, {15.8, 8.0, 15.8}, {0.2, 9.6, 15.8},
            {1.85, 5.9, -0.05}, {16.05, 6.4, 1.85}, {14.15, 5.5, 16.05}, {-0.05, 6.9, 14.15}};
    private static final double POOL_Y = 20.6 / 16.0;
    private static final double ORB_Y = 23.5 / 16.0;

    public SoulAltarBlock(final Properties properties) {
        super(properties);
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(final ItemStack itemStack, final BlockState state, final Level level, final BlockPos pos,
                                          final Player player, final InteractionHand hand, final BlockHitResult hitResult) {
        if (!(itemStack.getItem() instanceof BondBraceletItem)
                || !(level.getBlockEntity(pos) instanceof SoulAltarBlockEntity altar) || !altar.isEmpty()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (!level.isClientSide()) {
            altar.setItem(itemStack.consumeAndReturn(1, player));
            level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.7F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos,
                                               final Player player, final BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof SoulAltarBlockEntity altar) || altar.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            SoulPedestalBlock.giveBack(player, altar.takeItem());
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1.0F, 0.8F);
        }
        return InteractionResult.SUCCESS;
    }

    // Lửa nến lập lòe; hồ linh hồn luôn tỏa hơi lửa nhẹ và hạt hồn quanh viên hồn lơ lửng.
    // Có vòng trên bàn thì hồn bốc lên dày hơn.
    @Override
    public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
        double x = pos.getX();
        double y = pos.getY();
        double z = pos.getZ();
        if (random.nextInt(3) == 0) {
            double[] tip = CANDLE_TIPS[random.nextInt(CANDLE_TIPS.length)];
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x + tip[0] / 16.0, y + tip[1] / 16.0, z + tip[2] / 16.0,
                    0.0, 0.005, 0.0);
        }
        // Hơi lửa linh hồn bốc lên từ mặt hồ (kể cả khi bàn trống).
        if (random.nextInt(2) == 0) {
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, x + 0.2 + random.nextDouble() * 0.6, y + POOL_Y,
                    z + 0.2 + random.nextDouble() * 0.6, 0.0, 0.01 + random.nextDouble() * 0.01, 0.0);
        }
        // Đốm hồn trôi quanh viên hồn lơ lửng.
        if (random.nextInt(6) == 0) {
            double angle = random.nextDouble() * Math.PI * 2.0;
            level.addParticle(ParticleTypes.SOUL, x + 0.5 + Math.cos(angle) * 0.25, y + ORB_Y,
                    z + 0.5 + Math.sin(angle) * 0.25, 0.0, 0.015, 0.0);
        }
        boolean hasBracelet = level.getBlockEntity(pos) instanceof SoulAltarBlockEntity altar && !altar.isEmpty();
        if (hasBracelet && random.nextInt(2) == 0) {
            level.addParticle(ParticleTypes.SOUL, x + 0.3 + random.nextDouble() * 0.4, y + POOL_Y + 0.05,
                    z + 0.3 + random.nextDouble() * 0.4, 0.0, 0.03, 0.0);
        }
    }

    @Override
    @SuppressWarnings("unchecked")
    public <T extends BlockEntity> BlockEntityTicker<T> getTicker(final Level level, final BlockState state, final BlockEntityType<T> type) {
        if (level.isClientSide() || type != ModBlocks.SOUL_ALTAR_ENTITY) {
            return null;
        }
        return (BlockEntityTicker<T>) (BlockEntityTicker<SoulAltarBlockEntity>) (tickLevel, tickPos, tickState, altar) ->
                SoulRitual.tick((ServerLevel) tickLevel, tickPos, altar);
    }

    @Override
    public BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
        return new SoulAltarBlockEntity(pos, state);
    }
}
