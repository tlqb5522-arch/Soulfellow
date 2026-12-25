package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.ai.BlockBreaking;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.List;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Swift Vein (mod đào cả mạch của cùng tác giả, không bắt buộc): có cài thì com đào quặng cũng phá cả mạch
// như người chơi ngồi xổm đào. Dùng luật tìm mạch và config của Swift Vein (VeinMiner.findVein, maxBlocks,
// keepDurability); từng khối vẫn phá bằng cách đào của com (BlockBreaking: mòn công cụ, vùng bảo vệ theo chủ).
// Gọi qua reflection nên Soulfellow build và chạy được khi không có Swift Vein.
public final class SwiftVeinCompat {
    private static boolean checked;
    private static Method isOre;
    private static Method findVein;
    private static Method getConfig;
    private static Field maxBlocks;
    private static Field keepDurability;
    private static Method batch;   // Swift Vein 0.2+: gộp đồ rơi, bớt hiệu ứng vỡ khối
    private static boolean busy;

    private SwiftVeinCompat() {}

    private static boolean available() {
        if (!checked) {
            checked = true;
            if (FabricLoader.getInstance().isModLoaded("swiftvein")) {
                try {
                    Class<?> miner = Class.forName("com.tranquoc.swiftvein.VeinMiner");
                    Class<?> config = Class.forName("com.tranquoc.swiftvein.SwiftVeinConfig");
                    isOre = miner.getMethod("isOre", BlockState.class);
                    findVein = miner.getMethod("findVein", ServerLevel.class, BlockPos.class, BlockState.class, int.class);
                    getConfig = config.getMethod("get");
                    maxBlocks = config.getField("maxBlocks");
                    keepDurability = config.getField("keepDurability");
                    try {
                        batch = Class.forName("com.tranquoc.swiftvein.VeinBatch").getMethod("run", ServerLevel.class, Vec3.class, Runnable.class);
                    } catch (ReflectiveOperationException e) {
                        batch = null; // bản cũ: phá từng khối như trước
                    }
                    Soulfellow.LOGGER.info("Swift Vein found: companions mine whole ore veins");
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Soulfellow.LOGGER.warn("Swift Vein found but its API changed; companions mine one block at a time", e);
                    isOre = null;
                }
            }
        }
        return isOre != null;
    }

    // Gọi sau khi com vừa phá xong khối quặng gốc ở `origin` (state là khối trước khi vỡ).
    @SuppressWarnings("unchecked")
    public static void afterBreak(SoulfellowEntity companion, ServerLevel level, BlockPos origin, BlockState state) {
        if (busy || !available()) {
            return;
        }
        try {
            ItemStack tool = companion.getMainHandItem();
            if (!(boolean) isOre.invoke(null, state) || (state.requiresCorrectToolForDrops() && !tool.isCorrectToolForDrops(state))) {
                return;
            }
            Object config = getConfig.invoke(null);
            int limit = maxBlocks.getInt(config) - 1;
            int keep = keepDurability.getInt(config);
            List<BlockPos> vein = (List<BlockPos>) findVein.invoke(null, level, origin, state, limit);
            if (vein.isEmpty()) {
                return;
            }
            busy = true;
            AABB[] area = {new AABB(origin)};
            Runnable work = () -> breakVein(companion, level, vein, keep, area);
            try {
                if (batch != null) {
                    batch.invoke(null, level, companion.position(), work);
                } else {
                    work.run();
                }
            } finally {
                busy = false;
            }
            gather(level, companion, area[0].inflate(1.0));
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Swift Vein call failed; companions mine one block at a time", e);
            isOre = null;
        }
    }

    private static void breakVein(SoulfellowEntity companion, ServerLevel level, List<BlockPos> vein, int keep, AABB[] area) {
        for (BlockPos pos : vein) {
            ItemStack held = companion.getMainHandItem();
            if (held.isDamageableItem() && held.getMaxDamage() - held.getDamageValue() <= keep) {
                break; // không làm gãy công cụ
            }
            BlockState current = level.getBlockState(pos);
            if (current.isAir() || (current.requiresCorrectToolForDrops() && !held.isCorrectToolForDrops(current))
                    || !BlockBreaking.mayBreak(companion, level, pos, current)) {
                continue;
            }
            BlockBreaking.breakBlock(companion, level, pos, current);
            area[0] = area[0].minmax(new AABB(pos));
        }
    }

    // Đồ và kinh nghiệm vừa rơi trong tick này quanh mạch: dồn về chân com (com tự nhặt như thường).
    private static void gather(ServerLevel level, SoulfellowEntity companion, AABB area) {
        Vec3 feet = companion.position();
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, area, e -> e.tickCount == 0)) {
            item.setPos(feet.x, feet.y, feet.z);
            item.setDeltaMovement(Vec3.ZERO);
            item.setNoPickUpDelay();
        }
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, area, e -> e.tickCount == 0)) {
            orb.setPos(feet.x, feet.y, feet.z);
            orb.setDeltaMovement(Vec3.ZERO);
        }
    }
}
