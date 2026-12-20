package com.tranquoc.soulfellow.client.screen;

import com.tranquoc.soulfellow.client.mc.McScreen;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import java.util.ArrayList;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Set;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.client.gui.screens.Screen;
import net.minecraft.client.input.KeyEvent;
import net.minecraft.client.input.MouseButtonEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;

// Màn hình Lịch Mùa Vụ: mùa hiện tại, thanh năm 96 ngày, mùa sau, và bảng cây trồng 4 mùa.
// Đọc lịch ở client (đồng hồ Overworld), nên mở ra là thấy ngay, không chờ server.
public class AlmanacScreen extends McScreen {

    private static final int PANEL_W = 300;
    private static final int ROW_H = 12;
    private static final int CELL = 8;
    private static final int WHITE = 0xFFFFFFFF;
    private static final int GRAY = 0xFFA0A0A0;
    private static final int OK_COLOR = 0xFF9FE59A;
    private static final int SLOW_COLOR = 0xFFFFD080;
    private static final int STOPPED_COLOR = 0xFFFF8A80;

    private final List<Crop> crops = new ArrayList<>();
    // Khung đang vẽ, để biết bấm chuột có ra ngoài không.
    private int panelLeft;
    private int panelTop;
    private int panelBottom;
    // Dòng đầu tiên đang hiện của bảng cây (cuộn chuột để xem hết).
    private int scroll;

    private record Crop(Block block, Component name) {
    }

    public AlmanacScreen() {
        super(Component.translatable("block.soulfellow.seasonal_almanac"));
    }

    @Override
    protected void init() {
        crops.clear();
        Set<Item> seen = new LinkedHashSet<>();
        for (Block block : CropSeasonRegistry.knownCrops()) {
            Item item = block.asItem();
            if (item != Items.AIR && seen.add(item)) {
                crops.add(new Crop(block, com.tranquoc.soulfellow.client.CropNames.of(block, new ItemStack(item).getHoverName())));
            }
        }
        // Tên trùng nhau (hai mod cùng có Ớt...) thì thêm tên mod.
        java.util.Map<String, Integer> counts = new java.util.HashMap<>();
        for (Crop crop : crops) {
            counts.merge(crop.name().getString(), 1, Integer::sum);
        }
        for (int i = 0; i < crops.size(); i++) {
            Crop crop = crops.get(i);
            if (counts.get(crop.name().getString()) > 1) {
                crops.set(i, new Crop(crop.block(), com.tranquoc.soulfellow.client.CropNames.withMod(crop.block(), crop.name())));
            }
        }
        scroll = Math.min(scroll, maxScroll());
    }

    private static int seasonColor(Season season) {
        return switch (season) {
            case SPRING -> 0xFF65B85A;
            case SUMMER -> 0xFFE8C547;
            case AUTUMN -> 0xFFD9822B;
            case WINTER -> 0xFF7FC8E8;
        };
    }

    private static int cellColor(CropSeasonRegistry.Growth growth) {
        return switch (growth) {
            case NORMAL -> 0xFF4CAF50;
            case SLOW -> 0xFFE0A13A;
            case STOPPED -> 0xFFD9443A;
        };
    }

    private static Component seasonName(Season season) {
        return Component.translatable("soulfellow.season." + season.name().toLowerCase(java.util.Locale.ROOT));
    }

    private static Component shortName(Season season) {
        return Component.translatable("soulfellow.season.short." + season.name().toLowerCase(java.util.Locale.ROOT));
    }

    private int columns() {
        return crops.size() > 8 ? 2 : 1;
    }

    private int rows() {
        return (crops.size() + columns() - 1) / columns();
    }

    // Số dòng bảng cây hiện được cùng lúc, để khung lịch vừa màn hình.
    private int visibleRows() {
        int fit = (this.height - 8 - 96 - 30) / ROW_H;
        return Math.max(3, Math.min(rows(), fit));
    }

