package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ExtrasItems;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.Difficulty;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.material.Fluids;

// Bạn đồng hành cũng khát và có thân nhiệt, cùng luật với người chơi (Thirst, Temperature).
// - Tự uống: Chai nước trong túi, đồ ăn có nước; khát lắm mới uống Chai nước bẩn (CompanionEatGoal gọi drinkSlot).
//   Không có gì để uống thì ra sông hồ gần đó uống tay không (CompanionDrinkWaterGoal); không có nữa thì xin chủ.
// - Nước bẩn trong túi: đem nung trong lò làm việc thành Chai nước (CompanionProgression.loadFurnace).
// - Lạnh / nóng thì kêu với chủ (gợi ý Lửa trại, Giáp da, chỗ mát); thấy chủ khát, lạnh, nóng cũng nhắc.
public final class CompanionSurvival {
    public static final int DRINK_AT = 14;      // khát tới đây thì uống đồ trong túi
    public static final int DIRTY_AT = 6;       // khát lắm mới uống Chai nước bẩn
    public static final int SIP_AT = 8;         // không có gì trong túi: ra sông hồ uống khi khát tới đây
    // Dữ liệu khát nước, thân nhiệt của bạn đồng hành (gắn vào thực thể qua SoulfellowEntity.addonData).
    public static ThirstData thirst(SoulfellowEntity companion) {
        return companion.addonData("soulfellow_extras:thirst", ThirstData::new);
    }

    public static TemperatureData temperature(SoulfellowEntity companion) {
        return companion.addonData("soulfellow_extras:temperature", TemperatureData::new);
    }

    public static State state(SoulfellowEntity companion) {
        return companion.addonData("soulfellow_extras:survival_state", State::new);
    }

    private static final long ASK_TICKS = 12000L;
    private static final long REMIND_TICKS = 12000L;
    private static final long FEEL_TICKS = 6000L;

    private CompanionSurvival() {}

    // Trạng thái nhắc nhở (không lưu): lần cuối nói mỗi chuyện.
    public static final class State {
        long askedWater = -100000L;
        long saidCold = -100000L;
        long saidHot = -100000L;
        long remindedThirst = -100000L;
        long remindedCold = -100000L;
        long remindedHot = -100000L;
        long warnedStorm = Long.MIN_VALUE;
        int ambientSeen;
        int thirstTimer;
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Survival cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().survival;
    }

