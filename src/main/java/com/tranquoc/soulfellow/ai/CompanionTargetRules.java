package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;

// Luật chung: Companion được phép đánh mục tiêu nào.
public final class CompanionTargetRules {
    // Chủ vừa đánh con này trong vòng 10 giây thì coi là chủ đã gây chiến với nó.
    private static final int OWNER_HIT_MEMORY_TICKS = 200;

    private CompanionTargetRules() {
    }

    public static boolean isValidTarget(SoulfellowEntity companion, LivingEntity target) {
        if (target == null || !target.isAlive() || target == companion) {
            return false;
        }
        // A1: không đánh người chơi (PvP làm sau), không đánh Companion khác.
        if (target instanceof Player || target instanceof SoulfellowEntity) {
            return false;
        }
        // A6c: không bao giờ đánh Warden (quá mạnh); thấy thì tránh, xem CompanionAvoidWardenGoal.
        if (target.is(EntityTypes.WARDEN)) {
            return false;
        }
        // A6c: quái chỉ đánh khi bị chọc (Enderman, Piglin, Piglin hóa thây ma).
        if (isProvokeOnly(target) && !isProvoked(companion, target)) {
            return false;
        }
        // A3d: creeper giờ đánh được; cách đánh xem CreeperTactics, chạy tránh xem CompanionAvoidCreeperGoal.
        // Không đánh thú nuôi của chủ (chó, mèo, ngựa đã thuần...).
        if (target instanceof OwnableEntity pet && companion.getOwnerUuid() != null
                && pet.getOwnerReference() != null
                && companion.getOwnerUuid().equals(pet.getOwnerReference().getUUID())) {
            return false;
        }
        return withinLeash(companion, target);
    }

    // Quái không tự đánh Companion; đánh chúng chỉ chuốc thêm rắc rối.
    public static boolean isProvokeOnly(LivingEntity target) {
        return target.is(EntityTypes.ENDERMAN) || target.is(EntityTypes.PIGLIN) || target.is(EntityTypes.ZOMBIFIED_PIGLIN);
    }

    // Đã bị chọc chưa:
    // - Nó đang nhắm chính Companion: tự vệ.
    // - Enderman, Piglin đang nhắm chủ, hoặc chủ vừa đánh nó: đánh cùng chủ.
    // - Piglin hóa thây ma: chỉ tự vệ. Chủ đánh chúng (làm farm vàng) thì không đánh cùng, kẻo cả đàn nổi giận.
    private static boolean isProvoked(SoulfellowEntity companion, LivingEntity target) {
        LivingEntity itsTarget = target instanceof Mob mob ? mob.getTarget() : null;
        if (itsTarget == companion) {
            return true;
        }
        if (target.is(EntityTypes.ZOMBIFIED_PIGLIN)) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        if (itsTarget == owner) {
            return true;
        }
        return owner.getLastHurtMob() == target
                && owner.tickCount - owner.getLastHurtMobTimestamp() < OWNER_HIT_MEMORY_TICKS;
    }

    // Mục tiêu không được kéo Companion ra xa chủ quá tầm đuổi (24 block, Dũng cảm 32, Nhát gan 16).
    public static boolean withinLeash(SoulfellowEntity companion, LivingEntity target) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return true;
        }
        double max = CombatStyle.chaseLeash(companion.getTraits());
        return owner.distanceToSqr(target) <= max * max && owner.distanceToSqr(companion) <= max * max;
    }
}
