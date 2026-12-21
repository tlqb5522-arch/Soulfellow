package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.item.ItemStack;

// A2: tự đổi vũ khí giữa trận, lấy từ túi.
// - Mục tiêu từ 5 block trở ra và có cung/nỏ bắn được: cầm lên (ưu tiên nỏ đã nạp).
// - Mục tiêu gần (< 3 block): cầm vũ khí cận chiến tốt nhất trong túi (hoặc cất cung, tay không).
// Có thời gian chờ giữa hai lần đổi để không đổi qua đổi lại liên tục.
// A3d: đánh creeper thì không theo khoảng cách mà theo CreeperTactics:
// món một nhát chết được > cung/nỏ > giáo (chọc từ xa) > vũ khí cận chiến tốt nhất > tay không.
public class WeaponSwitcher {
    private static final double SWITCH_TO_BOW_DIST = 5.0;
    private static final double SWITCH_TO_MELEE_DIST = 3.0;
    private static final int SWITCH_COOLDOWN = 10;

    private final SoulfellowEntity companion;
    private int cooldown;

    public WeaponSwitcher(SoulfellowEntity companion) {
        this.companion = companion;
    }

    // Đang cầm cung và còn tên.
    // Đang cầm thứ bắn/ném được, hoặc đinh ba vừa ném đang bay về (chờ ở tầm xa).
    public boolean rangedReady() {
        return RangedCombat.canFire(companion, companion.getMainHandItem()) || companion.hasThrownTrident();
    }

    // Có cung/nỏ bắn được trong tay hoặc trong túi.
    public boolean hasRangedOption() {
        return rangedReady() || findRangedReady() >= 0;
    }

    public void tick() {
        if (cooldown > 0) {
            cooldown--;
            return;
        }
        LivingEntity target = companion.getTarget();
        if (target == null || !target.isAlive()) {
            return;
        }
        // Đang kéo cung dở thì chỉ đổi khi địch đã áp sát. (Giơ khiên tay phụ thì vẫn đổi được.)
        double dist = companion.distanceTo(target);
        boolean drawing = companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND;
        if (drawing && dist >= SWITCH_TO_MELEE_DIST) {
            return;
        }
        chooseWeapon(dist);
    }

    // Tách riêng để GameTest gọi trực tiếp.
    public void chooseWeapon(double distanceToTarget) {
        ItemStack main = companion.getMainHandItem();
        if (companion.getTarget() instanceof Creeper creeper && chooseAgainstCreeper(creeper, main)) {
            return;
        }
        if (chooseByClass(distanceToTarget, main)) {
            return;
        }
        if (distanceToTarget >= SWITCH_TO_BOW_DIST) {
            if (RangedCombat.canFire(companion, main)) {
                return;
            }
            // A2d: đang cầm giáo và địch trong tầm lao (≤ 10 block) thì giữ giáo để lao.
            if (main.has(DataComponents.KINETIC_WEAPON) && distanceToTarget <= 10.0) {
                return;
            }
            int rangedSlot = findRangedReady();
            if (rangedSlot >= 0) {
                swapWithBag(rangedSlot);
            }
        } else if (distanceToTarget < SWITCH_TO_MELEE_DIST) {
            LivingEntity target = companion.getTarget();
            // Giáo (tầm tối thiểu) không đánh được ở cự ly sát: coi như 0 để đổi sang món khác.
            double reach = Math.max(0.0, distanceToTarget - 0.3);
            double current = usableAt(main, reach) ? meleeScore(main, target) : 0.0;
            int meleeSlot = findBestMelee(current, target, reach);
            if (meleeSlot >= 0) {
                swapWithBag(meleeSlot);
            } else if (RangedCombat.isRangedWeapon(main)) {
                int empty = findEmptySlot();
                if (empty >= 0) {
                    swapWithBag(empty); // cất cung/nỏ, đánh tay không
                }
            }
        }
    }

