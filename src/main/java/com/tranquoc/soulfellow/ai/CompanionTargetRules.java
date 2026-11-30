package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.player.Player;

// Luật chung: Companion được phép đánh mục tiêu nào.
public final class CompanionTargetRules {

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
        // A3d: creeper giờ đánh được; cách đánh xem CreeperTactics, chạy tránh xem CompanionAvoidCreeperGoal.
        // Không đánh thú nuôi của chủ (chó, mèo, ngựa đã thuần...).
        if (target instanceof OwnableEntity pet && companion.getOwnerUuid() != null
                && pet.getOwnerReference() != null
                && companion.getOwnerUuid().equals(pet.getOwnerReference().getUUID())) {
            return false;
        }
        return withinLeash(companion, target);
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
