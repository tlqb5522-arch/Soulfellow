package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import net.minecraft.core.BlockPos;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import com.tranquoc.soulfellow.network.OpenAlmanacScreenPayload;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.context.BlockPlaceContext;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.HorizontalDirectionalBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.StateDefinition;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.shapes.CollisionContext;
import net.minecraft.world.phys.shapes.Shapes;
import net.minecraft.world.phys.shapes.VoxelShape;
import net.minecraft.core.Direction;

/**
 * Wall-mounted seasonal almanac. Right-click opens the almanac screen
 * (client/screen/AlmanacScreen), which reads the world calendar on the client.
 */
public class SeasonalAlmanacBlock extends HorizontalDirectionalBlock {
    // Must match the model geometry: from [2, 0, 15] to [14, 16, 16].
    // The blockstate rotates the model by 90 degrees for each horizontal facing.
    private static final VoxelShape NORTH = BlockShape(2, 0, 15, 14, 16, 16);
    private static final VoxelShape EAST  = BlockShape(0, 0, 2, 1, 16, 14);
    private static final VoxelShape SOUTH = BlockShape(2, 0, 0, 14, 16, 1);
    private static final VoxelShape WEST  = BlockShape(15, 0, 2, 16, 16, 14);

    public SeasonalAlmanacBlock(Properties properties) {
        super(properties);
        registerDefaultState(stateDefinition.any().setValue(FACING, Direction.NORTH));
    }

    private static VoxelShape BlockShape(double x1, double y1, double z1, double x2, double y2, double z2) {
        return Shapes.box(x1 / 16.0, y1 / 16.0, z1 / 16.0, x2 / 16.0, y2 / 16.0, z2 / 16.0);
    }

    private static Component coloredSeasonName(Season season) {
        ChatFormatting color = switch (season) {
            case SPRING -> ChatFormatting.GREEN;
            case SUMMER -> ChatFormatting.YELLOW;
            case AUTUMN -> ChatFormatting.GOLD;
            case WINTER -> ChatFormatting.AQUA;
        };
        return Component.translatable("soulfellow.season." + season.name().toLowerCase())
                .withStyle(color);
    }

    @Override
    protected void createBlockStateDefinition(StateDefinition.Builder<net.minecraft.world.level.block.Block, BlockState> builder) {
        builder.add(FACING);
    }

    @Override
    public BlockState getStateForPlacement(BlockPlaceContext context) {
        return defaultBlockState().setValue(FACING, context.getHorizontalDirection().getOpposite());
    }

    @Override
    protected VoxelShape getShape(BlockState state, BlockGetter level, BlockPos pos, CollisionContext context) {
        return switch (state.getValue(FACING)) {
            case NORTH -> NORTH;
            case SOUTH -> SOUTH;
            case WEST -> WEST;
            case EAST -> EAST;
            default -> NORTH;
        };
    }

    // Bấm vào Lịch: mở màn hình lịch mùa (client tự tính theo đồng hồ thế giới).
    @Override
    protected InteractionResult useWithoutItem(BlockState state, Level level, BlockPos pos,
                                               Player player, BlockHitResult hit) {
        if (level.isClientSide()) return InteractionResult.SUCCESS;
        if (player instanceof ServerPlayer serverPlayer) {
            ServerPlayNetworking.send(serverPlayer, OpenAlmanacScreenPayload.INSTANCE);
        }
        return InteractionResult.SUCCESS;
    }
}