    // Beta 2: nghề chiến đấu chủ giao. Trả true nếu đã quyết xong (giữ hoặc đã đổi).
    private boolean chooseByClass(double dist, ItemStack main) {
        com.tranquoc.soulfellow.entity.CombatClass cls = companion.getCombatClass();
        switch (cls) {
            case MAGE, PRIEST -> {
                if (!com.tranquoc.soulfellow.compat.SpellCompat.available()
                        || dist < (cls == com.tranquoc.soulfellow.entity.CombatClass.MAGE ? 1.5 : 2.5)) {
                    return false;
                }
                if (casterWeapon(main, cls)) {
                    return true;
                }
                SimpleContainer bag = companion.getBag();
                for (int i = 0; i < bag.getContainerSize(); i++) {
                    if (casterWeapon(bag.getItem(i), cls)) {
                        swapWithBag(i);
                        return true;
                    }
                }
                return false;
            }
            case ARCHER -> {
                if (dist < SWITCH_TO_MELEE_DIST) {
                    return false;
                }
                if (RangedCombat.canFire(companion, main)) {
                    return true;
                }
                int slot = findRangedReady();
                if (slot >= 0) {
                    swapWithBag(slot);
                    return true;
                }
                return false;
            }
            case WARRIOR, ROGUE, PALADIN -> {
                if (!RangedCombat.isRangedWeapon(main)) {
                    return true; // không đổi sang cung
                }
                LivingEntity target = companion.getTarget();
                int meleeSlot = target == null ? -1 : findBestMelee(0.0, target, SWITCH_TO_MELEE_DIST);
                if (meleeSlot >= 0) {
                    swapWithBag(meleeSlot);
                }
                return true;
            }
            default -> {
                // Tự chọn: chủ đưa gậy phép thì vẫn giữ để niệm khi địch chưa áp sát.
                return dist >= 2.5 && com.tranquoc.soulfellow.compat.SpellCompat.hasHarmful(companion, main);
            }
        }
    }

    private boolean casterWeapon(ItemStack stack, com.tranquoc.soulfellow.entity.CombatClass cls) {
        if (stack.isEmpty()) {
            return false;
        }
        boolean harmful = com.tranquoc.soulfellow.compat.SpellCompat.hasHarmful(companion, stack);
        return cls == com.tranquoc.soulfellow.entity.CombatClass.MAGE ? harmful
                : harmful || com.tranquoc.soulfellow.compat.SpellCompat.hasHelpful(companion, stack);
    }

    // A3d: trả về true nếu đã quyết xong (giữ nguyên hoặc đã đổi); false thì dùng luật khoảng cách bình thường.
    private boolean chooseAgainstCreeper(Creeper creeper, ItemStack main) {
        if (CreeperTactics.canOneShot(companion, creeper)) {
            return true;
        }
        int oneShot = CreeperTactics.oneShotSlot(companion, creeper);
        if (oneShot >= 0) {
            swapWithBag(oneShot);
            return true;
        }
        if (RangedCombat.canFire(companion, main) || companion.hasThrownTrident()) {
            return true;
        }
        int rangedSlot = findRangedReady();
        if (rangedSlot >= 0) {
            swapWithBag(rangedSlot);
            return true;
        }
        // Không bắn được: có giáo thì cầm giáo để chọc từ ngoài tầm creeper bắt đầu rít.
        if (CreeperTactics.canPoke(companion, main)) {
            return true;
        }
        int pokeSlot = findBestPoke(creeper);
        if (pokeSlot >= 0) {
            swapWithBag(pokeSlot);
            return true;
        }
        // Không có giáo: lấy vũ khí cận chiến tốt nhất ở mọi khoảng cách (đánh rồi lùi).
        double current = meleeScore(main, creeper);
        int meleeSlot = findBestMelee(current, creeper, 3.0);
        if (meleeSlot >= 0) {
            swapWithBag(meleeSlot);
        }
        return true;
    }

