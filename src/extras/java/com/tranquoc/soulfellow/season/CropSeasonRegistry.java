package com.tranquoc.soulfellow.season;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.RandomSource;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Set;

/**
 * Data-pack-extensible crop calendar.
 *
 * Crops of other mods that are missing from the tags get seasons guessed
 * from their block name (see {@link CropCalendar}); tags always win.
 *
 * Seasonal tags describe recommended sowing seasons, not an absolute
 * botanical impossibility. Out-of-season crops remain plantable but grow
 * more slowly, matching the agricultural model used by Soulfellow.
 * In winter, out-of-season crops under the open sky stop growing; a roof
 * (greenhouse) keeps them growing slowly.
 */
public final class CropSeasonRegistry {
    public static final TagKey<Block> SPRING_CROPS = tag("crops/spring");
    public static final TagKey<Block> SUMMER_CROPS = tag("crops/summer");
    public static final TagKey<Block> AUTUMN_CROPS = tag("crops/autumn");
    public static final TagKey<Block> WINTER_CROPS = tag("crops/winter");
    public static final TagKey<Block> YEAR_ROUND_CROPS = tag("crops/year_round");

    private static final Set<Season> ALL_SEASONS = java.util.Collections.unmodifiableSet(EnumSet.allOf(Season.class));

    /** Tốc độ lớn của cây theo lịch mùa. */
    public enum Growth { NORMAL, SLOW, STOPPED }

    /** Trái mùa: chỉ 1/4 lần tick ngẫu nhiên được lớn. */
    public static final int SLOW_GROWTH_CHANCE = 4;
    /** Mấy ngày cuối mùa Nông dân chuẩn bị cho mùa sau. */
    public static final int SEASON_END_DAYS = 3;
    /** Mấy ngày đầu mùa Nông dân nhổ cây non trái mùa để trồng lại. */
    public static final int SEASON_START_DAYS = 3;

    private CropSeasonRegistry() {}

    // Cây có lịch mùa: đúng mùa lớn bình thường; trái mùa lớn chậm; mùa Đông trái mùa ngoài trời ngừng hẳn.
    public static Growth growth(BlockState state, Season season, boolean openSky) {
        if (!isKnown(state) || isInSeason(state, season)) {
            return Growth.NORMAL;
        }
        return season == Season.WINTER && openSky ? Growth.STOPPED : Growth.SLOW;
    }

    public static Growth growth(Level level, BlockPos pos, BlockState state) {
        if (!isKnown(state) || !com.tranquoc.soulfellow.extras.ExtrasRules.seasons()) { // tắt luật mùa vụ: cây lớn như vanilla
            return Growth.NORMAL;
        }
        Season season = SeasonManager.currentSeason(level);
        return growth(state, season, isInSeason(state, season) || !roofed(level, pos));
    }

    // Có mái che phía trên cây (Kính, Phiến, mái nhà, tán lá...): tính như nhà kính. Không dùng "thấy trời" vì
    // ánh sáng trời xuyên qua Kính, mái kính vẫn bị coi là ngoài trời.
    public static boolean roofed(Level level, BlockPos pos) {
        return level.getHeight(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos.getX(), pos.getZ())
                > pos.getY() + 1;
    }

    // Lần tick ngẫu nhiên này cây có được lớn không.
    public static boolean allowsTick(Growth growth, RandomSource random) {
        return switch (growth) {
            case NORMAL -> true;
            case SLOW -> random.nextInt(SLOW_GROWTH_CHANCE) == 0;
            case STOPPED -> false;
        };
    }

