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

// A4c1: Bàn tế linh hồn — bệ đá đen hai tầng, trụ khắc phù văn phát sáng, chậu "hồ linh hồn" trên đỉnh,
// bốn ngọn nến xương cháy lửa linh hồn ở bốn góc. Đặt Vòng liên kết vào chậu: vòng lơ lửng, xoay.
// A4c2: Bàn tế tick phía server để chạy nghi lễ hồi sinh (SoulRitual).
public class SoulAltarBlock extends Block implements EntityBlock {
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(0, 0, 0, 16, 3, 16),
            Block.box(2, 3, 2, 14, 5, 14),
            Block.box(5, 5, 5, 11, 10, 11),
            Block.box(3, 10, 3, 13, 14, 13));
    private static final double[][] CANDLE_TIPS = {{2, 2}, {14, 2}, {2, 14}, {14, 14}};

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

    // Lửa linh hồn lập lòe trên bốn ngọn nến; có vòng trên bàn thì hồn bốc lên từ chậu.
    @Override
    public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
        if (random.nextInt(4) == 0) {
            double[] tip = CANDLE_TIPS[random.nextInt(CANDLE_TIPS.length)];
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + tip[0] / 16.0, pos.getY() + 9.8 / 16.0,
                    pos.getZ() + tip[1] / 16.0, 0.0, 0.005, 0.0);
        }
        if (level.getBlockEntity(pos) instanceof SoulAltarBlockEntity altar && !altar.isEmpty() && random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.SOUL, pos.getX() + 0.3 + random.nextDouble() * 0.4, pos.getY() + 0.85,
                    pos.getZ() + 0.3 + random.nextDouble() * 0.4, 0.0, 0.03, 0.0);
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
