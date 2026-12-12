package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.ai.CompanionEatGoal;
import com.tranquoc.soulfellow.personality.SurvivalStyle;
import java.util.UUID;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// A4: gục ngã thay vì chết (chỉ Companion đã có chủ).
// - Máu về 0 (không có Vật tổ bất tử trên tay): quỳ một chân, đầu cúi gục, không đi, không đánh, quái mới không nhắm tới.
// - Thời gian chờ cứu: 20 + 2 × độ đói giây. Cho ăn kéo dài (tối đa 120 giây): Táo vàng +30 (kèm hiệu ứng),
//   Cà rốt vàng +20, đồ ăn thường +1 giây cho mỗi điểm đói. Bị đánh: mỗi giây tối đa một lần −5 giây, không dưới 10 giây.
// - Cho uống thuốc có lợi: như Táo vàng (+30 giây, nhận hiệu ứng), không dậy.
// - Cứu: ngồi (Shift) giữ chuột phải 3 giây (trúng đòn hoặc ra xa 3 khối là ngắt) -> dậy 4 máu, đói tối đa 6,
//   Yếu và Chậm 30 giây. Táo vàng phù phép, hoặc CHỦ ném thuốc có lợi trúng -> dậy ngay, không bị phạt.
// - Bậc vòng từ 4 trở lên: chỉ chủ cứu được; thấp hơn thì người khác cũng cứu được.
// - Hết giờ: đồ rơi tại chỗ, linh hồn về vòng tay (giữ tên, tính cách, hảo cảm); hồi sinh ở Bàn tế.
public class CompanionDowned {
    private static final int BASE_SECONDS = 20;
    private static final int SECONDS_PER_FOOD = 2;
    private static final int MAX_SECONDS = 120;
    private static final int HIT_PENALTY_SECONDS = 5;
    private static final int HIT_FLOOR_SECONDS = 10;
    private static final int REVIVE_HOLD_TICKS = 60;
    private static final int REVIVE_GAP_TICKS = 10;
    private static final double REVIVE_RANGE = 3.0;
    private static final int PENALTY_TICKS = 600;
    private static final int OWNER_ONLY_TIER = 4;

    private final SoulfellowEntity companion;
    private boolean downed;
    private int ticksLeft;
    private long lastHitPenalty = Long.MIN_VALUE;
    private DamageSource cause;
    private UUID reviver;
    private long reviveStart;
    private long reviveLast;

    public CompanionDowned(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public boolean isDowned() {
        return downed;
    }

    public int secondsLeft() {
        return Mth.ceil(ticksLeft / 20.0F);
    }

    // ---------- Vào trạng thái gục ----------

    public void enter(DamageSource source) {
        downed = true;
        com.tranquoc.soulfellow.item.Handbook.unlock(companion, com.tranquoc.soulfellow.item.Handbook.Book.COMBAT);
        cause = source;
        // A7b: Dẻo dai +20 giây, Mảnh mai −10 giây (nhân theo mức), không dưới 10 giây.
        int seconds = BASE_SECONDS + SECONDS_PER_FOOD * companion.getHunger().getFoodLevel()
                + SurvivalStyle.downedBonusSeconds(companion);
        ticksLeft = Math.max(HIT_FLOOR_SECONDS, seconds) * 20;
        reviver = null;
        companion.setHealth(1.0F);
        companion.stopUsingItem();
        companion.getNavigation().stop();
        companion.setTarget(null);
        companion.setPose(Pose.SITTING);
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            // Câu ngắn gọi cứu (thoại khẩn cấp được phép), rồi dòng thông tin vị trí và thời gian.
            companion.tellOwner(Component.translatable("soulfellow.chat.call_help"));
            owner.sendSystemMessage(Component.translatable("soulfellow.downed.alert", companion.getDisplayName(), where(), secondsLeft()));
        }
    }

    private String where() {
        return companion.getBlockX() + ", " + companion.getBlockY() + ", " + companion.getBlockZ();
    }

    // ---------- Mỗi tick ----------

