package com.tranquoc.soulfellow.ai;

import java.util.HashMap;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.BooleanProperty;
import net.minecraft.world.level.block.state.properties.EnumProperty;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.phys.Vec3;

// Nông dân hái quả như người chơi bấm chuột phải: lá cây ăn quả Fruits Delight (type = fruits), quả treo của Thai's
// (xoài, sầu riêng, đu đủ, dừa) và Garden (mít, nhãn, bưởi, quýt, chuối, thanh long), bụi việt quất / nam việt quất,
// chanh ta, sen, Bụi quả mọng ngọt, Dây leo hang có quả mọng phát sáng. Cây không cần trồng lại (hái xong cây ra quả tiếp).
// Không cần mod nào lúc build: đọc trạng thái khối chung (age đã tối đa, type = fruits, coconut / berries = true);
// khối nào bấm không ra gì thì nhớ chỗ đó một lúc, không thử lại liên tục.
public final class FruitPicking {
    // Khối của game: chỉ hai loại này hái tay được (Mía, Xương rồng, Tre, Tảo bẹ có age nhưng không hái).
    private static final Identifier SWEET_BERRY = Identifier.withDefaultNamespace("sweet_berry_bush");
    // Mod có age tối đa nhưng không hái tay (Cụm nấm của Farmer's Delight cắt bằng Kéo).
    private static final String[] NOT_PICKED = {"mushroom_colony", "sapling", "stem", "_sprout", "rice"};
    private static final int SKIP_TICKS = 6000;   // bấm không ra gì: 5 phút sau mới thử lại chỗ đó

    private final Map<BlockPos, Long> skip = new HashMap<>();

    // Khối đã chín, hái bằng tay được (đoán theo trạng thái; hái thử mới biết chắc).
    public static boolean ripe(BlockState state) {
        if (state.isAir() || state.getBlock() instanceof CropBlock) {
            return false;
        }
        if (state.is(Blocks.CAVE_VINES) || state.is(Blocks.CAVE_VINES_PLANT)) {
            return flag(state, "berries");
        }
        Identifier id = BuiltInRegistries.BLOCK.getKey(state.getBlock());
        if (id.getNamespace().equals("minecraft") && !id.equals(SWEET_BERRY)) {
            return false;
        }
        for (String word : NOT_PICKED) {
            if (id.getPath().contains(word)) {
                return false;
            }
        }
        for (Property<?> property : state.getProperties()) {
            String name = property.getName();
            String value = state.getValue(property).toString();
            if (name.equals("half") && value.equals("upper")) {
                return false; // bụi cao 2 khối: hái ở nửa dưới
            }
            if (name.equals("persistent") && value.equals("true") && id.getNamespace().equals("fruitsdelight")) {
                return false; // lá Fruits Delight người chơi tự đặt: game không cho hái
            }
        }
        for (Property<?> property : state.getProperties()) {
            String name = property.getName();
            if (property instanceof EnumProperty<?> && name.equals("type")
                    && state.getValue(property).toString().equalsIgnoreCase("fruits")) {
                return true; // lá cây ăn quả Fruits Delight
            }
            if (property instanceof BooleanProperty bool && name.equals("coconut")) {
                return state.getValue(bool); // dừa của Thai's
            }
            if (property instanceof IntegerProperty ints && name.equals("age")) {
                int max = 0;
                for (Integer value : ints.getPossibleValues()) {
                    max = Math.max(max, value);
                }
                return max > 0 && state.getValue(ints) == max;
            }
        }
        return false;
    }

    private static boolean flag(BlockState state, String name) {
        for (Property<?> property : state.getProperties()) {
            if (property instanceof BooleanProperty bool && property.getName().equals(name)) {
                return state.getValue(bool);
            }
        }
        return false;
    }

    // Có chỗ đứng (dưới chân có nền, hai ô thân trống) trong tầm với của quả: quả trên ngọn cây cao thì bỏ qua.
    public static boolean reachable(ServerLevel level, BlockPos fruit) {
        Vec3 center = Vec3.atCenterOf(fruit);
        double reach = BlockBreaking.REACH - 0.3;
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                for (int dy = 1; dy >= -5; dy--) {
                    BlockPos feet = fruit.offset(dx, dy, dz);
                    if (!standable(level, feet)) {
                        continue;
                    }
                    Vec3 eye = new Vec3(feet.getX() + 0.5, feet.getY() + 1.62, feet.getZ() + 0.5);
                    if (eye.distanceToSqr(center) <= reach * reach) {
                        return true;
                    }
                    break; // chỗ đứng thấp hơn trong cột này còn xa hơn
                }
            }
        }
        return false;
    }

    private static boolean standable(ServerLevel level, BlockPos feet) {
        BlockState below = level.getBlockState(feet.below());
        return below.isFaceSturdy(level, feet.below(), Direction.UP)
                && level.getBlockState(feet).getCollisionShape(level, feet).isEmpty()
                && level.getBlockState(feet.above()).getCollisionShape(level, feet.above()).isEmpty();
    }

    public boolean skipped(ServerLevel level, BlockPos pos) {
        Long until = skip.get(pos);
        if (until == null) {
            return false;
        }
        if (level.getGameTime() >= until) {
            skip.remove(pos);
            return false;
        }
        return true;
    }

    public void skip(ServerLevel level, BlockPos pos) {
        if (skip.size() > 512) {
            long now = level.getGameTime();
            skip.values().removeIf(until -> until <= now);
        }
        skip.put(pos.immutable(), level.getGameTime() + SKIP_TICKS);
    }
}
