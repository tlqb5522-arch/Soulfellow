package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.level.pathfinder.WalkNodeEvaluator;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.phys.shapes.VoxelShape;
import org.jspecify.annotations.Nullable;

// Beta 1: nhảy qua hố 1–3 khối như người chơi.
// Tính trước từng tick bằng đúng vật lý di chuyển của người chơi 26.3 (LivingEntity.travel, jumpFromGround):
//   trên đất: tốc độ += tốc độ đi × 0,98 rồi × 0,546; trên không: += 0,02 (chạy nhanh 0,026) × 0,98 rồi × 0,91;
//   nhảy: vận tốc lên 0,42, chạy nhanh thì cộng 0,2 về phía trước; rơi: (vy − 0,08) × 0,98.
// Chọn cách nhẹ nhất đủ chắc: đứng mép nhảy → đi bộ lấy đà → chạy nhanh lấy đà 0–2 ô. Không vượt sức người chơi.
// Lúc nhảy thì com điều khiển như người chơi bấm phím (đi thẳng, chạy nhanh, nhảy sát mép); vật lý là của game.
public final class GapJump {
    public static final int MAX_GAP = 3;
    public static final int MAX_RUNUP = 2;
    private static final double JUMP_POWER = 0.42;
    private static final double SPRINT_JUMP_BOOST = 0.2;
    private static final double GRAVITY = 0.08;
    private static final double AIR_DRAG = 0.98;
    private static final double GROUND_FRICTION = 0.546;   // Khối thường 0,6 × 0,91
    private static final double AIR_FRICTION = 0.91;
    private static final double INPUT = 0.98;               // phím tiến của người chơi
    private static final double WALK = 0.1;                 // tốc độ đi của người chơi
    private static final double SPRINT = 0.13;
    private static final double AIR_WALK = 0.02;
    private static final double AIR_SPRINT = 0.026;
    private static final double HALF_WIDTH = 0.3;
    private static final double HEIGHT = 1.8;
    private static final double LEAVE_EDGE = 0.25;          // nhảy ngay trước khi thân rời mép
    private static final double STAND_OFFSET = 0.1;         // đứng nhảy: tâm vượt mép chừng này (thân vẫn trên khối)
    private static final double SAFE_MARGIN = 0.2;          // tâm phải vào ô đáp chừng này
    private static final double DANGER_MARGIN = 0.3;        // dưới hố nguy hiểm: chỉ nhảy cú chắc chắn
    private static final double COMPANION_SPEED_TO_PLAYER = 0.1 / 0.3; // MOVEMENT_SPEED của com 0,3, người chơi 0,1
    public static final int[] LANDING_DY = {0, -1, -2, 1};

    public record Technique(boolean stand, boolean sprint, int runup) {}

    // Hình dạng chỗ nhảy, đo trên khối thật. Trục u: ô cất cánh [0,1], hố [1, 1+gap], ô đáp bắt đầu ở 1+gap.
    public record Geometry(int runupAvail, int landLen, double ceiling) {}

    // ---------- Đo chỗ nhảy ----------

    // Ô không có chỗ đứng ở độ cao chân (hố), thân đi qua được, không có nước / dung nham ngang chân.
    public static boolean isHole(BlockGetter level, BlockPos cell, int feetY) {
        return clear(level, cell) && clear(level, cell.above()) && noFluid(level, cell) && noFluid(level, cell.above())
                && WalkNodeEvaluator.getFloorLevel(level, cell) < feetY - 0.5;
    }

