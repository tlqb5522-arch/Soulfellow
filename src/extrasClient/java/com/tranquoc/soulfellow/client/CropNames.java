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
        return Language.getInstance().has(key) ? Component.translatable(key) : fallback;
    }
}
