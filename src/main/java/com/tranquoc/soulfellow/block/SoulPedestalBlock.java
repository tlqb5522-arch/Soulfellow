package com.tranquoc.soulfellow.block;

import net.minecraft.core.BlockPos;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.EntityBlock;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.level.block.state.properties.BooleanProperty;

// A4c1: Bệ hiến tế. Chuột phải bằng đồ: đặt một món lên bệ. Tay không (hoặc bệ đã có đồ): lấy lại.
// Bước 2: LIT = bệ "thức tỉnh" (đặt đúng lễ vật khi Bàn tế giữ vòng chứa linh hồn). Bàn tế bật/tắt LIT.
public class SoulPedestalBlock extends Block implements EntityBlock {
    public static final BooleanProperty LIT = BlockStateProperties.LIT;
    private static final VoxelShape SHAPE = Shapes.or(
            Block.box(3, 0, 3, 13, 2, 13),
            Block.box(5, 2, 5, 11, 11, 11),
            Block.box(3, 11, 3, 13, 13, 13));

    public SoulPedestalBlock(final Properties properties) {
        super(properties);
        this.registerDefaultState(this.stateDefinition.any().setValue(LIT, false));
    }

    @Override
    protected void createBlockStateDefinition(final StateDefinition.Builder<Block, BlockState> builder) {
        builder.add(LIT);
    }

    // Bệ thức tỉnh: lửa linh hồn lập lòe trên mặt bệ, thỉnh thoảng có hồn bay lên.
    @Override
    public void animateTick(final BlockState state, final Level level, final BlockPos pos, final RandomSource random) {
        if (!state.getValue(LIT)) {
            return;
        }
        if (random.nextInt(3) == 0) {
            level.addParticle(ParticleTypes.SOUL_FIRE_FLAME, pos.getX() + 0.25 + random.nextDouble() * 0.5,
                    pos.getY() + 13.2 / 16.0, pos.getZ() + 0.25 + random.nextDouble() * 0.5, 0.0, 0.01, 0.0);
        }
        if (random.nextInt(8) == 0) {
            level.addParticle(ParticleTypes.SOUL, pos.getX() + 0.5, pos.getY() + 0.9, pos.getZ() + 0.5, 0.0, 0.02, 0.0);
        }
    }

    @Override
    protected VoxelShape getShape(final BlockState state, final BlockGetter level, final BlockPos pos, final CollisionContext context) {
        return SHAPE;
    }

    @Override
    protected InteractionResult useItemOn(final ItemStack itemStack, final BlockState state, final Level level, final BlockPos pos,
                                          final Player player, final InteractionHand hand, final BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof SoulPedestalBlockEntity pedestal) || !pedestal.isEmpty() || itemStack.isEmpty()) {
            return InteractionResult.TRY_WITH_EMPTY_HAND;
        }
        if (!level.isClientSide()) {
            pedestal.setItem(itemStack.consumeAndReturn(1, player));
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_ADD_ITEM, SoundSource.BLOCKS, 1.0F, 0.8F);
        }
        return InteractionResult.SUCCESS;
    }

    @Override
    protected InteractionResult useWithoutItem(final BlockState state, final Level level, final BlockPos pos,
                                               final Player player, final BlockHitResult hitResult) {
        if (!(level.getBlockEntity(pos) instanceof SoulPedestalBlockEntity pedestal) || pedestal.isEmpty()) {
            return InteractionResult.PASS;
        }
        if (!level.isClientSide()) {
            giveBack(player, pedestal.takeItem());
            level.playSound(null, pos, SoundEvents.ITEM_FRAME_REMOVE_ITEM, SoundSource.BLOCKS, 1.0F, 0.8F);
        }
        return InteractionResult.SUCCESS;
    }

    static void giveBack(final Player player, final ItemStack stack) {
        if (!player.getInventory().add(stack) && player.level() instanceof ServerLevel serverLevel) {
            player.spawnAtLocation(serverLevel, stack); // túi đầy: thả xuống chỗ người chơi
        }
    }

    @Override
    public BlockEntity newBlockEntity(final BlockPos pos, final BlockState state) {
        return new SoulPedestalBlockEntity(pos, state);
    }
}
