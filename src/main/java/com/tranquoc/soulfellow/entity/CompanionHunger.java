package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.personality.SurvivalStyle;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.Difficulty;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.level.gamerules.GameRules;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// A5a: thanh đói của Companion, chép theo FoodData của game (26.3).
// FoodData.tick chỉ nhận ServerPlayer nên phải viết lại; số liệu và thứ tự xử lý giữ nguyên.
// - Kiệt sức đủ 4 thì trừ 1 độ bão hòa, hết bão hòa thì trừ 1 độ no (Hòa bình không trừ độ no).
// - No đầy (20) còn bão hòa: hồi máu nhanh mỗi 10 tick, tốn bão hòa.
// - No từ 18: hồi 1 máu mỗi 80 tick, cộng 6 kiệt sức.
// - Đói tới 0: mỗi 80 tick mất 1 máu (Dễ dừng ở 10 máu, Thường dừng ở 1 máu, Khó thì tới chết).
public class CompanionHunger {
    private int foodLevel = FoodConstants.MAX_FOOD;
    private float saturationLevel = FoodConstants.START_SATURATION;
    private float exhaustionLevel;
    private int tickTimer;
    // A7b: Dẻo dai đói chậm, Mảnh mai đói nhanh. Cập nhật mỗi tick theo tính cách.
    private float exhaustionScale = 1.0F;

    private void add(int food, float saturation) {
        this.foodLevel = Math.clamp(food + this.foodLevel, 0, FoodConstants.MAX_FOOD);
        this.saturationLevel = Math.clamp(saturation + this.saturationLevel, 0.0F, this.foodLevel);
    }

    public void eat(FoodProperties food) {
        this.add(food.nutrition(), food.saturation());
    }

    // A7c: bão hòa cộng thêm (không vượt quá độ no hiện tại, như game).
    public void addSaturation(float amount) {
        if (amount > 0.0F) {
            this.saturationLevel = Math.clamp(this.saturationLevel + amount, 0.0F, this.foodLevel);
        }
    }

    public void tick(SoulfellowEntity companion, ServerLevel level) {
        this.exhaustionScale = SurvivalStyle.exhaustionScale(companion);
        Difficulty difficulty = level.getDifficulty();
        // Farmer's Delight — Nourishment: không đói đi (xóa kiệt sức, mỗi tick tối đa 4), trừ lúc đang dùng độ no để hồi máu.
        if (nourished(companion)) {
            boolean healingWithHunger = level.getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION)
                    && companion.getHealth() < companion.getMaxHealth() && this.foodLevel >= 18;
            if (!healingWithHunger) {
                this.exhaustionLevel -= Math.min(this.exhaustionLevel, 4.0F);
            }
        }
        if (this.exhaustionLevel > FoodConstants.EXHAUSTION_DROP) {
            this.exhaustionLevel -= FoodConstants.EXHAUSTION_DROP;
            if (this.saturationLevel > 0.0F) {
                this.saturationLevel = Math.max(this.saturationLevel - 1.0F, 0.0F);
            } else if (difficulty != Difficulty.PEACEFUL) {
                this.foodLevel = Math.max(this.foodLevel - 1, 0);
            }
        }

