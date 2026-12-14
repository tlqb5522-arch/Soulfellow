package com.tranquoc.soulfellow.client.mc;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;

// [Tương thích - bản 26.4] Vẽ trời. 26.3: RenderPipelines.END_SKY / SUNRISE_SUNSET, AbstractTexture;
// 26.4: RenderPipelines.sky(SkyParameters(SkyElement)) + subpass, TextureHandle.
// Lưu ý (cả hai bản): không tải gì lên GPU khi lượt vẽ đang mở -> loadTexture gọi ở bước chuẩn bị.
public final class McSky {
    // Pipeline trời dùng chung: SUNRISE_SUNSET (vị trí + màu, dải quạt), END_SKY (vị trí + ảnh + màu, hình tứ giác).
    public enum Element { SUNRISE_SUNSET, END_SKY }

    private static final Map<Identifier, TextureHandle> TEXTURES = new HashMap<>();

    private McSky() {
    }

    public static void usePipeline(RenderPass pass, Element element) {
        SkyRenderer.SkyElement sky = switch (element) {
            case SUNRISE_SUNSET -> SkyRenderer.SkyElement.SUNRISE_SUNSET;
            case END_SKY -> SkyRenderer.SkyElement.END_SKY;
        };
        pass.setPipeline(RenderSystem.getCompiledPipeline(
                RenderPipelines.sky(new RenderPipelines.SkyParameters(sky)), pass.activeSubpass()));
    }

    // Nạp (hoặc lấy lại sau F3+T) ảnh. Gọi ngoài lượt vẽ.
    public static void loadTexture(Identifier id) {
        TEXTURES.put(id, Minecraft.getInstance().getTextureManager().getTexture(id));
    }

    // Gắn ảnh đã nạp vào biến mẫu của pipeline. false nếu chưa nạp.
    public static boolean bindTexture(RenderPass pass, String uniform, Identifier id, GpuSampler sampler) {
        TextureHandle texture = TEXTURES.get(id);
        if (texture == null) {
            return false;
        }
        pass.setUniform(uniform, texture.textureView(), sampler);
        return true;
    }

    // Lấy mẫu mượt, lặp (ảnh trời).
    public static GpuSampler linearRepeatSampler() {
        return RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
    }
}