    public static @Nullable Geometry measure(BlockGetter level, BlockPos from, Direction dir, int gap, int dy) {
        if (!standable(level, from)) {
            return null;
        }
        for (int i = 1; i <= gap; i++) {
            if (!isHole(level, from.relative(dir, i), from.getY())) {
                return null;
            }
        }
        BlockPos land = from.relative(dir, gap + 1).above(dy);
        if (!standable(level, land) || !noFluid(level, land)) {
            return null;
        }
        // Đường bay qua cột ô đáp phải thoáng từ chân lúc cất cánh trở lên (đáp thấp hơn).
        for (int y = land.getY() + 2; y <= from.getY() + 1; y++) {
            BlockPos p = new BlockPos(land.getX(), y, land.getZ());
            if (!clear(level, p)) {
                return null;
            }
        }
        int landLen = 1;
        for (int k = 1; k <= 2; k++) {
            if (!standable(level, land.relative(dir, k))) {
                break;
            }
            landLen++;
        }
        int runup = 0;
        for (int k = 1; k <= MAX_RUNUP; k++) {
            if (!standable(level, from.relative(dir.getOpposite(), k))) {
                break;
            }
            runup++;
        }
        double ceiling = 99.0;
        for (int i = 0; i <= gap + 1; i++) {
            BlockPos column = from.relative(dir, i);
            for (int h = 2; h <= 3; h++) {
                BlockPos p = column.above(h);
                VoxelShape shape = level.getBlockState(p).getCollisionShape(level, p);
                if (!shape.isEmpty()) {
                    ceiling = Math.min(ceiling, h + shape.min(Direction.Axis.Y));
                    break;
                }
            }
        }
        return new Geometry(runup, landLen, ceiling);
    }

    // Có cách nhảy được không (dùng khi tìm đường).
    public static @Nullable Technique planFor(SoulfellowEntity companion, BlockGetter level, BlockPos from, Direction dir, int gap, int dy) {
        Geometry geo = measure(level, from, dir, gap, dy);
        if (geo == null) {
            return null;
        }
        BlockPos first = from.relative(dir);
        FallSafety.Landing below = FallSafety.predict(companion, level, first, 0.0, 48);
        boolean safeHole = !below.stuck() && below.safeWithin(companion.fallDamageAllowance())
                && !level.getFluidState(below.feet()).is(net.minecraft.tags.FluidTags.LAVA);
        return plan(gap, dy, geo, canSprint(companion), safeHole ? SAFE_MARGIN : DANGER_MARGIN);
    }

    public static boolean canSprint(SoulfellowEntity companion) {
        return companion.getHunger().hasEnoughFood() && !companion.isUsingItem();
    }

    public static @Nullable Technique plan(int gap, int dy, Geometry geo, boolean canSprint, double margin) {
        java.util.List<Technique> options = new java.util.ArrayList<>();
        options.add(new Technique(true, false, 0));
        for (int r = 0; r <= geo.runupAvail(); r++) {
            options.add(new Technique(false, false, r));
        }
        if (canSprint) {
            for (int r = 0; r <= geo.runupAvail(); r++) {
                options.add(new Technique(false, true, r));
            }
        }
        for (Technique t : options) {
            double[] result = simulate(t, gap, dy, geo.ceiling(), startU(t), 0.0);
            if (result == null) {
                continue;
            }
            double slide = result[1] / (1.0 - GROUND_FRICTION); // đáp xong buông phím, trượt thêm chừng này
            if (result[0] >= margin && result[0] + slide <= geo.landLen() + HALF_WIDTH - 0.05) {
                return t;
            }
        }
        return null;
    }

    static double startU(Technique t) {
        return t.stand() ? 1.0 + STAND_OFFSET : 0.5 - t.runup();
    }

