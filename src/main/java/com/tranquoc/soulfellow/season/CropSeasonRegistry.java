package com.tranquoc.soulfellow.season;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.List;

/**
 * Data-pack-extensible crop calendar.
 *
 * Seasonal tags describe recommended sowing seasons, not an absolute
 * botanical impossibility. Out-of-season crops remain plantable but grow
 * more slowly, matching the agricultural model used by Soulfellow.
 */
public final class CropSeasonRegistry {
    public static final TagKey<Block> SPRING_CROPS = tag("crops/spring");
    public static final TagKey<Block> SUMMER_CROPS = tag("crops/summer");
    public static final TagKey<Block> AUTUMN_CROPS = tag("crops/autumn");
    public static final TagKey<Block> WINTER_CROPS = tag("crops/winter");
    public static final TagKey<Block> YEAR_ROUND_CROPS = tag("crops/year_round");

    private CropSeasonRegistry() {}

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, Soulfellow.id(path));
    }

    public static boolean isSeasonTagged(BlockState state) {
        return state.is(SPRING_CROPS) || state.is(SUMMER_CROPS)
                || state.is(AUTUMN_CROPS) || state.is(WINTER_CROPS);
    }

    public static boolean isKnown(BlockState state) {
        return state.is(YEAR_ROUND_CROPS) || isSeasonTagged(state);
    }

    public static List<Season> seasonsFor(BlockState state) {
        if (state.is(YEAR_ROUND_CROPS) || !isSeasonTagged(state)) {
            return List.of(Season.SPRING, Season.SUMMER, Season.AUTUMN, Season.WINTER);
        }

        List<Season> seasons = new ArrayList<>(4);
        if (state.is(SPRING_CROPS)) seasons.add(Season.SPRING);
        if (state.is(SUMMER_CROPS)) seasons.add(Season.SUMMER);
        if (state.is(AUTUMN_CROPS)) seasons.add(Season.AUTUMN);
        if (state.is(WINTER_CROPS)) seasons.add(Season.WINTER);
        return List.copyOf(seasons);
    }

    public static List<Season> seasonsFor(ItemStack stack) {
        if (stack.isEmpty()) {
            return List.of();
        }

        // Vanilla seed/produce items are not all BlockItems, so map them to
        // their corresponding crop block explicitly.
        Block crop = null;
        if (stack.is(Items.WHEAT_SEEDS)) crop = Blocks.WHEAT;
        else if (stack.is(Items.CARROT)) crop = Blocks.CARROTS;
        else if (stack.is(Items.POTATO)) crop = Blocks.POTATOES;
        else if (stack.is(Items.BEETROOT_SEEDS)) crop = Blocks.BEETROOTS;
        else if (stack.is(Items.MELON_SEEDS)) crop = Blocks.MELON_STEM;
        else if (stack.is(Items.PUMPKIN_SEEDS)) crop = Blocks.PUMPKIN_STEM;
        else if (stack.getItem() instanceof BlockItem blockItem) crop = blockItem.getBlock();

        if (crop == null) return List.of();
        BlockState state = crop.defaultBlockState();
        return isKnown(state) ? seasonsFor(state) : List.of();
    }

    public static boolean isInSeason(BlockState state, Season season) {
        if (state.is(YEAR_ROUND_CROPS) || !isSeasonTagged(state)) {
            return true;
        }
        return switch (season) {
            case SPRING -> state.is(SPRING_CROPS);
            case SUMMER -> state.is(SUMMER_CROPS);
            case AUTUMN -> state.is(AUTUMN_CROPS);
            case WINTER -> state.is(WINTER_CROPS);
        };
    }

    public static boolean canPlant(ServerLevel level, Block crop, BlockPos pos) {
        return isInSeason(crop.defaultBlockState(), SeasonManager.currentSeason(level));
    }

    /** Lower values are preferred by the Companion farmer. */
    public static int plantingPriority(ServerLevel level, Block crop) {
        return isInSeason(crop.defaultBlockState(), SeasonManager.currentSeason(level)) ? 0 : 1;
    }

    public static String seasonNames(List<Season> seasons) {
        return seasons.stream().map(Season::displayName).reduce((a, b) -> a + " · " + b).orElse("");
    }

    public static boolean isInSeason(BlockState state, Level level) {
        return isInSeason(state, SeasonManager.currentSeason(level));
    }
}
