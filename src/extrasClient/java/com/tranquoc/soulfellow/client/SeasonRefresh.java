package com.tranquoc.soulfellow.client;

import net.minecraft.client.Minecraft;

// Sang mùa mới (hoặc bật / tắt màu theo mùa): xóa bộ nhớ màu quần xã rồi vẽ lại khung cảnh như phím F3+A,
// để cỏ, lá đổi màu ngay.
public final class SeasonRefresh {
    private SeasonRefresh() {}

    public static void refresh(Minecraft client) {
        if (client.level == null) {
            return;
        }
        SeasonTint.clear();
        client.level.clearTintCaches();
        client.levelExtractor.allChanged();
    }
}
