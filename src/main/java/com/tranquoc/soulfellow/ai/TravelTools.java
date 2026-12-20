package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.BaseFireBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Beta 2: đồ đi đường.
// - Bật lửa: chủ đứng cạnh khung Cổng Nether đủ khối mà chưa thắp thì bạn đồng hành thắp (hoặc chủ nhờ "thắp cổng").
//   Đang đánh Bò, Lợn, Cừu, Gà, Thỏ (đã nhận làm mục tiêu, trong 4 khối) thì châm lửa dưới chân con vật rồi vẫn đánh
//   tiếp tới khi nó chết, để rơi thịt chín; không bao giờ châm lửa con vật mình không đánh. Chỉ châm khi quanh đó
//   không có khối dễ cháy; con vật chết hoặc sau 5 giây thì dập lửa.
// - Mắt Ender: chủ hỏi "tìm hầm ngục" thì ném một Mắt Ender bay về phía Hầm ngục gần nhất, kèm hướng và khoảng cách.
public final class TravelTools {
    private static final int PORTAL_SEARCH = 5;
    private static final int FIRE_SAFE_RADIUS = 2;
    private static final int FIRE_TICKS = 100;

    private record Fire(BlockPos pos, long time, LivingEntity target) {}

    private static final Map<SoulfellowEntity, Fire> FIRES = new WeakHashMap<>();

    private TravelTools() {
    }

    public static ItemStack findFlint(SoulfellowEntity companion) {
        if (companion.getMainHandItem().is(Items.FLINT_AND_STEEL)) {
            return companion.getMainHandItem();
        }
        ItemStack stack = CompanionCrafting.findStack(companion.getBag(), s -> s.is(Items.FLINT_AND_STEEL));
        return stack == null ? ItemStack.EMPTY : stack;
    }

    private static void useFlint(SoulfellowEntity companion, ServerLevel level, BlockPos firePos) {
        ItemStack flint = findFlint(companion);
        if (flint.isEmpty() || !level.getBlockState(firePos).isAir()) {
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(firePos));
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        level.playSound(null, firePos, SoundEvents.FLINTANDSTEEL_USE, SoundSource.BLOCKS, 1.0F,
                level.getRandom().nextFloat() * 0.4F + 0.8F);
        level.setBlock(firePos, BaseFireBlock.getState(level, firePos), 11);
        flint.hurtAndBreak(1, level, null, item -> { });
    }

    // Mỗi giây (SoulfellowEntity): thắp cổng khi chủ đứng cạnh, châm lửa nướng thịt, dập lửa đã châm.
    public static void tickSecond(SoulfellowEntity companion, ServerLevel level) {
        tickFire(companion, level);
        if (companion.isDowned() || findFlint(companion).isEmpty()) {
            return;
        }
        fireHunt(companion, level);
        Player owner = companion.getOwnerPlayer();
        if (owner != null && owner.level() == level && companion.getTarget() == null && companion.tickCount % 60 < 20) {
            BlockPos portal = findUnlitPortal(level, owner.blockPosition(), PORTAL_SEARCH);
            if (portal != null) {
                lightPortal(companion, level, portal);
            }
        }
    }

