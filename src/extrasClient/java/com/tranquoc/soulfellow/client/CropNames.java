package com.tranquoc.soulfellow.client;

import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.locale.Language;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.Block;

/**
 * Tên cây hiện trong Lịch Mùa Vụ và bảng HUD.
 * Nhiều mod Delight chưa có tiếng Việt, và lá cây ăn quả mang tên "Lá ...": Soulfellow Extras đặt
 * tên riêng theo id khối trong assets/soulfellow_extras/lang (khóa soulfellow.crop_name.&lt;namespace&gt;.&lt;path&gt;).
 * Không có tên riêng thì dùng tên của mod.
 */
public final class CropNames {
    private CropNames() {}

    public static Component of(Block block, Component fallback) {
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        String key = "soulfellow.crop_name." + id.replace(':', '.');
        return Language.getInstance().has(key) ? Component.translatable(key) : stripSeed(fallback);
    }

    // Tiếng Việt: bỏ chữ "Hạt giống" / "Hạt" ở đầu, vì bảng nói về cây, không nói về hạt. Tên tiếng Anh giữ nguyên.
    private static Component stripSeed(Component name) {
        String text = name.getString();
        String stripped = text;
        for (String prefix : new String[] {"Hạt giống ", "Hạt "}) {
            if (stripped.startsWith(prefix) && stripped.length() > prefix.length()) {
                stripped = stripped.substring(prefix.length());
                stripped = Character.toUpperCase(stripped.charAt(0)) + stripped.substring(1);
                break;
            }
        }
        return stripped.equals(text) ? name : Component.literal(stripped);
    }

    /** Hai cây khác mod mà trùng tên thì thêm tên mod vào sau cho dễ phân biệt. */
    public static Component withMod(Block block, Component name) {
        String namespace = BuiltInRegistries.BLOCK.getKey(block).toString().split(":")[0];
        String mod = net.fabricmc.loader.api.FabricLoader.getInstance().getModContainer(namespace)
                .map(c -> c.getMetadata().getName()).orElse(namespace);
        return Component.literal(name.getString() + " (" + mod + ")");
    }
}
