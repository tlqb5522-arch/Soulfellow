package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Beta 1: bóc vỏ gỗ như người chơi (chỉ khi cần, vd. làm Biển treo):
// đặt Khúc gỗ xuống cạnh mình → cầm Rìu bấm vào (tiếng bóc vỏ, Rìu mòn 1) → đập lấy lại Gỗ đã bóc vỏ (com tự nhặt).
// Gỗ đã bóc vỏ lấy theo tên khối của game: "stripped_" + tên Khúc gỗ (oak_log → stripped_oak_log, crimson_stem...).
public class LogStripper {
    public enum Result { RUNNING, DONE, FAILED }

    private enum Phase { PLACE, STRIP, BREAK }

    private Phase phase = Phase.PLACE;
    private @Nullable BlockPos pos;
    private int wait;
    private float progress;

    public void reset() {
        phase = Phase.PLACE;
        pos = null;
        wait = 0;
        progress = 0.0F;
    }

    // Bóc tới khi trong túi có `wanted` Gỗ đã bóc vỏ cùng loại.
    public Result step(SoulfellowEntity companion, ServerLevel level, int wanted) {
        SimpleContainer bag = companion.getBag();
        if (maxStripped(bag) >= wanted) {
            return Result.DONE;
        }
        if (wait > 0) {
            wait--;
            return Result.RUNNING;
        }
        switch (phase) {
            case PLACE -> {
                ItemStack log = pickLog(bag, wanted);
                BlockPos spot = log == null ? null : spot(companion, level);
                if (log == null || spot == null || (CompanionCrafting.count(bag, s -> s.is(ItemTags.AXES)) == 0 && !companion.getMainHandItem().is(ItemTags.AXES))) {
                    return Result.FAILED;
                }
                BlockState state = Block.byItem(log.getItem()).defaultBlockState();
                if (!BlockBreaking.mayPlace(companion, level, spot, state)) {
                    return Result.FAILED;
                }
                log.shrink(1);
                BlockBreaking.place(companion, level, spot, state);
                pos = spot;
                phase = Phase.STRIP;
                wait = 5;
            }
            case STRIP -> {
                BlockState state = level.getBlockState(pos);
                Block stripped = strippedOf(state.getBlock());
                if (stripped == null) {
                    phase = Phase.BREAK; // không bóc được: đập lấy lại
                    return Result.RUNNING;
                }
                BlockBreaking.equipFor(companion, state);
                ItemStack axe = companion.getMainHandItem();
                if (!axe.is(ItemTags.AXES)) {
                    phase = Phase.BREAK;
                    return Result.RUNNING;
                }
                companion.getLookControl().setLookAt(net.minecraft.world.phys.Vec3.atCenterOf(pos));
                level.setBlock(pos, stripped.withPropertiesOf(state), 11);
                level.playSound(null, pos, SoundEvents.AXE_STRIP.value(), SoundSource.BLOCKS, 1.0F, 1.0F);
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                axe.hurtAndBreak(1, companion, InteractionHand.MAIN_HAND);
                phase = Phase.BREAK;
                progress = 0.0F;
                wait = 5;
            }
            case BREAK -> {
                BlockState state = level.getBlockState(pos);
                if (state.isAir()) {
                    reset();
                    return Result.RUNNING;
                }
                BlockBreaking.equipFor(companion, state);
                progress += BlockBreaking.destroyDelta(level, pos, state, companion.getMainHandItem(), companion.onGround());
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                if (progress >= 1.0F) {
                    BlockBreaking.breakBlock(companion, level, pos, state);
                    reset();
                    wait = 10; // chờ nhặt khúc gỗ vừa rơi
                }
            }
        }
        return Result.RUNNING;
    }

    private static int maxStripped(SimpleContainer bag) {
        int best = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.is(ItemTags.LOGS) && isStripped(stack.getItem())) {
                best = Math.max(best, CompanionCrafting.count(bag, s -> ItemStack.isSameItem(s, stack)));
            }
        }
        return best;
    }

    // Khúc gỗ chưa bóc mà đủ (cùng số đã bóc cùng loại) để ra `wanted` khúc.
    private static @Nullable ItemStack pickLog(SimpleContainer bag, int wanted) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.is(ItemTags.LOGS) || isStripped(stack.getItem())) {
                continue;
            }
            Block stripped = strippedOf(Block.byItem(stack.getItem()));
            if (stripped == null) {
                continue;
            }
            Item strippedItem = stripped.asItem();
            int have = CompanionCrafting.count(bag, s -> ItemStack.isSameItem(s, stack))
                    + CompanionCrafting.count(bag, s -> s.is(strippedItem));
            if (have >= wanted) {
                return stack;
            }
        }
        return null;
    }

    private static boolean isStripped(Item item) {
        return BuiltInRegistries.ITEM.getKey(item).getPath().startsWith("stripped_");
    }

    public static @Nullable Block strippedOf(Block block) {
        Identifier id = BuiltInRegistries.BLOCK.getKey(block);
        if (id.getPath().startsWith("stripped_")) {
            return null;
        }
        Identifier strippedId = Identifier.fromNamespaceAndPath(id.getNamespace(), "stripped_" + id.getPath());
        Block stripped = BuiltInRegistries.BLOCK.getValue(strippedId);
        return stripped == Blocks.AIR ? null : stripped;
    }

    private static @Nullable BlockPos spot(SoulfellowEntity companion, ServerLevel level) {
        BlockPos base = companion.blockPosition();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos p = base.relative(dir);
            if (BlockBreaking.freeToPlace(level, p) && level.getBlockState(p.below()).isSolid()
                    && level.getFluidState(p).isEmpty() && BlockBreaking.canReachToPlace(companion, p)) {
                return p;
            }
        }
        return null;
    }
}
