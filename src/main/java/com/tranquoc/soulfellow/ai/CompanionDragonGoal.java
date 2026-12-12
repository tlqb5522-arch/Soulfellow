package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.AreaEffectCloud;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.boss.enderdragon.EndCrystal;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.monster.Enderman;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.ClipContext;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.AbstractBedBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BedPart;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;
import net.minecraft.world.phys.Vec3;

// Đánh rồng Ender như người chơi giỏi (Java 26.3):
// 1. Rồng bay: bắn Pha lê End không có lồng (ưu tiên pha lê đang chiếu tia hồi máu), hết pha lê thì bắn đón đầu rồng.
// 2. Rồng hạ xuống / đậu trên Cổng thoát (miễn tên): cất cung, chạy tới chém vào đầu (đầu nhận đủ sát thương,
//    chỗ khác chỉ 1/4 + 1), không nhảy; gây gần 50 máu (rồng sắp cất cánh) hoặc rồng cất cánh thì lùi ra.
// 3. Bậc Ngọc Lục Bảo có Giường: rồng đậu thì đặt giường sát đầu rồng, chắn một khối giữa mình và giường, kích nổ
//    (one-cycle của speedrunner). Chủ hoặc người khác đứng gần chỗ nổ thì chờ.
// 4. Né đám mây hơi thở rồng; đứng trong vòng trụ; Enderman đang đánh com thì để goal cận chiến lo.
// 5. Vào trận báo chủ đồ còn thiếu; nhắc chủ đội Bí ngô khắc và tự lo pha lê trong lồng.
// 6. Kinh nghiệm của rồng để chủ nhặt (SoulfellowEntity.collectExperience).
public class CompanionDragonGoal extends Goal {
    private static final double DRAGON_RANGE = 160.0;
    private static final double BOW_RANGE = 64.0;
    private static final int FULL_DRAW_TICKS = 20;
    private static final double HEAD_REACH = 3.0;
    private static final double BED_STAND = 4.0;
    private static final double BED_HEAD_RANGE = 3.5;
    private static final double BYSTANDER_SAFE = 7.0;
    private static final float BED_MIN_HEALTH = 12.0F;

    private final SoulfellowEntity companion;
    private EnderDragon dragon;
    private int drawTicks;
    private int shotCooldown;
    private int attackCooldown;
    private int rescan;
    private float perchStartHealth = -1.0F;
    private boolean announced;
    private BlockPos bedHead;
    private BlockPos bedFoot;
    private BlockPos wall;
    private int bedCooldown;
    private int bedsUsed;

