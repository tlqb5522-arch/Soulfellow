package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Weapon;
import net.minecraft.world.phys.Vec3;

// A1f: dùng khiên theo tình huống, không tung xúc xắc.
// - Tên/cầu lửa bay tới: luôn đỡ, kể cả phải nhịn chém.
// - A3b: creeper sắp nổ mà không kịp chạy: CompanionAvoidCreeperGoal đứng lại, quay mặt và gọi braceAgainst;
//   đang chạy trốn thì không giơ khiên (chạy quay lưng mà vẫn đỡ được là sai).
// - Kẻ địch sát bên: đòn mình chưa nạp xong thì đỡ; nạp xong thì hạ khiên chém.
// - Kẻ địch cầm rìu: không đỡ (rìu phá khiên), để né.
// - Dũng cảm: còn trên nửa máu thì không đỡ cận chiến, chỉ đỡ tên.
// - Máu thấp (Nhát gan: dưới nửa máu; người khác: dưới 30%, trừ Dũng cảm): rùa trong khiên,
//   chỉ phản đòn ngay sau khi vừa đỡ được một cú.
// - Hậu đậu / Lười: giơ khiên chậm hơn khi nguy hiểm mới xuất hiện.
// - Chỉ hạ khiên do chính mình giơ, không đụng tới việc dùng đồ khác.
public class ShieldControl {
    private static final int COUNTER_WINDOW_TICKS = 10;

    private enum Threat { NONE, PROJECTILE, MELEE, EXPLOSION }

    private final SoulfellowEntity companion;
    private boolean raisedByMe;
    private int disabledTicks;
    private int attackReadyIn = Integer.MAX_VALUE;
    private int attackInfoTick = -100;

    private Threat threat = Threat.NONE;
    private Entity threatSource;
    private int raiseDelay;
    private boolean turtling;
    private int counterWindow;

    // A3b: creeper đang phải gồng khiên đỡ (do goal tránh creeper báo mỗi tick).
    private Creeper braceTarget;
    private int braceTick = -100;

    public ShieldControl(SoulfellowEntity companion) {
        this.companion = companion;
    }

    // Beta 1: che cho chủ (CompanionCoverGoal) báo mỗi tick "giơ khiên về phía con này" (kẻ đang ngắm bắn chủ,
    // hoặc quái khi chủ ngồi núp sau mình). Đỡ như đỡ tên: luôn giơ, không nhịn để chém.
    private Entity coverSource;
    private int coverTick = -100;

    public void coverFrom(Entity source) {
        this.coverSource = source;
        this.coverTick = companion.tickCount;
    }

    // A3b: goal tránh creeper báo "đứng lại đỡ vụ nổ của con này" (gọi mỗi tick).
    public void braceAgainst(Creeper creeper) {
        this.braceTarget = creeper;
        this.braceTick = companion.tickCount;
    }

    // Có khiên và khiên không bị rìu phá.
    public boolean canBlock() {
        return hasShield() && disabledTicks <= 0;
    }

    public boolean isDisabled() {
        return disabledTicks > 0;
    }

    // Cận chiến báo còn bao nhiêu tick nữa thì ra đòn.
    public void reportAttackReadyIn(int ticks) {
        this.attackReadyIn = ticks;
        this.attackInfoTick = companion.tickCount;
    }

    // A3e: còn bao nhiêu tick nữa thì chém (chỉ tin khi cận chiến vừa báo ở tick này hoặc tick trước).
    public int attackReadyIn() {
        return companion.tickCount - attackInfoTick <= 1 ? attackReadyIn : Integer.MAX_VALUE;
    }

    // Cận chiến hỏi trước khi chém: đang cần giữ khiên thì nhịn.
    public boolean wantsToHoldAttack() {
        if (!hasShield() || disabledTicks > 0) {
            return false;
        }
        if (threat == Threat.PROJECTILE || threat == Threat.EXPLOSION) {
            return true;
        }
        return turtling && counterWindow <= 0;
    }

    // Gọi ngay trước khi chém hoặc nhảy chém.
    public void lowerForAttack() {
        lower();
    }

    // Vừa đỡ được một cú: mở cửa sổ phản đòn.
    public void onBlocked() {
        counterWindow = COUNTER_WINDOW_TICKS;
    }

