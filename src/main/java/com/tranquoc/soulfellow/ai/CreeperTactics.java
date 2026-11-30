package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.enchantment.EnchantmentHelper;

// A3d: cách hạ creeper, theo thứ tự ưu tiên.
// 1) Một nhát chết được (ước sát thương >= máu creeper còn lại): đánh cận chiến.
// 2) Có cung/nỏ/đinh ba Loyalty: bắn từ xa, giữ ngoài tầm theo dõi (creeper rít không tới).
// 3) Có giáo (vũ khí tầm xa ≥ 3.5 block): chọc từ ngoài 3 block, chỗ creeper chưa bắt đầu rít.
// 4) Có vũ khí cận chiến: đánh rồi lùi (creeper rít thì goal tránh creeper kéo đi).
// 5) Tay không: hạ sách cuối, không tự đi săn creeper, chỉ đánh khi nó nhắm chủ hoặc mình.
// Cầu gió vẫn do ThrowableControl ném để đẩy creeper đang rít ra.
public final class CreeperTactics {

    // Creeper bắt đầu rít khi mục tiêu của nó vào trong 3 block (SwellGoal của game).
    public static final double SWELL_TRIGGER = 3.0;
    // Cầm giáo thì đứng xa hơn mức này (tính từ tâm tới tâm) để chọc.
    public static final double POKE_KEEP_DIST = 3.4;
    private static final double POKE_MIN_REACH = 3.5;

    private CreeperTactics() {
    }

    // A3e/A3g: lực đẩy thêm của cú vừa chạy vừa chém (sprint hit) như người chơi, áp cho mọi mục tiêu.
    // Với creeper: đẩy nó lùi, mình có thêm thời gian chạy ra ngoài 7 block cho nó thôi rít.
    public static final double KITE_KNOCKBACK = 0.5;

    // Đẩy thẳng ra xa mình (không dùng LivingEntity.knockback vì 26.3 đổi chữ ký, cần DamageSource).
    public static void sprintKnockback(SoulfellowEntity companion, LivingEntity creeper) {
        Vec3 away = new Vec3(creeper.getX() - companion.getX(), 0.0, creeper.getZ() - companion.getZ());
        if (away.lengthSqr() < 1.0E-4) {
            return;
        }
        away = away.normalize().scale(KITE_KNOCKBACK);
        creeper.push(away.x, 0.1, away.z); // push tự bật cờ để gửi chuyển động mới cho client
    }

    // Món này với tới được từ ngoài tầm creeper bắt đầu rít (giáo...).
    public static boolean canPoke(SoulfellowEntity companion, ItemStack weapon) {
        return WeaponSwitcher.baseMeleeScore(weapon) > 0.0
                && (CompanionReach.isSpear(weapon)
                    || CompanionReach.max(companion.getAttackRangeWith(weapon)) >= POKE_MIN_REACH);
    }

    // Sát thương một nhát nếu cầm món này: sát thương gốc + vũ khí + phù phép (Sharpness...).
    // Không tính chí mạng và hiệu ứng Sức mạnh, để ước thấp chứ không ước cao (chém hụt là nổ).
    public static float meleeDamageWith(SoulfellowEntity companion, ItemStack weapon, Creeper creeper) {
        float damage = (float) (companion.getAttributeBaseValue(Attributes.ATTACK_DAMAGE)
                + WeaponSwitcher.baseMeleeScore(weapon));
        if (companion.level() instanceof ServerLevel level && !weapon.isEmpty()) {
            damage = EnchantmentHelper.modifyDamage(level, weapon, creeper,
                    companion.damageSources().mobAttack(companion), damage);
        }
        return damage;
    }

    // Món đang cầm đánh một nhát là chết.
    public static boolean canOneShot(SoulfellowEntity companion, Creeper creeper) {
        return meleeDamageWith(companion, companion.getMainHandItem(), creeper) >= creeper.getHealth();
    }

    // Ô túi có món đánh một nhát là chết (lấy món mạnh nhất), -1 nếu không có.
    public static int oneShotSlot(SoulfellowEntity companion, Creeper creeper) {
        SimpleContainer bag = companion.getBag();
        int best = -1;
        float bestDamage = creeper.getHealth() - 0.001F;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || WeaponSwitcher.baseMeleeScore(stack) <= 0.0) {
                continue;
            }
            float damage = meleeDamageWith(companion, stack, creeper);
            if (damage > bestDamage) {
                bestDamage = damage;
                best = i;
            }
        }
        return best;
    }

    // Không một nhát được (cả tay lẫn túi) mà có đồ bắn: để goal bắn lo, cận chiến không lao vào.
    public static boolean prefersRanged(SoulfellowEntity companion, Creeper creeper) {
        return !canOneShot(companion, creeper) && oneShotSlot(companion, creeper) < 0
                && companion.getWeaponSwitcher().hasRangedOption();
    }

    // Có cách nào ngoài tay không: một nhát, bắn, hoặc vũ khí cận chiến.
    public static boolean hasAnswer(SoulfellowEntity companion, Creeper creeper) {
        if (companion.getWeaponSwitcher().hasRangedOption() || canOneShot(companion, creeper)
                || WeaponSwitcher.baseMeleeScore(companion.getMainHandItem()) > 0.0) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (WeaponSwitcher.baseMeleeScore(bag.getItem(i)) > 0.0) {
                return true;
            }
        }
        return false;
    }

    // Creeper đang nhắm chủ hoặc nhắm mình.
    public static boolean threatensUs(SoulfellowEntity companion, Creeper creeper) {
        Player owner = companion.getOwnerPlayer();
        return creeper.getTarget() == companion || (owner != null && creeper.getTarget() == owner);
    }

    // Khoảng cách tối thiểu khi bắn creeper: ngoài tầm theo dõi của goal tránh creeper.
    public static double minShootRange(SoulfellowEntity companion, Creeper creeper) {
        return CompanionAvoidCreeperGoal.watchRadius(companion, creeper);
    }
}