    public void tick(ServerLevel level) {
        if (!downed) {
            return;
        }
        companion.setPose(Pose.SITTING);
        companion.setTarget(null);
        companion.getNavigation().stop();
        long now = level.getGameTime();
        if (reviver != null && now - reviveLast > REVIVE_GAP_TICKS) {
            reviver = null; // người cứu buông chuột
        }
        if (--ticksLeft <= 0) {
            downed = false;
            companion.returnSoulToBracelet(); // A4b: đồ rơi tại chỗ, linh hồn về vòng tay
            return;
        }
        if (ticksLeft % 20 == 0 && reviver == null) {
            Player owner = companion.getOwnerPlayer();
            if (owner != null) {
                owner.sendOverlayMessage(Component.translatable("soulfellow.downed.status", companion.getDisplayName(), where(), secondsLeft()));
            }
        }
    }

    // Bị đánh lúc đang gục: không mất máu, chỉ mất thời gian. Trả về true nếu đã nuốt sát thương.
    // Sát thương xuyên bất tử (/kill, rơi khỏi thế giới) thì chết thật.
    public boolean absorbHit(ServerLevel level, DamageSource source) {
        if (source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            downed = false;
            return false;
        }
        long now = level.getGameTime();
        if (now - lastHitPenalty >= 20) {
            lastHitPenalty = now;
            int floor = HIT_FLOOR_SECONDS * 20;
            if (ticksLeft > floor) {
                ticksLeft = Math.max(floor, ticksLeft - HIT_PENALTY_SECONDS * 20);
            }
        }
        return true;
    }

    // ---------- Người chơi chạm vào Companion đang gục ----------

    public InteractionResult interact(Player player, InteractionHand hand) {
        if (!(companion.level() instanceof ServerLevel level)) {
            return InteractionResult.SUCCESS;
        }
        if (!canRevive(player)) {
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.owner_only", companion.getDisplayName()));
            return InteractionResult.SUCCESS;
        }
        ItemStack held = player.getItemInHand(hand);

        // Cứu ngay, không bị phạt.
        if (held.is(Items.ENCHANTED_GOLDEN_APPLE)) {
            applyConsumable(level, held);
            companion.useItemOf(player, hand, held);
            revive(false);
            return InteractionResult.SUCCESS;
        }

        // Cho uống thuốc có lợi: như Táo vàng, chỉ kéo dài thời gian (+30 giây) và nhận hiệu ứng, không dậy.
        if (isBeneficialPotion(held)) {
            applyConsumable(level, held);
            ticksLeft = Math.min(MAX_SECONDS * 20, ticksLeft + 30 * 20);
            companion.useItemOf(player, hand, held);
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.time_added", 30, secondsLeft()));
            return InteractionResult.SUCCESS;
        }

        // Cho ăn: kéo dài thời gian chờ cứu.
        FoodProperties food = held.get(DataComponents.FOOD);
        if (food != null) {
            if (CompanionEatGoal.isHarmful(held)) {
                player.sendOverlayMessage(Component.translatable("soulfellow.downed.wont_eat", companion.getDisplayName()));
                return InteractionResult.SUCCESS;
            }
            int seconds = held.is(Items.GOLDEN_APPLE) ? 30 : held.is(Items.GOLDEN_CARROT) ? 20 : food.nutrition();
            if (held.is(Items.GOLDEN_APPLE)) {
                applyConsumable(level, held); // hiệu ứng của Táo vàng
            } else {
                companion.playSound(SoundEvents.GENERIC_EAT.value(), 1.0F, 1.0F);
            }
            companion.getHunger().eat(food);
            ticksLeft = Math.min(MAX_SECONDS * 20, ticksLeft + seconds * 20);
            companion.useItemOf(player, hand, held);
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.time_added", seconds, secondsLeft()));
            return InteractionResult.SUCCESS;
        }

        // Đỡ dậy: ngồi và giữ chuột phải 3 giây (game gửi lại tương tác liên tục khi giữ chuột).
        if (!player.isShiftKeyDown()) {
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.how_to_help", companion.getDisplayName()));
            return InteractionResult.SUCCESS;
        }
        long now = level.getGameTime();
        if (reviver == null || !reviver.equals(player.getUUID()) || now - reviveLast > REVIVE_GAP_TICKS) {
            reviver = player.getUUID();
            reviveStart = now;
        }
        reviveLast = now;
        if (player.hurtTime > 0 || player.distanceTo(companion) > REVIVE_RANGE) {
            reviver = null;
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.interrupted"));
            return InteractionResult.SUCCESS;
        }
        long held3 = now - reviveStart;
        if (held3 >= REVIVE_HOLD_TICKS) {
            revive(true);
        } else {
            int percent = (int) (held3 * 100 / REVIVE_HOLD_TICKS);
            player.sendOverlayMessage(Component.translatable("soulfellow.downed.helping", companion.getDisplayName(), percent));
        }
        return InteractionResult.SUCCESS;
    }