    // Bị rìu phá thế đỡ: hạ khiên dù ai giơ.
    public void disable(int ticks) {
        raisedByMe = false;
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) {
            companion.stopUsingItem();
        }
        this.disabledTicks = Math.max(this.disabledTicks, ticks);
    }

    public void tick() {
        if (disabledTicks > 0) {
            disabledTicks--;
        }
        if (counterWindow > 0) {
            counterWindow--;
        }
        if (!hasShield() || disabledTicks > 0) {
            reset();
            return;
        }

        Threat previous = threat;
        threat = findThreat();
        if (threat == Threat.NONE) {
            reset();
            return;
        }
        if (previous == Threat.NONE) {
            // Gồng đỡ vụ nổ là đường cùng: giơ ngay, không chờ phản xạ.
            raiseDelay = threat == Threat.EXPLOSION ? 0 : CombatStyle.shieldRaiseDelayTicks(companion);
        }

        float health = companion.getHealth() / companion.getMaxHealth();
        turtling = threat == Threat.MELEE && CombatStyle.turtlesAtHealth(companion, health);

        if (!shouldBlock(health)) {
            lower();
            return;
        }
        if (raiseDelay > 0) {
            raiseDelay--;
            return;
        }
        raise();
        if (threatSource != null) {
            companion.getLookControl().setLookAt(threatSource, 60.0F, 60.0F);
        }
    }

    private boolean shouldBlock(float health) {
        if (threat == Threat.PROJECTILE || threat == Threat.EXPLOSION) {
            return true;
        }
        if (threatSource instanceof LivingEntity attacker && breaksShields(attacker)) {
            return false;
        }
        if (!CombatStyle.blocksMeleeAtHealth(companion, health)) {
            return false;
        }
        if (turtling) {
            return counterWindow <= 0;
        }
        boolean meleeFresh = companion.tickCount - attackInfoTick <= 1;
        boolean myAttackReady = meleeFresh && attackReadyIn <= 1;
        return !myAttackReady;
    }

    // Kẻ cầm vũ khí phá khiên (rìu...) thì đỡ chỉ thiệt.
    private static boolean breaksShields(LivingEntity attacker) {
        Weapon weapon = attacker.getMainHandItem().get(DataComponents.WEAPON);
        return weapon != null && weapon.disableBlockingForSeconds() > 0.0F;
    }

    // Better Combat: cầm vũ khí hai tay thì tay trái bị khóa như người chơi, không giơ khiên.
    private boolean hasShield() {
        ItemStack offhand = companion.getOffhandItem();
        return !offhand.isEmpty() && offhand.has(DataComponents.BLOCKS_ATTACKS)
                && !com.tranquoc.soulfellow.compat.BetterCombatCompat.isTwoHanded(companion.getMainHandItem());
    }

    private Threat findThreat() {
        threatSource = null;

        // A3b: chỉ đỡ vụ nổ khi goal tránh creeper đã đứng lại và quay mặt về phía nó.
        if (braceTarget != null && braceTarget.isAlive() && companion.tickCount - braceTick <= 1) {
            threatSource = braceTarget;
            return Threat.EXPLOSION;
        }
        braceTarget = null;

        if (coverSource != null && coverSource.isAlive() && companion.tickCount - coverTick <= 1) {
            threatSource = coverSource;
            return Threat.PROJECTILE;
        }
        coverSource = null;

        // Tên, cầu lửa... đang bay về phía mình (không tính của chủ và của Companion).
        double range = CombatStyle.projectileWatchRange(companion);
        Player owner = companion.getOwnerPlayer();
        List<Projectile> projectiles = companion.level().getEntitiesOfClass(Projectile.class,
                companion.getBoundingBox().inflate(range), p -> {
                    Entity shooter = p.getOwner();
                    return shooter != companion && shooter != owner
                            && !(shooter instanceof SoulfellowEntity) && isIncoming(p);
                });
        if (!projectiles.isEmpty()) {
            threatSource = projectiles.get(0);
            return Threat.PROJECTILE;
        }

        double meleeRange = CombatStyle.shieldMeleeRange(companion);
        double meleeRangeSqr = meleeRange * meleeRange;

        // Kẻ mình đang đánh, đứng sát bên.
        LivingEntity target = companion.getTarget();
        if (target != null && target.isAlive() && companion.distanceToSqr(target) <= meleeRangeSqr) {
            threatSource = target;
            return Threat.MELEE;
        }

        // Quái khác đang nhắm mình, đứng sát bên.
        List<Mob> attackers = companion.level().getEntitiesOfClass(Mob.class,
                companion.getBoundingBox().inflate(meleeRange),
                m -> m.isAlive() && m.getTarget() == companion && companion.distanceToSqr(m) <= meleeRangeSqr);
        if (!attackers.isEmpty()) {
            threatSource = attackers.get(0);
            return Threat.MELEE;
        }
        return Threat.NONE;
    }

    private boolean isIncoming(Projectile projectile) {
        Vec3 velocity = projectile.getDeltaMovement();
        if (velocity.lengthSqr() < 0.01) {
            return false; // tên đã cắm đất
        }
        Vec3 toMe = companion.position().add(0.0, companion.getBbHeight() * 0.5, 0.0).subtract(projectile.position());
        return velocity.normalize().dot(toMe.normalize()) > 0.9;
    }

    private void reset() {
        threat = Threat.NONE;
        threatSource = null;
        turtling = false;
        lower();
    }

    private void raise() {
        if (!companion.isUsingItem()) {
            companion.startUsingItem(InteractionHand.OFF_HAND);
            raisedByMe = true;
        }
    }

    private void lower() {
        if (raisedByMe) {
            raisedByMe = false;
            if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.OFF_HAND) {
                companion.stopUsingItem();
            }
        }
    }
}
