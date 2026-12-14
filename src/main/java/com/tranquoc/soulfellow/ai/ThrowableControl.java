package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.world.entity.projectile.throwableitemprojectile.Snowball;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.phys.Vec3;

// A2e: đồ ném trong chiến đấu (lấy từ tay phụ hoặc túi, không cần cầm lên tay).
// - Cầu gió (để thủ): đẩy creeper đang rít ra khỏi chủ/mình; máu thấp mà địch áp sát thì đẩy nó ra.
//   Không ném khi người phe mình đứng gần chỗ nổ (cầu gió hất văng cả người).
// - Cầu tuyết: đánh blaze (3 sát thương); với quái khác chỉ ném khi không có vũ khí đánh xa
//   và không đi tới được nó.
// Đánh trêu chủ bằng cầu tuyết/trứng để A9.
public class ThrowableControl {
    private static final double SNOWBALL_RANGE = 12.0;
    private static final double WIND_RANGE = 12.0;
    private static final double CREEPER_DANGER = 5.0;
    private static final double SAFE_RADIUS = 2.5;

    private final SoulfellowEntity companion;
    private int snowballCooldown;
    private int windCooldown;
    private int iceBallCooldown;

    public ThrowableControl(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public static boolean hasSnowballs(SoulfellowEntity companion) {
        return !findAmmo(companion, Items.SNOWBALL).isEmpty();
    }

    public void tick() {
        if (snowballCooldown > 0) snowballCooldown--;
        if (windCooldown > 0) windCooldown--;
        if (iceBallCooldown > 0) iceBallCooldown--;
        if (!(companion.level() instanceof ServerLevel level) || companion.isUsingItem()) {
            return;
        }
        if (windCooldown <= 0 && tryWindCharge(level)) {
            windCooldown = 20; // như người chơi: cầu gió có thời gian hồi
            return;
        }
        if (snowballCooldown <= 0 && trySnowball(level)) {
            snowballCooldown = 6;
            return;
        }
        if (iceBallCooldown <= 0 && tryIceBall(level)) {
            iceBallCooldown = 12;
        }
    }

    // ---------- Cầu gió ----------

    private boolean tryWindCharge(ServerLevel level) {
        ItemStack ammo = findAmmo(companion, Items.WIND_CHARGE);
        if (ammo.isEmpty()) {
            return false;
        }
        // 1) Creeper đang rít gần chủ hoặc gần mình.
        Player owner = companion.getOwnerPlayer();
        for (Creeper creeper : level.getEntitiesOfClass(Creeper.class, companion.getBoundingBox().inflate(WIND_RANGE),
                c -> c.isAlive() && c.getSwellDir() > 0)) {
            boolean threatens = companion.distanceTo(creeper) < CREEPER_DANGER
                    || (owner != null && owner.distanceTo(creeper) < CREEPER_DANGER);
            if (threatens && companion.hasLineOfSight(creeper) && isImpactSafe(creeper)) {
                throwWindCharge(level, creeper, ammo);
                return true;
            }
        }
        // 2) Máu thấp mà địch áp sát: đẩy nó ra.
        LivingEntity target = companion.getTarget();
        float health = companion.getHealth() / companion.getMaxHealth();
        if (target != null && target.isAlive() && health < CombatStyle.windChargePanicHealth(companion)
                && companion.distanceTo(target) < 3.0 && isImpactSafe(target)) {
            throwWindCharge(level, target, ammo);
            return true;
        }
        return false;
    }

    // Quanh chỗ nổ không có người phe mình (trừ chính mình).
    private boolean isImpactSafe(Entity impact) {
        return companion.level().getEntities(companion, impact.getBoundingBox().inflate(SAFE_RADIUS),
                e -> e != impact && RangedCombat.isFriendly(companion, e)).isEmpty();
    }

    private void throwWindCharge(ServerLevel level, LivingEntity target, ItemStack ammo) {
        RangedCombat.aimAt(companion, target, 1.5F, false); // cầu gió bay thẳng
        Projectile.spawnProjectileFromRotation((lvl, shooter, stack) -> {
            WindCharge charge = new WindCharge(companion.level(), companion.getX(), companion.getEyeY(), companion.getZ(), Vec3.ZERO);
            charge.setOwner(companion);
            return charge;
        }, level, ammo, companion, 0.0F, 1.5F, 1.0F);
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.WIND_CHARGE_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (companion.getRandom().nextFloat() * 0.4F + 0.8F));
        companion.swingForAttack(InteractionHand.MAIN_HAND);
        ammo.shrink(1);
    }

