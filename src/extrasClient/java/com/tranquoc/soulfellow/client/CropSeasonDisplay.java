package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.client.mc.McGui;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import net.minecraft.client.Minecraft;
import net.minecraft.client.gui.GuiGraphicsExtractor;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.BlockHitResult;

/**
 * Displays agricultural season information for the crop currently under the crosshair.
 * Client-only: registered from SoulfellowClient.
 */
public final class CropSeasonDisplay {
    private CropSeasonDisplay() {}

    public static void register() {
        McGui.addHud(Soulfellow.id("crop_season_hud"), CropSeasonDisplay::render);
    }

    private static void render(GuiGraphicsExtractor graphics) {
        Minecraft client = Minecraft.getInstance();
        if (client.player == null || client.level == null || client.gui.hud.isHidden()
                || !(client.hitResult instanceof BlockHitResult hit)
                || hit.getType() != net.minecraft.world.phys.HitResult.Type.BLOCK) {
            return;
        }

        BlockPos pos = hit.getBlockPos();
        BlockState state = client.level.getBlockState(pos);
        // Use the season tags as the source of truth instead of CropBlock class checks.
        // MelonStemBlock and PumpkinStemBlock are not CropBlock instances, but
        // they are seasonal crops and must receive the same HUD information.
        if (!CropSeasonRegistry.isKnown(state)) {
            if (CropSeasonRegistry.isUnlistedCrop(state)) {
                renderUnlisted(graphics, client, state);
            }
            return;
        }

        Season season = SeasonManager.currentSeason(client.level);
        CropSeasonRegistry.Growth growth = CropSeasonRegistry.growth(client.level, pos, state);
        boolean inSeason = growth == CropSeasonRegistry.Growth.NORMAL;
        Component cropName = CropNames.of(state.getBlock(), state.getBlock().getName());
        Component seasonName = Component.translatable("soulfellow.season." + season.name().toLowerCase());
        // Mùa Đông: cây trái mùa ngoài trời ngừng lớn; dưới mái che vẫn lớn chậm.
        String statusKey = switch (growth) {
            case NORMAL -> "soulfellow.almanac.crop_ok";
            case SLOW -> season == Season.WINTER ? "soulfellow.almanac.crop_roofed" : "soulfellow.almanac.crop_slow";
            case STOPPED -> "soulfellow.almanac.crop_stopped";
        };
        Component status = Component.translatable(statusKey);
        int accent = switch (growth) {
            case NORMAL -> 0xFF65B85A;
            case SLOW -> 0xFFE0A13A;
            case STOPPED -> 0xFFE05A4A;
        };
        int textColor = switch (growth) {
            case NORMAL -> 0xFF9FE59A;
            case SLOW -> 0xFFFFD080;
            case STOPPED -> 0xFFFF8A80;
        };

        int centerX = graphics.guiWidth() / 2;
        int top = graphics.guiHeight() / 2 + 18;
        Component statusLine = Component.translatable("soulfellow.almanac.hud_status", seasonName, status);
        // Dòng 3: các mùa trồng của cây này (cây quanh năm ghi "quanh năm").
        Component seasonsLine = CropSeasonRegistry.isSeasonTagged(state)
                ? Component.translatable("soulfellow.almanac.hud_seasons", seasonList(CropSeasonRegistry.seasonsFor(state)))
                : Component.translatable("soulfellow.almanac.hud_year_round");
        int width = Math.max(150, Math.max(client.font.width(cropName),
                Math.max(client.font.width(statusLine), client.font.width(seasonsLine))) + 20);
        int left = centerX - width / 2;

        graphics.fill(left, top, left + width, top + 49, 0xB0000000);
        graphics.fill(left, top, left + width, top + 1, accent);
        graphics.centeredText(client.font, cropName.getVisualOrderText(), centerX, top + 5, 0xFFFFFFFF);
        graphics.centeredText(client.font, statusLine.getVisualOrderText(), centerX, top + 20, textColor);
        graphics.centeredText(client.font, seasonsLine.getVisualOrderText(), centerX, top + 33, 0xFFB8B8B8);
    }

    // Cây của mod chưa có trong lịch mùa: vẫn hiện bảng (viền xám) để biết cây lớn quanh năm như thường.
    private static void renderUnlisted(GuiGraphicsExtractor graphics, Minecraft client, BlockState state) {
        Component cropName = CropNames.of(state.getBlock(), state.getBlock().getName());
        Component line = Component.translatable("soulfellow.almanac.hud_unlisted");
        int centerX = graphics.guiWidth() / 2;
        int top = graphics.guiHeight() / 2 + 18;
        int width = Math.max(150, Math.max(client.font.width(cropName), client.font.width(line)) + 20);
        int left = centerX - width / 2;
        graphics.fill(left, top, left + width, top + 38, 0xB0000000);
        graphics.fill(left, top, left + width, top + 1, 0xFF8A8A8A);
        graphics.centeredText(client.font, cropName.getVisualOrderText(), centerX, top + 5, 0xFFFFFFFF);
        graphics.centeredText(client.font, line.getVisualOrderText(), centerX, top + 20, 0xFFB8B8B8);
    }

    private static Component seasonList(java.util.List<Season> seasons) {
        net.minecraft.network.chat.MutableComponent out = Component.empty();
        for (int i = 0; i < seasons.size(); i++) {
            if (i > 0) {
                out.append(" · ");
            }
            out.append(Component.translatable("soulfellow.season." + seasons.get(i).name().toLowerCase()));
        }
        return out;
    }
}
