package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.knowledge.FoodTaste;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import java.util.EnumSet;
import net.minecraft.core.component.DataComponents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// A5b: Companion tự ăn như người chơi.
// - Đổi món ăn lên tay chính (vũ khí cất tạm vào đúng ô túi đó), ăn hết thời gian như người chơi, ăn xong cầm lại vũ khí.
// - Yên bình: ăn khi đói đủ để không phí món, hoặc đang mất máu mà chưa no đầy (để hồi máu nhanh).
// - Đánh nhau: chỉ ăn khi máu dưới một nửa, đói dưới 18 và không có địch trong 6 block; địch tới gần 3 block thì bỏ dở.
// - Cấp cứu (máu <= 3 tim): địch sát bên thì ăn Quả chorus để dịch chuyển thoát; không thì ăn Táo vàng.
//   A5b2: ăn cấp cứu thì vừa ăn vừa lùi khỏi con địch gần nhất (né vực/lava qua CompanionFooting), như người chơi.
// - Không bao giờ ăn đồ gây hiệu ứng xấu và Táo vàng phù phép (dành để hồi sinh).
//   Súp nghi vấn vẫn ăn (hiệu ứng ngẫu nhiên, trúng xấu thì chịu như người chơi).
// - A7c: khẩu vị theo FoodTaste (Kén ăn chê đồ sống, Phàm ăn đói lả thì ăn cả Thịt thối; Phàm ăn ăn sớm).
public class CompanionEatGoal extends Goal {
    private static final double SAFE_DIST = 6.0;
    private static final double ABORT_DIST = 3.0;
    private static final double ESCAPE_DIST = 4.0;
    private static final float EMERGENCY_HEALTH = 6.0F;
    private static final int RETRY_COOLDOWN = 20;
    private static final double RETREAT_DIST = 10.0;

    private final SoulfellowEntity companion;
    private int bagSlot = -1;
    private ItemStack storedMainHand = ItemStack.EMPTY;
    private boolean emergency;
    private int cooldown;
    private Mob closestThreat;
    private boolean strafing;
    private float strafeSide = 1.0F;

