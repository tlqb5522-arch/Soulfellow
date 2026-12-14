package com.tranquoc.soulfellow.client.mc;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.textures.AddressMode;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.RenderPipelines;
import net.minecraft.client.renderer.texture.AbstractTexture;
import net.minecraft.resources.Identifier;

// [Tương thích - bản 26.3] Vẽ trời. 26.3: RenderPipelines.END_SKY / SUNRISE_SUNSET, AbstractTexture;
// 26.4: RenderPipelines.sky(SkyParameters(SkyElement)) + subpass, TextureHandle.
// Lưu ý (cả hai bản): không tải gì lên GPU khi lượt vẽ đang mở -> loadTexture gọi ở bước chuẩn bị.
public final class McSky {
    // Pipeline trời dùng chung: SUNRISE_SUNSET (vị trí + màu, dải quạt), END_SKY (vị trí + ảnh + màu, hình tứ giác).
    public enum Element { SUNRISE_SUNSET, END_SKY }

    private static final Map<Identifier, AbstractTexture> TEXTURES = new HashMap<>();

    private McSky() {
    }

    public static void usePipeline(RenderPass pass, Element element) {
        pass.setPipeline(RenderSystem.getCompiledPipeline(switch (element) {
            case SUNRISE_SUNSET -> RenderPipelines.SUNRISE_SUNSET;
            case END_SKY -> RenderPipelines.END_SKY;
        }));
    }

    // Nạp (hoặc lấy lại sau F3+T) ảnh. Gọi ngoài lượt vẽ.
    public static void loadTexture(Identifier id) {
        TEXTURES.put(id, Minecraft.getInstance().getTextureManager().getTexture(id));
    }

    // Gắn ảnh đã nạp vào biến mẫu của pipeline. false nếu chưa nạp.
    public static boolean bindTexture(RenderPass pass, String uniform, Identifier id, GpuSampler sampler) {
        AbstractTexture texture = TEXTURES.get(id);
        if (texture == null) {
            return false;
        }
        pass.setUniform(uniform, texture.getTextureView(), sampler);
        return true;
    }

    // Lấy mẫu mượt, lặp (ảnh trời).
    public static GpuSampler linearRepeatSampler() {
        return RenderSystem.getSamplerCache().getSampler(AddressMode.REPEAT, AddressMode.REPEAT,
                FilterMode.LINEAR, FilterMode.LINEAR, false);
    }
}