    // Chủ ném thuốc có lợi trúng (thuốc ném, thuốc lưu lại, kể cả Hồi máu tức thì): dậy ngay.
    public void onBeneficialSplash() {
        if (downed) {
            revive(false);
        }
    }

    private boolean canRevive(Player player) {
        return companion.isOwnedBy(player) || companion.getBondTier() < OWNER_ONLY_TIER;
    }

    private static boolean isBeneficialPotion(ItemStack stack) {
        if (!stack.is(Items.POTION)) {
            return false;
        }
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (contents == null) {
            return false;
        }
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().value().isBeneficial()) {
                return true;
            }
        }
        return false;
    }

    // Áp hiệu ứng của món (thuốc, táo) lên Companion như khi tự ăn / uống; món thật thì trừ ở tay người cứu.
    private void applyConsumable(ServerLevel level, ItemStack held) {
        Consumable consumable = held.get(DataComponents.CONSUMABLE);
        if (consumable != null) {
            // Uống / ăn thì không tính là "được ném thuốc", kể cả thuốc Hồi máu tức thì.
            companion.withoutSplashRevive(() -> consumable.onConsume(level, companion, held.copyWithCount(1)));
        }
    }

    private void revive(boolean penalty) {
        downed = false;
        reviver = null;
        companion.setPose(Pose.STANDING);
        companion.setHealth(Math.max(companion.getHealth(), 4.0F));
        if (penalty) {
            CompanionHunger hunger = companion.getHunger();
            if (hunger.getFoodLevel() > 6) {
                hunger.setFoodLevel(6);
            }
            hunger.setSaturation(Math.min(hunger.getSaturationLevel(), hunger.getFoodLevel()));
            companion.addEffect(new MobEffectInstance(MobEffects.WEAKNESS, PENALTY_TICKS));
            companion.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, PENALTY_TICKS));
        }
        if (penalty) {
            // Được đỡ dậy: đứng dậy từ tư thế quỳ (1 giây), vài đốm xanh, tiếng nhẹ.
            companion.startRise(SoulfellowEntity.RISE_TICKS, SoulfellowEntity.RiseKind.REVIVE);
            if (companion.level() instanceof ServerLevel level) {
                level.sendParticles(ParticleTypes.HAPPY_VILLAGER, companion.getX(), companion.getY() + 1.0, companion.getZ(),
                        12, 0.4, 0.5, 0.4, 0.0);
            }
            companion.playSound(SoundEvents.PLAYER_LEVELUP, 0.5F, 1.3F);
        } else {
            // Cứu ngay (Táo vàng phù phép, chủ ném thuốc): màn "linh hồn trở về" riêng (xem SoulfellowEntity).
            companion.playInstantRevive();
        }
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            owner.sendSystemMessage(Component.translatable("soulfellow.downed.rescued", companion.getDisplayName()));
            ModAdvancements.award(owner, ModAdvancements.RESCUE);
            // Hảo cảm: được cứu khi gục (cứu ngay bằng Táo vàng phù phép / thuốc thì nhiều hơn).
            companion.gainAffinity(CompanionBond.Source.RESCUE,
                    penalty ? SoulfellowConfig.get().bond.rescue : SoulfellowConfig.get().bond.instantRevive);
            companion.remember(CompanionMemories.Kind.RESCUED, "");
            if (!penalty) {
                ModAdvancements.award(owner, ModAdvancements.INSTANT_REVIVE);
            }
        }
    }

    // A4c3: hồi sinh từ linh hồn — bỏ hẳn trạng thái gục (dữ liệu linh hồn được lưu lúc đang gục).
    public void clear() {
        downed = false;
        ticksLeft = 0;
        reviver = null;
        cause = null;
    }

    // ---------- Lưu / đọc ----------

    public void save(ValueOutput output) {
        output.putBoolean("Downed", downed);
        output.putInt("DownedTicks", ticksLeft);
    }

    public void load(ValueInput input) {
        downed = input.getBooleanOr("Downed", false);
        ticksLeft = input.getIntOr("DownedTicks", 0);
        if (downed) {
            companion.setPose(Pose.SITTING);
        }
    }
}