    // Trả về {tâm lúc đáp tính từ mép ô đáp, vận tốc ngang sau tick đáp} hoặc null nếu hụt.
    static double @Nullable [] simulate(Technique t, int gap, int dy, double ceiling, double startU, double startV) {
        if (ceiling - HEIGHT < 0.0) {
            return null;
        }
        double ag = (t.sprint() ? SPRINT : WALK) * INPUT;
        double aa = (t.sprint() ? AIR_SPRINT : AIR_WALK) * INPUT;
        double land = 1.0 + gap;
        double floor = dy;
        double u = startU;
        double v = startV;
        double y = 0.0;
        double vy = 0.0;
        boolean jumped = false;
        for (int tick = 0; tick < 80; tick++) {
            boolean groundTick = !jumped;
            if (!jumped && (t.stand() || shouldJump(u, v, t.sprint()))) {
                vy = JUMP_POWER;
                if (t.sprint()) {
                    v += SPRINT_JUMP_BOOST;
                }
                jumped = true;
            }
            v += groundTick ? ag : aa;
            double nu = u + v;
            double ny = y + vy;
            if (ny + HEIGHT > ceiling) {
                ny = ceiling - HEIGHT;
                vy = 0.0;
            }
            if (nu + HALF_WIDTH > land && u + HALF_WIDTH <= land) {
                double f = (land - (u + HALF_WIDTH)) / (nu - u);
                double yc = y + (ny - y) * f;
                if (yc < floor) {
                    if (vy > 0.0) {
                        nu = land - HALF_WIDTH - 1.0E-3; // đụng cạnh khi đang bay lên: dừng ngang, lên tiếp
                        v = 0.0;
                    } else {
                        return null;
                    }
                }
            }
            if (jumped && nu + HALF_WIDTH > land && ny <= floor && y >= floor) {
                return new double[]{nu - land, v * AIR_FRICTION};
            }
            if (!jumped && nu - HALF_WIDTH > 1.0) {
                return null; // rời mép mà chưa nhảy
            }
            v *= groundTick ? GROUND_FRICTION : AIR_FRICTION;
            vy = jumped ? (vy - GRAVITY) * AIR_DRAG : 0.0;
            if (ny < Math.min(0.0, floor) - 1.0) {
                return null;
            }
            u = nu;
            y = ny;
        }
        return null;
    }

    // Quy tắc nhảy sát mép (cả mô phỏng lẫn lúc làm thật): tick này đi tiếp thì thân sắp rời mép.
    static boolean shouldJump(double u, double v, boolean sprint) {
        return u + v + (sprint ? SPRINT : WALK) * INPUT >= 1.0 + LEAVE_EDGE;
    }

    private static boolean standable(BlockGetter level, BlockPos feet) {
        return clear(level, feet) && clear(level, feet.above())
                && Math.abs(WalkNodeEvaluator.getFloorLevel(level, feet) - feet.getY()) < 1.0E-4;
    }

