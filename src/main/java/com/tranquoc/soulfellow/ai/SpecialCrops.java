package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.api.SoulfellowAddons;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BlockStateProperties;
import net.minecraft.world.phys.Vec3;

// Cây có cách mọc riêng (Garden Delight, không cần mod đó lúc build: nhận theo id khối):
// - Cây ưa râm (Lá lốt): Đất canh tác không thấy trời. Trồng ngoài nắng không bao giờ lớn, nên không gieo như rau thường.
// - Cây nhân giống: Hồ tiêu (bám thân gỗ), Linh chi, Nấm tuyết (bám mặt bên khối), Hoa tiêu, Hoa quỳnh (đất riêng).
//   Chủ trồng gốc đầu tiên trong vùng ruộng, Nông dân trồng thêm sát quanh đó cho tới PATCH_MAX gốc. Không tự trồng gốc
//   đầu để khỏi bám dây lên nhà gỗ hay trồng giữa sân của chủ.
public final class SpecialCrops {
    private static final List<String> SHADE = List.of("gardendelight:lolot_crop");
    private static final List<String> SPREAD = List.of("gardendelight:pepper_vine", "gardendelight:lingzhi", "gardendelight:tremella",
            "gardendelight:sichuan_pepper_bush", "gardendelight:epiphyllum");
    // Số gốc tối đa mỗi loại trong vùng ruộng (dây Hồ tiêu leo mấy tầng vẫn tính một gốc).
    public static final int PATCH_MAX = 8;
    private static final int SPREAD_RADIUS = 2;

    // Một chỗ trồng: vị trí và trạng thái khối đặt xuống.
    public record Spot(BlockPos pos, BlockState state) {
    }

    private SpecialCrops() {
    }

    public static boolean needsShade(Block block) {
        return SHADE.contains(id(block));
    }

    public static boolean spreads(Block block) {
        return SPREAD.contains(id(block));
    }

    public static boolean isSpecial(Block block) {
        return needsShade(block) || spreads(block);
    }

    private static String id(Block block) {
        return BuiltInRegistries.BLOCK.getKey(block).toString();
    }

    // Chỗ trồng gần nhất, null nếu không có (hoặc không có giống trong túi lẫn rương nhà).
    public static Spot findSpot(SoulfellowEntity companion, ServerLevel level, List<BlockPos> area, Predicate<BlockPos> skipped) {
        Map<Block, List<BlockPos>> planted = new HashMap<>();
        List<BlockPos> shaded = new ArrayList<>();
        for (BlockPos pos : area) {
            BlockState state = level.getBlockState(pos);
            if (state.isAir()) {
                if (shadedFarmland(level, pos)) {
                    shaded.add(pos);
                }
            } else if (spreads(state.getBlock()) && !level.getBlockState(pos.below()).is(state.getBlock())) {
                planted.computeIfAbsent(state.getBlock(), b -> new ArrayList<>()).add(pos);
            }
        }
        Spot best = null;
        double bestDist = Double.MAX_VALUE;
        if (!shaded.isEmpty()) {
            for (String shade : SHADE) {
                Block crop = byId(shade);
                if (crop == null || !hasSeed(companion, level, crop)) {
                    continue;
                }
                for (BlockPos pos : shaded) {
                    BlockState state = placement(level, crop, pos);
                    double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
                    if (state != null && d < bestDist && !skipped.test(pos)) {
                        best = new Spot(pos.immutable(), state);
                        bestDist = d;
                    }
                }
            }
        }
        for (Map.Entry<Block, List<BlockPos>> entry : planted.entrySet()) {
            Block crop = entry.getKey();
            if (entry.getValue().size() >= PATCH_MAX || !hasSeed(companion, level, crop)) {
                continue;
            }
            for (BlockPos mother : entry.getValue()) {
                for (BlockPos pos : BlockPos.betweenClosed(mother.offset(-SPREAD_RADIUS, -1, -SPREAD_RADIUS), mother.offset(SPREAD_RADIUS, 1, SPREAD_RADIUS))) {
                    double d = companion.distanceToSqr(Vec3.atCenterOf(pos));
                    if (d >= bestDist || !level.getBlockState(pos).isAir() || skipped.test(pos)
                            || level.getBlockState(pos.below()).getBlock() instanceof FarmlandBlock
                            || level.getBlockState(pos.below()).is(crop) || level.getBlockState(pos.above()).is(crop)) {
                        continue; // Đất canh tác để dành cho rau; ô ngay trên / dưới dây thì dây tự leo
                    }
                    BlockState state = placement(level, crop, pos);
                    if (state != null && FruitPicking.reachable(level, pos)) {
                        best = new Spot(pos.immutable(), state);
                        bestDist = d;
                    }
                }
            }
        }
        return best;
    }

