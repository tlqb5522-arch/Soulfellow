package com.tranquoc.soulfellow.client;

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
import net.fabricmc.fabric.api.client.rendering.v1.hud.HudElementRegistry;

/**
 * Displays agricultural season information for the crop currently under the crosshair.
 * Client-only: registered from SoulfellowClient.
 */
public final class CropSeasonDisplay {
    private CropSeasonDisplay() {}

    public static void register() {
        HudElementRegistry.addLast(Soulfellow.id("crop_season_hud"), CropSeasonDisplay::render);
    }

    private static void render(GuiGraphicsExtractor graphics, net.minecraft.client.DeltaTracker deltaTracker) {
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
            return;
        }

        Season season = SeasonManager.currentSeason(client.level);
        CropSeasonRegistry.Growth growth = CropSeasonRegistry.growth(client.level, pos, state);
        boolean inSeason = growth == CropSeasonRegistry.Growth.NORMAL;
        Component cropName = state.getBlock().getName();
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
        int width = Math.max(150, Math.max(client.font.width(cropName), client.font.width(statusLine)) + 20);
        int left = centerX - width / 2;

        graphics.fill(left, top, left + width, top + 38, 0xB0000000);
        graphics.fill(left, top, left + width, top + 1, accent);
        graphics.centeredText(client.font, cropName.getVisualOrderText(), centerX, top + 5, 0xFFFFFFFF);
        graphics.centeredText(client.font, statusLine.getVisualOrderText(), centerX, top + 20, textColor);
    }
}