    // Cây có trong lịch mùa (mọi mod), sắp theo tên khối: dùng cho Lịch Mùa Vụ và câu hỏi "mùa này trồng gì".
    public static List<Block> knownCrops() {
        List<Block> crops = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            if (isKnown(block.defaultBlockState())) {
                crops.add(block);
            }
        }
        crops.sort(java.util.Comparator.comparing(b -> BuiltInRegistries.BLOCK.getKey(b).toString()));
        return crops;
    }

    // Cây trồng trong mùa này (bỏ các khối phụ như phần trên của Mía... chỉ lấy khối có vật phẩm để gieo).
    public static List<Block> plantableIn(Season season) {
        List<Block> crops = new ArrayList<>();
        for (Block block : knownCrops()) {
            if (block.asItem() != Items.AIR && isInSeason(block.defaultBlockState(), season)) {
                crops.add(block);
            }
        }
        return crops;
    }

    // Mấy ngày cuối mùa.
    public static boolean seasonEnding(int dayOfSeason) {
        return dayOfSeason > SeasonManager.DAYS_PER_SEASON - SEASON_END_DAYS;
    }

    // Cây trồng bây giờ còn đúng mùa sang mùa sau không (để cuối mùa không gieo cây sắp trái mùa).
    public static boolean lastsIntoNext(Block crop, Season season) {
        return isInSeason(crop.defaultBlockState(), season.next());
    }

    // Nông dân nhổ cây chưa chín trái mùa để trồng lại cây đúng mùa:
    // mùa Đông ngoài trời (cây đã ngừng lớn), hoặc mấy ngày đầu mùa khi cây còn non (chưa quá nửa đời).
    public static boolean shouldUproot(BlockState state, Season season, int dayOfSeason, boolean openSky,
                                       int age, int maxAge) {
        if (maxAge <= 0 || age >= maxAge) {
            return false;
        }
        Growth growth = growth(state, season, openSky);
        if (growth == Growth.STOPPED) {
            return true;
        }
        return growth == Growth.SLOW && dayOfSeason <= SEASON_START_DAYS && age * 2 <= maxAge;
    }

    private static TagKey<Block> tag(String path) {
        return TagKey.create(Registries.BLOCK, Soulfellow.id(path));
    }

    /** Cây có trong tag crops/* (do mod hoặc datapack ghi rõ). */
    public static boolean isTagged(BlockState state) {
        return state.is(YEAR_ROUND_CROPS) || state.is(SPRING_CROPS) || state.is(SUMMER_CROPS)
                || state.is(AUTUMN_CROPS) || state.is(WINTER_CROPS);
    }

    // Lịch mùa của cây: tag trước, không có tag thì đoán theo tên (cây của mod khác). null = không có lịch.
    private static Set<Season> calendar(BlockState state) {
        if (state.is(YEAR_ROUND_CROPS)) {
            return ALL_SEASONS;
        }
        boolean spring = state.is(SPRING_CROPS), summer = state.is(SUMMER_CROPS);
        boolean autumn = state.is(AUTUMN_CROPS), winter = state.is(WINTER_CROPS);
        if (spring || summer || autumn || winter) {
            EnumSet<Season> seasons = EnumSet.noneOf(Season.class);
            if (spring) seasons.add(Season.SPRING);
            if (summer) seasons.add(Season.SUMMER);
            if (autumn) seasons.add(Season.AUTUMN);
            if (winter) seasons.add(Season.WINTER);
            return seasons;
        }
        return CropCalendar.guess(state);
    }

    /** Cây có lịch mùa riêng (không phải quanh năm). */
    public static boolean isSeasonTagged(BlockState state) {
        Set<Season> seasons = calendar(state);
        return seasons != null && seasons.size() < 4;
    }

    public static boolean isKnown(BlockState state) {
        return calendar(state) != null;
    }

    /** Cây của mod chưa có lịch mùa (vẫn lớn quanh năm như thường): HUD vẫn hiện để người chơi biết. */
    public static boolean isUnlistedCrop(BlockState state) {
        return !isKnown(state) && CropCalendar.isModdedCrop(state);
    }

    public static List<Season> seasonsFor(BlockState state) {
        Set<Season> seasons = calendar(state);
        if (seasons == null || seasons.size() == 4) {
            return List.of(Season.SPRING, Season.SUMMER, Season.AUTUMN, Season.WINTER);
        }
        return List.copyOf(EnumSet.copyOf(seasons));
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
        Set<Season> seasons = calendar(state);
        return seasons == null || seasons.contains(season);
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
