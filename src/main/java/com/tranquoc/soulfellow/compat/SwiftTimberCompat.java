package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.ai.BlockBreaking;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Field;
import java.lang.reflect.Method;
import java.util.ArrayList;
import java.util.Collection;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Swift Timber (mod đổ cây của cùng tác giả, không bắt buộc): có cài thì com chặt một khúc gỗ của cây tự nhiên
// bằng rìu (hoặc tay không) là cả cây đổ, lá mất cây rụng luôn, đồ dồn về chân com. Dùng luật tìm cây và config của Swift Timber
// (TreeFeller.findTree / clearLeaves / canFell, maxLogs, minLeaves, breakLeaves, fastLeafDecay, keepDurability);
// từng khúc vẫn chặt bằng cách đào của com (BlockBreaking: mòn rìu, vùng bảo vệ theo chủ).
// Gọi qua reflection nên Soulfellow build và chạy được khi không có Swift Timber.
public final class SwiftTimberCompat {
    private static boolean checked;
    private static Method isLog;
    private static Method sameTree;
    private static Method findTree;
    private static Method clearLeaves;
    private static Method gather;
    private static Method canFell;
    private static Method clearLeavesInto; // 0.1.0 có hoạt ảnh: ghi lại lá đã rụng
    private static Method animate;         // null nếu Swift Timber cũ chưa có hoạt ảnh
    private static Method getConfig;
    private static Field maxLogs;
    private static Field minLeaves;
    private static Field fastLeafDecay;
    private static Field breakLeaves;
    private static Field keepDurability;
    private static boolean busy;

    private SwiftTimberCompat() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (FabricLoader.getInstance().isModLoaded("swifttimber")) {
                try {
                    Class<?> feller = Class.forName("com.tranquoc.swifttimber.TreeFeller");
                    Class<?> config = Class.forName("com.tranquoc.swifttimber.SwiftTimberConfig");
                    isLog = feller.getMethod("isLog", BlockState.class);
                    sameTree = feller.getMethod("sameTree", BlockState.class, BlockState.class);
                    findTree = feller.getMethod("findTree", ServerLevel.class, BlockPos.class, BlockState.class, int.class, int.class);
                    clearLeaves = feller.getMethod("clearLeaves", ServerLevel.class, Collection.class, Entity.class);
                    gather = feller.getMethod("gather", ServerLevel.class, Vec3.class, AABB.class);
                    canFell = feller.getMethod("canFell", ItemStack.class);
                    try {
                        clearLeavesInto = feller.getMethod("clearLeaves", ServerLevel.class, Collection.class, Entity.class, Map.class);
                        animate = Class.forName("com.tranquoc.swifttimber.TreeFall").getMethod("animate", ServerLevel.class,
                                BlockPos.class, Map.class, Vec3.class, Entity.class, AABB.class);
                    } catch (ReflectiveOperationException e) {
                        animate = null; // bản chưa có hoạt ảnh: cây đổ tức thì
                    }
                    getConfig = config.getMethod("get");
                    maxLogs = config.getField("maxLogs");
                    minLeaves = config.getField("minLeaves");
                    fastLeafDecay = config.getField("fastLeafDecay");
                    breakLeaves = config.getField("breakLeaves");
                    keepDurability = config.getField("keepDurability");
                    Soulfellow.LOGGER.info("Swift Timber found: companions fell whole trees");
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Soulfellow.LOGGER.warn("Swift Timber found but its API changed; companions chop one log at a time", e);
                    isLog = null;
                }
            }
        }
        return isLog != null;
    }

    // Gọi sau khi com vừa chặt xong khúc gỗ gốc ở `origin` (state là khối trước khi vỡ).
    @SuppressWarnings("unchecked")
    public static void afterBreak(SoulfellowEntity companion, ServerLevel level, BlockPos origin, BlockState state) {
        if (busy || !available()) {
            return;
        }
        try {
            Object config = getConfig.invoke(null);
            if (!(boolean) isLog.invoke(null, state)) {
                return;
            }
            int keep = keepDurability.getInt(config);
            List<BlockPos> tree = (boolean) canFell.invoke(null, companion.getMainHandItem())
                    ? (List<BlockPos>) findTree.invoke(null, level, origin, state, maxLogs.getInt(config) - 1, minLeaves.getInt(config))
                    : List.of();
            if (tree.isEmpty()) {
                // Chỉ chặt một khúc: khúc cuối giữ lá thì lá rụng ngay.
                if (fastLeafDecay.getBoolean(config)) {
                    busy = true;
                    try {
                        AABB leaves = (AABB) clearLeaves.invoke(null, level, List.of(origin), companion);
                        gather.invoke(null, level, companion.position(), leaves.inflate(1.0));
                    } finally {
                        busy = false;
                    }
                }
                return;
            }
            List<BlockPos> felled = new ArrayList<>();
            felled.add(origin);
            Map<BlockPos, BlockState> removed = new LinkedHashMap<>(); // cho hoạt ảnh: khối trước khi vỡ
            busy = true;
            AABB area = new AABB(origin);
            try {
                for (BlockPos pos : tree) {
                    ItemStack held = companion.getMainHandItem();
                    if (held.isDamageableItem() && held.getMaxDamage() - held.getDamageValue() <= keep) {
                        break; // không làm gãy rìu
                    }
                    if (!(boolean) canFell.invoke(null, held)) {
                        break; // rìu vừa gãy / đổi tay
                    }
                    BlockState current = level.getBlockState(pos);
                    if (!(boolean) sameTree.invoke(null, state, current) || !BlockBreaking.mayBreak(companion, level, pos, current)) {
                        continue;
                    }
                    BlockBreaking.breakBlock(companion, level, pos, current);
                    if (level.getBlockState(pos).isAir()) {
                        felled.add(pos);
                        removed.put(pos, current);
                        area = area.minmax(new AABB(pos));
                    }
                }
                if (breakLeaves.getBoolean(config)) {
                    area = area.minmax(clearLeavesInto != null
                            ? (AABB) clearLeavesInto.invoke(null, level, felled, companion, removed)
                            : (AABB) clearLeaves.invoke(null, level, felled, companion));
                }
            } finally {
                busy = false;
            }
            // Có hoạt ảnh: cây ngã ra xa bạn đồng hành, chạm đất thì đồ hiện ra ở chân bạn ấy.
            if (animate != null && (boolean) animate.invoke(null, level, origin, removed, companion.position(), companion, area.inflate(1.0))) {
                return;
            }
            gather.invoke(null, level, companion.position(), area.inflate(1.0)); // com tự nhặt như thường
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Swift Timber call failed; companions chop one log at a time", e);
            isLog = null;
        }
    }
}
