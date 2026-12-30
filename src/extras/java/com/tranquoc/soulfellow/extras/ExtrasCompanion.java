package com.tranquoc.soulfellow.extras;

import com.tranquoc.soulfellow.ai.CompanionDrinkWaterGoal;
import com.tranquoc.soulfellow.ai.FarmPlots;
import com.tranquoc.soulfellow.api.CompanionAddon;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ExtrasItems;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonAnnouncer;
import com.tranquoc.soulfellow.season.SeasonClimate;
import com.tranquoc.soulfellow.season.SeasonManager;
import com.tranquoc.soulfellow.survival.CompanionSurvival;
import com.tranquoc.soulfellow.talk.Topic;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Soulfellow Extras móc vào bạn đồng hành: khát nước, thân nhiệt (CompanionSurvival), đi uống nước, đun nước bẩn,
// HUD giọt nước / nhiệt kế, nói khi sang mùa, nhắc nước ruộng đóng băng.
public final class ExtrasCompanion implements CompanionAddon {
    // Ô HUD: 0 = mức nước (0..20), 1 = thân nhiệt.
    public static final int HUD_THIRST = 0;
    public static final int HUD_BODY_TEMP = 1;

    // Trạng thái nói chuyện theo mùa của từng bạn đồng hành (không lưu).
    private static final class TalkState {
        Season season;
        int frostCheck;
        String frostWarned = ""; // "năm/mùa/loại" đã nhắc
    }

    @Override
    public void registerGoals(SoulfellowEntity companion, GoalSelector goals) {
        // Khát mà túi không có gì uống: ra sông hồ gần đó uống tay không.
        goals.addGoal(2, new CompanionDrinkWaterGoal(companion));
        // Đầu game: đào Cát làm Chai đựng nước (BottleSupply).
        goals.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionGatherSandGoal(companion, BottleSupply::missing,
                "soulfellow.bottles.start"));
    }

    @Override
    public void tick(SoulfellowEntity companion, ServerLevel level) {
        CompanionSurvival.tick(companion, level);
        if (companion.tickCount % 20 == 0) {
            BottleSupply.tick(companion, level);
        }
        if ((companion.tickCount + companion.getId()) % 200 == 0) {
            com.tranquoc.soulfellow.season.WinterRoof.tick(companion, level); // Beta 2: mái kính che ruộng mùa Đông
        }
    }

    @Override
    public void onConsumed(SoulfellowEntity companion, ItemStack consumed) {
        CompanionSurvival.onConsumed(companion, consumed);
    }

    @Override
    public int drinkSlot(SoulfellowEntity companion) {
        return CompanionSurvival.drinkSlot(companion, false);
    }

    @Override
    public boolean wantsItem(SoulfellowEntity companion, ItemStack stack) {
        return stack.getItem() instanceof com.tranquoc.soulfellow.survival.CanteenItem || stack.is(ExtrasItems.DIRTY_WATER) || stack.is(Items.GLASS_BOTTLE) || BottleSupply.isWater(stack)
                || (BottleSupply.isSand(stack) || stack.is(Items.GLASS)) && BottleSupply.missing(companion) > 0;
    }

    @Override
    public boolean isFurnaceInput(SoulfellowEntity companion, ItemStack stack) {
        // Đun nước bẩn thành Chai nước (đun sẵn vài chai thôi); nung Cát thành Thủy tinh làm chai.
        return stack.is(ExtrasItems.DIRTY_WATER) && BottleSupply.cleanWater(companion) < BottleSupply.CLEAN_KEEP
                || BottleSupply.isSand(stack) && BottleSupply.needsGlass(companion);
    }

    @Override
    public void save(SoulfellowEntity companion, ValueOutput output) {
        CompanionSurvival.thirst(companion).save(output);
        CompanionSurvival.temperature(companion).save(output);
    }

    @Override
    public void load(SoulfellowEntity companion, ValueInput input) {
        CompanionSurvival.thirst(companion).load(input);
        CompanionSurvival.temperature(companion).load(input);
    }

    @Override
    public void syncHud(SoulfellowEntity companion, int[] slots) {
        ExtrasConfig.Survival cfg = ExtrasConfig.get().survival;
        slots[HUD_THIRST] = com.tranquoc.soulfellow.survival.Thirst.enabled() ? CompanionSurvival.thirst(companion).level() : Integer.MIN_VALUE;
        slots[HUD_BODY_TEMP] = com.tranquoc.soulfellow.survival.Temperature.on() ? CompanionSurvival.temperature(companion).body() : Integer.MIN_VALUE;
    }

    @Override
    public void talkTick(SoulfellowEntity companion, ServerLevel level) {
        TalkState state = companion.addonData("soulfellow_extras:talk", TalkState::new);
        Season now = SeasonManager.currentSeason(level);
        if (state.season != null && now != state.season) {
            companion.getTalk().event(companion, Topic.SEASON, SeasonAnnouncer.seasonName(now));
        }
        state.season = now;
        tickFarmFrost(companion, level, now, state);
    }

    // Ruộng của mình: cuối Thu nhắc nước ruộng ngoài trời sắp đóng băng; vào Đông thấy đã đóng băng thì báo.
    // Mỗi loại nhắc một lần mỗi mùa. (Tự làm mái che / cắm đèn thì để gộp vào phần xây theo bản vẽ.)
    private static void tickFarmFrost(SoulfellowEntity companion, ServerLevel level, Season now, TalkState state) {
        if (++state.frostCheck < 30 || companion.getFarmPlots().isEmpty() || !SeasonClimate.snowEnabled()) {
            return;
        }
        state.frostCheck = 0;
        boolean autumnEnd = now == Season.AUTUMN
                && SeasonManager.dayOfSeason(level) > SeasonManager.DAYS_PER_SEASON - 3;
        if (!autumnEnd && now != Season.WINTER) {
            return;
        }
        SeasonClimate.Frost worst = SeasonClimate.Frost.NONE;
        for (BlockPos center : companion.getFarmPlots()) {
            if (!level.isLoaded(center)) {
                continue;
            }
            SeasonClimate.Frost frost = SeasonClimate.farmFrost(level, center, FarmPlots.HALF_X, FarmPlots.HALF_Z, FarmPlots.MAX_DY);
            if (frost.ordinal() > worst.ordinal()) {
                worst = frost;
            }
        }
        String kind = worst == SeasonClimate.Frost.FROZEN ? "frozen"
                : worst == SeasonClimate.Frost.AT_RISK && autumnEnd ? "soon" : null;
        if (kind == null) {
            return;
        }
        String key = SeasonManager.year(level) + "/" + now + "/" + kind;
        if (key.equals(state.frostWarned)) {
            return;
        }
        state.frostWarned = key;
        companion.tellOwner(Component.translatable("soulfellow.farm.frost." + kind));
    }

    @Override
    public void describePlace(SoulfellowEntity companion, ServerLevel level, StringBuilder place) {
        place.append(", season ").append(SeasonManager.currentSeason(level).name().toLowerCase(java.util.Locale.ROOT));
    }

    @Override
    public void reloadConfig() {
        ExtrasConfig.load();
    }
}
