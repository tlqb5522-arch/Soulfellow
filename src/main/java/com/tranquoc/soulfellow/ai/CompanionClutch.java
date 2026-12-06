package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.attribute.EnvironmentAttributes;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.Projectile;
import net.minecraft.world.entity.projectile.hurtingprojectile.windcharge.WindCharge;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.vehicle.boat.AbstractBoat;
import net.minecraft.world.item.BoatItem;
import net.minecraft.world.item.BucketItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.SolidBucketItem;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.BucketPickup;
import net.minecraft.world.level.block.LiquidBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

// Beta 1: Xô nước và chống rơi (movement.clutch), như người chơi.
// Chống rơi (chỉ com từ bậc vòng Vàng trở lên, config movement.clutchTier): đang rơi mà đoán chạm đất sẽ mất
// từ movement.clutchMinDamage máu (hoặc chết), lúc sắp chạm đất và chỗ đáp trong tầm với thì nhìn xuống chân và dùng,
// theo thứ tự: Xô nước (không dùng nơi nước bốc hơi như Nether), Xô tuyết bột, Mạng nhện, Khối slime, Kiện rơm,
// Thuyền, Cầu gió. Đáp xong thì múc nước / tuyết lại, đập khối đệm / Thuyền để nhặt về.
// Thuyền: đặt ở chỗ đáp, sắp chạm thì lên thuyền như người chơi bấm vào thuyền giữa lúc rơi (Entity.startRiding);
// ngồi trên thuyền thì không tính quãng rơi.
// Dập lửa: com cháy mà quanh không có nước (CompanionExtinguishGoal) thì đổ nước tại chân; chủ cháy, đứng trong tầm với
// thì đổ nước dưới chân chủ; tắt lửa thì múc lại.
// Có xô rỗng, chưa có Xô nước: đi ngang nguồn nước vô tận (ít nhất 2 ô nguồn cạnh nhau) thì múc đầy.
// Mọi thao tác lấy thẳng trong túi, đổi đồ trong cùng một tick (không để vũ khí trên tay bị cất nhầm).
public final class CompanionClutch {
    private static final double REACH = BlockBreaking.REACH;
    private static final int PICKUP_DELAY = 4;          // đáp xong chờ chừng này tick rồi múc / đập
    private static final int GIVE_UP_TICKS = 200;
    private static final int DOUSE_COOLDOWN = 40;
    private static final int FILL_INTERVAL = 40;
    private static final int FILL_RADIUS = 4;

    public enum Kind { WATER, POWDER_SNOW, BLOCK, BOAT, DOUSE_SELF, DOUSE_OWNER }

    private final SoulfellowEntity companion;
    private BlockPos pending;
    private Kind pendingKind;
    private int pendingTicks;
    private int settledTicks;
    private int cooldown;
    private int fillTimer;
    private AbstractBoat boat;

    public CompanionClutch(SoulfellowEntity companion) {
        this.companion = companion;
    }

    public BlockPos pending() {
        return pending;
    }

    public Kind pendingKind() {
        return pendingKind;
    }

    private static SoulfellowConfig.Movement cfg() {
        return SoulfellowConfig.get().movement;
    }

    // ---------- Lúc đang rơi (gọi trước khi com di chuyển trong tick) ----------

