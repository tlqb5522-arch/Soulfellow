package com.tranquoc.soulfellow.extras.client.mixin;

import com.tranquoc.soulfellow.client.DramaticSky;
import net.minecraft.client.renderer.CloudRenderer;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Bầu trời mới đã có mây vẽ: không vẽ mây khối vanilla khi trời mới đang bật (ambient.hideVanillaClouds).
// Chặn cả hai đường vẽ: trong suốt kiểu cũ (render) và OIT (renderOit). Không đổi cài đặt mây của người chơi.
@Mixin(CloudRenderer.class)
public abstract class CloudRendererMixin {
    @Inject(method = {
            "render(Lnet/minecraft/client/CloudStatus;Lcom/mojang/renderpearl/api/commands/RenderPass;)V",
            "renderOit"
    }, at = @At("HEAD"), cancellable = true)
    private void soulfellow$hideClouds(CallbackInfo ci) {
        if (DramaticSky.hidesVanillaClouds()) {
            ci.cancel();
        }
    }
}
