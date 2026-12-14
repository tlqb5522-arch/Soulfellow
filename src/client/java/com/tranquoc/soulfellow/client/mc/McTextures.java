package com.tranquoc.soulfellow.client.mc;

import com.mojang.blaze3d.platform.NativeImage;
import java.util.HashMap;
import java.util.Map;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.texture.ExternalTextureProvider;
import net.minecraft.client.renderer.texture.TextureResources;
import net.minecraft.resources.Identifier;

// [Tương thích - bản 26.4] Ảnh tự nạp từ file (áo choàng). 26.3: DynamicTexture; 26.4: TextureResources +
// ExternalTextureProvider (cùng cách game nạp skin tải về). registerImage nhận quyền sở hữu `image`.
public final class McTextures {
    // 26.4: texture tự nạp phải tự giải phóng.
    private static final Map<Identifier, TextureResources> LOADED = new HashMap<>();

    private McTextures() {
    }

    public static void registerImage(Identifier id, String debugName, NativeImage image) {
        try (image) {
            TextureResources texture = TextureResources.from2dImage(() -> debugName, image);
            Minecraft.getInstance().getTextureManager().registerProvider(id, new ExternalTextureProvider(texture));
            TextureResources old = LOADED.put(id, texture);
            if (old != null) {
                old.close();
            }
        }
    }

    // Bỏ mọi ảnh đã nạp qua registerImage.
    public static void releaseAll() {
        LOADED.forEach((id, texture) -> {
            Minecraft.getInstance().getTextureManager().release(id);
            texture.close();
        });
        LOADED.clear();
    }
}
