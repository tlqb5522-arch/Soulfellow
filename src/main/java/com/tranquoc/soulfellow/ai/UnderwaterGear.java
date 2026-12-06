package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Guardian;
import net.minecraft.world.entity.monster.zombie.Drowned;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.MobBucketItem;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.phys.AABB;

// Beta 1: dưới nước nâng cao (phần không cần đi lại), gọi mỗi tick từ SoulfellowEntity.
//   - Đồ lặn: đang ở dưới nước (và 10 giây sau khi lên) thì tính thêm điểm cho Mũ rùa, mũ Hô hấp / Thủy chiến,
//     ủng Lướt nước sâu, nên lần tự mặc giáp kế tiếp (autoEquip) đổi sang; lên bờ thì đổi lại đồ tốt nhất.
//   - Có 5 Vảy rùa thì tự làm Mũ rùa (cần Bàn chế tạo).
//   - Lặn lâu (còn dưới nửa thanh khí) mà có Thuốc thở dưới nước thì uống như người chơi.
//   - Drowned cầm đinh ba đang nhắm mình / chủ thì hạ nó trước.
//   - Mang Kỳ nhông trong xô: gặp Guardian dưới nước thì thả ra (Kỳ nhông tự đánh Guardian).
public class UnderwaterGear {
    private static final int WATER_MEMORY = 200;
    private static final int DRINK_TICKS = 40;
    private static final double DROWNED_RANGE = 16.0;
    private static final double GUARDIAN_RANGE = 16.0;
    private static final int RELEASE_INTERVAL = 100;

    private final SoulfellowEntity companion;
    private int waterTicks;
    private int potionSlot = -1;
    private ItemStack storedMainHand = ItemStack.EMPTY;
    private int drinkTicks;
    private int releaseCooldown;
    private boolean wantsAxolotls;
    private boolean releasedSaid;