    public CompanionDragonGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (!(companion.level() instanceof ServerLevel level) || !DragonFight.inEnd(level) || companion.isDowned()
                || companion.getCommand() == Command.STAY || companion.isPassenger()) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || owner.distanceTo(companion) > 64.0) {
            return false;
        }
        if (rescan-- <= 0 || dragon == null || !dragon.isAlive()) {
            rescan = 20;
            dragon = DragonFight.findDragon(companion, DRAGON_RANGE);
        }
        return dragon != null && !enderManOnMe();
    }

    @Override
    public boolean canContinueToUse() {
        return dragon != null && dragon.isAlive() && !DragonFight.isDying(dragon) && !companion.isDowned()
                && companion.getCommand() != Command.STAY && !enderManOnMe()
                && companion.getOwnerPlayer() != null && companion.getOwnerPlayer().level() == companion.level();
    }

    // Enderman đang đánh com ở gần: để goal cận chiến đánh trả.
    private boolean enderManOnMe() {
        return !companion.level().getEntitiesOfClass(Enderman.class, companion.getBoundingBox().inflate(4.0),
                e -> e.getTarget() == companion).isEmpty();
    }

    @Override
    public void start() {
        drawTicks = 0;
        shotCooldown = 10;
        attackCooldown = 0;
        if (!announced) {
            announced = true;
            announce();
        }
        Soulfellow.LOGGER.info("[Dragon] Companion joins the dragon fight: companion={}, tier={}, beds={}, bow={}",
                companion.getName().getString(), companion.getBondTier(), countBeds(),
                companion.getWeaponSwitcher().hasRangedOption());
    }

    @Override
    public void stop() {
        stopDrawing();
        companion.getNavigation().stop();
        bedHead = null;
        if (dragon != null && !dragon.isAlive()) {
            Soulfellow.LOGGER.info("[Dragon] Dragon defeated: companion={}, bedsUsed={}", companion.getName().getString(), bedsUsed);
            dragon = null;
        }
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || dragon == null) {
            return;
        }
        shotCooldown = Math.max(0, shotCooldown - 1);
        attackCooldown = Math.max(0, attackCooldown - 1);
        bedCooldown = Math.max(0, bedCooldown - 1);
        Vec3 podium = DragonFight.podium(level, dragon);

        // Hơi thở rồng: ra khỏi đám mây trước mọi việc.
        AreaEffectCloud cloud = DragonFight.breathCloud(companion, 1.5);
        if (cloud != null) {
            stopDrawing();
            Vec3 away = companion.position().subtract(cloud.position()).multiply(1.0, 0.0, 1.0);
            if (away.lengthSqr() < 0.01) {
                away = companion.position().subtract(podium).multiply(1.0, 0.0, 1.0);
            }
            Vec3 to = cloud.position().add(away.normalize().scale(cloud.getRadius() + 3.0));
            companion.getNavigation().moveTo(to.x, companion.getY(), to.z, 1.4);
            return;
        }

        if (DragonFight.isPerched(dragon) || DragonFight.isLanding(dragon)) {
            tickPerch(level, podium);
            return;
        }
        perchStartHealth = -1.0F;
        bedHead = null;

        // Rồng cất cánh: lùi khỏi đầu và cánh.
        if (DragonFight.isTakingOff(dragon) && companion.distanceTo(dragon.head) < 8.0) {
            stopDrawing();
            retreatFrom(dragon.head.position(), 10.0);
            return;
        }

        // Đứng trong vòng trụ: bị hất ra xa tâm thì quay vào.
        if (DragonFight.horizontalDistance(companion.position(), podium) > DragonFight.SAFE_RING) {
            stopDrawing();
            Vec3 in = podium.add(companion.position().subtract(podium).multiply(1.0, 0.0, 1.0).normalize().scale(16.0));
            companion.getNavigation().moveTo(in.x, podium.y, in.z, 1.2);
            return;
        }

        tickShooting(level, podium);
    }

    // ---------- Rồng bay: bắn pha lê, rồi bắn đầu rồng ----------

    private void tickShooting(ServerLevel level, Vec3 podium) {
        if (!companion.getWeaponSwitcher().equipBow()) {
            // Không có cung: chờ ở mép trong vòng trụ, rồng đậu thì lên chém.
            stopDrawing();
            if (DragonFight.horizontalDistance(companion.position(), podium) < 10.0) {
                retreatFrom(podium, 14.0);
            }
            return;
        }
        EndCrystal crystal = DragonFight.pickCrystal(companion, podium, BOW_RANGE);
        Vec3 aim = crystal != null ? crystal.getBoundingBox().getCenter() : DragonFight.leadHead(companion, dragon);
        if (companion.getEyePosition().distanceTo(aim) > BOW_RANGE) {
            stopDrawing();
            return;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(aim.x, aim.y, aim.z, 30.0F, 30.0F);
        if (!companion.isUsingItem()) {
            if (shotCooldown > 0) {
                return;
            }
            companion.startUsingItem(InteractionHand.MAIN_HAND);
            drawTicks = 0;
        }
        drawTicks++;
        if (drawTicks < FULL_DRAW_TICKS || !clearShot(level, aim)) {
            return;
        }
        if (RangedCombat.shootBowAt(companion, aim, 1.0F)) {
            Soulfellow.LOGGER.debug("[Dragon] Shot at {}", crystal != null ? "crystal" : "dragon head");
        }
        stopDrawing();
        shotCooldown = 6;
    }

    // Đường tên không vướng khối, không vướng chủ / người phe mình.
    private boolean clearShot(ServerLevel level, Vec3 aim) {
        Vec3 eye = companion.getEyePosition();
        BlockHitResult hit = level.clip(new ClipContext(eye, aim, ClipContext.Block.COLLIDER, ClipContext.Fluid.NONE, companion));
        if (hit.getType() != HitResult.Type.MISS && hit.getLocation().distanceToSqr(aim) > 1.0) {
            return false;
        }
        return level.getEntities(companion, new net.minecraft.world.phys.AABB(eye, aim).inflate(1.0),
                e -> RangedCombat.isFriendly(companion, e) && e.getBoundingBox().inflate(0.3).clip(eye, aim).isPresent()).isEmpty();
    }

    private void stopDrawing() {
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        drawTicks = 0;
    }

    // ---------- Rồng đậu: chém đầu hoặc nổ giường ----------

    private void tickPerch(ServerLevel level, Vec3 podium) {
        stopDrawing();
        if (DragonFight.isPerched(dragon) && perchStartHealth < 0.0F) {
            perchStartHealth = dragon.getHealth();
        }
        Vec3 head = dragon.head.getBoundingBox().getCenter();
        // Đã gây gần 50 máu trong lần đậu này: rồng sắp cất cánh, lùi ra trước.
        boolean leaving = perchStartHealth > 0.0F && perchStartHealth - dragon.getHealth() >= DragonFight.TAKEOFF_DAMAGE - 6.0F;
        if (leaving) {
            retreatFrom(head, 9.0);
            return;
        }
        if (!DragonFight.isPerched(dragon)) {
            // Đang hạ xuống: đứng chờ cách tâm cổng một quãng, không đứng dưới đường rồng đáp.
            if (DragonFight.horizontalDistance(companion.position(), podium) < 7.0) {
                retreatFrom(podium, 9.0);
            }
            return;
        }
        if (canBedCycle()) {
            if (tickBed(level, head)) {
                return;
            }
        }
        tickHeadMelee(level, head);
    }

    private void tickHeadMelee(ServerLevel level, Vec3 head) {
        if (RangedCombat.isRangedWeapon(companion.getMainHandItem())) {
            BlockBreaking.equipBestWeapon(companion);
        }
        companion.getLookControl().setLookAt(head.x, head.y, head.z, 30.0F, 30.0F);
        double reach = Math.sqrt(dragon.head.getBoundingBox().distanceToSqr(companion.getEyePosition()));
        if (reach > HEAD_REACH) {
            companion.getNavigation().moveTo(head.x, head.y - 1.0, head.z, 1.2);
            return;
        }
        companion.getNavigation().stop();
        if (attackCooldown > 0) {
            return;
        }
        // Không nhảy chém chí mạng: chạm hộp va chạm của rồng là bị hất văng.
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.doHurtTarget(level, dragon.head);
        attackCooldown = attackInterval();
    }

    private int attackInterval() {
        double speed = companion.getAttributeValue(Attributes.ATTACK_SPEED);
        return speed <= 0.0 ? 20 : Math.max(4, (int) Math.ceil(19.0 / speed));
    }

    // ---------- One-cycle bằng Giường (bậc Ngọc Lục Bảo) ----------

    private boolean canBedCycle() {
        return companion.getBondTier() >= DragonFight.BED_TIER && countBeds() > 0
                && companion.getHealth() >= BED_MIN_HEALTH && bedCooldown <= 0;
    }

    private int countBeds() {
        return CompanionCrafting.count(companion.getBag(), s -> s.is(ItemTags.BEDS));
    }

    // Trả về false khi không làm được (để chém đầu thay).
    private boolean tickBed(ServerLevel level, Vec3 head) {
        if (bedHead == null && !planBed(level, head)) {
            return false;
        }
        Vec3 bedCenter = Vec3.atCenterOf(bedHead);
        if (bedCenter.distanceTo(head) > BED_HEAD_RANGE + 1.5) {
            bedHead = null; // đầu rồng đã xoay đi chỗ khác: tính lại chỗ đặt
            return planBed(level, head);
        }
        BlockState bedState = level.getBlockState(bedHead);
        boolean bedPlaced = bedState.getBlock() instanceof AbstractBedBlock;
        Vec3 stand = standSpot();
        if (!bedPlaced) {
            if (companion.position().distanceTo(stand) > 1.2) {
                companion.getNavigation().moveTo(stand.x, stand.y, stand.z, 1.3);
                return true;
            }
            companion.getNavigation().stop();
            placeWall(level);
            if (!placeBed(level)) {
                bedHead = null;
                bedCooldown = 40;
                return false;
            }
            return true;
        }
        companion.getNavigation().stop();
        companion.getLookControl().setLookAt(bedCenter.x, bedCenter.y, bedCenter.z, 30.0F, 30.0F);
        if (head.distanceTo(bedCenter) > BED_HEAD_RANGE || bystanderNear(level, bedCenter)) {
            return true; // chờ đầu rồng lại gần / người khác tránh ra
        }
        explodeBed(level);
        return true;
    }

    // Chọn 2 ô giường sát dưới đầu rồng (trên khối đặc), chân giường hướng về phía com; chỗ đứng cách 4 ô.
    private boolean planBed(ServerLevel level, Vec3 head) {
        BlockPos below = BlockPos.containing(head.x, head.y, head.z);
        Vec3 toMe = companion.position().subtract(head).multiply(1.0, 0.0, 1.0);
        if (toMe.lengthSqr() < 0.01) {
            return false;
        }
        Direction towardMe = horizontal(toMe.x, toMe.z);
        for (int r = 0; r <= 2; r++) {
            for (int dy = 1; dy >= -4; dy--) {
                BlockPos h = below.relative(towardMe, r).above(dy);
                BlockPos f = h.relative(towardMe);
                if (BlockBreaking.freeToPlace(level, h) && BlockBreaking.freeToPlace(level, f)
                        && level.getBlockState(h.below()).isFaceSturdy(level, h.below(), Direction.UP)
                        && level.getBlockState(f.below()).isFaceSturdy(level, f.below(), Direction.UP)) {
                    bedHead = h.immutable();
                    bedFoot = f.immutable();
                    BlockPos standCell = bedFoot.relative(towardMe, (int) BED_STAND - 1);
                    wall = standCell.relative(towardMe.getOpposite());
                    return true;
                }
            }
        }
        return false;
    }

    // Hướng ngang gần nhất với vector (dx, dz).
    public static Direction horizontal(double dx, double dz) {
        if (Math.abs(dx) >= Math.abs(dz)) {
            return dx >= 0 ? Direction.EAST : Direction.WEST;
        }
        return dz >= 0 ? Direction.SOUTH : Direction.NORTH;
    }

    private Vec3 standSpot() {
        Direction towardMe = horizontal(bedFoot.getX() - bedHead.getX(), bedFoot.getZ() - bedHead.getZ());
        BlockPos standCell = bedFoot.relative(towardMe, (int) BED_STAND - 1);
        return Vec3.atBottomCenterOf(standCell);
    }

    // Khối chắn ngang ngực giữa com và giường (như speedrunner đặt Hắc diện thạch), nếu có khối xây.
    private void placeWall(ServerLevel level) {
        if (wall == null || !BlockBreaking.freeToPlace(level, wall)) {
            return;
        }
        ItemStack block = CompanionCrafting.findStack(companion.getBag(), DragonFight_isWallBlock);
        if (block.isEmpty() || !(block.getItem() instanceof BlockItem item)) {
            return;
        }
        BlockState state = item.getBlock().defaultBlockState();
        if (!BlockBreaking.mayPlace(companion, level, wall, state)) {
            return;
        }
        block.shrink(1);
        BlockBreaking.place(companion, level, wall, state);
    }

    private static final java.util.function.Predicate<ItemStack> DragonFight_isWallBlock = s -> s.is(Items.OBSIDIAN)
            || s.is(Items.CRYING_OBSIDIAN) || s.is(Items.COBBLESTONE) || s.is(Items.COBBLED_DEEPSLATE) || s.is(Items.END_STONE)
            || s.is(Items.STONE) || s.is(Items.DIRT);

    private boolean placeBed(ServerLevel level) {
        ItemStack bed = CompanionCrafting.findStack(companion.getBag(), s -> s.is(ItemTags.BEDS));
        if (bed.isEmpty() || !(Block.byItem(bed.getItem()) instanceof AbstractBedBlock bedBlock)) {
            return false;
        }
        Direction facing = horizontal(bedHead.getX() - bedFoot.getX(), bedHead.getZ() - bedFoot.getZ());
        BlockState footState = bedBlock.defaultBlockState().setValue(AbstractBedBlock.FACING, facing)
                .setValue(AbstractBedBlock.PART, BedPart.FOOT);
        BlockState headState = footState.setValue(AbstractBedBlock.PART, BedPart.HEAD);
        if (!BlockBreaking.canReachToPlace(companion, bedFoot) || !BlockBreaking.mayPlace(companion, level, bedFoot, footState)
                || !BlockBreaking.mayPlace(companion, level, bedHead, headState)) {
            return false;
        }
        bed.shrink(1);
        BlockBreaking.place(companion, level, bedFoot, footState);
        level.setBlockAndUpdate(bedHead, headState);
        return true;
    }

    // Như AbstractBedBlock khi ngủ ở End: bỏ giường, nổ lực 5, có lửa.
    private void explodeBed(ServerLevel level) {
        Vec3 boom = Vec3.atCenterOf(bedHead);
        if (level.getBlockState(bedFoot).getBlock() instanceof AbstractBedBlock) {
            level.removeBlock(bedFoot, false);
        }
        level.removeBlock(bedHead, false);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        float before = dragon.getHealth();
        level.explode(null, level.damageSources().badRespawnPointExplosion(boom), null, boom, 5.0F, true,
                Level.ExplosionInteraction.BLOCK);
        bedsUsed++;
        bedCooldown = 8;
        Soulfellow.LOGGER.info("[Dragon] Bed exploded at dragon head: companion={}, dragonHealth {} -> {}, bedsLeft={}",
                companion.getName().getString(), before, dragon.getHealth(), countBeds());
    }

    // Chủ / người chơi / Companion khác đứng trong tầm nổ thì chưa nổ.
    private boolean bystanderNear(ServerLevel level, Vec3 boom) {
        return !level.getEntitiesOfClass(net.minecraft.world.entity.LivingEntity.class,
                new net.minecraft.world.phys.AABB(boom, boom).inflate(BYSTANDER_SAFE),
                e -> e != companion && (e instanceof Player || e instanceof SoulfellowEntity)
                        && e.position().distanceTo(boom) < BYSTANDER_SAFE).isEmpty();
    }

    private void retreatFrom(Vec3 from, double distance) {
        Vec3 away = companion.position().subtract(from).multiply(1.0, 0.0, 1.0);
        if (away.lengthSqr() < 0.01) {
            away = new Vec3(1.0, 0.0, 0.0);
        }
        Vec3 to = from.add(away.normalize().scale(distance));
        companion.getNavigation().moveTo(to.x, companion.getY(), to.z, 1.3);
    }

    // ---------- Chuẩn bị: báo chủ đồ còn thiếu ----------

    private void announce() {
        companion.tellOwner(Component.translatable("soulfellow.dragon.start"));
        List<Component> missing = new ArrayList<>();
        if (!companion.getWeaponSwitcher().hasRangedOption()) {
            missing.add(Component.translatable("soulfellow.dragon.need.bow"));
        }
        if (!DragonFight.hasSlowFalling(companion)) {
            missing.add(Component.translatable("soulfellow.dragon.need.slow_falling"));
        }
        if (CompanionCrafting.count(companion.getBag(), s -> s.is(Items.GOLDEN_APPLE) || s.is(Items.ENCHANTED_GOLDEN_APPLE)) <= 0) {
            missing.add(Component.translatable("soulfellow.dragon.need.golden_apple"));
        }
        if (companion.getBondTier() >= DragonFight.BED_TIER && countBeds() <= 0) {
            missing.add(Component.translatable("soulfellow.dragon.need.beds"));
        }
        if (!missing.isEmpty()) {
            net.minecraft.network.chat.MutableComponent list = Component.empty();
            for (int i = 0; i < missing.size(); i++) {
                if (i > 0) {
                    list.append(Component.literal(", "));
                }
                list.append(missing.get(i));
            }
            companion.tellOwner(Component.translatable("soulfellow.dragon.missing", list));
        }
        if (companion.getBondTier() >= DragonFight.BED_TIER && countBeds() > 0) {
            companion.tellOwner(Component.translatable("soulfellow.dragon.bed_ready", countBeds()));
        }
        companion.tellOwner(Component.translatable("soulfellow.dragon.owner_tips"));
    }
}