    private static boolean clear(BlockGetter level, BlockPos pos) {
        return level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private static boolean noFluid(BlockGetter level, BlockPos pos) {
        return level.getFluidState(pos).isEmpty();
    }

    // ---------- Làm thật ----------

    private enum Phase { NONE, POSITION, GO, AIR }

    private Phase phase = Phase.NONE;
    private BlockPos from = BlockPos.ZERO;
    private BlockPos to = BlockPos.ZERO;
    private Direction dir = Direction.NORTH;
    private Technique technique;
    private int ticks;
    private int airTicks;

    public boolean isActive() {
        return phase != Phase.NONE;
    }

    public boolean isAirborne() {
        return phase == Phase.AIR;
    }

    public double landingFloor() {
        return to.getY();
    }

    // Đường đi mới vẫn có đúng cú nhảy này thì giữ nguyên (các goal tính lại đường liên tục).
    public boolean follows(Path path) {
        int i = path.getNextNodeIndex();
        for (int k = Math.max(1, i); k <= Math.min(i + 1, path.getNodeCount() - 1); k++) {
            Node a = path.getNode(k - 1);
            Node b = path.getNode(k);
            if (a.asBlockPos().equals(from) && b.asBlockPos().equals(to)) {
                path.setNextNodeIndex(k);
                return true;
            }
        }
        return false;
    }

    public boolean begin(SoulfellowEntity companion, Node prev, Node next) {
        BlockPos a = prev.asBlockPos();
        BlockPos b = next.asBlockPos();
        int dx = b.getX() - a.getX();
        int dz = b.getZ() - a.getZ();
        Direction d = dx > 0 ? Direction.EAST : dx < 0 ? Direction.WEST : dz > 0 ? Direction.SOUTH : Direction.NORTH;
        int gap = Math.abs(b.getX() - a.getX()) + Math.abs(b.getZ() - a.getZ()) - 1;
        Technique t = planFor(companion, companion.level(), a, d, gap, b.getY() - a.getY());
        if (t == null) {
            return false;
        }
        from = a;
        to = b;
        dir = d;
        technique = t;
        phase = Phase.POSITION;
        ticks = 0;
        airTicks = 0;
        return true;
    }

    public void cancel(SoulfellowEntity companion) {
        if (phase != Phase.NONE) {
            companion.setSprinting(false);
            companion.setZza(0.0F);
        }
        phase = Phase.NONE;
    }

    private double axisU(SoulfellowEntity c) {
        double rel = dir.getStepX() != 0 ? c.getX() - from.getX() : c.getZ() - from.getZ();
        return (dir.getStepX() + dir.getStepZ()) > 0 ? rel : 1.0 - rel;
    }

    private double axisV(SoulfellowEntity c) {
        Vec3 m = c.getDeltaMovement();
        return m.x * dir.getStepX() + m.z * dir.getStepZ();
    }

    private Vec3 pointAt(double u) {
        double offset = u - 0.5;
        return Vec3.atBottomCenterOf(from).add(dir.getStepX() * offset, 0.0, dir.getStepZ() * offset);
    }

    // Gọi từ CompanionMoveControl mỗi tick. Trả true nếu đã tự điều khiển tick này.
    public boolean drive(SoulfellowEntity c) {
        if (phase == Phase.NONE) {
            return false;
        }
        if (++ticks > 200 || c.isInWater() || c.isPassenger()) {
            cancel(c);
            return false;
        }
        switch (phase) {
            case POSITION -> {
                Vec3 target = pointAt(startU(technique));
                double dist = Math.sqrt(Math.pow(c.getX() - target.x, 2) + Math.pow(c.getZ() - target.z, 2));
                double speed = c.getDeltaMovement().horizontalDistance();
                if (dist < 0.15 && speed < 0.03 && c.onGround()) {
                    // Đứng đúng chỗ rồi: tính lại từ chỗ đứng thật, chắc thì chạy.
                    double[] check = simulate(technique, gapLength(), to.getY() - from.getY(),
                            ceilingNow(c), axisU(c), axisV(c));
                    if (check == null) {
                        cancel(c);
                        c.getNavigation().stop();
                        return false;
                    }
                    phase = Phase.GO;
                    return drive(c);
                }
                if (dist < 0.15) {
                    c.setSpeed(0.0F);
                    c.setZza(0.0F);
                    return true;
                }
                c.getMoveControl().setWantedPosition(target.x, from.getY(), target.z, 0.6);
                return false;
            }
            case GO -> {
                if (!c.onGround()) {
                    cancel(c); // trượt khỏi mép trước khi nhảy
                    return false;
                }
                press(c);
                if (technique.stand() || shouldJump(axisU(c), axisV(c), technique.sprint())) {
                    c.getJumpControl().jump();
                    phase = Phase.AIR;
                }
                return true;
            }
            case AIR -> {
                airTicks++;
                if (airTicks > 1 && (c.onGround() || c.onClimbable())) {
                    c.setSprinting(false);
                    c.setSpeed(0.0F);
                    c.setZza(0.0F);
                    phase = Phase.NONE;
                    return true;
                }
                if (c.getY() < to.getY() - 1.5 || airTicks > 60) {
                    cancel(c); // hụt: để phần Rơi an toàn lo
                    return false;
                }
                press(c);
                return true;
            }
            default -> {
                return false;
            }
        }
    }

    // Như người chơi giữ phím tiến (và phím chạy nhanh), nhìn thẳng hướng nhảy.
    private void press(SoulfellowEntity c) {
        float yaw = dir.toYRot();
        c.setYRot(yaw);
        c.setYHeadRot(yaw);
        c.yBodyRot = yaw;
        c.setSprinting(technique.sprint());
        float speed = (float) (c.getAttributeValue(Attributes.MOVEMENT_SPEED) * COMPANION_SPEED_TO_PLAYER);
        c.setSpeed(speed);
        c.setZza((float) INPUT);
        c.setXxa(0.0F);
    }

    private int gapLength() {
        return Math.abs(to.getX() - from.getX()) + Math.abs(to.getZ() - from.getZ()) - 1;
    }

    private double ceilingNow(SoulfellowEntity c) {
        Geometry geo = measure(c.level(), from, dir, gapLength(), to.getY() - from.getY());
        return geo == null ? -1.0 : geo.ceiling();
    }
}