        boolean hurt = companion.getHealth() > 0.0F && companion.getHealth() < companion.getMaxHealth();
        boolean naturalRegen = level.getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION);
        if (naturalRegen && this.saturationLevel > 0.0F && hurt && this.foodLevel >= FoodConstants.MAX_FOOD) {
            this.tickTimer++;
            if (this.tickTimer >= FoodConstants.HEALTH_TICK_COUNT_SATURATED) {
                float saturationSpent = Math.min(this.saturationLevel, FoodConstants.EXHAUSTION_HEAL);
                companion.heal(saturationSpent / FoodConstants.EXHAUSTION_HEAL);
                this.addExhaustion(saturationSpent);
                this.tickTimer = 0;
            }
        } else if (naturalRegen && this.foodLevel >= FoodConstants.HEAL_LEVEL && hurt) {
            this.tickTimer++;
            if (this.tickTimer >= FoodConstants.HEALTH_TICK_COUNT) {
                companion.heal(1.0F);
                this.addExhaustion(FoodConstants.EXHAUSTION_HEAL);
                this.tickTimer = 0;
            }
        } else if (this.foodLevel <= FoodConstants.STARVE_LEVEL) {
            this.tickTimer++;
            if (this.tickTimer >= FoodConstants.HEALTH_TICK_COUNT) {
                float health = companion.getHealth();
                if (health > 10.0F || difficulty == Difficulty.HARD || health > 1.0F && difficulty == Difficulty.NORMAL) {
                    companion.hurtServer(level, companion.damageSources().starve(), 1.0F);
                }
                this.tickTimer = 0;
            }
        } else {
            this.tickTimer = 0;
        }
    }

    // Như ServerPlayer.tickRegeneration: ở Hòa bình thì tự hồi máu và tự no dần.
    private static final net.minecraft.resources.Identifier NOURISHMENT =
            net.minecraft.resources.Identifier.fromNamespaceAndPath("farmersdelight", "nourishment");

    private static boolean nourished(SoulfellowEntity companion) {
        for (net.minecraft.world.effect.MobEffectInstance effect : companion.getActiveEffects()) {
            if (NOURISHMENT.equals(net.minecraft.core.registries.BuiltInRegistries.MOB_EFFECT.getKey(effect.getEffect().value()))) {
                return true;
            }
        }
        return false;
    }

    public void tickPeaceful(SoulfellowEntity companion, ServerLevel level) {
        if (level.getDifficulty() != Difficulty.PEACEFUL || !level.getGameRules().get(GameRules.NATURAL_HEALTH_REGENERATION)) {
            return;
        }
        if (companion.tickCount % 20 == 0) {
            if (companion.getHealth() < companion.getMaxHealth()) {
                companion.heal(1.0F);
            }
            if (this.saturationLevel < FoodConstants.MAX_SATURATION) {
                this.saturationLevel = this.saturationLevel + 1.0F;
            }
        }
        if (companion.tickCount % 10 == 0 && this.needsFood()) {
            this.foodLevel = this.foodLevel + 1;
        }
    }

    public void readAdditionalSaveData(ValueInput input) {
        this.foodLevel = input.getIntOr("foodLevel", FoodConstants.MAX_FOOD);
        this.tickTimer = input.getIntOr("foodTickTimer", 0);
        this.saturationLevel = input.getFloatOr("foodSaturationLevel", FoodConstants.START_SATURATION);
        this.exhaustionLevel = input.getFloatOr("foodExhaustionLevel", 0.0F);
    }

    public void addAdditionalSaveData(ValueOutput output) {
        output.putInt("foodLevel", this.foodLevel);
        output.putInt("foodTickTimer", this.tickTimer);
        output.putFloat("foodSaturationLevel", this.saturationLevel);
        output.putFloat("foodExhaustionLevel", this.exhaustionLevel);
    }

    public int getFoodLevel() {
        return this.foodLevel;
    }

    // Như người chơi: no trên 6 mới chạy nhanh được.
    public boolean hasEnoughFood() {
        return this.foodLevel > FoodConstants.SPRINT_LEVEL;
    }

    public boolean needsFood() {
        return this.foodLevel < FoodConstants.MAX_FOOD;
    }

    public void addExhaustion(float amount) {
        this.exhaustionLevel = Math.min(this.exhaustionLevel + amount * this.exhaustionScale, 40.0F);
        this.pendingThirst += amount; // việc làm đói cũng làm khát (CompanionSurvival lấy ra)
    }

    private float pendingThirst;

    public float takeThirstExhaustion() {
        float amount = pendingThirst;
        pendingThirst = 0.0F;
        return amount;
    }

    public float getSaturationLevel() {
        return this.saturationLevel;
    }

    public float getExhaustionLevel() {
        return this.exhaustionLevel;
    }

    public void setFoodLevel(int food) {
        this.foodLevel = Math.clamp(food, 0, FoodConstants.MAX_FOOD);
    }

    public void setSaturation(float saturation) {
        this.saturationLevel = saturation;
    }
}
