package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.registry.ModComponents;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.world.item.ItemStack;

// Kiểu Vòng liên kết theo Ván và đá dùng khi chế tạo: "<gỗ>/<đá>", ví dụ "spruce/andesite".
// Thân vòng là vân gỗ hoà vân đá; hạt vòng bậc Gỗ là đá đó, lên bậc thì hạt thành Đồng, Sắt... (gỗ và đá giữ nguyên).
// Công thức: data/soulfellow/recipe/bond_bracelet*.json (mọi loại Ván × đá chung một nhóm trong sách công thức).
// Ảnh và mô hình: assets/soulfellow/textures/{item/bracelet, block/bracelet_ring, entity/bracelet/band, entity/bracelet/beads}.
public final class BraceletStyle {
    public static final List<String> WOODS = List.of(
            "oak", "spruce", "birch", "jungle", "acacia", "dark_oak", "mangrove", "cherry", "pale_oak", "bamboo",
            "crimson", "warped", "poplar");
    public static final List<String> STONES = List.of(
            "cobblestone", "mossy_cobblestone", "stone", "cobbled_deepslate", "andesite", "diorite", "granite", "tuff",
            "calcite", "dripstone_block", "sandstone", "red_sandstone", "smooth_basalt");
    public static final String DEFAULT = "oak/cobblestone";

    private BraceletStyle() {
    }

    // Vòng cũ (chưa có kiểu) là gỗ Sồi + Đá cuội.
    public static String of(ItemStack stack) {
        return valid(stack.getOrDefault(ModComponents.BRACELET_STYLE, DEFAULT));
    }

    public static String valid(String style) {
        if (style == null) {
            return DEFAULT;
        }
        int slash = style.indexOf('/');
        if (slash < 0 || !WOODS.contains(style.substring(0, slash)) || !STONES.contains(style.substring(slash + 1))) {
            return DEFAULT;
        }
        return style;
    }

    public static String wood(String style) {
        String s = valid(style);
        return s.substring(0, s.indexOf('/'));
    }

    public static String stone(String style) {
        String s = valid(style);
        return s.substring(s.indexOf('/') + 1);
    }

    // Tên file ảnh: "spruce_andesite".
    public static String key(String style) {
        return valid(style).replace('/', '_');
    }

    // Dòng chú thích: "Ván Vân Sam · Andesite" (tên lấy theo tên khối của game).
    public static MutableComponent describe(String style) {
        return Component.translatable("soulfellow.bracelet.tooltip.style",
                Component.translatable("block.minecraft." + wood(style) + "_planks"),
                Component.translatable("block.minecraft." + stone(style)));
    }
}