    public void tickFalling(ServerLevel level) {
        if (pendingKind == Kind.BOAT) {
            mountBoat();
            return;
        }
        if (pending != null || cooldown > 0 || !cfg().clutch || companion.getOwnerPlayer() == null
                || companion.getBondTier() < cfg().clutchTier) {
            return;
        }
        if (companion.onGround() || companion.isInWater() || companion.onClimbable() || companion.isPassenger()
                || companion.getDeltaMovement().y > -0.2 || companion.hasEffect(MobEffects.SLOW_FALLING)) {
            return;
        }
        // Đang nhảy qua hố, còn trên tầm ô đáp: chưa phải rơi.
        GapJump jump = companion.getGapJump();
        if (jump.isAirborne() && companion.getY() > jump.landingFloor() - 0.5) {
            return;
        }
        FallSafety.Landing landing = FallSafety.predict(companion, level, companion.blockPosition(), companion.fallDistance);
        if (landing.harmful() || landing.stuck()) {
            return; // dung nham, vực không đáy: đổ nước cũng không cứu được
        }
        if (landing.damage() < cfg().clutchMinDamage && landing.damage() < companion.getHealth()) {
            return;
        }
        BlockPos target = landing.feet();
        double height = companion.getY() - target.getY();
        double speed = -companion.getDeltaMovement().y;
        if (height > speed + 1.5 || companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(target)) > REACH * REACH) {
            return; // chưa tới lúc / chưa với tới
        }
        float pitch = companion.getXRot();
        companion.setXRot(90.0F); // nhìn xuống chân
        if (pourWater(level, target, Kind.WATER) || pourPowderSnow(level, target) || placeCushion(level, target, landing)
                || placeBoat(level, target) || throwWindCharge(level, target, height)) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        } else {
            companion.setXRot(pitch); // không có gì để dùng
        }
    }

    // ---------- Mỗi tick (sau khi di chuyển) ----------

    public void tick(ServerLevel level) {
        if (cooldown > 0) {
            cooldown--;
        }
        if (pending != null) {
            tickPending(level);
            return;
        }
        if (companion.getOwnerPlayer() == null || companion.isDowned()) {
            return;
        }
        if (companion.tickCount % 5 == 0 && cooldown <= 0) {
            douseOwner(level);
        }
        if (++fillTimer >= FILL_INTERVAL) {
            fillTimer = 0;
            fillBucket(level);
        }
    }

    private void tickPending(ServerLevel level) {
        pendingTicks++;
        if (pendingKind == Kind.BOAT) {
            tickBoat(level);
            return;
        }
        BlockState state = level.getBlockState(pending);
        boolean done = switch (pendingKind) {
            case DOUSE_SELF -> !companion.isOnFire() && pendingTicks >= PICKUP_DELAY;
            case DOUSE_OWNER -> {
                Player owner = companion.getOwnerPlayer();
                yield (owner == null || !owner.isOnFire()) && pendingTicks >= PICKUP_DELAY * 2;
            }
            default -> {
                if (companion.onGround() || companion.isInWater()
                        || level.getBlockState(companion.blockPosition()).is(Blocks.POWDER_SNOW)) {
                    settledTicks++;
                }
                yield settledTicks >= PICKUP_DELAY;
            }
        };
        if (pendingTicks > GIVE_UP_TICKS) {
            clearPending();
            return;
        }
        if (!done) {
            return;
        }
        if (companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pending)) > REACH * REACH) {
            if (pendingTicks % 20 == 0) {
                companion.getNavigation().moveTo(pending.getX() + 0.5, pending.getY(), pending.getZ() + 0.5, 1.0);
            }
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pending));
        if (pendingKind == Kind.BLOCK) {
            if (!state.isAir() && state.getFluidState().isEmpty() && BlockBreaking.mayBreak(companion, level, pending, state)) {
                BlockBreaking.breakBlock(companion, level, pending, state);
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            }
        } else {
            scoop(level, pending, state);
        }
        clearPending();
    }

    private void setPending(BlockPos pos, Kind kind) {
        pending = pos.immutable();
        pendingKind = kind;
        pendingTicks = 0;
        settledTicks = 0;
    }

    private void clearPending() {
        pending = null;
        pendingKind = null;
        cooldown = DOUSE_COOLDOWN / 4;
    }

    // ---------- Đổ ra ----------

    private boolean waterEvaporates(ServerLevel level, BlockPos pos) {
        return level.environmentAttributes().getValue(EnvironmentAttributes.WATER_EVAPORATES, pos);
    }

    // Beta 1 (xuống vực): đổ Xô nước ra ô trống trước mép vực thành thác, để lại thác (không múc).
    public boolean pourWaterfall(ServerLevel level, BlockPos pos) {
        SimpleContainer bag = companion.getBag();
        int slot = findSlot(bag, Items.WATER_BUCKET);
        if (slot < 0 || waterEvaporates(level, pos) || !BlockBreaking.mayPlace(companion, level, pos, Blocks.WATER.defaultBlockState())) {
            return false;
        }
        BucketItem bucket = (BucketItem) bag.getItem(slot).getItem();
        if (!bucket.emptyContents(companion, level, pos, null)) {
            return false;
        }
        bag.setItem(slot, new ItemStack(Items.BUCKET));
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return true;
    }

    public boolean canPourAt(ServerLevel level, BlockPos pos) {
        return findSlot(companion.getBag(), Items.WATER_BUCKET) >= 0 && !waterEvaporates(level, pos);
    }

    private boolean pourWater(ServerLevel level, BlockPos pos, Kind kind) {
        SimpleContainer bag = companion.getBag();
        int slot = findSlot(bag, Items.WATER_BUCKET);
        if (slot < 0 || waterEvaporates(level, pos)
                || !BlockBreaking.mayPlace(companion, level, pos, Blocks.WATER.defaultBlockState())) {
            return false;
        }
        BucketItem bucket = (BucketItem) bag.getItem(slot).getItem();
        if (!bucket.emptyContents(companion, level, pos, null)) {
            return false;
        }
        bag.setItem(slot, new ItemStack(Items.BUCKET));
        setPending(pos, kind);
        return true;
    }

    private boolean pourPowderSnow(ServerLevel level, BlockPos pos) {
        SimpleContainer bag = companion.getBag();
        int slot = findSlot(bag, Items.POWDER_SNOW_BUCKET);
        if (slot < 0 || !level.isEmptyBlock(pos) || !BlockBreaking.mayPlace(companion, level, pos, Blocks.POWDER_SNOW.defaultBlockState())
                || !(bag.getItem(slot).getItem() instanceof SolidBucketItem bucket)) {
            return false;
        }
        if (!bucket.emptyContents(companion, level, pos, null)) {
            return false;
        }
        bag.setItem(slot, new ItemStack(Items.BUCKET));
        setPending(pos, Kind.POWDER_SNOW);
        return true;
    }

    // Khối đệm trong túi: Mạng nhện, Khối slime (không mất máu), Kiện rơm (chỉ khi giảm còn dưới ngưỡng).
    private boolean placeCushion(ServerLevel level, BlockPos pos, FallSafety.Landing landing) {
        Item[] cushions = {Items.COBWEB, Items.SLIME_BLOCK, Items.HAY_BLOCK};
        SimpleContainer bag = companion.getBag();
        for (Item item : cushions) {
            if (findSlot(bag, item) < 0) {
                continue;
            }
            Block block = Block.byItem(item);
            BlockState state = block.defaultBlockState();
            if (item == Items.HAY_BLOCK) {
                double fall = companion.fallDistance + (companion.getY() - (pos.getY() + 1));
                if (FallSafety.damageOnto(companion, state, fall) >= cfg().clutchMinDamage) {
                    continue;
                }
            }
            if (!BlockBreaking.mayPlace(companion, level, pos, state)) {
                continue;
            }
            CompanionCrafting.take(bag, s -> s.is(item), 1);
            BlockBreaking.place(companion, level, pos, state);
            setPending(pos, Kind.BLOCK);
            return true;
        }
        return false;
    }

    // Ném Cầu gió thẳng xuống chân lúc còn cách đất vài khối (bị hất lên thì không tính phần rơi phía trên).
    private boolean throwWindCharge(ServerLevel level, BlockPos target, double height) {
        if (height > 4.0 || height < 1.0) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        int slot = findSlot(bag, Items.WIND_CHARGE);
        Player owner = companion.getOwnerPlayer();
        if (slot < 0 || (owner != null && owner.distanceToSqr(Vec3.atCenterOf(target)) < 9.0)) {
            return false;
        }
        ItemStack ammo = bag.getItem(slot);
        Projectile.spawnProjectileFromRotation((lvl, shooter, stack) -> {
            WindCharge charge = new WindCharge(companion.level(), companion.getX(), companion.getEyeY(), companion.getZ(), Vec3.ZERO);
            charge.setOwner(companion);
            return charge;
        }, level, ammo, companion, 0.0F, 1.5F, 1.0F);
        level.playSound(null, companion.getX(), companion.getY(), companion.getZ(), SoundEvents.WIND_CHARGE_THROW,
                SoundSource.NEUTRAL, 0.5F, 0.4F / (companion.getRandom().nextFloat() * 0.4F + 0.8F));
        ammo.shrink(1);
        cooldown = 10;
        return true;
    }

    // ---------- Thuyền ----------

    // Đặt Thuyền trong túi xuống chỗ đáp (như BoatItem.use: thực thể thuyền cùng tên với vật phẩm).
    private boolean placeBoat(ServerLevel level, BlockPos target) {
        if (!level.getBlockState(target).getCollisionShape(level, target).isEmpty() || !level.getFluidState(target).isEmpty()) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!(stack.getItem() instanceof BoatItem)) {
                continue;
            }
            EntityType<?> type = BuiltInRegistries.ENTITY_TYPE.getValue(BuiltInRegistries.ITEM.getKey(stack.getItem()));
            Entity created = type.create(level, EntitySpawnReason.SPAWN_ITEM_USE);
            if (!(created instanceof AbstractBoat placed)) {
                continue;
            }
            placed.setInitialPos(target.getX() + 0.5, target.getY(), target.getZ() + 0.5);
            placed.setYRot(companion.getYRot());
            if (!level.noCollision(placed, placed.getBoundingBox())) {
                return false;
            }
            level.addFreshEntity(placed);
            level.gameEvent(companion, GameEvent.ENTITY_PLACE, target);
            stack.shrink(1);
            boat = placed;
            setPending(target, Kind.BOAT);
            return true;
        }
        return false;
    }

    // Sắp chạm thuyền thì lên thuyền; ngồi lên rồi thì bỏ quãng rơi (như người chơi lên thuyền giữa lúc rơi).
    private void mountBoat() {
        if (boat == null || !boat.isAlive() || companion.isPassenger()) {
            return;
        }
        double above = companion.getY() - boat.getY();
        if (companion.distanceToSqr(boat) <= 9.0 && above <= Math.max(1.5, -companion.getDeltaMovement().y + 0.5)
                && companion.startRiding(boat)) {
            companion.resetFallDistance();
        }
    }

    // Đã ngồi yên trên thuyền (hoặc đã chạm đất): xuống thuyền, đập thuyền lấy lại.
    private void tickBoat(ServerLevel level) {
        if (boat == null || boat.isRemoved()) {
            boat = null;
            clearPending();
            return;
        }
        if (companion.isPassenger() || companion.onGround()) {
            settledTicks++;
        }
        if (settledTicks < PICKUP_DELAY * 2) {
            if (pendingTicks > GIVE_UP_TICKS) {
                boat = null;
                clearPending();
            }
            return;
        }
        if (companion.getVehicle() == boat) {
            companion.stopRiding();
            return;
        }
        if (companion.distanceToSqr(boat) > REACH * REACH || pendingTicks > GIVE_UP_TICKS) {
            boat = null; // thuyền trôi xa: để lại
            clearPending();
            return;
        }
        if (pendingTicks % 4 == 0) {
            companion.getLookControl().setLookAt(boat);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            boat.hurtServer(level, level.damageSources().mobAttack(companion), 10.0F);
        }
    }

    // ---------- Múc lại ----------

    private boolean scoop(ServerLevel level, BlockPos pos, BlockState state) {
        if (!(state.getBlock() instanceof BucketPickup pickup)) {
            return false;
        }
        if (state.getBlock() instanceof LiquidBlock && !state.getFluidState().isSource()) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        if (findSlot(bag, Items.BUCKET) < 0) {
            return false;
        }
        ItemStack taken = pickup.pickupBlock(companion, level, pos, state);
        if (taken.isEmpty()) {
            return false;
        }
        CompanionCrafting.take(bag, s -> s.is(Items.BUCKET), 1);
        CompanionCrafting.give(companion, taken);
        pickup.getPickupSound().ifPresent(sound -> companion.playSound(sound, 1.0F, 1.0F));
        level.gameEvent(companion, GameEvent.FLUID_PICKUP, pos);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return true;
    }

    // ---------- Dập lửa ----------

    // Gọi từ CompanionExtinguishGoal khi com cháy mà quanh không có nước.
    public boolean douseSelf(ServerLevel level) {
        if (pending != null || cooldown > 0 || companion.isInLava()) {
            return false;
        }
        BlockPos feet = companion.blockPosition();
        if (pourWater(level, feet, Kind.DOUSE_SELF)) {
            companion.setXRot(90.0F);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            cooldown = DOUSE_COOLDOWN;
            return true;
        }
        return false;
    }

    private void douseOwner(ServerLevel level) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || !owner.isOnFire() || owner.isInWaterOrRain() || owner.isInLava() || !owner.onGround()
                || owner.hasEffect(MobEffects.FIRE_RESISTANCE) || owner.level() != companion.level()) {
            return;
        }
        BlockPos feet = owner.blockPosition();
        if (companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(feet)) > REACH * REACH) {
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(feet));
        if (pourWater(level, feet, Kind.DOUSE_OWNER)) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            cooldown = DOUSE_COOLDOWN;
            companion.gainTeamwork(2.0F); // dập lửa cho chủ
        }
    }

    // ---------- Múc nước để dành ----------

    private void fillBucket(ServerLevel level) {
        SimpleContainer bag = companion.getBag();
        if (companion.getTarget() != null || !companion.onGround() || findSlot(bag, Items.BUCKET) < 0
                || findSlot(bag, Items.WATER_BUCKET) >= 0) {
            return;
        }
        BlockPos center = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-FILL_RADIUS, -2, -FILL_RADIUS), center.offset(FILL_RADIUS, 1, FILL_RADIUS))) {
            BlockState state = level.getBlockState(pos);
            if (!(state.getBlock() instanceof LiquidBlock) || !state.getFluidState().is(FluidTags.WATER)
                    || !state.getFluidState().isSource() || !infiniteSource(level, pos)) {
                continue;
            }
            double dist = companion.getEyePosition().distanceToSqr(Vec3.atCenterOf(pos));
            if (dist < bestDist && dist <= REACH * REACH) {
                bestDist = dist;
                best = pos.immutable();
            }
        }
        if (best != null) {
            companion.getLookControl().setLookAt(Vec3.atCenterOf(best));
            scoop(level, best, level.getBlockState(best));
        }
    }

    // Nguồn nước vô tận: ít nhất 2 ô nguồn nước cạnh ngang (múc xong tự đầy lại), để không làm cạn ao nhỏ của chủ.
    public static boolean infiniteSource(ServerLevel level, BlockPos pos) {
        int sources = 0;
        for (net.minecraft.core.Direction dir : net.minecraft.core.Direction.Plane.HORIZONTAL) {
            var fluid = level.getFluidState(pos.relative(dir));
            if (fluid.is(FluidTags.WATER) && fluid.isSource()) {
                sources++;
            }
        }
        return sources >= 2;
    }

    private static int findSlot(SimpleContainer bag, Item item) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(item)) {
                return i;
            }
        }
        return -1;
    }
}
