package com.tranquoc.soulfellow.extras.client.mixin;

import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.tranquoc.soulfellow.client.DramaticSky;
import com.tranquoc.soulfellow.client.SkyExtras;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.world.level.MoonPhase;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Bầu trời mới (DramaticSky): các lớp trời trước mặt trời / mặt trăng / sao, quầng mặt trời, thay mặt trăng.
// Cầu vồng, cực quang, sao băng: dựng hình trước lượt vẽ trời, vẽ ngay sau mặt trời / mặt trăng / sao.
@Mixin(SkyRenderer.class)
public abstract class SkyRendererMixin {
    // 26.4: render(state, renderPass, fogColor) chạy khi lượt vẽ đã mở -> dựng bộ đệm, nạp ảnh ở prepare (trước lượt vẽ).
    @Inject(method = "prepare", at = @At("HEAD"))
    private void soulfellow$prepareExtras(SkyRenderState state, CallbackInfo ci) {
        SkyExtras.prepare(state);
        DramaticSky.prepare(state);
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("HEAD"))
    private void soulfellow$drawSkyLayers(RenderPass renderPass, PoseStack poseStack, float sunAngle, float moonAngle,
            float starAngle, MoonPhase moonPhase, float rainBrightness, float starBrightness, CallbackInfo ci) {
        DramaticSky.renderLayers(renderPass, sunAngle, starAngle, rainBrightness, starBrightness);
    }

    @Inject(method = "renderSun", at = @At("HEAD"), cancellable = true)
    private void soulfellow$sun(RenderPass renderPass, float rainBrightness, PoseStack poseStack, CallbackInfo ci) {
        if (DramaticSky.renderSun(renderPass, rainBrightness, poseStack)) {
            ci.cancel(); // mặt trời của mod thay mặt trời vanilla
        }
    }

    @Inject(method = "renderStars", at = @At("HEAD"), cancellable = true)
    private void soulfellow$stars(RenderPass renderPass, float starBrightness, PoseStack poseStack, CallbackInfo ci) {
        if (DramaticSky.active()) {
            ci.cancel(); // sao vuông vanilla: trời mới đã có sao, Dải Ngân Hà
        }
    }

    @Inject(method = "renderMoon", at = @At("HEAD"), cancellable = true)
    private void soulfellow$moon(RenderPass renderPass, MoonPhase moonPhase, float rainBrightness, PoseStack poseStack,
            CallbackInfo ci) {
        if (DramaticSky.renderMoon(renderPass, moonPhase, rainBrightness, poseStack)) {
            ci.cancel(); // mặt trăng của mod thay mặt trăng vanilla
        }
    }

    @Inject(method = "renderSunMoonAndStars", at = @At("TAIL"))
    private void soulfellow$drawExtras(RenderPass renderPass, PoseStack poseStack, float sunAngle, float moonAngle,
            float starAngle, MoonPhase moonPhase, float rainBrightness, float starBrightness, CallbackInfo ci) {
        SkyExtras.render(renderPass);
    }
}
