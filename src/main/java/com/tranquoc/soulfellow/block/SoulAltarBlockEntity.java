package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModBlocks;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;

// Bàn tế linh hồn: giữa bàn đặt Vòng liên kết.
// A4c2: giữ trạng thái nghi lễ đang chạy. Không lưu xuống đĩa: unload giữa chừng thì nghi lễ bắt đầu lại, không mất đồ.
// Bước 2: soulTier = bậc của vòng đang chứa linh hồn trên bàn (0: không có). Chỉ gửi xuống client để hiện gợi ý trên bệ.
// Thêm: conditionHint = điều kiện môi trường còn thiếu (Lửa trại, ban đêm, Neo hồi sinh...), hiện chữ trên Bàn tế.
public class SoulAltarBlockEntity extends SoulItemHolderBlockEntity {
    int checkCooldown;
    int ritualTicks = -1; // -1: không có nghi lễ
    int ritualTier;
    UUID ritualCompanion;
    private int soulTier;
    // Điều kiện môi trường còn thiếu (câu báo của SoulRitual.missingCondition); "" = đủ. Gửi xuống client để hiện trên Bàn tế.
    private String conditionHint = "";

    public SoulAltarBlockEntity(final BlockPos pos, final BlockState state) {
        super(ModBlocks.SOUL_ALTAR_ENTITY, pos, state);
    }

    public boolean isRitualRunning() {
        return ritualTicks >= 0;
    }

    public int getSoulTier() {
        return soulTier;
    }

    void setSoulTier(int tier) {
        if (this.soulTier != tier) {
            this.soulTier = tier;
            markUpdated();
        }
    }

    public String getConditionHint() {
        return conditionHint;
    }

    void setConditionHint(String hint) {
        String value = hint == null ? "" : hint;
        if (!this.conditionHint.equals(value)) {
            this.conditionHint = value;
            markUpdated();
        }
    }

    void resetRitual() {
        ritualTicks = -1;
        ritualTier = 0;
        ritualCompanion = null;
        checkCooldown = 0;
    }

    @Override
    protected void loadAdditional(final ValueInput input) {
        super.loadAdditional(input);
        this.soulTier = input.getIntOr("SoulTier", 0);
        this.conditionHint = input.getStringOr("ConditionHint", "");
    }

    @Override
    public CompoundTag getUpdateTag(final HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        tag.putInt("SoulTier", this.soulTier);
        tag.putString("ConditionHint", this.conditionHint);
        return tag;
    }

    // Phá Bàn tế: 4 bệ xung quanh tắt sáng.
    @Override
    public void preRemoveSideEffects(final BlockPos pos, final BlockState state) {
        super.preRemoveSideEffects(pos, state);
        if (this.level instanceof ServerLevel serverLevel) {
            for (SoulRitual.Role role : SoulRitual.Role.values()) {
                SoulRitual.setAwake(serverLevel, role.pedestalPos(pos), false);
            }
        }
    }
}