    // Đất canh tác trống có mái che, đủ chỗ cho cây ưa râm.
    public static boolean shadedFarmland(ServerLevel level, BlockPos pos) {
        return level.getBlockState(pos).isAir() && level.getBlockState(pos.below()).getBlock() instanceof FarmlandBlock
                && !level.canSeeSky(pos);
    }

    // Ruộng trong nhà trồng xen: hàng chẵn (theo Z) ưu tiên cây ưa râm, hàng lẻ để rau khác.
    public static Spot shadeRow(SoulfellowEntity companion, ServerLevel level, BlockPos pos) {
        if ((pos.getZ() & 1) != 0 || !shadedFarmland(level, pos)) {
            return null;
        }
        for (String shade : SHADE) {
            Block crop = byId(shade);
            if (crop != null && hasSeed(companion, level, crop)) {
                BlockState state = placement(level, crop, pos);
                if (state != null) {
                    return new Spot(pos.immutable(), state);
                }
            }
        }
        return null;
    }

    // Trạng thái đặt được ở đây (cây bám thì thử bốn hướng), null nếu không sống được hoặc trái mùa.
    public static BlockState placement(ServerLevel level, Block crop, BlockPos pos) {
        if (!SoulfellowAddons.cropSeasons().canPlant(level, crop, pos)) {
            return null;
        }
        BlockState state = crop.defaultBlockState();
        if (!state.hasProperty(BlockStateProperties.HORIZONTAL_FACING)) {
            return state.canSurvive(level, pos) ? state : null;
        }
        for (Direction direction : Direction.Plane.HORIZONTAL) {
            BlockState facing = state.setValue(BlockStateProperties.HORIZONTAL_FACING, direction);
            if (facing.canSurvive(level, pos)) {
                return facing;
            }
        }
        return null;
    }

    private static Block byId(String id) {
        return BuiltInRegistries.BLOCK.getOptional(net.minecraft.resources.Identifier.parse(id)).orElse(null);
    }

    private static boolean hasSeed(SoulfellowEntity companion, ServerLevel level, Block crop) {
        Item seed = crop.asItem();
        if (seed == Items.AIR) {
            return false;
        }
        if (CompanionCrafting.count(companion.getBag(), s -> s.is(seed)) > 0) {
            return true;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container container && container.hasAnyMatching(s -> s.is(seed))) {
                return true;
            }
        }
        return false;
    }

    // Trồng một gốc: lấy giống trong túi, thiếu thì lấy đúng một phần trong rương nhà. false = không trồng được.
    public static boolean plant(SoulfellowEntity companion, ServerLevel level, Spot spot) {
        if (!level.getBlockState(spot.pos()).isAir() || !spot.state().canSurvive(level, spot.pos())
                || !takeSeed(companion, level, spot.state().getBlock().asItem())) {
            return false;
        }
        level.setBlockAndUpdate(spot.pos(), spot.state());
        level.playSound(null, spot.pos(), net.minecraft.sounds.SoundEvents.CROP_PLANTED, net.minecraft.sounds.SoundSource.BLOCKS, 1.0F, 1.0F);
        return true;
    }

    private static boolean takeSeed(SoulfellowEntity companion, ServerLevel level, Item seed) {
        if (CompanionCrafting.take(companion.getBag(), s -> s.is(seed), 1)) {
            return true;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    ItemStack stack = container.getItem(i);
                    if (stack.is(seed)) {
                        stack.shrink(1);
                        container.setItem(i, stack);
                        container.setChanged();
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