    public CompanionEatGoal(SoulfellowEntity companion) {
        this.companion = companion;
        // Như người chơi đang ăn: không đánh, không chạy theo; mọi goal di chuyển/nhìn khác tạm dừng.
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        if (companion.isQuarantined() || !(companion.level() instanceof ServerLevel)) {
            return false;
        }
        // Đang kéo cung / nạp nỏ / lao giáo bằng tay chính thì không ăn.
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            return false;
        }
        bagSlot = chooseFoodSlot();
        return bagSlot >= 0;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        companion.getNavigation().stop();
        // Đang giơ khiên thì hạ xuống mới ăn được.
        companion.getShieldControl().lowerForAttack();
        if (companion.isUsingItem()) {
            companion.stopUsingItem();
        }
        SimpleContainer bag = companion.getBag();
        ItemStack food = bag.getItem(bagSlot);
        storedMainHand = companion.getMainHandItem();
        bag.setItem(bagSlot, storedMainHand);
        companion.setItemSlot(EquipmentSlot.MAINHAND, food);
        companion.startUsingItem(InteractionHand.MAIN_HAND);
        companion.setEating(true);
    }

    @Override
    public boolean canContinueToUse() {
        if (!companion.isUsingItem() || companion.getUsedItemHand() != InteractionHand.MAIN_HAND) {
            return false; // ăn xong (hoặc bị ngắt)
        }
        // Đang ăn bình thường mà địch áp sát thì bỏ dở, cầm vũ khí lên.
        return emergency || companion.isSheltered() || nearestThreat(ABORT_DIST) > ABORT_DIST;
    }

    @Override
    public void tick() {
        if (emergency) {
            retreat();
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner != null) {
            companion.getLookControl().setLookAt(owner, 10.0F, companion.getMaxHeadXRot());
        }
    }

    // Ăn cấp cứu: lùi khỏi con địch gần nhất trong lúc ăn (đang dùng đồ nên chỉ đi được 20% tốc độ, như người chơi).
    private void retreat() {
        if (nearestThreat(RETREAT_DIST) > RETREAT_DIST || closestThreat == null) {
            stopStrafe();
            return;
        }
        if (companion.horizontalCollision && companion.getRandom().nextInt(10) == 0) {
            strafeSide = -strafeSide;
        }
        float side = companion.horizontalCollision ? strafeSide : strafeSide * 0.3F;
        strafing = true;
        CompanionFooting.strafe(companion, -1.0F, side);
        companion.lookAt(closestThreat, 30.0F, 30.0F);
    }

    private void stopStrafe() {
        if (strafing) {
            strafing = false;
            companion.xxa = 0.0F;
            companion.zza = 0.0F;
        }
    }

    @Override
    public void stop() {
        stopStrafe();
        closestThreat = null;
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        SimpleContainer bag = companion.getBag();
        ItemStack inHand = companion.getMainHandItem(); // phần ăn còn lại, hoặc cái bát của súp
        if (bagSlot >= 0 && bag.getItem(bagSlot) == storedMainHand) {
            // Trả về như cũ: vũ khí lên tay, đồ ăn còn lại vào lại ô túi.
            bag.setItem(bagSlot, inHand);
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        } else if (!inHand.isEmpty()) {
            // Túi đã bị chủ xếp lại trong lúc ăn: cất đồ đang cầm vào túi, đầy thì rơi xuống chân.
            companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ItemStack left = bag.addItem(inHand);
            if (!left.isEmpty() && companion.level() instanceof ServerLevel level) {
                companion.spawnAtLocation(level, left);
            }
        }
        bagSlot = -1;
        storedMainHand = ItemStack.EMPTY;
        emergency = false;
        cooldown = RETRY_COOLDOWN;
        companion.setEating(false);
    }

    // ---------- Chọn món ----------

    private int chooseFoodSlot() {
        float health = companion.getHealth();
        float maxHealth = companion.getMaxHealth();
        int foodLevel = companion.getHunger().getFoodLevel();
        boolean hurt = health < maxHealth;
        SimpleContainer bag = companion.getBag();

        // Cấp cứu.
        emergency = false;
        if (hurt && health <= EMERGENCY_HEALTH) {
            int slot = -1;
            if (nearestThreat(ESCAPE_DIST) <= ESCAPE_DIST) {
                slot = findItem(bag, Items.CHORUS_FRUIT);
            }
            if (slot < 0) {
                slot = findItem(bag, Items.GOLDEN_APPLE);
            }
            if (slot >= 0) {
                emergency = true;
                return slot;
            }
        }

        // 26.4: đang bị Đóng băng mà có Xô sữa thì uống để gỡ hiệu ứng (lúc nào cũng được, như người chơi).
        if (com.tranquoc.soulfellow.ai.DeepFreeze.isFreezing(companion)) {
            int milk = findItem(bag, Items.MILK_BUCKET);
            if (milk >= 0) {
                return milk;
            }
        }

        // Fright's Delight: dính Hoảng loạn / Ớn lạnh / Nhiễm bệnh / Đói mà có món giải trong túi thì ăn ngay (như uống sữa).
        int antidote = com.tranquoc.soulfellow.ai.Antidotes.slot(companion);
        if (antidote >= 0) {
            return antidote;
        }

        // Khát: uống Chai nước / ăn món có nước trong túi (lúc yên ổn, không có địch quanh).
        LivingEntity busyWith = companion.getTarget();
        if ((busyWith == null || !busyWith.isAlive()) && (companion.isSheltered() || nearestThreat(SAFE_DIST) > SAFE_DIST)) {
            for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
                int drink = addon.drinkSlot(companion);
                if (drink >= 0) {
                    return drink;
                }
            }
        }

        if (foodLevel >= FoodConstants.MAX_FOOD) {
            return -1;
        }
        LivingEntity target = companion.getTarget();
        boolean fighting = target != null && target.isAlive();
        // A5b3: đang trốn trong hộp tự xây thì coi như an toàn, ăn như lúc yên bình.
        if (!companion.isSheltered() && (fighting || nearestThreat(SAFE_DIST) <= SAFE_DIST)) {
            boolean needs = health <= maxHealth / 2.0F && foodLevel < FoodConstants.HEAL_LEVEL;
            if (!needs || nearestThreat(SAFE_DIST) <= SAFE_DIST) {
                return -1;
            }
            return bestFood(companion, bag, foodLevel, true);
        }
        // Mất máu mà chưa no đầy: ăn món no nhất (chấp nhận phí) để được hồi máu.
        return bestFood(companion, bag, foodLevel, hurt || FoodTaste.eatsEarly(companion));
    }

    // Món no nhất trong túi mà Companion chịu ăn. allowWaste = false thì chỉ chọn món không làm tràn thanh đói.
    private static int bestFood(SoulfellowEntity companion, SimpleContainer bag, int foodLevel, boolean allowWaste) {
        int cooked = bestFood(companion, bag, foodLevel, allowWaste, false);
        if (cooked >= 0 || foodLevel > RAW_OK_FOOD_LEVEL) {
            return cooked;
        }
        return bestFood(companion, bag, foodLevel, allowWaste, true); // đói lả mà chỉ còn đồ sống: đành ăn
    }

    // Beta 2: đồ sống (Thịt, Cá, Khoai tây chưa nướng) để dành nướng chín; chỉ ăn sống khi đói tới mức này.
    private static final int RAW_OK_FOOD_LEVEL = 6;

    private static int bestFood(SoulfellowEntity companion, SimpleContainer bag, int foodLevel, boolean allowWaste,
                                boolean allowRaw) {
        int best = -1;
        float bestScore = -Float.MAX_VALUE;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!FoodTaste.willEat(stack, companion, foodLevel)) {
                continue;
            }
            if (!allowRaw && Cookery.isRawFood(companion.level(), stack)) {
                continue;
            }
            FoodProperties food = stack.get(DataComponents.FOOD);
            if (food == null) {
                continue;
            }
            if (!allowWaste && food.nutrition() > FoodConstants.MAX_FOOD - foodLevel) {
                continue;
            }
            float score = food.nutrition() + food.saturation() + FoodTaste.preference(stack, companion);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    private static int findItem(SimpleContainer bag, net.minecraft.world.item.Item item) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }

    // Món ăn hằng ngày: có giá trị no, không gây hiệu ứng xấu, không phải đồ để dành (A6a: theo ItemKnowledge).
    public static boolean isEverydayFood(ItemStack stack) {
        return ItemKnowledge.role(stack) == ItemKnowledge.Role.FOOD;
    }

    // Có hiệu ứng xấu khi ăn (Thịt thối, Mắt nhện, Cá nóc, Khoai tây độc, Thịt gà sống...).
    public static boolean isHarmful(ItemStack stack) {
        return ItemKnowledge.hasHarmfulEffect(stack);
    }

    // Khoảng cách tới con địch gần nhất (mục tiêu của mình, hoặc con đang nhắm mình / chủ). Không có thì trả về vô cực.
    private double nearestThreat(double radius) {
        Player owner = companion.getOwnerPlayer();
        LivingEntity target = companion.getTarget();
        double best = Double.MAX_VALUE;
        closestThreat = null;
        for (Mob mob : companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(radius),
                m -> m != companion && m.isAlive() && !RangedCombat.isFriendly(companion, m)
                        && (m == target || m.getTarget() == companion || (owner != null && m.getTarget() == owner)))) {
            double dist = companion.distanceTo(mob);
            if (dist < best) {
                best = dist;
                closestThreat = mob;
            }
        }
        return best;
    }
}