    private int findBestPoke(Creeper creeper) {
        SimpleContainer bag = companion.getBag();
        int best = -1;
        double bestScore = 0.0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!CreeperTactics.canPoke(companion, stack)) {
                continue;
            }
            double score = meleeScore(stack, creeper);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    // Đánh rồng: cầm cung lên (từ túi) nếu có cung còn tên. Trả về true khi đang cầm cung bắn được.
    public boolean equipBow() {
        if (RangedCombat.isBow(companion.getMainHandItem()) && RangedCombat.canFire(companion, companion.getMainHandItem())) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (RangedCombat.isBow(stack) && RangedCombat.canFire(companion, stack)) {
                swapWithBag(i);
                return true;
            }
        }
        return false;
    }

    // Ưu tiên nỏ đã nạp sẵn (bắn ngay được), rồi tới cung/nỏ còn đạn.
    private int findRangedReady() {
        SimpleContainer bag = companion.getBag();
        int fallback = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (RangedCombat.isCrossbow(stack) && CrossbowItem.isCharged(stack)) {
                return i;
            }
            if (fallback < 0 && RangedCombat.canFire(companion, stack)) {
                fallback = i;
            }
        }
        return fallback;
    }

    // Vũ khí cận chiến mạnh hơn món đang cầm (cung coi như 0).
    private int findBestMelee(double currentScore, LivingEntity target, double reach) {
        SimpleContainer bag = companion.getBag();
        int best = -1;
        double bestScore = currentScore;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!usableAt(bag.getItem(i), reach)) {
                continue; // không rút giáo ra đánh sát
            }
            double score = meleeScore(bag.getItem(i), target);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        return best;
    }

    // Sát thương cộng thêm khi cầm ở tay chính; chỉ tính đồ có thành phần vũ khí (kiếm, rìu, đinh ba...).
    // A2c: đánh sinh vật dưới nước thì cộng thêm sát thương của Impaling (2.5 mỗi cấp).
    private double meleeScore(ItemStack stack, LivingEntity target) {
        double score = baseMeleeScore(stack);
        if (score > 0.0 && target != null && target.is(EntityTypeTags.SENSITIVE_TO_IMPALING)) {
            score += 2.5 * RangedCombat.enchantLevel(companion.level(), stack, Enchantments.IMPALING);
        }
        return score > 0.0 ? (1.0 + score) * attackSpeed(stack) : 0.0;
    }

    // Sát thương theo thời gian như người chơi (com chờ nạp đầy đòn theo tốc độ đánh): sát thương mỗi đòn × số đòn
    // mỗi giây. Nhờ vậy Kiếm đồng (5 × 1,6) hơn Rìu đá (9 × 0,8); không có kiếm tốt thì Rìu đá vẫn hơn cuốc / tay.
    static double dpsScore(ItemStack stack) {
        double base = baseMeleeScore(stack);
        return base > 0.0 ? (1.0 + base) * attackSpeed(stack) : 0.0;
    }

    // Tốc độ đánh khi cầm món này: 4 (gốc như người chơi) + phần cộng của món.
    static double attackSpeed(ItemStack stack) {
        double[] speed = {4.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_SPEED)) {
                speed[0] += modifier.amount();
            }
        });
        return Math.max(0.1, speed[0]);
    }

    static double baseMeleeScore(ItemStack stack) {
        if (stack.isEmpty() || RangedCombat.isRangedWeapon(stack) || !stack.has(DataComponents.WEAPON)) {
            return 0.0;
        }
        double[] bonus = {0.0};
        stack.forEachModifier(EquipmentSlot.MAINHAND, (attribute, modifier) -> {
            if (attribute.is(Attributes.ATTACK_DAMAGE)) {
                bonus[0] += modifier.amount();
            }
        });
        return bonus[0];
    }

    // Giáo bị địch áp sát mà không lùi được: lấy vũ khí đánh được ở cự ly này (không có tầm tối thiểu).
    public void swapToCloseQuarters(double reachDistance) {
        if (cooldown > 0) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        LivingEntity target = companion.getTarget();
        int best = -1;
        double bestScore = 0.0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!usableAt(stack, reachDistance)) {
                continue;
            }
            double score = meleeScore(stack, target);
            if (score > bestScore) {
                bestScore = score;
                best = i;
            }
        }
        if (best >= 0) {
            swapWithBag(best);
        } else {
            int empty = findEmptySlot();
            if (empty >= 0) {
                swapWithBag(empty); // cất giáo, đánh tay không
            }
        }
    }

    // Món này đánh trúng được ở cự ly này không (giáo có tầm tối thiểu).
    private boolean usableAt(ItemStack stack, double reachDistance) {
        AttackRange range = companion.getAttackRangeWith(stack);
        return CompanionReach.min(range) - range.hitboxMargin() <= reachDistance; // A3g: tầm như người chơi
    }

    private int findEmptySlot() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).isEmpty()) {
                return i;
            }
        }
        return -1;
    }

    private void swapWithBag(int slot) {
        SimpleContainer bag = companion.getBag();
        ItemStack fromBag = bag.getItem(slot);
        ItemStack held = companion.getMainHandItem();
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        companion.setItemSlot(EquipmentSlot.MAINHAND, fromBag);
        bag.setItem(slot, held);
        cooldown = SWITCH_COOLDOWN;
    }
}
