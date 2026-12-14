package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.survival.Thirst;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.food.FoodData;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Khát nước: đang khát (từ 3 giọt trở xuống) thì không hồi máu tự nhiên dù no.
// 26.4: FoodData.tick gọi player.healNaturally(float) (26.3 là heal(float)).
@Mixin(FoodData.class)
public abstract class FoodDataThirstMixin {
    @Redirect(method = "tick", at = @At(value = "INVOKE", target = "Lnet/minecraft/server/level/ServerPlayer;healNaturally(F)V"))
    private void soulfellow$thirstyNoRegen(ServerPlayer player, float amount) {
        if (Thirst.applies(player) && Thirst.of(player).isLow()) {
            return;
        }
        player.healNaturally(amount);
    }
}