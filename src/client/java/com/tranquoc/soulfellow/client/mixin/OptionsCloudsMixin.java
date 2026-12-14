package com.tranquoc.soulfellow.client.mixin;

import com.tranquoc.soulfellow.client.DramaticSky;
import net.minecraft.client.CloudStatus;
import net.minecraft.client.Options;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Bầu trời mới đã có mây vẽ: ẩn mây khối vanilla khi trời mới đang bật (ambient.hideVanillaClouds).
// Không đổi cài đặt của người chơi, chỉ trả "tắt mây" lúc vẽ.
@Mixin(Options.class)
public abstract class OptionsCloudsMixin {
    @Inject(method = "getCloudsType", at = @At("HEAD"), cancellable = true, require = 0)
    private void soulfellow$hideClouds(CallbackInfoReturnable<CloudStatus> cir) {
        if (DramaticSky.hidesVanillaClouds()) {
            cir.setReturnValue(CloudStatus.OFF);
        }
    }
}
