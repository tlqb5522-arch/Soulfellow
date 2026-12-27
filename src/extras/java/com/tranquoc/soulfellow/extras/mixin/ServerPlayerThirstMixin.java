package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.survival.Thirst;
import net.minecraft.server.level.ServerPlayer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Khát nước: ra khỏi The End (tạo người chơi mới, giữ nguyên mọi thứ) thì giữ thanh nước; chết hồi sinh thì đầy lại.
@Mixin(ServerPlayer.class)
public abstract class ServerPlayerThirstMixin {
    @Inject(method = "restoreFrom", at = @At("TAIL"))
    private void soulfellow$keepThirst(ServerPlayer oldPlayer, boolean restoreAll, CallbackInfo ci) {
        if (restoreAll) {
            Thirst.of((ServerPlayer) (Object) this).copyFrom(Thirst.of(oldPlayer));
            com.tranquoc.soulfellow.survival.Temperature.of((ServerPlayer) (Object) this)
                    .copyFrom(com.tranquoc.soulfellow.survival.Temperature.of(oldPlayer));
        } else { // chết: thân nhiệt về bình thường, thời gian bảo hộ người mới vẫn giữ
            com.tranquoc.soulfellow.survival.Temperature.of((ServerPlayer) (Object) this)
                    .setNewcomerLeft(com.tranquoc.soulfellow.survival.Temperature.of(oldPlayer).newcomerLeft());
        }
    }
}
