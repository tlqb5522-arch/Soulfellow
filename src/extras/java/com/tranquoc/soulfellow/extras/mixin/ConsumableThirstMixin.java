package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.survival.Temperature;
import com.tranquoc.soulfellow.survival.Thirst;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.Level;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Khát nước: uống / ăn xong món có nước thì hồi nước (trước khi món bị trừ khỏi tay).
@Mixin(Consumable.class)
public abstract class ConsumableThirstMixin {
    // No (hoặc độ khó Yên bình, thanh đói không giảm) mà đang khát: vẫn ăn được món có nước (Dưa hấu, Súp...); đang nóng thì ăn được kem.
    @Inject(method = "canConsume", at = @At("RETURN"), cancellable = true)
    private void soulfellow$eatForWater(LivingEntity user, ItemStack stack, CallbackInfoReturnable<Boolean> cir) {
        if (!cir.getReturnValue() && user instanceof Player player && (Thirst.canDrinkFrom(player, stack) || Temperature.canCoolWith(player, stack))) {
            cir.setReturnValue(true);
        }
    }

    @Inject(method = "onConsume", at = @At("HEAD"))
    private void soulfellow$hydrate(Level level, LivingEntity user, ItemStack stack, CallbackInfoReturnable<ItemStack> cir) {
        if (user instanceof Player player) {
            Thirst.onConsumed(player, stack);
            if (!level.isClientSide()) {
                Temperature.onConsumed(Temperature.of(player), stack);
            }
        }
    }
}