    // ---------- Cầu tuyết ----------

    private boolean trySnowball(ServerLevel level) {
        LivingEntity target = companion.getTarget();
        if (!CompanionTargetRules.isValidTarget(companion, target) || companion.getWeaponSwitcher().rangedReady()) {
            return false;
        }
        if (companion.distanceTo(target) > SNOWBALL_RANGE || !companion.getSensing().hasLineOfSight(target)
                || !RangedCombat.isLineOfFireClear(companion, target)) {
            return false;
        }
        boolean blaze = target.getType() == EntityTypes.BLAZE;
        boolean unreachable = !companion.isWithinMeleeAttackRange(target)
                && companion.getNavigation().createPath(target, 0) == null;
        if (!blaze && !unreachable) {
            return false;
        }
        ItemStack ammo = findAmmo(companion, Items.SNOWBALL);
        if (ammo.isEmpty()) {
            return false;
        }
        RangedCombat.aimAt(companion, target, 1.5F, true);
        Projectile.spawnProjectileFromRotation(Snowball::new, level, ammo, companion, 0.0F, 1.5F,
                CombatStyle.bowInaccuracy(companion));
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.SNOWBALL_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (companion.getRandom().nextFloat() * 0.4F + 0.8F));
        companion.swingForAttack(InteractionHand.MAIN_HAND);
        ammo.shrink(1);
        return true;
    }

    // ---------- Quả cầu băng (26.4) ----------

    // Ném Quả cầu băng vào quái cách 3–12 khối khi chưa có cung / nỏ sẵn sàng. Không ném vào quái miễn nhiễm Đóng băng
    // (Frostbite, Thây ma, Thây ma đuối nước, Husk).
    private boolean tryIceBall(ServerLevel level) {
        Item item = DeepFreeze.iceBallItem();
        net.minecraft.world.entity.EntityType<?> type = DeepFreeze.iceBallEntity();
        LivingEntity target = companion.getTarget();
        if (item == null || type == null || !CompanionTargetRules.isValidTarget(companion, target)
                || companion.getWeaponSwitcher().rangedReady() || !DeepFreeze.canBeFrozen(target)) {
            return false;
        }
        double dist = companion.distanceTo(target);
        if (dist < 3.0 || dist > SNOWBALL_RANGE || !companion.getSensing().hasLineOfSight(target)
                || !RangedCombat.isLineOfFireClear(companion, target)) {
            return false;
        }
        ItemStack ammo = findAmmo(companion, item);
        if (ammo.isEmpty()) {
            return false;
        }
        RangedCombat.aimAt(companion, target, 1.5F, true);
        Projectile.spawnProjectileFromRotation((lvl, shooter, stack) -> {
            Entity created = type.create(lvl, net.minecraft.world.entity.EntitySpawnReason.SPAWN_ITEM_USE);
            if (!(created instanceof Projectile ball)) {
                throw new IllegalStateException("ice_ball is not a projectile");
            }
            ball.setOwner(shooter);
            ball.setPos(shooter.getX(), shooter.getEyeY() - 0.1, shooter.getZ());
            return ball;
        }, level, ammo, companion, 0.0F, 1.5F, CombatStyle.bowInaccuracy(companion));
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.SNOWBALL_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (companion.getRandom().nextFloat() * 0.4F + 0.8F));
        companion.swingForAttack(InteractionHand.MAIN_HAND);
        ammo.shrink(1);
        return true;
    }

    // ---------- Tiện ích ----------

    private static ItemStack findAmmo(SoulfellowEntity companion, Item item) {
        if (companion.getOffhandItem().is(item)) {
            return companion.getOffhandItem();
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(item)) {
                return stack;
            }
        }
        return ItemStack.EMPTY;
    }
}
