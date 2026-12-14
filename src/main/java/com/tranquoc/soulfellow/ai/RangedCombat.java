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
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.sounds.SoundEvent;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.entity.MoverType;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.BowItem;
import net.minecraft.world.item.TridentItem;
import net.minecraft.world.item.enchantment.Enchantment;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.Enchantments;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.item.CrossbowItem;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ChargedProjectiles;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A2: bắn cung, nỏ, ném/lao đinh ba như người chơi — tên lấy từ tay phụ hoặc túi, Infinity không tốn tên,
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

    public static boolean isTrident(ItemStack stack) {
        return stack.getItem() instanceof TridentItem;
    }

    // Vũ khí này bắn/ném được: nỏ đã nạp sẵn, cung/nỏ còn đạn, hoặc đinh ba ném được.
    public static boolean canFire(SoulfellowEntity companion, ItemStack weapon) {
        if (isCrossbow(weapon) && CrossbowItem.isCharged(weapon)) {
            return true;
        }
        if (isTrident(weapon)) {
            return isThrowableTrident(companion, weapon);
        }
        // Beta 1: dưới nước tên bắn cung đi chậm và rơi nhanh: như người chơi thì không dùng cung (nỏ, đinh ba vẫn dùng).
        if (isBow(weapon) && companion.isUnderWater()) {
            return false;
        }
        return isRangedWeapon(weapon) && hasAmmo(companion, weapon);
    }

    // ---------- Đinh ba ----------

    public static int enchantLevel(Level level, ItemStack stack, ResourceKey<Enchantment> key) {
        Holder<Enchantment> holder = level.registryAccess().lookupOrThrow(Registries.ENCHANTMENT).getOrThrow(key);
        return EnchantmentHelper.getItemEnchantmentLevel(holder, stack);
    }

    // Chỉ ném đinh ba có Loyalty (tự bay về), không có Riptide (game không cho ném), và không sắp gãy.
    public static boolean isThrowableTrident(SoulfellowEntity companion, ItemStack stack) {
        return isTrident(stack)
                && !stack.nextDamageWillBreak()
                && enchantLevel(companion.level(), stack, Enchantments.LOYALTY) > 0
                && EnchantmentHelper.getTridentSpinAttackStrength(stack, companion) <= 0.0F;
    }

    // Ném đinh ba như người chơi (lực 2.5). Đinh ba bay về thì Companion cầm lại (xem SoulfellowEntity).
    public static boolean throwTrident(SoulfellowEntity companion, LivingEntity target) {
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemStack stack = companion.getMainHandItem();
        if (!isThrowableTrident(companion, stack) || companion.hasThrownTrident()) {
            return false;
        }
        // Channeling lúc có giông: sét đánh lan, có người phe mình gần mục tiêu thì thôi.
        if (level.isThundering() && enchantLevel(level, stack, Enchantments.CHANNELING) > 0
                && hasFriendNear(companion, target, 4.0)) {
            return false;
        }
        aimAt(companion, target, 2.5F, true);
        stack.hurtAndBreak(1, companion, InteractionHand.MAIN_HAND);
        ItemStack thrown = stack.consumeAndReturn(1, companion);
        ThrownTrident trident = Projectile.spawnProjectileFromRotation(ThrownTrident::new, level, thrown, companion,
                0.0F, 2.5F, CombatStyle.bowInaccuracy(companion));
        // Không để ai nhặt mất: đinh ba luôn bay về Companion.
        trident.pickup = AbstractArrow.Pickup.DISALLOWED;
        companion.onTridentThrown(trident, thrown.copy());
        Holder<SoundEvent> sound = EnchantmentHelper.pickHighestLevel(thrown, EnchantmentEffectComponents.TRIDENT_SOUND)
                .orElse(SoundEvents.TRIDENT_THROW);
        level.playSound(null, trident, sound.value(), companion.getSoundSource(), 1.0F, 1.0F);
        return true;
    }

    // Lao Riptide được không: đang trong nước/dưới mưa, khoảng cách hợp, chỗ đáp an toàn.
    public static boolean canRiptide(SoulfellowEntity companion, LivingEntity target) {
        return canRiptide(companion, target, false);
    }

    // releasing = đã giữ đủ 10 tick, sắp lao: lúc này địch thường đã tiến lại gần,
    // nên chỉ cần còn cách từ 2 block (lao xoáy trúng ở cự ly gần vẫn tốt).
    public static boolean canRiptide(SoulfellowEntity companion, LivingEntity target, boolean releasing) {
        return riptideBlockReason(companion, target, releasing) == null;
    }

    // Lý do không lao được (null = lao được). Dòng /companion debug hiện lý do này để dò lỗi.
    public static String riptideBlockReason(SoulfellowEntity companion, LivingEntity target, boolean releasing) {
        ItemStack stack = companion.getMainHandItem();
        if (!isTrident(stack)) return "no trident";
        if (EnchantmentHelper.getTridentSpinAttackStrength(stack, companion) <= 0.0F) return "no riptide";
        if (stack.nextDamageWillBreak()) return "about to break";
        if (companion.isPassenger()) return "riding";
        if (target == null) return "no target";
        boolean inWater = companion.isInWater();
        if (!inWater && !companion.isInWaterOrRain()) return "not wet";
        if (!inWater && !CombatStyle.riptidesOnLand(companion)) return "cowardly: water only";
        double dist = companion.distanceTo(target);
        double min = releasing ? 2.0 : CombatStyle.riptideMinRange(companion);
        double max = CombatStyle.riptideMaxRange(companion) + (releasing ? 3.0 : 0.0);
        if (dist < min) return String.format("too close %.1f", dist);
        if (dist > max) return String.format("too far %.1f", dist);
        if (Math.abs(target.getY() - companion.getY()) > 4.0) return "height diff";
        if (!isLineOfFireClear(companion, target)) return "friend in path";
        if (!inWater && !isLandingSafe(companion, target)) return "unsafe landing";
        return null;
    }

    // Lao theo hướng mục tiêu, xoáy trúng ai thì gây sát thương (xem SoulfellowEntity.doAutoAttackOnTouch).
    public static void riptide(SoulfellowEntity companion, LivingEntity target) {
        ItemStack stack = companion.getMainHandItem();
        float strength = EnchantmentHelper.getTridentSpinAttackStrength(stack, companion);
        if (strength <= 0.0F) {
            return;
        }
        aimAt(companion, target, strength, false);
        float yRot = companion.getYRot() * (float) (Math.PI / 180.0);
        float xRot = (companion.getXRot() - 8.0F) * (float) (Math.PI / 180.0); // ngóc lên một chút
        float xd = -Mth.sin(yRot) * Mth.cos(xRot);
        float yd = -Mth.sin(xRot);
        float zd = Mth.cos(yRot) * Mth.cos(xRot);
        float length = Mth.sqrt(xd * xd + yd * yd + zd * zd);
        companion.push(xd * strength / length, yd * strength / length, zd * strength / length);
        companion.startRiptide(20, 8.0F, stack);
        if (companion.onGround()) {
            companion.move(MoverType.SELF, new Vec3(0.0, 1.2, 0.0));
        }
        stack.hurtAndBreak(1, companion, InteractionHand.MAIN_HAND);
        Holder<SoundEvent> sound = EnchantmentHelper.pickHighestLevel(stack, EnchantmentEffectComponents.TRIDENT_SOUND)
                .orElse(SoundEvents.TRIDENT_THROW);
        companion.level().playSound(null, companion, sound.value(), companion.getSoundSource(), 1.0F, 1.0F);
    }

    // Dọc đường lao (và quá mục tiêu 4 block): bên dưới phải có đất hoặc nước trong 4 block, không dung nham.
    private static boolean isLandingSafe(SoulfellowEntity companion, LivingEntity target) {
        Level level = companion.level();
        Vec3 start = companion.position();
        Vec3 flat = new Vec3(target.getX() - start.x, 0.0, target.getZ() - start.z);
        double length = flat.length();
        if (length < 0.1) {
            return true;
        }
        Vec3 dir = flat.scale(1.0 / length);
        double baseY = Math.max(start.y, target.getY());
        for (double d = 1.0; d <= length + 4.0; d += 1.0) {
            Vec3 p = start.add(dir.scale(d));
            BlockPos.MutableBlockPos pos = BlockPos.containing(p.x, baseY, p.z).mutable();
            boolean ground = false;
            for (int down = 0; down <= 4; down++) {
                BlockState state = level.getBlockState(pos);
                if (state.getFluidState().is(FluidTags.LAVA)) {
                    return false;
                }
                if (!state.isAir()) {
                    ground = true;
                    break;
                }
                pos.move(Direction.DOWN);
            }
            if (!ground) {
                return false;
            }
        }
        return true;
    }

    private static boolean hasFriendNear(SoulfellowEntity companion, LivingEntity target, double radius) {
        return !companion.level().getEntities(companion, target.getBoundingBox().inflate(radius),
                e -> e != target && isFriendly(companion, e)).isEmpty();
    }

    // Tìm đạn hợp với vũ khí: tay phụ trước (nỏ nhận cả pháo hoa ở tay phụ), rồi tới túi (giống người chơi).
    public static ItemStack findAmmo(SoulfellowEntity companion, ItemStack weapon) {
        return findAmmo(companion, weapon, null);
    }

    // 26.4: Mũi tên đóng băng chỉ bắn vào con bị Đóng băng được (không phí vào Frostbite, Thây ma...); có thì ưu tiên.
    public static ItemStack findAmmo(SoulfellowEntity companion, ItemStack weapon, LivingEntity target) {
        if (!(weapon.getItem() instanceof ProjectileWeaponItem projectileWeapon)) {
            return ItemStack.EMPTY;
        }
        ItemStack offhand = companion.getOffhandItem();
        if (projectileWeapon.getSupportedHeldProjectiles().test(offhand)) {
            return offhand;
        }
        Predicate<ItemStack> supported = projectileWeapon.getAllSupportedProjectiles();
        SimpleContainer bag = companion.getBag();
        ItemStack plain = ItemStack.EMPTY;
        ItemStack freezing = ItemStack.EMPTY;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || !supported.test(stack)) {
                continue;
            }
            if (DeepFreeze.isFreezingArrow(stack)) {
                if (freezing.isEmpty()) {
                    freezing = stack;
                }
            } else if (plain.isEmpty()) {
                plain = stack;
            }
        }
        if (target != null && !freezing.isEmpty() && DeepFreeze.canBeFrozen(target)) {
            return freezing;
        }
        return !plain.isEmpty() ? plain : freezing;
    }

    public static boolean hasAmmo(SoulfellowEntity companion, ItemStack weapon) {
        return !findAmmo(companion, weapon).isEmpty();
    }

    // Bắn một mũi tên với lực kéo `power` (0..1). Trả về false nếu hết tên.
    public static boolean shootBow(SoulfellowEntity companion, LivingEntity target, float power) {
        return shootBowAt(companion, new Vec3(target.getX(), target.getY(0.5), target.getZ()), power, target);
    }

    // Bắn vào một điểm (Pha lê End, đầu rồng: không phải LivingEntity). Bù độ rơi theo khoảng cách.
    public static boolean shootBowAt(SoulfellowEntity companion, Vec3 aim, float power) {
        return shootBowAt(companion, aim, power, null);
    }

    private static boolean shootBowAt(SoulfellowEntity companion, Vec3 aim, float power, LivingEntity target) {
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        ItemStack bow = companion.getMainHandItem();
        ItemStack ammo = findAmmo(companion, bow, target);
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
        double xd = aim.x - companion.getX();
        double yd = aim.y - arrow.getY();
        double zd = aim.z - companion.getZ();
        double horizontal = Math.sqrt(xd * xd + zd * zd);
        float velocity = power * 3.0F;
        double drop = horizontal * horizontal * 0.0035 / Math.max(0.3, power * power);
        Projectile.spawnProjectileUsingShoot(arrow, level, projectile, xd, yd + drop, zd, velocity,
                CombatStyle.bowInaccuracy(companion));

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
                CombatStyle.bowInaccuracy(companion), null);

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
    static void aimAt(SoulfellowEntity companion, LivingEntity target, float power, boolean gravity) {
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

    static boolean isFriendly(SoulfellowEntity companion, Entity entity) {
        if (entity instanceof Player || entity instanceof SoulfellowEntity || entity instanceof AbstractVillager) {
            return true;
        }
        UUID owner = companion.getOwnerUuid();
        return owner != null && entity instanceof OwnableEntity pet
                && pet.getOwnerReference() != null && owner.equals(pet.getOwnerReference().getUUID());
    }
}
