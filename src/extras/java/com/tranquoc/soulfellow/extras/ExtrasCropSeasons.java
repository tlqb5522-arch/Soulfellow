package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.api.CropSeasons;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// Nông dân gieo theo lịch mùa vụ (CropSeasonRegistry): cây đúng mùa trước, cuối mùa gieo cây còn hợp mùa sau,
// nhổ cây non trái mùa để trồng lại.
public final class ExtrasCropSeasons implements CropSeasons {
    @Override
    public boolean canPlant(ServerLevel level, Block crop, BlockPos pos) {
        return CropSeasonRegistry.canPlant(level, crop, pos);
    }

    @Override
    public int plantingPriority(ServerLevel level, Block crop) {
        return CropSeasonRegistry.plantingPriority(level, crop);
    }

    @Override
    public List<Block> forSeasonEnd(ServerLevel level, List<Block> candidates) {
        if (!CropSeasonRegistry.seasonEnding(SeasonManager.dayOfSeason(level))) {
            return candidates;
        }
        Season season = SeasonManager.currentSeason(level);
        List<Block> lasting = candidates.stream().filter(crop -> CropSeasonRegistry.lastsIntoNext(crop, season)).toList();
        return lasting.isEmpty() ? candidates : lasting;
    }

    @Override
    public boolean shouldUproot(ServerLevel level, BlockPos pos, BlockState state, int age, int maxAge) {
        return CropSeasonRegistry.isKnown(state)
                && CropSeasonRegistry.shouldUproot(state, SeasonManager.currentSeason(level), SeasonManager.dayOfSeason(level),
                level.canSeeSky(pos.above()), age, maxAge);
    }

    @Override
    public boolean hasCalendar() {
        return true;
    }

    @Override
    public List<String> seasonKeys(Block crop) {
        BlockState state = crop.defaultBlockState();
        List<String> keys = new java.util.ArrayList<>();
        if (state.is(CropSeasonRegistry.SPRING_CROPS)) keys.add("spring");
        if (state.is(CropSeasonRegistry.SUMMER_CROPS)) keys.add("summer");
        if (state.is(CropSeasonRegistry.AUTUMN_CROPS)) keys.add("autumn");
        if (state.is(CropSeasonRegistry.WINTER_CROPS)) keys.add("winter");
        if (state.is(CropSeasonRegistry.YEAR_ROUND_CROPS)) keys.add("year_round");
        if (keys.isEmpty() && CropSeasonRegistry.isKnown(state)) {
            // Cây chưa có tag: mùa đoán theo tên khối (lá cây ăn quả, cây của mod khác...).
            for (var season : CropSeasonRegistry.seasonsFor(state)) {
                keys.add(season.name().toLowerCase(java.util.Locale.ROOT));
            }
        }
        return keys;
    }

    @Override
    public String describe(ServerLevel level) {
        return SeasonManager.currentSeason(level) + " day " + SeasonManager.dayOfSeason(level);
    }
}
