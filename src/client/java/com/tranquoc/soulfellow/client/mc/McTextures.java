package com.tranquoc.soulfellow.client.mc;

import com.mojang.blaze3d.platform.NativeImage;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.DynamicTexture;
import net.minecraft.resources.Identifier;

// [Tương thích - bản 26.3] Ảnh tự nạp từ file (áo choàng). 26.3: DynamicTexture; 26.4: TextureResources +
// ExternalTextureProvider. registerImage nhận quyền sở hữu `image` (bên gọi KHÔNG đóng ảnh).
public final class McTextures {
    private McTextures() {
    }

    public static void registerImage(Identifier id, String debugName, NativeImage image) {
        Minecraft.getInstance().getTextureManager().register(id, new DynamicTexture(() -> debugName, image));
    }

    // Bỏ mọi ảnh đã nạp qua registerImage (26.3: để TextureManager tự giữ như trước).
    public static void releaseAll() {
    }
}
