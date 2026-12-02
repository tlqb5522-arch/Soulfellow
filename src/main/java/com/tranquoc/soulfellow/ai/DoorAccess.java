package com.tranquoc.soulfellow.ai;

import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.FenceGateBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.WoodType;
import net.minecraft.world.level.gameevent.GameEvent;

// A8a: mở / đóng cửa bằng tay như người chơi.
// - Cửa gỗ (mọi loại mở được bằng tay) và Cổng rào: mở được.
// - Cửa sắt: không mở bằng tay; chỉ đi qua khi đang có tín hiệu redstone (đã mở sẵn).
public final class DoorAccess {

    private DoorAccess() {
    }

    // Cửa / cổng đang đóng mà Companion tự mở được.
    public static boolean isClosedOpenable(BlockState state) {
        if (state.getBlock() instanceof DoorBlock door) {
            return door.type().canOpenByHand() && !state.getValue(DoorBlock.OPEN);
        }
        if (state.getBlock() instanceof FenceGateBlock) {
            return !state.getValue(FenceGateBlock.OPEN);
        }
        return false;
    }

    // Mở hoặc đóng. Trả về false nếu không phải cửa mở được bằng tay.
    public static boolean setOpen(Mob mob, BlockPos pos, boolean open) {
        Level level = mob.level();
        BlockState state = level.getBlockState(pos);
        if (state.getBlock() instanceof DoorBlock door) {
            if (!door.type().canOpenByHand()) {
                return false;
            }
            door.setOpen(mob, level, state, pos, open);
            return true;
        }
        if (state.getBlock() instanceof FenceGateBlock) {
            if (state.getValue(FenceGateBlock.OPEN) == open) {
                return true;
            }
            BlockState updated = state.setValue(FenceGateBlock.OPEN, open);
            if (open) {
                // Như FenceGateBlock.useWithoutItem: cổng mở ra phía trước mặt người mở.
                Direction facing = mob.getDirection();
                if (state.getValue(FenceGateBlock.FACING) == facing.getOpposite()) {
                    updated = updated.setValue(FenceGateBlock.FACING, facing);
                }
            }
            level.setBlock(pos, updated, 10);
            // Loại gỗ của cổng không đọc được từ ngoài nên dùng tiếng Cổng rào gỗ sồi.
            level.playSound(mob, pos, open ? WoodType.OAK.fenceGateOpen() : WoodType.OAK.fenceGateClose(),
                    SoundSource.BLOCKS, 1.0F, level.getRandom().nextFloat() * 0.1F + 0.9F);
            level.gameEvent(mob, open ? GameEvent.BLOCK_OPEN : GameEvent.BLOCK_CLOSE, pos);
            return true;
        }
        return false;
    }
}
