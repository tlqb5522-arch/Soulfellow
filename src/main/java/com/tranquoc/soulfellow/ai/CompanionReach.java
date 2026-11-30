package com.tranquoc.soulfellow.ai;

import net.minecraft.core.component.DataComponents;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.AttackRange;
import net.minecraft.world.phys.AABB;

// A3g: tầm đánh của Companion tính như người chơi (sinh tồn), không nhân mobFactor.
// Game rút ngắn tầm vũ khí khi mob cầm (AttackRange.effectiveMin/MaxRange nhân mobFactor, giáo bị ngắn đi),
// nhưng Companion đánh như người chơi nên dùng thẳng minReach/maxReach.
// Đòn đánh của mob (Mob.doHurtTarget) không tự kiểm tra tầm, nên chỉ cần các goal của mình dùng lớp này.
public final class CompanionReach {

    private CompanionReach() {
    }

    public static float min(AttackRange range) {
        return range.minReach();
    }

    public static float max(AttackRange range) {
        return range.maxReach();
    }

    // Giống AttackRange.isInRange nhưng không nhân mobFactor (đo từ mắt tới hộp va chạm).
    public static boolean isInRange(LivingEntity attacker, AttackRange range, AABB box, double extraBuffer) {
        double distance = Math.sqrt(box.distanceToSqr(attacker.getEyePosition()));
        double minReach = range.minReach() - range.hitboxMargin() - extraBuffer;
        double maxReach = range.maxReach() + range.hitboxMargin() + extraBuffer;
        return distance >= minReach && distance <= maxReach;
    }

    // Giáo: có thành phần KINETIC_WEAPON (lao giáo).
    public static boolean isSpear(ItemStack stack) {
        return stack.has(DataComponents.KINETIC_WEAPON);
    }
}
