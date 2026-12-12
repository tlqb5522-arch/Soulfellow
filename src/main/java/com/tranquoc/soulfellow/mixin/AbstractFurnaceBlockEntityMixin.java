package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.ai.CompanionSmelting;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.AbstractFurnaceBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Nung nhanh: chia thời gian nung theo công thức (kể cả công thức của mod khác) cho một hệ số, chỉ ở Lò nung,
// Lò luyện kim, Lò hun khói vanilla (xem CompanionSmelting.speed). Lò nung vẫn chậm bằng nửa hai lò kia như vanilla.
// Nhiên liệu mỗi món vẫn như vanilla (1 Than nung 8 món): nung xong món nào thì trừ nốt phần nhiên liệu lẽ ra món đó
// đốt trong thời gian nung gốc.
@Mixin(AbstractFurnaceBlockEntity.class)
public abstract class AbstractFurnaceBlockEntityMixin {
    @Shadow private int litTimeRemaining;
    @Shadow private int cookingTimer;
    @Shadow private int cookingTotalTime;

    @Unique
    private static int soulfellow$inputBefore;
    @Unique
    private int soulfellow$fastTotal = -1;    // cookingTotalTime mình đã rút xuống
    @Unique
    private int soulfellow$vanillaTotal;      // thời gian nung gốc tương ứng

    @Inject(method = "serverTick", at = @At("HEAD"))
    private static void soulfellow$before(ServerLevel level, BlockPos pos, BlockState state,
                                          AbstractFurnaceBlockEntity furnace, CallbackInfo ci) {
        soulfellow$inputBefore = furnace.getItem(0).getCount();
    }

    @Inject(method = "serverTick", at = @At("TAIL"))
    private static void soulfellow$fast(ServerLevel level, BlockPos pos, BlockState state,
                                        AbstractFurnaceBlockEntity furnace, CallbackInfo ci) {
        double speed = CompanionSmelting.speed(level, pos, furnace);
        if (speed <= 1.0) {
            return;
        }
        AbstractFurnaceBlockEntityMixin self = (AbstractFurnaceBlockEntityMixin) (Object) furnace;
        // cookingTotalTime khác số mình đặt: vanilla vừa đặt lại theo công thức (món mới, đổi đồ, châm lửa lại).
        boolean fresh = self.cookingTotalTime != self.soulfellow$fastTotal;
        int vanilla = fresh ? self.cookingTotalTime : self.soulfellow$vanillaTotal;
        int fast = Math.max(1, (int) Math.ceil(vanilla / speed));
        // Vừa nung xong một món: trừ phần nhiên liệu còn lại của thời gian nung gốc.
        boolean burned = furnace.getItem(0).getCount() < soulfellow$inputBefore && self.cookingTimer == 0;
        if (burned && self.litTimeRemaining > 0 && vanilla > fast) {
            // Giữ ít nhất 1 để tick sau vanilla tự tắt lò (đổi LIT) hoặc châm nhiên liệu mới như thường.
            self.litTimeRemaining = Math.max(1, self.litTimeRemaining - (vanilla - fast));
        }
        if (fresh && vanilla > fast) {
            self.cookingTimer = Math.min(fast - 1, self.cookingTimer * fast / vanilla);
            self.cookingTotalTime = fast;
            self.soulfellow$fastTotal = fast;
            self.soulfellow$vanillaTotal = vanilla;
        }
    }
}