    // Ô trống trong khung Cổng Nether đủ khối chưa thắp (ô ngay trên một khối Hắc diện thạch), gần tâm nhất.
    private static BlockPos findUnlitPortal(ServerLevel level, BlockPos center, int radius) {
        if (level.dimension() == Level.END) {
            return null;
        }
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-radius, -3, -radius), center.offset(radius, 3, radius))) {
            if (!level.getBlockState(pos).is(Blocks.OBSIDIAN) || !level.getBlockState(pos.above()).isAir()) {
                continue;
            }
            BlockPos inside = pos.above();
            double d = inside.distSqr(center);
            if (d >= bestDist) {
                continue;
            }
            if (net.minecraft.world.level.portal.PortalShape.findEmptyPortalShape(level, inside, Direction.Axis.X).isPresent()) {
                best = inside.immutable();
                bestDist = d;
            }
        }
        return best;
    }

    private static boolean lightPortal(SoulfellowEntity companion, ServerLevel level, BlockPos inside) {
        if (companion.distanceToSqr(Vec3.atCenterOf(inside)) > 5.0 * 5.0) {
            companion.getNavigation().moveTo(inside.getX() + 0.5, inside.getY(), inside.getZ() + 0.5, 1.0);
            return false; // đi lại gần rồi lần sau thắp
        }
        useFlint(companion, level, inside);
        companion.tellOwner(Component.translatable("soulfellow.tools.portal_lit"));
        return true;
    }

    // Chủ nhờ "thắp cổng": tìm khung quanh bạn đồng hành.
    public static void lightPortalCommand(SoulfellowEntity companion, ServerLevel level) {
        if (findFlint(companion).isEmpty()) {
            companion.tellOwner(Component.translatable("soulfellow.tools.no_flint"));
            return;
        }
        BlockPos portal = findUnlitPortal(level, companion.blockPosition(), 8);
        if (portal == null) {
            companion.tellOwner(Component.translatable("soulfellow.tools.no_portal"));
            return;
        }
        if (!lightPortal(companion, level, portal)) {
            companion.tellOwner(Component.translatable("soulfellow.tools.portal_going"));
        }
    }

    private static boolean isFoodAnimal(LivingEntity target) {
        return target.is(EntityTypes.COW) || target.is(EntityTypes.PIG) || target.is(EntityTypes.SHEEP)
                || target.is(EntityTypes.CHICKEN) || target.is(EntityTypes.RABBIT) || target.is(EntityTypes.MOOSHROOM);
    }

    private static void fireHunt(SoulfellowEntity companion, ServerLevel level) {
        if (FIRES.containsKey(companion) || !(companion.getTarget() instanceof LivingEntity target) || !target.isAlive()
                || !isFoodAnimal(target) || target.isOnFire() || target.isBaby() || target.hasCustomName()
                || companion.distanceToSqr(target) > 4.0 * 4.0) {
            return;
        }
        BlockPos pos = target.blockPosition();
        if (!level.getBlockState(pos).isAir() || !level.getBlockState(pos.below()).isFaceSturdy(level, pos.below(), Direction.UP)
                || pos.equals(companion.blockPosition()) || !fireSafe(level, pos)) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner != null && owner.blockPosition().closerThan(pos, 2.0)) {
            return; // không châm lửa sát chân chủ
        }
        useFlint(companion, level, pos);
        FIRES.put(companion, new Fire(pos, level.getGameTime(), target));
    }

    // Quanh chỗ châm lửa không có khối dễ cháy (cỏ, lá, gỗ, len...), kể cả khối bên dưới.
    private static boolean fireSafe(ServerLevel level, BlockPos pos) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-FIRE_SAFE_RADIUS, -1, -FIRE_SAFE_RADIUS),
                pos.offset(FIRE_SAFE_RADIUS, FIRE_SAFE_RADIUS, FIRE_SAFE_RADIUS))) {
            BlockState state = level.getBlockState(p);
            if (state.ignitedByLava() || state.is(BlockTags.LEAVES) || state.is(BlockTags.LOGS)) {
                return false;
            }
        }
        return true;
    }

    private static void tickFire(SoulfellowEntity companion, ServerLevel level) {
        Fire fire = FIRES.get(companion);
        if (fire == null) {
            return;
        }
        boolean done = !fire.target().isAlive() || level.getGameTime() - fire.time() > FIRE_TICKS;
        if (!done) {
            return;
        }
        FIRES.remove(companion);
        if (level.getBlockState(fire.pos()).is(BlockTags.FIRE)) {
            level.removeBlock(fire.pos(), false);
            level.playSound(null, fire.pos(), SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.5F, 2.0F);
        }
    }

    // ---------- Mắt Ender ----------

    public static void findStronghold(SoulfellowEntity companion, ServerLevel level) {
        if (level.dimension() != Level.OVERWORLD) {
            companion.tellOwner(Component.translatable("soulfellow.tools.stronghold_overworld"));
            return;
        }
        if (CompanionCrafting.count(companion.getBag(), s -> s.is(Items.ENDER_EYE)) == 0) {
            com.tranquoc.soulfellow.entity.CompanionProgression.craftTravelTools(companion, level);
        }
        ItemStack eye = CompanionCrafting.findStack(companion.getBag(), s -> s.is(Items.ENDER_EYE));
        if (eye == null) {
            companion.tellOwner(Component.translatable("soulfellow.tools.no_eye"));
            return;
        }
        BlockPos target = level.findNearestMapStructure(net.minecraft.tags.StructureTags.EYE_OF_ENDER_LOCATED,
                companion.blockPosition(), 100, false);
        if (target == null) {
            companion.tellOwner(Component.translatable("soulfellow.tools.stronghold_none"));
            return;
        }
        net.minecraft.world.entity.projectile.EyeOfEnder thrown = new net.minecraft.world.entity.projectile.EyeOfEnder(
                level, companion.getX(), companion.getY(0.5), companion.getZ());
        thrown.setItem(eye.copyWithCount(1));
        thrown.signalTo(Vec3.atLowerCornerOf(target));
        level.addFreshEntity(thrown);
        eye.shrink(1);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.ENDER_EYE_LAUNCH,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (level.getRandom().nextFloat() * 0.4F + 0.8F));
        double dx = target.getX() + 0.5 - companion.getX();
        double dz = target.getZ() + 0.5 - companion.getZ();
        int distance = (int) Math.round(Math.sqrt(dx * dx + dz * dz) / 10.0) * 10;
        companion.tellOwner(Component.translatable("soulfellow.tools.stronghold_found",
                Component.translatable("soulfellow.tools.dir." + compass(dx, dz)), distance));
    }

    private static String compass(double dx, double dz) {
        double angle = Math.toDegrees(Math.atan2(dx, -dz)); // 0 = Bắc (-Z), 90 = Đông (+X)
        String[] names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        int index = (int) Math.round(((angle % 360) + 360) % 360 / 45.0) % 8;
        return names[index];
    }
}