    private int maxScroll() {
        return Math.max(0, rows() - visibleRows());
    }

    private int panelHeight() {
        return 96 + visibleRows() * ROW_H + 30;
    }

    @Override
    protected void extractScreen(final GuiGraphicsExtractor graphics) {
        if (this.minecraft == null || this.minecraft.level == null) {
            return;
        }
        var level = this.minecraft.level;
        Season season = SeasonManager.currentSeason(level);
        long worldDay = SeasonManager.worldDay(level);
        int dayOfYear = SeasonManager.dayOfYear(worldDay);
        int dayOfSeason = SeasonManager.dayOfSeason(level);
        long year = SeasonManager.year(level);

        int panelH = panelHeight();
        int left = (this.width - PANEL_W) / 2;
        int top = Math.max(4, (this.height - panelH) / 2);
        int right = left + PANEL_W;
        int cx = left + PANEL_W / 2;
        this.panelLeft = left;
        this.panelTop = top;
        this.panelBottom = top + panelH;

        graphics.fill(left, top, right, top + panelH, 0xE0101010);
        graphics.fill(left, top, right, top + 2, seasonColor(season));

        // Tiêu đề, mùa hiện tại
        graphics.centeredText(this.font, this.title.getVisualOrderText(), cx, top + 8, WHITE);
        Component current = Component.translatable("soulfellow.almanac.season_day",
                seasonName(season), dayOfSeason, SeasonManager.DAYS_PER_SEASON, year);
        graphics.centeredText(this.font, current.getVisualOrderText(), cx, top + 22, seasonColor(season));

        // Thanh năm: 4 đoạn màu theo mùa, vạch trắng là hôm nay
        int barLeft = left + 12;
        int barRight = right - 12;
        int barTop = top + 38;
        int barW = barRight - barLeft;
        for (Season s : Season.values()) {
            int x0 = barLeft + barW * s.ordinal() / 4;
            int x1 = barLeft + barW * (s.ordinal() + 1) / 4;
            graphics.fill(x0, barTop, x1 - 1, barTop + 10, s == season ? seasonColor(s) : (seasonColor(s) & 0x00FFFFFF) | 0x80000000);
            graphics.centeredText(this.font, shortName(s).getVisualOrderText(), (x0 + x1) / 2, barTop + 1, s == season ? 0xFF101010 : WHITE);
        }
        int marker = barLeft + (int) ((long) barW * dayOfYear / SeasonManager.DAYS_PER_YEAR);
        graphics.fill(marker, barTop - 3, marker + 1, barTop + 13, WHITE);

        int daysLeft = SeasonManager.DAYS_PER_SEASON - dayOfSeason;
        Component next = Component.translatable("soulfellow.almanac.next", seasonName(season.next()), daysLeft);
        graphics.centeredText(this.font, next.getVisualOrderText(), cx, top + 56, GRAY);

        // Bảng cây trồng: tên (màu theo tình trạng mùa này) + 4 ô mùa
        int tableTop = top + 74;
        int cols = columns();
        int colW = (PANEL_W - 24) / cols;
        for (int c = 0; c < cols; c++) {
            int colLeft = left + 12 + c * colW;
            int cellsLeft = colLeft + colW - 4 * (CELL + 3) - 6;
            graphics.text(this.font, Component.translatable("soulfellow.almanac.crop_header"), colLeft, tableTop, GRAY, false);
            for (Season s : Season.values()) {
                int x = cellsLeft + s.ordinal() * (CELL + 3);
                graphics.centeredText(this.font, shortName(s).getVisualOrderText(), x + CELL / 2, tableTop, s == season ? seasonColor(s) : GRAY);
            }
        }
        int rows = rows();
        int visible = visibleRows();
        for (int i = 0; i < crops.size(); i++) {
            Crop crop = crops.get(i);
            int c = i / rows;
            int r = i % rows - scroll;
            if (r < 0 || r >= visible) {
                continue;
            }
            int colLeft = left + 12 + c * colW;
            int cellsLeft = colLeft + colW - 4 * (CELL + 3) - 6;
            int y = tableTop + 14 + r * ROW_H;
            var state = crop.block().defaultBlockState();
            // Bảng nói về cây trồng ngoài trời.
            int color = switch (CropSeasonRegistry.growth(state, season, true)) {
                case NORMAL -> OK_COLOR;
                case SLOW -> SLOW_COLOR;
                case STOPPED -> STOPPED_COLOR;
            };
            graphics.text(this.font, fitName(crop.name(), cellsLeft - colLeft - 4), colLeft, y, color, false);
            for (Season s : Season.values()) {
                int x = cellsLeft + s.ordinal() * (CELL + 3);
                if (s == season) {
                    graphics.fill(x - 1, y - 1, x + CELL + 1, y + CELL + 1, WHITE);
                }
                // Cùng màu với chú thích: xanh đúng mùa, vàng lớn chậm, đỏ ngừng lớn (mùa đông ngoài trời).
                graphics.fill(x, y, x + CELL, y + CELL, cellColor(CropSeasonRegistry.growth(state, s, true)));
            }
        }

        // Thanh cuộn ở mép phải khi bảng dài hơn khung
        if (maxScroll() > 0) {
            int trackTop = tableTop + 14;
            int trackH = visible * ROW_H;
            int thumbH = Math.max(8, trackH * visible / rows);
            int thumbY = trackTop + (trackH - thumbH) * scroll / maxScroll();
            graphics.fill(right - 5, trackTop, right - 3, trackTop + trackH, 0x40FFFFFF);
            graphics.fill(right - 5, thumbY, right - 3, thumbY + thumbH, 0xC0FFFFFF);
        }

        // Chú thích
        int legendY = top + panelH - 24;
        graphics.centeredText(this.font, Component.translatable("soulfellow.almanac.legend").getVisualOrderText(), cx, legendY, GRAY);
        graphics.centeredText(this.font, Component.translatable("soulfellow.almanac.legend_roof").getVisualOrderText(), cx, legendY + 11, GRAY);

        extractDefault(graphics);
    }

