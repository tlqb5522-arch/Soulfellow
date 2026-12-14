package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.survival.TemperatureData;
import com.tranquoc.soulfellow.survival.Thirst;
import com.tranquoc.soulfellow.survival.ThirstData;
import com.tranquoc.soulfellow.survival.ThirstHolder;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Unique;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Khát nước, thân nhiệt: gắn vào người chơi, lưu cùng dữ liệu người chơi; việc làm đói cũng làm khát;
// khát (từ 3 giọt trở xuống) thì không chạy nhanh được.
@Mixin(Player.class)
public abstract class PlayerThirstMixin implements ThirstHolder {
    @Unique
    private final ThirstData soulfellow$thirstData = new ThirstData();

    @Unique
    private final TemperatureData soulfellow$temperatureData = new TemperatureData();

    @Override
    public ThirstData soulfellow$thirst() {
        return soulfellow$thirstData;
    }

    @Override
    public TemperatureData soulfellow$temperature() {
        return soulfellow$temperatureData;
    }

    @Inject(method = "readAdditionalSaveData", at = @At("TAIL"))
    private void soulfellow$loadThirst(ValueInput input, CallbackInfo ci) {
        soulfellow$thirstData.load(input);
        soulfellow$temperatureData.load(input);
    }

    @Inject(method = "addAdditionalSaveData", at = @At("TAIL"))
    private void soulfellow$saveThirst(ValueOutput output, CallbackInfo ci) {
        soulfellow$thirstData.save(output);
        soulfellow$temperatureData.save(output);
    }

    @Inject(method = "causeFoodExhaustion", at = @At("HEAD"))
    private void soulfellow$thirstExhaustion(float amount, CallbackInfo ci) {
        Thirst.onExhaustion((Player) (Object) this, amount);
    }

    @Inject(method = "hasEnoughFoodToDoExhaustiveManoeuvres", at = @At("RETURN"), cancellable = true)
    private void soulfellow$thirstySprint(CallbackInfoReturnable<Boolean> cir) {
        Player self = (Player) (Object) this;
        if (cir.getReturnValue() && !self.getAbilities().mayfly && Thirst.applies(self) && soulfellow$thirstData.isLow()) {
            cir.setReturnValue(false);
        }
    }
}
