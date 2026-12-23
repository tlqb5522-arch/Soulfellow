package com.tranquoc.soulfellow.ai;

import com.mojang.serialization.Codec;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

/**
 * Vết chân của bạn đồng hành từ lúc rời nhà: cứ đi được 4 khối thì ghi một điểm (chỗ đứng chắc chân).
 * Đi vòng quay lại gần một điểm cũ thì cắt bỏ cả vòng, nên vết chân luôn là đường ngắn nhất từng đi.
 * "về nhà nào" mà đường thẳng không đi được (trong hang, núi): lần ngược vết chân về.
 * Về tới nhà thì xóa vết chân. Lưu cùng con com (thoát game vào lại vẫn còn).
 */
public final class CompanionTrail {
    private static final int SPACING = 4;
    private static final int LOOP = 3;          // gần điểm cũ chừng này khối là cắt vòng
    private static final int MAX_POINTS = 2000; // ~8000 khối đường đi
    private static final Codec<List<Long>> CODEC = Codec.LONG.listOf();

    private final List<BlockPos> points = new ArrayList<>();

    public int size() {
        return points.size();
    }

    public boolean isEmpty() {
        return points.isEmpty();
    }

    public void clear() {
        points.clear();
    }

    /** Gọi mỗi nửa giây khi com tự đi (không phải lúc đang lần đường về). */
    public void record(SoulfellowEntity companion) {
        if (companion.isAtHome()) {
            points.clear();
            return;
        }
        if (!companion.onGround() || companion.isPassenger() || companion.isInWater()) {
            return;
        }
        BlockPos here = companion.blockPosition();
        if (!points.isEmpty()) {
            BlockPos last = points.get(points.size() - 1);
            if (last.distSqr(here) < SPACING * SPACING) {
                return;
            }
            if (last.distSqr(here) > 32 * 32) {
                points.add(here); // vừa dịch chuyển tới chủ: vẫn ghi, lúc về đi bộ không nối được thì bỏ qua điểm này
                return;
            }
        }
        // Quay lại gần điểm cũ: cắt vòng.
        for (int i = 0; i < points.size() - 2; i++) {
            if (points.get(i).distSqr(here) <= LOOP * LOOP) {
                points.subList(i + 1, points.size()).clear();
                return;
            }
        }
        points.add(here);
        if (points.size() > MAX_POINTS) {
            points.remove(0);
        }
    }

    /** Điểm kế tiếp trên đường về (cuối vết chân), bỏ những điểm đã tới gần. null nếu hết. */
    public BlockPos next(SoulfellowEntity companion) {
        while (!points.isEmpty()) {
            BlockPos last = points.get(points.size() - 1);
            if (companion.blockPosition().distSqr(last) <= 2 * 2) {
                points.remove(points.size() - 1);
                continue;
            }
            return last;
        }
        return null;
    }

    /** Điểm xa nhất (về phía nhà) trong vài điểm tới mà có đường đi được: đi tắt khi được. */
    public BlockPos farthestReachable(SoulfellowEntity companion, int lookahead) {
        int from = Math.max(0, points.size() - lookahead);
        for (int i = from; i < points.size(); i++) {
            BlockPos p = points.get(i);
            var path = companion.getNavigation().createPath(p, 1);
            if (path != null && path.canReach()) {
                // Bỏ luôn các điểm sau nó (đã đi tắt qua).
                points.subList(i + 1, points.size()).clear();
                return p;
            }
        }
        return null;
    }

    /** Bỏ điểm cuối (không đi tới được). */
    public void skip() {
        if (!points.isEmpty()) {
            points.remove(points.size() - 1);
        }
    }

    public void save(ValueOutput output) {
        output.store("Trail", CODEC, points.stream().map(BlockPos::asLong).toList());
    }

    public void load(ValueInput input) {
        points.clear();
        input.read("Trail", CODEC).ifPresent(list -> list.forEach(l -> points.add(BlockPos.of(l))));
    }
}