    public UnderwaterGear(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public boolean inWaterMode() {
        return waterTicks > 0;
    }

    public boolean wantsAxolotls() {
        return wantsAxolotls;
    }

    public void setWantsAxolotls(boolean wants) {
        this.wantsAxolotls = wants;
        this.releasedSaid = false;
    }

    public boolean isDrinking() {
        return potionSlot >= 0;
    }

    // Điểm cộng cho đồ lặn khi đang ở dưới nước (so cùng điểm giáp trong autoEquip).
    public double waterBonus(ItemStack stack, EquipmentSlot slot) {
        if (!inWaterMode() || stack.isEmpty()) {
            return 0.0;
        }
        if (slot == EquipmentSlot.HEAD) {
            double bonus = stack.is(Items.TURTLE_HELMET) ? 4.0 : 0.0;
            bonus += 2.0 * RangedCombat.enchantLevel(companion.level(), stack, Enchantments.RESPIRATION);
            bonus += 2.0 * RangedCombat.enchantLevel(companion.level(), stack, Enchantments.AQUA_AFFINITY);
            return bonus;
        }
        if (slot == EquipmentSlot.FEET) {
            return 2.0 * RangedCombat.enchantLevel(companion.level(), stack, Enchantments.DEPTH_STRIDER);
        }
        return 0.0;
    }

    public void tick(ServerLevel level) {
        if (companion.isEyeInFluid(FluidTags.WATER)) {
            if (waterTicks == 0) {
                companion.autoEquip(); // vừa xuống nước: đổi đồ lặn ngay
            }
            waterTicks = WATER_MEMORY;
        } else if (waterTicks > 0) {
            waterTicks--;
            if (waterTicks == 0) {
                companion.autoEquip();
            }
        }
        tickDrink();
        if (releaseCooldown > 0) {
            releaseCooldown--;
        }
        if (companion.tickCount % 20 != 0) {
            return;
        }
        craftTurtleHelmet(level);
        if (!isDrinking() && shouldDrink()) {
            startDrink();
        }
        preferTridentDrowned(level);
        releaseAxolotl(level);
    }

    // ---------- Mũ rùa ----------

    private void craftTurtleHelmet(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        if (CompanionCrafting.count(bag, s -> s.is(Items.TURTLE_SCUTE)) < 5
                || CompanionCrafting.count(bag, s -> s.is(Items.TURTLE_HELMET)) > 0
                || companion.getItemBySlot(EquipmentSlot.HEAD).is(Items.TURTLE_HELMET)
                || companion.getTarget() != null || !CompanionCrafting.ensureTable(companion, level)) {
            return;
        }
        ItemStack s = new ItemStack(Items.TURTLE_SCUTE);
        List<ItemStack> grid = List.of(s, s.copy(), s.copy(), s.copy(), ItemStack.EMPTY, s.copy());
        ItemStack result = CompanionCrafting.result(level, 3, 2, grid);
        if (result.is(Items.TURTLE_HELMET) && CompanionCrafting.take(bag, st -> st.is(Items.TURTLE_SCUTE), 5)) {
            CompanionCrafting.give(companion, result);
            companion.tellOwner(Component.translatable("soulfellow.water.turtle_helmet"));
        }
    }

    // ---------- Thuốc thở dưới nước ----------

    private boolean shouldDrink() {
        return companion.isEyeInFluid(FluidTags.WATER) && !companion.isEating() && !companion.isUsingItem()
                && companion.getAirSupply() < companion.getMaxAirSupply() / 2
                && !companion.hasEffect(MobEffects.WATER_BREATHING) && !companion.hasEffect(MobEffects.CONDUIT_POWER)
                && findPotion() >= 0;
    }

    private int findPotion() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            PotionContents contents = stack.is(Items.POTION) ? stack.get(DataComponents.POTION_CONTENTS) : null;
            if (contents == null) {
                continue;
            }
            for (MobEffectInstance effect : contents.getAllEffects()) {
                if (effect.getEffect().value() == MobEffects.WATER_BREATHING.value()) {
                    return i;
                }
            }
        }
        return -1;
    }

    // Như CompanionDescendGoal uống Thuốc rơi chậm: chai lên tay chính, món cũ cất tạm vào ô đó.
    private void startDrink() {
        int slot = findPotion();
        if (slot < 0) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        ItemStack potion = bag.getItem(slot);
        storedMainHand = companion.getMainHandItem();
        bag.setItem(slot, storedMainHand);
        companion.setItemSlot(EquipmentSlot.MAINHAND, potion);
        companion.setEating(true);
        companion.startUsingItem(InteractionHand.MAIN_HAND);
        potionSlot = slot;
        drinkTicks = 0;
    }

    private void tickDrink() {
        if (potionSlot < 0) {
            return;
        }
        if (companion.isUsingItem() && ++drinkTicks < DRINK_TICKS + 20) {
            return;
        }
        if (companion.isUsingItem()) {
            companion.stopUsingItem();
        }
        SimpleContainer bag = companion.getBag();
        ItemStack inHand = companion.getMainHandItem();
        if (bag.getItem(potionSlot) == storedMainHand) {
            bag.setItem(potionSlot, inHand);
        } else if (!inHand.isEmpty()) {
            CompanionCrafting.give(companion, inHand);
        }
        companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        companion.setEating(false);
        storedMainHand = ItemStack.EMPTY;
        potionSlot = -1;
    }

    // ---------- Drowned cầm đinh ba ----------

    private void preferTridentDrowned(ServerLevel level) {
        LivingEntity current = companion.getTarget();
        if (current instanceof Drowned d && d.getMainHandItem().is(Items.TRIDENT)) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        Drowned best = null;
        double bestDist = Double.MAX_VALUE;
        for (Drowned d : level.getEntitiesOfClass(Drowned.class, companion.getBoundingBox().inflate(DROWNED_RANGE))) {
            if (!d.isAlive() || !d.getMainHandItem().is(Items.TRIDENT)) {
                continue;
            }
            LivingEntity aim = d.getTarget();
            if (aim != companion && (owner == null || aim != owner)) {
                continue;
            }
            if (!CompanionTargetRules.isValidTarget(companion, d) || !companion.getSensing().hasLineOfSight(d)) {
                continue;
            }
            double dist = companion.distanceToSqr(d);
            if (dist < bestDist) {
                bestDist = dist;
                best = d;
            }
        }
        if (best != null) {
            companion.setTarget(best);
        }
    }

    // ---------- Thả Kỳ nhông ----------

    private void releaseAxolotl(ServerLevel level) {
        if (releaseCooldown > 0 || !companion.isInWater()) {
            return;
        }
        if (level.getEntitiesOfClass(Guardian.class, companion.getBoundingBox().inflate(GUARDIAN_RANGE), Guardian::isAlive).isEmpty()) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.is(Items.AXOLOTL_BUCKET) || !(stack.getItem() instanceof MobBucketItem bucket)) {
                continue;
            }
            BlockPos pos = companion.blockPosition();
            if (!level.getFluidState(pos).is(FluidTags.WATER)) {
                return;
            }
            // Như người chơi đổ xô Kỳ nhông vào nước: Kỳ nhông ra, tay còn Xô rỗng.
            bucket.checkExtraContent(companion, level, stack, pos);
            level.playSound(null, pos, SoundEvents.BUCKET_EMPTY_AXOLOTL, SoundSource.NEUTRAL, 1.0F, 1.0F);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            bag.setItem(i, new ItemStack(Items.BUCKET));
            releaseCooldown = RELEASE_INTERVAL;
            if (!releasedSaid) {
                releasedSaid = true;
                companion.tellOwner(Component.translatable("soulfellow.water.axolotl_released"));
            }
            if (CompanionCrafting.count(bag, s -> s.is(Items.AXOLOTL_BUCKET)) == 0) {
                wantsAxolotls = false;
            }
            return;
        }
    }
}
