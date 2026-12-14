package com.tranquoc.soulfellow.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.tranquoc.soulfellow.client.SkyExtras;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Cầu vồng, cực quang, sao băng: dựng hình trước lượt vẽ trời, vẽ ngay sau mặt trời / mặt trăng / sao.
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    @Inject(method = "render", at = @At("HEAD"))
    private void soulfellow$prepareExtras(GpuBufferSlice skyFog, SkyRenderState state, CallbackInfo ci) {
        SkyExtras.prepare(state);
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void soulfellow$drawExtras(RenderPass renderPass, PoseStack poseStack, float sunAngle, float moonAngle,
            float starAngle, MoonPhase moonPhase, float rainBrightness, float starBrightness, CallbackInfo ci) {
        SkyExtras.render(renderPass);
    }
}
