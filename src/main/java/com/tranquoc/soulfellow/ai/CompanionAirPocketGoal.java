package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.task.AirPocketTask;
import com.tranquoc.soulfellow.task.TaskTypes;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.DoorBlock;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.DoorHingeSide;
import net.minecraft.world.level.block.state.properties.DoubleBlockHalf;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

// A8c: túi khí bằng Cửa dưới nước, như mẹo của người chơi (cả Java lẫn Bedrock).
// Cửa không ngập nước được, nên đặt cửa trong nước thì cả hai ô cửa thành không khí: đứng trong khung cửa là thở được.
// 1. SINK: hơi sắp hết, túi có cửa, ngay dưới có nền chắc trong vài khối: ưu tiên hơn nổi lên (CompanionBreathGoal).
//    Chỉ nổi khi chỗ thở ở sát mình (trong 2 khối) hoặc không kịp chìm xuống đáy. Chìm xuống, đứng vào giữa ô.
// 2. BREATHE: đặt cửa tại chỗ đứng (trừ 1 cửa trong túi), thở tới khi đầy hơi.
// 3. BREAK: phá cửa như người chơi (lấy rìu trong túi nếu có, có vết nứt, tiếng gõ, công cụ mòn), cửa về túi;
//    nước tự chảy lại vào chỗ trống như khi người chơi phá.
// Bị gián đoạn khi cửa còn đó (gục, bị đẩy đi): lúc rảnh, còn ở gần thì quay lại phá lấy cửa.
public class CompanionAirPocketGoal extends Goal {
    private enum Phase { SINK, BREATHE, BREAK }

    private static final int CHECK_INTERVAL = 5;
    private static final int SINK_TICKS_PER_BLOCK = 8;     // ước lượng thời gian chìm 1 khối
    private static final double NEAR_SURFACE = 2.0;        // chỗ thở gần hơn thế (khối) thì nổi lên luôn cho nhanh
    private static final int MAX_SINK = 8;                 // chìm xuống tối đa bấy nhiêu khối để tìm đáy
    private static final int SINK_TIMEOUT = 80;
    private static final int GIVE_UP_TICKS = 600;
    private static final double CENTERED = 0.12;       // lệch tâm ô tối đa khi đặt cửa (không bị tấm cửa kẹt)
    private static final double REACH = 4.5;
    private static final double CLEANUP_RANGE = 8.0;

    private final SoulfellowEntity companion;
    private Phase phase;
    private int phaseTicks;
    private int totalTicks;
    private int checkTimer;
    private BlockPos target;          // ô chân định đặt cửa
    private int breakProgress;
    private int breakNeeded;
    private boolean breaking;
    private int toolSlot = -1;
    private ItemStack storedMainHand = ItemStack.EMPTY;

    // Ô dưới của cửa đã đặt (chưa phá): giữ trong Task (task/AirPocketTask) để lưu cùng com, vào lại vẫn quay về lấy cửa.
    private AirPocketTask t() {
        return companion.tasks().getOrCreate(TaskTypes.AIR_POCKET);
    }