    public static void tick(SoulfellowEntity companion, ServerLevel level) {
        ThirstData thirst = thirst(companion);
        TemperatureData temp = temperature(companion);
        State state = state(companion);
        float activity = companion.getHunger().takeThirstExhaustion();
        if (Newcomer.quenches(companion.getOwnerPlayer())) { // chủ đang được bảo hộ thì bạn đồng hành cũng vậy
            thirst.refresh();
        } else if (Thirst.enabled()) {
            thirst.addExhaustion(Thirst.calm(level) * (cfg().thirstPerTick * Thirst.weatherFactor(level, companion.blockPosition()) + activity * cfg().thirstFromActivity
                    + com.tranquoc.soulfellow.weather.ExtremeWeather.extraThirst(level, companion.blockPosition())));
            thirst.consumeExhaustion();
            if (thirst.level() <= 0 && level.getDifficulty() != Difficulty.PEACEFUL) {
                if (++state.thirstTimer >= 80) {
                    state.thirstTimer = 0;
                    if (Thirst.hurts(companion.getHealth(), level.getDifficulty(), com.tranquoc.soulfellow.extras.ExtrasRules.gentle())) {
                        companion.hurtServer(level, companion.damageSources().dryOut(), 1.0F);
                    }
                }
            } else {
                state.thirstTimer = 0;
            }
        } else {
            thirst.setLevel(ThirstData.MAX);
        }
        if (Temperature.on()) {
            if (companion.tickCount % 20 == 0) {
                Player owner = companion.getOwnerPlayer();
                Temperature.step(companion, temp, owner == null ? temp : Temperature.of(owner));
            }
            int body = temp.body();
            if (body >= 35 && companion.tickCount % 40 == 0) {
                wearLight(companion);
            }
            if (body <= TemperatureData.COLD) {
                if (body <= -70 && companion.tickCount % 20 == 0) {
                    companion.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, true, false));
                }
                if (body <= TemperatureData.FREEZING && companion.tickCount % 40 == 0 && Temperature.freezes(companion)) {
                    companion.hurtServer(level, companion.damageSources().freeze(), 1.0F);
                }
            } else if (body >= TemperatureData.HOT) {
                thirst.addExhaustion(Thirst.calm(level) * cfg().hotThirstPerTick * (body >= 70 ? 2 : 1));
                if (body >= TemperatureData.BURNING && companion.tickCount % 40 == 0
                        && level.getDifficulty() != Difficulty.PEACEFUL && companion.getHealth() > 1.0F && Temperature.freezes(companion)) {
                    companion.hurtServer(level, companion.damageSources().dryOut(), 1.0F);
                }
            }
        } else if (companion.tickCount % 20 == 0) {
            temp.stepToward(0);
        }
        if (companion.tickCount % 20 == 0) {
            talk(companion, level, state);
        }
    }

    // Trời nóng: ô giáp nào trống mà trong túi có Nón lá, đồ vải thì mặc vào. Có giáp thì vẫn giữ giáp.
    static void wearLight(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            var wearable = stack.is(Temperature.CLOTH) || stack.is(ExtrasItems.CONICAL_HAT) ? stack.get(DataComponents.EQUIPPABLE) : null;
            if (wearable != null && companion.getItemBySlot(wearable.slot()).isEmpty()) {
                companion.setItemSlot(wearable.slot(), stack.copyWithCount(1));
                stack.shrink(1);
                bag.setChanged();
            }
        }
    }

    // Kêu với chủ chuyện của mình, và nhắc chủ khi chủ khát / lạnh / nóng.
    private static void talk(SoulfellowEntity companion, ServerLevel level, State state) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || companion.distanceToSqr(owner) > 32.0 * 32.0) {
            return;
        }
        long now = level.getGameTime();
        var storm = com.tranquoc.soulfellow.weather.ExtremeWeather.active();
        if (storm != com.tranquoc.soulfellow.weather.ExtremeWeather.Kind.NONE
                && state.warnedStorm != com.tranquoc.soulfellow.weather.ExtremeWeather.eventId()
                && com.tranquoc.soulfellow.weather.ExtremeWeather.affects(level, owner.blockPosition())) {
            state.warnedStorm = com.tranquoc.soulfellow.weather.ExtremeWeather.eventId(); // mỗi đợt nhắc một lần
            companion.tellOwner(Component.translatable("soulfellow.storm.warn." + storm.id()));
        }
        int ambient = com.tranquoc.soulfellow.weather.AmbientWeather.active();
        int fresh = ambient & ~state.ambientSeen & (com.tranquoc.soulfellow.weather.AmbientWeather.RAINBOW
                | com.tranquoc.soulfellow.weather.AmbientWeather.METEORS | com.tranquoc.soulfellow.weather.AmbientWeather.AURORA
                | com.tranquoc.soulfellow.weather.AmbientWeather.HUMID | com.tranquoc.soulfellow.weather.AmbientWeather.FROST
                | com.tranquoc.soulfellow.weather.AmbientWeather.WINDY);
        state.ambientSeen = ambient;
        if (fresh != 0) { // cầu vồng, sao băng, cực quang... rủ chủ ngắm; nồm, sương giá, gió lớn thì than
            String name = com.tranquoc.soulfellow.weather.AmbientWeather.NAMES[Integer.numberOfTrailingZeros(Integer.lowestOneBit(fresh))];
            companion.tellOwner(Component.translatable("soulfellow.ambient.say." + name));
        }
        if (Thirst.enabled() && thirst(companion).level() <= DIRTY_AT && drinkSlot(companion, true) < 0
                && now - state.askedWater > ASK_TICKS && findWater(level, companion.blockPosition(), 10) == null) {
            state.askedWater = now;
            companion.tellOwner(Component.translatable("soulfellow.survival.need_water"));
        }
        int body = temperature(companion).body();
        if (Temperature.on() && body <= TemperatureData.COLD && now - state.saidCold > FEEL_TICKS) {
            state.saidCold = now;
            companion.tellOwner(Component.translatable("soulfellow.survival.cold"));
        } else if (Temperature.on() && body >= TemperatureData.HOT && now - state.saidHot > FEEL_TICKS) {
            state.saidHot = now;
            companion.tellOwner(Component.translatable("soulfellow.survival.hot"));
        }
        if (!Thirst.applies(owner)) {
            return;
        }
        if (Thirst.enabled() && Thirst.of(owner).level() <= ThirstData.LOW && now - state.remindedThirst > REMIND_TICKS) {
            state.remindedThirst = now;
            companion.tellOwner(Component.translatable("soulfellow.survival.owner_thirsty"));
        }
        if (Temperature.applies(owner)) {
            int ownerBody = Temperature.of(owner).body();
            if (ownerBody <= TemperatureData.COLD && now - state.remindedCold > REMIND_TICKS) {
                state.remindedCold = now;
                companion.tellOwner(Component.translatable("soulfellow.survival.owner_cold"));
            } else if (ownerBody >= TemperatureData.HOT && now - state.remindedHot > REMIND_TICKS) {
                state.remindedHot = now;
                companion.tellOwner(Component.translatable("soulfellow.survival.owner_hot"));
            }
        }
    }

    // Ô túi có món nên uống bây giờ (-1: không). `any`: bỏ qua mức khát, chỉ hỏi "có gì uống được không".
    public static int drinkSlot(SoulfellowEntity companion, boolean any) {
        if (!any && Temperature.on() && temperature(companion).body() >= TemperatureData.HOT && !temperature(companion).cooled()) {
            for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
                if (companion.getBag().getItem(i).is(Temperature.COOLING_STRONG)) {
                    return i; // nóng quá: ăn kem cho mát
                }
            }
        }
        if (!Thirst.enabled()) {
            return -1;
        }
        int level = thirst(companion).level();
        if (!any && level > DRINK_AT) {
            return -1;
        }
        SimpleContainer bag = companion.getBag();
        int best = -1;
        int bestScore = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            int score = 0;
            PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
            if (stack.getItem() instanceof CanteenItem && CanteenItem.sips(stack) > 0) {
                score = !CanteenItem.dirty(stack) ? 95 : any || level <= DIRTY_AT ? 12 : 0;
            } else if (stack.is(Items.POTION) && potion != null && potion.is(Potions.WATER)) {
                score = 100;
            } else if (stack.is(ExtrasItems.DIRTY_WATER)) {
                score = any || level <= DIRTY_AT ? 10 : 0;
            } else if (!stack.is(Items.POTION) && stack.has(DataComponents.CONSUMABLE)) {
                score = Thirst.hydration(stack) * 10; // Súp 40, Dưa hấu 20, Cà rốt 10
            }
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    // Uống / ăn xong món có nước (SoulfellowEntity.completeUsingItem).
    public static void onConsumed(SoulfellowEntity companion, ItemStack stack) {
        Temperature.onConsumed(temperature(companion), stack);
        int amount = Thirst.hydration(stack);
        if (amount <= 0 || !Thirst.enabled()) {
            return;
        }
        thirst(companion).drink(amount);
        if (stack.is(ExtrasItems.DIRTY_WATER) && companion.getRandom().nextFloat() < cfg().dirtyBottleNauseaChance) {
            companion.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 300));
        }
    }

    // Uống tay không một ngụm ở mặt nước.
    public static void sip(SoulfellowEntity companion, ServerLevel level) {
        thirst(companion).drink(Thirst.HAND_SIP);
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.GENERIC_DRINK.value(),
                companion.getSoundSource(), 0.5F, 0.9F + companion.getRandom().nextFloat() * 0.2F);
        if (companion.getRandom().nextFloat() < cfg().handNauseaChance) {
            companion.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 300));
        }
    }

    // Khối nước nguồn lộ mặt (trên là không khí) gần nhất trong bán kính `radius`, có chỗ đứng cạnh bờ.
    public static BlockPos findWater(ServerLevel level, BlockPos center, int radius) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -3, -radius), center.offset(radius, 2, radius))) {
            if (!level.getFluidState(pos).isSourceOfType(Fluids.WATER) || !level.getBlockState(pos.above()).isAir()) {
                continue;
            }
            if (bank(level, pos) == null) {
                continue;
            }
            double d = pos.distSqr(center);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    // Chỗ đứng trên bờ cạnh khối nước (đất cứng, hai ô trống phía trên).
    public static BlockPos bank(ServerLevel level, BlockPos water) {
        for (BlockPos side : new BlockPos[]{water.north(), water.south(), water.east(), water.west()}) {
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos stand = side.above(dy);
                if (level.getBlockState(stand.below()).isFaceSturdy(level, stand.below(), net.minecraft.core.Direction.UP)
                        && level.getBlockState(stand).isAir() && level.getBlockState(stand.above()).isAir()
                        && !level.getBlockState(stand.below()).is(Blocks.MAGMA_BLOCK)) {
                    return stand.immutable();
                }
            }
        }
        return null;
    }
}