    // Tên dài quá cột thì cắt bớt và thêm "…", không đè lên các ô mùa.
    private Component fitName(Component name, int maxWidth) {
        if (this.font.width(name) <= maxWidth) {
            return name;
        }
        String cut = this.font.plainSubstrByWidth(name.getString(), maxWidth - this.font.width("…"));
        return Component.literal(cut.stripTrailing() + "…");
    }

    // Cuộn chuột để xem hết bảng cây.
    @Override
    public boolean mouseScrolled(final double mouseX, final double mouseY, final double scrollX, final double scrollY) {
        if (maxScroll() > 0 && scrollY != 0) {
            scroll = Math.max(0, Math.min(maxScroll(), scroll - (int) Math.signum(scrollY) * 2));
            return true;
        }
        return super.mouseScrolled(mouseX, mouseY, scrollX, scrollY);
    }

    // Đóng bằng phím Túi đồ (E) như màn hình rương, không chỉ Esc.
    @Override
    public boolean keyPressed(final KeyEvent event) {
        if (this.minecraft != null && this.minecraft.options.keyInventory.matches(event)) {
            this.onClose();
            return true;
        }
        return super.keyPressed(event);
    }

    // Bấm chuột phải, hoặc bấm ra ngoài khung lịch, là đóng.
    @Override
    public boolean mouseClicked(final MouseButtonEvent event, final boolean doubleClick) {
        boolean outside = event.x() < this.panelLeft || event.x() > this.panelLeft + PANEL_W
                || event.y() < this.panelTop || event.y() > this.panelBottom;
        if (event.button() == 1 || outside) {
            this.onClose();
            return true;
        }
        return super.mouseClicked(event, doubleClick);
    }

    @Override
    public boolean isPauseScreen() {
        return false;
    }

    @Override
    public boolean isInGameUi() {
        return true;
    }
}
