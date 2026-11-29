package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.OwnableEntity;
import net.minecraft.world.entity.npc.villager.AbstractVillager;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.ProjectileUtil;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.core.component.DataComponents;
import net.minecraft.util.Mth;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A2: bắn cung và nỏ như người chơi — tên lấy từ tay phụ hoặc túi, Infinity không tốn tên,
// cung mất độ bền mỗi phát, tên bắn ra nhặt lại được.
public final class RangedCombat {

    private RangedCombat() {
    }

    public static boolean isBow(ItemStack stack) {
        return stack.getItem() instanceof BowItem;
    }

    public static boolean isCrossbow(ItemStack stack) {
        return stack.getItem() instanceof CrossbowItem;
    }

    public static boolean isRangedWeapon(ItemStack stack) {
        return isBow(stack) || isCrossbow(stack);
    }

    // Vũ khí này bắn được ngay hoặc nạp được: nỏ đã nạp sẵn, hoặc còn đạn.
    public static boolean canFire(SoulfellowEntity companion, ItemStack weapon) {
        if (isCrossbow(weapon) && CrossbowItem.isCharged(weapon)) {
            return true;
        }
        return isRangedWeapon(weapon) && hasAmmo(companion, weapon);
    }

    // Tìm đạn hợp với vũ khí: tay phụ trước (nỏ nhận cả pháo hoa ở tay phụ), rồi tới túi (giống người chơi).
    public static ItemStack findAmmo(SoulfellowEntity companion, ItemStack weapon) {
        if (!(weapon.getItem() instanceof ProjectileWeaponItem projectileWeapon)) {
            return ItemStack.EMPTY;
        }
        ItemStack offhand = companion.getOffhandItem();
        if (projectileWeapon.getSupportedHeldProjectiles().test(offhand)) {
            return offhand;
        }
        Predicate<ItemStack> supported = projectileWeapon.getAllSupportedProjectiles();
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && supported.test(stack)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }

    public static boolean hasAmmo(SoulfellowEntity companion, ItemStack weapon) {
        return !findAmmo(companion, weapon).isEmpty();
    }

    // Bắn một mũi tên với lực kéo `power` (0..1). Trả về false nếu hết tên.
    public static boolean shootBow(SoulfellowEntity companion, LivingEntity target, float power) {
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemStack bow = companion.getMainHandItem();
        ItemStack ammo = findAmmo(companion, bow);
        if (!isBow(bow) || ammo.isEmpty()) {
            return false;
        }
        ItemStack projectile = ammo.copyWithCount(1);
        AbstractArrow arrow = ProjectileUtil.getMobArrow(companion, projectile, power, bow);
        arrow.setCritArrow(power >= 1.0F);

        // Infinity: không tốn tên thường; tên khi đó không nhặt lại được (như người chơi).
        int used = EnchantmentHelper.processAmmoUse(level, bow, ammo, 1);
        if (used > 0) {
            ammo.shrink(used);
            arrow.pickup = AbstractArrow.Pickup.ALLOWED;
        } else {
            arrow.pickup = AbstractArrow.Pickup.CREATIVE_ONLY;
        }

        // Ngắm: bù độ rơi của tên theo khoảng cách (tên bay nhanh như người chơi kéo căng).
        double xd = target.getX() - companion.getX();
        double yd = target.getY(0.5) - arrow.getY();
        double zd = target.getZ() - companion.getZ();
        double horizontal = Math.sqrt(xd * xd + zd * zd);
        float velocity = power * 3.0F;
        double drop = horizontal * horizontal * 0.0035 / Math.max(0.3, power * power);
        Projectile.spawnProjectileUsingShoot(arrow, level, projectile, xd, yd + drop, zd, velocity,
                CombatStyle.bowInaccuracy(companion.getTraits()));

        bow.hurtAndBreak(1, companion, InteractionHand.MAIN_HAND);
        companion.playSound(SoundEvents.ARROW_SHOOT, 1.0F,
                1.0F / (companion.getRandom().nextFloat() * 0.4F + 1.2F) + power * 0.5F);
        return true;
    }

    // Bắn nỏ đã nạp, dùng chính cách bắn của game (Multishot, Piercing, độ bền đều do game lo).
    public static boolean shootCrossbow(SoulfellowEntity companion, LivingEntity target) {
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemStack crossbow = companion.getMainHandItem();
        if (!(crossbow.getItem() instanceof CrossbowItem crossbowItem) || !CrossbowItem.isCharged(crossbow)) {
            return false;
        }
        ChargedProjectiles charged = crossbow.getOrDefault(DataComponents.CHARGED_PROJECTILES, ChargedProjectiles.EMPTY);
        boolean firework = charged.contains(Items.FIREWORK_ROCKET);
        float power = firework ? 1.6F : 3.15F; // như người chơi
        aimAt(companion, target, power, !firework);
        crossbowItem.performShooting(level, companion, InteractionHand.MAIN_HAND, crossbow, power,
                CombatStyle.bowInaccuracy(companion.getTraits()), null);

        // Game chỉ cho nhặt lại tên và tính chí mạng khi người bắn là người chơi; Companion bắn cũng vậy.
        for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, companion.getBoundingBox().inflate(4.0),
                a -> a.getOwner() == companion && a.tickCount == 0)) {
            arrow.setCritArrow(true);
            if (arrow.pickup == AbstractArrow.Pickup.DISALLOWED) {
                arrow.pickup = AbstractArrow.Pickup.ALLOWED;
            }
        }
        return true;
    }

    // Quay người nhắm thẳng mục tiêu (có bù độ rơi) để game bắn theo hướng nhìn, như người chơi.
    private static void aimAt(SoulfellowEntity companion, LivingEntity target, float power, boolean gravity) {
        double xd = target.getX() - companion.getX();
        double zd = target.getZ() - companion.getZ();
        double horizontal = Math.sqrt(xd * xd + zd * zd);
        double yd = target.getY(0.5) - companion.getEyeY();
        if (gravity) {
            double speedFactor = power / 3.0;
            yd += horizontal * horizontal * 0.0035 / Math.max(0.3, speedFactor * speedFactor);
        }
        float yaw = (float) (Mth.atan2(zd, xd) * (180.0 / Math.PI)) - 90.0F;
        float pitch = (float) -(Mth.atan2(yd, horizontal) * (180.0 / Math.PI));
        companion.setYRot(yaw);
        companion.setYHeadRot(yaw);
        companion.setXRot(pitch);
    }

    // Đường tên có vướng người phe mình không (chủ, người chơi khác, Companion khác,
    // thú nuôi của chủ, dân làng).
    public static boolean isLineOfFireClear(SoulfellowEntity companion, LivingEntity target) {
        Vec3 from = companion.getEyePosition();
        Vec3 to = new Vec3(target.getX(), target.getY(0.5), target.getZ());
        AABB area = new AABB(from, to).inflate(1.0);
        for (Entity entity : companion.level().getEntities(companion, area, e -> e != target && isFriendly(companion, e))) {
            if (entity.getBoundingBox().inflate(0.3).clip(from, to).isPresent()) {
                return false;
            }
        }
        return true;
    }

    private static boolean isFriendly(SoulfellowEntity companion, Entity entity) {
        if (entity instanceof Player || entity instanceof SoulfellowEntity || entity instanceof AbstractVillager) {
            return true;
        }
        UUID owner = companion.getOwnerUuid();
        return owner != null && entity instanceof OwnableEntity pet
                && pet.getOwnerReference() != null && owner.equals(pet.getOwnerReference().getUUID());
    }
}