    public CompanionAirPocketGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        if (!(companion.level() instanceof ServerLevel level) || companion.isDowned() || companion.isPassenger()
                || companion.isQuarantined()) {
            return false;
        }
        // Cửa cũ còn đó: rảnh và ở gần thì quay lại lấy.
        if (t().pocket != null) {
            if (!isOurDoor(level, t().pocket) || companion.distanceToSqr(Vec3.atCenterOf(t().pocket)) > CLEANUP_RANGE * CLEANUP_RANGE) {
                t().pocket = null;
                return false;
            }
            return !companion.isCatchingBreath() && companion.getTarget() == null;
        }
        if (!companion.isCatchingBreath() || !companion.isEyeInFluid(FluidTags.WATER) || findDoor() < 0) {
            return false;
        }
        // Ưu tiên dùng cửa: chỉ nổi lên khi chỗ thở ở ngay sát mình, hoặc không kịp chìm xuống đáy đặt cửa.
        BlockPos spot = CompanionBreathGoal.findAirSpot(level, companion.blockPosition());
        if (spot != null && companion.distanceToSqr(Vec3.atCenterOf(spot)) <= NEAR_SURFACE * NEAR_SURFACE) {
            return false;
        }
        BlockPos feet = findFloorSpot(level);
        if (feet == null) {
            return false;
        }
        int pocketTicks = (companion.blockPosition().getY() - feet.getY()) * SINK_TICKS_PER_BLOCK + 20;
        if (pocketTicks >= companion.getAirSupply()) {
            return false;
        }
        target = feet;
        return true;
    }

    @Override
    public void start() {
        totalTicks = 0;
        setPhase(t().pocket != null ? Phase.BREAK : Phase.SINK);
        companion.getNavigation().stop();
    }

    @Override
    public boolean canContinueToUse() {
        return phase != null && companion.isAlive() && !companion.isDowned() && totalTicks < GIVE_UP_TICKS;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || phase == null) {
            return;
        }
        totalTicks++;
        phaseTicks++;
        switch (phase) {
            case SINK -> tickSink(level);
            case BREATHE -> tickBreathe(level);
            case BREAK -> tickBreak(level);
        }
    }

    @Override
    public void stop() {
        cancelBreaking();
        restoreHand();
        phase = null;
        target = null;
        // pocket giữ lại: cửa còn đó thì lúc rảnh quay về lấy.
    }

    // ---------- Các bước ----------

    private void tickSink(ServerLevel level) {
        if (target == null || !canPlaceDoorAt(level, target) || phaseTicks > SINK_TIMEOUT) {
            phase = null; // không làm được: CompanionBreathGoal tiếp tục bơi lên
            return;
        }
        double cx = target.getX() + 0.5;
        double cz = target.getZ() + 0.5;
        double off = Math.max(Math.abs(companion.getX() - cx), Math.abs(companion.getZ() - cz));
        if (companion.blockPosition().equals(target) && off < CENTERED) {
            if (placeDoor(level, target)) {
                companion.getNavigation().stop();
                companion.setDeltaMovement(Vec3.ZERO);
                setPhase(Phase.BREATHE);
            } else {
                phase = null;
            }
            return;
        }
        companion.getMoveControl().setWantedPosition(cx, target.getY(), cz, 1.0);
        companion.getLookControl().setLookAt(cx, target.getY(), cz);
    }

    private void tickBreathe(ServerLevel level) {
        if (t().pocket == null || !isOurDoor(level, t().pocket)) {
            t().pocket = null;
            phase = null; // ai đó đã phá cửa
            return;
        }
        if (companion.getAirSupply() >= companion.getMaxAirSupply() || !companion.blockPosition().equals(t().pocket)) {
            setPhase(Phase.BREAK);
        }
    }

    private void tickBreak(ServerLevel level) {
        if (t().pocket == null || !isOurDoor(level, t().pocket)) {
            t().pocket = null;
            cancelBreaking();
            restoreHand();
            phase = null;
            return;
        }
        if (!breaking) {
            if (companion.distanceToSqr(Vec3.atCenterOf(t().pocket)) > REACH * REACH) {
                if (companion.getNavigation().isDone()) {
                    companion.getNavigation().moveTo(t().pocket.getX() + 0.5, t().pocket.getY(), t().pocket.getZ() + 0.5, 1.0);
                }
                return;
            }
            companion.getNavigation().stop();
            startBreaking(level);
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(t().pocket.above()));
        breakProgress++;
        if (breakProgress % 4 == 1) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            SoundType sound = level.getBlockState(t().pocket).getSoundType();
            level.playSound(null, t().pocket, sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 8.0F, sound.getPitch() * 0.5F);
        }
        level.destroyBlockProgress(companion.getId(), t().pocket, Math.min(9, (int) (breakProgress * 10.0F / breakNeeded)));
        if (breakProgress >= breakNeeded) {
            finishBreaking(level);
        }
    }

    // ---------- Đặt cửa ----------

    // Đáy ngay dưới chân (tối đa MAX_SINK khối): ô chân và ô đầu đều là nước thay được, dưới là nền chắc.
    private BlockPos findFloorSpot(Level level) {
        BlockPos.MutableBlockPos pos = companion.blockPosition().mutable();
        for (int i = 0; i <= MAX_SINK; i++) {
            if (canPlaceDoorAt(level, pos)) {
                return pos.immutable();
            }
            if (!isWater(level, pos)) {
                return null;
            }
            pos.move(Direction.DOWN);
        }
        return null;
    }

    private static boolean isWater(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        return state.canBeReplaced() && level.getFluidState(pos).is(FluidTags.WATER);
    }

    private boolean canPlaceDoorAt(Level level, BlockPos feet) {
        BlockPos below = feet.below();
        return isWater(level, feet) && isWater(level, feet.above())
                && level.getBlockState(below).isFaceSturdy(level, below, Direction.UP);
    }

    // Đặt hai nửa cửa (đóng) như người chơi; trừ 1 cửa trong túi.
    private boolean placeDoor(ServerLevel level, BlockPos feet) {
        int slot = findDoor();
        if (slot < 0) {
            return false;
        }
        ItemStack stack = companion.getBag().getItem(slot);
        if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof DoorBlock)) {
            return false;
        }
        BlockState lower = blockItem.getBlock().defaultBlockState()
                .setValue(DoorBlock.FACING, companion.getDirection())
                .setValue(DoorBlock.HINGE, DoorHingeSide.LEFT)
                .setValue(DoorBlock.OPEN, false)
                .setValue(DoorBlock.HALF, DoubleBlockHalf.LOWER);
        if (!level.setBlock(feet, lower, Block.UPDATE_ALL)) {
            return false;
        }
        level.setBlock(feet.above(), lower.setValue(DoorBlock.HALF, DoubleBlockHalf.UPPER), Block.UPDATE_ALL);
        stack.shrink(1);
        t().pocket = feet.immutable();
        SoundType sound = lower.getSoundType();
        level.playSound(null, feet, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        level.gameEvent(companion, GameEvent.BLOCK_PLACE, feet);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        return true;
    }

    private static boolean isOurDoor(Level level, BlockPos lower) {
        BlockState state = level.getBlockState(lower);
        return state.getBlock() instanceof DoorBlock && state.getValue(DoorBlock.HALF) == DoubleBlockHalf.LOWER;
    }

    // Ô túi có cửa; ưu tiên cửa gỗ (rẻ, phá nhanh) trước cửa sắt / đồng.
    private int findDoor() {
        SimpleContainer bag = companion.getBag();
        int other = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!(stack.getItem() instanceof BlockItem blockItem) || !(blockItem.getBlock() instanceof DoorBlock)) {
                continue;
            }
            if (stack.is(ItemTags.WOODEN_DOORS)) {
                return i;
            }
            if (other < 0) {
                other = i;
            }
        }
        return other;
    }

    // ---------- Phá cửa như người chơi ----------

    private void startBreaking(ServerLevel level) {
        BlockState state = level.getBlockState(t().pocket);
        holdBestTool(state);
        ItemStack tool = companion.getMainHandItem();
        float hardness = state.getDestroySpeed(level, t().pocket);
        if (hardness < 0.0F) {
            t().pocket = null;
            phase = null;
            return;
        }
        // Như Player.getDestroySpeed: đầu trong nước chậm 5 lần, không đứng trên nền chậm 5 lần.
        float speed = Math.max(1.0F, tool.getDestroySpeed(state));
        if (companion.isEyeInFluid(FluidTags.WATER)) {
            speed /= 5.0F;
        }
        if (!companion.onGround()) {
            speed /= 5.0F;
        }
        boolean harvest = !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
        float perTick = hardness == 0.0F ? 1.0F : speed / hardness / (harvest ? 30.0F : 100.0F);
        breakNeeded = Math.max(1, (int) Math.ceil(1.0F / perTick));
        breakProgress = 0;
        breaking = true;
    }

    private void finishBreaking(ServerLevel level) {
        level.destroyBlockProgress(companion.getId(), t().pocket, -1);
        BlockState state = level.getBlockState(t().pocket);
        ItemStack tool = companion.getMainHandItem();
        ItemStack door = new ItemStack(state.getBlock().asItem());
        // Phá nửa dưới; nửa trên tự mất theo (như game). Nước xung quanh tự chảy lại.
        if (level.destroyBlock(t().pocket, false, companion)) {
            if (!tool.isEmpty()) {
                tool.getItem().mineBlock(tool, level, state, t().pocket, companion);
            }
            ItemStack left = companion.getBag().addItem(door);
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
        breaking = false;
        t().pocket = null;
        restoreHand();
        phase = null;
    }

    private void cancelBreaking() {
        if (breaking && t().pocket != null && companion.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(companion.getId(), t().pocket, -1);
        }
        breaking = false;
    }

    // Như CompanionRecoverGoal: lấy món phá nhanh nhất trong túi lên tay, món đang cầm cất vào ô đó.
    private void holdBestTool(BlockState state) {
        SimpleContainer bag = companion.getBag();
        float best = companion.getMainHandItem().getDestroySpeed(state);
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && stack.getDestroySpeed(state) > best) {
                best = stack.getDestroySpeed(state);
                bestSlot = i;
            }
        }
        if (bestSlot < 0) {
            return;
        }
        restoreHand();
        ItemStack tool = bag.getItem(bestSlot);
        storedMainHand = companion.getMainHandItem();
        bag.setItem(bestSlot, storedMainHand);
        companion.setItemSlot(EquipmentSlot.MAINHAND, tool);
        toolSlot = bestSlot;
    }

    private void restoreHand() {
        if (toolSlot < 0) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        ItemStack tool = companion.getMainHandItem();
        if (bag.getItem(toolSlot) == storedMainHand) {
            bag.setItem(toolSlot, tool);
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        } else if (!tool.isEmpty()) {
            companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ItemStack left = bag.addItem(tool);
            if (!left.isEmpty() && companion.level() instanceof ServerLevel level) {
                companion.spawnAtLocation(level, left);
            }
        }
        toolSlot = -1;
        storedMainHand = ItemStack.EMPTY;
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
    }
}
