package com.tranquoc.soulfellow.season;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.FarmlandBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.material.Fluids;

// Beta 2: mái kính che ruộng mùa Đông.
// Cuối Thu (5 ngày cuối) và cả mùa Đông, mọi bạn đồng hành có nhà cùng lợp mái Kính phẳng trên mọi ruộng trong vùng nhà:
// mỗi ô Đất canh tác (và ô nước tưới giữa ruộng) chưa có gì che thì đặt một khối Kính cao hơn mặt ruộng 3 khối
// (cây cao 2 khối vẫn vừa, người vẫn đi lại dưới mái được). Có mái thì cây trái mùa vẫn lớn chậm qua Đông
// (CropSeasonRegistry.roofed). Mái để luôn sang năm (Kính phải có phù phép Mềm mại mới đập lấy lại được).
// Dùng chung việc xây theo Bản vẽ (CompanionBuildGoal): tự đào Cát, nung Kính, lấy từ rương, xin chủ.
// Chủ bảo "thôi xây" thì 12 ngày không tự nhận lại.
public final class WinterRoof {
    private static final int START_DAYS_BEFORE = 5;
    private static final int ROOF_HEIGHT = 3;
    private static final int PLAN_TTL = 1200;
    private static final long DECLINE_TICKS = SeasonManager.TICKS_PER_DAY * 12;

    private record Plan(String id, BlockPos anchor, int count, long madeAt) {}

    private static final Map<GlobalPos, Plan> PLANS = new HashMap<>();
    private static final Map<GlobalPos, Long> ANNOUNCED = new HashMap<>();

    private WinterRoof() {}

    private static boolean roofSeason(ServerLevel level) {
        Season season = SeasonManager.currentSeason(level);
        return season == Season.WINTER || (season == Season.AUTUMN
                && SeasonManager.dayOfSeason(level) > SeasonManager.DAYS_PER_SEASON - START_DAYS_BEFORE);
    }

    public static void tick(SoulfellowEntity companion, ServerLevel level) {
        if (!com.tranquoc.soulfellow.extras.ExtrasRules.seasons() || !roofSeason(level)) {
            return;
        }
        GlobalPos home = companion.getHome();
        if (home == null || home.dimension() != level.dimension()) {
            return;
        }
        String current = companion.getBuildId();
        if (current != null && !current.startsWith("auto:winter_roof")) {
            return; // đang xây việc chủ giao: làm xong đã
        }
        if (level.getGameTime() - companion.getAutoBuildDeclinedAt() < DECLINE_TICKS) {
            return;
        }
        Plan plan = PLANS.get(home);
        if (plan == null || level.getGameTime() - plan.madeAt() > PLAN_TTL) {
            plan = makePlan(level, home);
            PLANS.put(home, plan);
        }
        if (plan == null || plan.count() == 0) {
            return;
        }
        if (current == null || !current.equals(plan.id())) {
            companion.assignBuild(plan.id(), plan.anchor(), 0);
            long day = SeasonManager.worldDay(level);
            if (ANNOUNCED.getOrDefault(home, -100L) < day - SeasonManager.DAYS_PER_SEASON) {
                ANNOUNCED.put(home, day); // mỗi mùa Đông báo một lần
                companion.tellOwner(Component.translatable("soulfellow.build.winter_roof", plan.count()));
            }
        }
    }

    // Các ô cần lợp: trên mỗi ô Đất canh tác / nước tưới giữa ruộng chưa có mái, cao hơn mặt ruộng 3 khối.
    private static Plan makePlan(ServerLevel level, GlobalPos home) {
        int r = com.tranquoc.soulfellow.config.SoulfellowConfig.get().base.radius;
        BlockPos c = home.pos();
        List<BlockPos> roof = new ArrayList<>();
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int x = c.getX() - r; x <= c.getX() + r; x++) {
            for (int z = c.getZ() - r; z <= c.getZ() + r; z++) {
                if ((x - c.getX()) * (x - c.getX()) + (z - c.getZ()) * (z - c.getZ()) > r * r
                        || !level.hasChunk(x >> 4, z >> 4)) {
                    continue;
                }
                for (int y = c.getY() - 8; y <= c.getY() + 8; y++) {
                    p.set(x, y, z);
                    BlockState s = level.getBlockState(p);
                    if (!(s.getBlock() instanceof FarmlandBlock) && !irrigation(level, p, s)) {
                        continue;
                    }
                    BlockPos crop = p.above();
                    if (CropSeasonRegistry.roofed(level, crop)) {
                        continue; // đã có mái
                    }
                    BlockPos cell = p.above(ROOF_HEIGHT);
                    if (level.getBlockState(cell).isAir()) {
                        roof.add(cell.immutable());
                    }
                }
            }
        }
        if (roof.isEmpty()) {
            return new Plan("auto:winter_roof:" + c.asLong(), c, 0, level.getGameTime());
        }
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        int maxX = Integer.MIN_VALUE, maxY = Integer.MIN_VALUE, maxZ = Integer.MIN_VALUE;
        for (BlockPos b : roof) {
            minX = Math.min(minX, b.getX()); minY = Math.min(minY, b.getY()); minZ = Math.min(minZ, b.getZ());
            maxX = Math.max(maxX, b.getX()); maxY = Math.max(maxY, b.getY()); maxZ = Math.max(maxZ, b.getZ());
        }
        BlockPos anchor = c; // góc cố định ở tâm nhà: lập lại kế hoạch (ruộng mới, ô đã lợp) không làm lệch ô
        List<Blueprint.Entry> entries = new ArrayList<>();
        for (BlockPos b : roof) {
            entries.add(new Blueprint.Entry(b.subtract(anchor), Blocks.GLASS.defaultBlockState()));
        }
        entries.sort(java.util.Comparator.comparingInt((Blueprint.Entry e) -> e.pos().getY())
                .thenComparingInt(e -> e.pos().getX()).thenComparingInt(e -> e.pos().getZ()));
        String id = "auto:winter_roof:" + c.asLong();
        Blueprints.putDynamic(new Blueprint(id, maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1, entries, List.of()));
        // (kích thước chỉ để hiện; vị trí tính từ tâm nhà)
        return new Plan(id, anchor, roof.size(), level.getGameTime());
    }

    // Ô nước tưới nằm giữa ruộng (có Đất canh tác ngay cạnh).
    private static boolean irrigation(ServerLevel level, BlockPos pos, BlockState s) {
        if (!s.getFluidState().is(Fluids.WATER) || !s.getFluidState().isSource()) {
            return false;
        }
        for (Direction d : Direction.Plane.HORIZONTAL) {
            if (level.getBlockState(pos.relative(d)).getBlock() instanceof FarmlandBlock) {
                return true;
            }
        }
        return false;
    }
}
