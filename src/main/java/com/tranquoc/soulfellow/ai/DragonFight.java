package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Comparator;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.phases.EnderDragonPhase;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.dimension.end.EnderDragonFight;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Kiến thức trận rồng Ender (Java 26.3), dùng chung cho CompanionDragonGoal, mixin và gametest.
// Dựa vào giai đoạn (phase) của rồng chứ không đoán đường bay, nên đúng cả khi 26.4 sửa lỗi bay của rồng.
public final class DragonFight {
    // Nguồn sát thương của Companion khi đánh rồng (nằm trong tag minecraft:always_hurts_ender_dragons).
    public static final ResourceKey<DamageType> COMPANION_ATTACK =
            ResourceKey.create(Registries.DAMAGE_TYPE, Soulfellow.id("companion_attack"));
    // Bán kính vòng trụ Hắc diện thạch quanh Cổng thoát (trụ cách tâm ~42 ô): đứng trong vòng này cho khỏi rơi ra ngoài.
    public static final double SAFE_RING = 26.0;
    // Kinh nghiệm của rồng rơi quanh Cổng thoát: com không nhặt trong bán kính này.
    public static final double PODIUM_XP_RADIUS = 48.0;
    // Rồng đậu nhận quá 1/4 máu (50) thì cất cánh: com lùi ra khi đã gây gần mức đó.
    public static final float TAKEOFF_DAMAGE = 0.25F * 200.0F;
    // Bậc gắn kết mở khả năng nổ giường khi rồng đậu (Ngọc Lục Bảo).
    public static final int BED_TIER = 5;

    private DragonFight() {
    }

    public static DamageSource companionSource(ServerLevel level, DamageSource original) {
        Holder<DamageType> type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(COMPANION_ATTACK);
        return new DamageSource(type, original.getDirectEntity(), original.getEntity());
    }

    public static boolean inEnd(Level level) {
        return level.dimension() == Level.END;
    }

    // Rồng còn sống gần com (không tính lúc đang chết).
    public static @Nullable EnderDragon findDragon(SoulfellowEntity companion, double range) {
        List<EnderDragon> dragons = companion.level().getEntitiesOfClass(EnderDragon.class,
                companion.getBoundingBox().inflate(range), d -> d.isAlive() && !isDying(d));
        return dragons.stream().min(Comparator.comparingDouble(companion::distanceToSqr)).orElse(null);
    }

    public static boolean isDying(EnderDragon dragon) {
        return dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.DYING;
    }

    // Rồng đang đậu trên Cổng thoát (miễn tên, đánh cận chiến được).
    public static boolean isPerched(EnderDragon dragon) {
        return dragon.getPhaseManager().getCurrentPhase().isSitting();
    }

    public static boolean isLanding(EnderDragon dragon) {
        EnderDragonPhase<?> phase = dragon.getPhaseManager().getCurrentPhase().getPhase();
        return phase == EnderDragonPhase.LANDING || phase == EnderDragonPhase.LANDING_APPROACH;
    }

    public static boolean isTakingOff(EnderDragon dragon) {
        return dragon.getPhaseManager().getCurrentPhase().getPhase() == EnderDragonPhase.TAKEOFF;
    }

    // Mặt trên Cổng thoát (chỗ rồng đậu).
    public static Vec3 podium(ServerLevel level, EnderDragon dragon) {
        return Vec3.atBottomCenterOf(level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES,
                EnderDragonFight.getPodiumLocation(dragon.getFightOrigin())));
    }

    public static double horizontalDistance(Vec3 a, Vec3 b) {
        double dx = a.x - b.x;
        double dz = a.z - b.z;
        return Math.sqrt(dx * dx + dz * dz);
    }

    // Gần Cổng thoát ở End (trận rồng): kinh nghiệm ở đây để chủ nhặt.
    public static boolean nearDragonPodium(ServerLevel level, Vec3 pos) {
        return inEnd(level) && level.getDragonFight() != null
                && horizontalDistance(pos, Vec3.ZERO) < PODIUM_XP_RADIUS;
    }

    // Pha lê trong lồng Song sắt: để chủ lo (com không leo phá lồng).
    public static boolean isCaged(Level level, EndCrystal crystal) {
        BlockPos base = crystal.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(base.offset(-2, -1, -2), base.offset(2, 3, 2))) {
            if (level.getBlockState(pos).is(Blocks.IRON_BARS)) {
                return true;
            }
        }
        return false;
    }

    // Pha lê com bắn được: không có lồng, trong tầm cung. Ưu tiên pha lê đang chiếu tia hồi máu cho rồng
    // (phá lúc đó rồng mất thêm 10 máu), rồi tới pha lê gần nhất.
    public static @Nullable EndCrystal pickCrystal(SoulfellowEntity companion, Vec3 podium, double bowRange) {
        Level level = companion.level();
        List<EndCrystal> crystals = level.getEntitiesOfClass(EndCrystal.class, new AABB(podium, podium).inflate(80.0, 120.0, 80.0),
                c -> c.isAlive() && !isCaged(level, c) && c.distanceTo(companion) <= bowRange);
        return crystals.stream().min(Comparator.comparingDouble(
                c -> (c.getBeamTarget() != null ? 0.0 : 10000.0) + c.distanceToSqr(companion))).orElse(null);
    }

    public static int crystalsLeft(Level level, Vec3 podium) {
        return level.getEntitiesOfClass(EndCrystal.class, new AABB(podium, podium).inflate(80.0, 120.0, 80.0), Entity::isAlive).size();
    }

    // Điểm ngắm đầu rồng có tính đón trước theo đường bay (tên bay ~3 ô/tick khi kéo căng).
    public static Vec3 leadHead(SoulfellowEntity companion, EnderDragon dragon) {
        Vec3 head = dragon.head.getBoundingBox().getCenter();
        double ticks = companion.getEyePosition().distanceTo(head) / 3.0;
        return head.add(dragon.getDeltaMovement().scale(ticks));
    }

    // Đám mây hơi thở rồng (6 máu/giây, giáp không giảm) đang phủ chỗ com đứng hoặc sắp tới.
    public static @Nullable AreaEffectCloud breathCloud(SoulfellowEntity companion, double margin) {
        for (AreaEffectCloud cloud : companion.level().getEntitiesOfClass(AreaEffectCloud.class,
                companion.getBoundingBox().inflate(12.0, 4.0, 12.0), c -> c.getOwner() instanceof EnderDragon)) {
            if (horizontalDistance(cloud.position(), companion.position()) < cloud.getRadius() + margin
                    && Math.abs(cloud.getY() - companion.getY()) < 3.0) {
                return cloud;
            }
        }
        return null;
    }

    public static boolean hasSlowFalling(SoulfellowEntity companion) {
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            ItemStack stack = companion.getBag().getItem(i);
            PotionContents contents = stack.is(Items.POTION) ? stack.get(DataComponents.POTION_CONTENTS) : null;
            if (contents == null) {
                continue;
            }
            for (MobEffectInstance effect : contents.getAllEffects()) {
                if (effect.getEffect().value() == MobEffects.SLOW_FALLING.value()) {
                    return true;
                }
            }
        }
        return false;
    }
}
