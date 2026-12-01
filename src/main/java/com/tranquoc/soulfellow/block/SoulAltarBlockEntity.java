package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.block.state.BlockState;

// Bàn tế linh hồn: giữa bàn đặt Vòng liên kết.
// A4c2: giữ trạng thái nghi lễ đang chạy. Không lưu xuống đĩa: unload giữa chừng thì nghi lễ bắt đầu lại, không mất đồ.
public class SoulAltarBlockEntity extends SoulItemHolderBlockEntity {
    int checkCooldown;
    int ritualTicks = -1; // -1: không có nghi lễ
    int ritualTier;
    UUID ritualCompanion;

    public SoulAltarBlockEntity(final BlockPos pos, final BlockState state) {
        super(ModBlocks.SOUL_ALTAR_ENTITY, pos, state);
    }

    public boolean isRitualRunning() {
        return ritualTicks >= 0;
    }

    void resetRitual() {
        ritualTicks = -1;
        ritualTier = 0;
        ritualCompanion = null;
        checkCooldown = 0;
    }
}
