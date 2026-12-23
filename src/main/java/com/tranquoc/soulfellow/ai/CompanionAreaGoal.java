package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionAreas;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.GlobalPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CeilingHangingSignBlock;
import net.minecraft.world.level.block.SignBlock;
import net.minecraft.world.level.block.StandingSignBlock;
import net.minecraft.world.level.block.SupportType;
import net.minecraft.world.level.block.entity.SignBlockEntity;
import net.minecraft.world.level.block.entity.SignText;
import net.minecraft.world.level.block.entity.SignTextSlot;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.RotationSegment;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.material.Fluids;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 1: khu vực ghi nhớ.
// Cắm biển: chủ chat "khu vực này là <tên>" → com tới cạnh chỗ chủ đứng, cắm Biển quay về phía chủ, ghi tên khu.
//   Dưới trần / trong hang thì treo Biển treo lên trần. Không có biển thì tự làm như người chơi
//   (6 Ván + 1 Que → 3 Biển; 6 Gỗ đã bóc vỏ + 2 Xích sắt → 6 Biển treo, cần Bàn chế tạo).
// Dẫn đường: chủ chat "dẫn tới <tên>" → com đi trước từng đoạn, chủ tụt lại quá 12 khối thì dừng chờ.
public class CompanionAreaGoal extends Goal {
    public enum Mode { SIGN, LEAD }

    // Việc đang làm (com giữ, không lưu xuống file).
    public record Job(Mode mode, String name, GlobalPos target) {}

    private static final int SIGN_TIMEOUT = 600;            // 30 giây không cắm được thì thôi
    private static final double LEAD_WAIT_DISTANCE = 12.0;
    private static final double ARRIVED = 3.0;
    private static final int LEAD_STEP = 20;
    private static final int LOST_TICKS = 600;               // 30 giây không lại gần được thì báo lạc
    private static final int SIGN_LINE_CHARS = 15;

    private final SoulfellowEntity companion;
    private final LogStripper stripper = new LogStripper();
    private int ticks;
    private int repath;
    private @Nullable BlockPos spot;
    private boolean hanging;
    private double bestDist;
    private int sinceProgress;
    private int trailLeft = Integer.MAX_VALUE;
    private int waitTicks;

    public CompanionAreaGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Job job = companion.getAreaJob();
        return job != null && companion.getCommand() == Command.FOLLOW && !companion.isDowned()
                && companion.level() instanceof ServerLevel level && level.dimension() == job.target().dimension();
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        ticks = 0;
        repath = 0;
        stripper.reset();
        spot = null;
        bestDist = Double.MAX_VALUE;
        sinceProgress = 0;
        trailLeft = Integer.MAX_VALUE;
        waitTicks = 0;
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        Job job = companion.getAreaJob();
        if (job == null || !(companion.level() instanceof ServerLevel level)) {
            return;
        }
        ticks++;
        if (job.mode() == Mode.SIGN) {
            tickSign(level, job);
        } else {
            tickLead(level, job);
        }
    }

    // ---------- Cắm biển ----------

    private void tickSign(ServerLevel level, Job job) {
        if (ticks > SIGN_TIMEOUT) {
            finish(Component.translatable("soulfellow.area.no_spot", job.name()));
            return;
        }
        BlockPos center = job.target().pos();
        CompanionAreas.Area area = areas(level).near(ownerId(), job.target(), 1);
        BlockPos oldSign = area != null ? area.sign().orElse(null) : null;
        if (oldSign != null && level.getBlockEntity(oldSign) instanceof SignBlockEntity) {
            // Đổi tên khu: tới sửa chữ trên biển cũ như người chơi.
            if (!walkTo(oldSign)) {
                return;
            }
            writeText(level, oldSign, job.name());
            finish(null);
            return;
        }
        if (spot == null) {
            boolean underRoof = underRoof(level, center);
            spot = underRoof ? findHangingSpot(level, center) : null;
            hanging = spot != null;
            if (spot == null) {
                spot = findStandingSpot(level, center);
            }
            if (spot == null) {
                finish(Component.translatable("soulfellow.area.no_spot", job.name()));
                return;
            }
        }
        ItemStack sign = findSign(hanging);
        if (sign == null && hanging && !craftSign(level, true)
                && CompanionCrafting.count(companion.getBag(), s -> s.is(Items.IRON_CHAIN)) >= 2) {
            // Thiếu Gỗ đã bóc vỏ: bóc vỏ Khúc gỗ như người chơi rồi làm Biển treo.
            LogStripper.Result r = stripper.step(companion, level, 6);
            if (r == LogStripper.Result.RUNNING) {
                return;
            }
            stripper.reset();
        }
        if (sign == null && !craftSign(level, hanging)) {
            if (hanging) {
                // Không làm được Biển treo: thử Biển thường cắm trên đất.
                BlockPos ground = findStandingSpot(level, center);
                if (ground != null && (findSign(false) != null || craftSign(level, false))) {
                    spot = ground;
                    hanging = false;
                    return;
                }
            }
            finish(Component.translatable("soulfellow.area.no_sign", job.name()));
            return;
        }
        sign = findSign(hanging);
        if (sign == null || !walkTo(spot)) {
            return;
        }
        BlockState state = signState(level, sign, spot);
        if (state == null || !BlockBreaking.freeToPlace(level, spot) || !BlockBreaking.mayPlace(companion, level, spot, state)) {
            spot = null; // chỗ đã đổi: chọn lại
            return;
        }
        sign.shrink(1);
        BlockBreaking.place(companion, level, spot, state);
        writeText(level, spot, job.name());
        if (area != null) {
            areas(level).put(ownerId(), area.withSign(spot));
        }
        companion.gainTeamwork(1.0F);
        finish(null);
    }

    private boolean walkTo(BlockPos pos) {
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        if (BlockBreaking.canReachToPlace(companion, pos) && companion.distanceToSqr(Vec3.atCenterOf(pos)) < 3.5 * 3.5) {
            companion.getNavigation().stop();
            return true;
        }
        if (--repath <= 0) {
            repath = 20;
            companion.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0);
        }
        return false;
    }

    private static boolean underRoof(ServerLevel level, BlockPos center) {
        for (int h = 2; h <= 5; h++) {
            if (level.getBlockState(center.above(h)).isSolid()) {
                return true;
            }
        }
        return false;
    }

    private static List<BlockPos> around(BlockPos center) {
        List<BlockPos> list = new ArrayList<>();
        for (int dx = -2; dx <= 2; dx++) {
            for (int dz = -2; dz <= 2; dz++) {
                if (dx != 0 || dz != 0) {
                    list.add(center.offset(dx, 0, dz));
                }
            }
        }
        list.sort((a, b) -> Double.compare(a.distSqr(center), b.distSqr(center)));
        return list;
    }

    private static @Nullable BlockPos findStandingSpot(ServerLevel level, BlockPos center) {
        for (BlockPos column : around(center)) {
            for (int dy : new int[] {0, 1, -1}) {
                BlockPos p = column.above(dy);
                if (BlockBreaking.freeToPlace(level, p) && level.getBlockState(p.below()).isSolid()
                        && !level.getFluidState(p).is(net.minecraft.tags.FluidTags.LAVA)) {
                    return p.immutable();
                }
            }
        }
        return null;
    }

    private static @Nullable BlockPos findHangingSpot(ServerLevel level, BlockPos center) {
        for (BlockPos column : around(center)) {
            for (int h = 1; h <= 3; h++) {
                BlockPos p = column.above(h);
                BlockPos up = p.above();
                if (BlockBreaking.freeToPlace(level, p)
                        && level.getBlockState(up).isFaceSturdy(level, up, Direction.DOWN, SupportType.CENTER)) {
                    return p.immutable();
                }
                if (!BlockBreaking.freeToPlace(level, p)) {
                    break;
                }
            }
        }
        return null;
    }

    // Hướng biển như người chơi đặt: mặt chữ quay về người đứng nhìn (chủ, không có thì com).
    private @Nullable BlockState signState(ServerLevel level, ItemStack sign, BlockPos pos) {
        Block block = Block.byItem(sign.getItem());
        Player owner = companion.getOwnerPlayer();
        Vec3 viewer = owner != null && owner.level() == level ? owner.position() : companion.position();
        double dx = pos.getX() + 0.5 - viewer.x;
        double dz = pos.getZ() + 0.5 - viewer.z;
        float yaw = (float) (Mth.atan2(dz, dx) * 180.0F / (float) Math.PI) - 90.0F;
        boolean water = level.getFluidState(pos).is(Fluids.WATER);
        if (block instanceof StandingSignBlock) {
            return block.defaultBlockState()
                    .setValue(StandingSignBlock.ROTATION, RotationSegment.convertToSegment(yaw + 180.0F))
                    .setValue(SignBlock.WATERLOGGED, water);
        }
        if (block instanceof CeilingHangingSignBlock) {
            BlockPos up = pos.above();
            boolean middle = !Block.isFaceFull(level.getBlockState(up).getCollisionShape(level, up), Direction.DOWN);
            Direction facing = Direction.fromYRot(yaw);
            int rotation = middle ? RotationSegment.convertToSegment(yaw + 180.0F)
                    : RotationSegment.convertToSegment(facing.getOpposite());
            return block.defaultBlockState()
                    .setValue(CeilingHangingSignBlock.ATTACHED, middle)
                    .setValue(CeilingHangingSignBlock.ROTATION, rotation)
                    .setValue(SignBlock.WATERLOGGED, water);
        }
        return null;
    }

    // Ghi tên khu lên mặt trước, như người chơi gõ chữ (chia dòng theo từ, tối đa 4 dòng).
    private static void writeText(ServerLevel level, BlockPos pos, String name) {
        if (!(level.getBlockEntity(pos) instanceof SignBlockEntity sign)) {
            return;
        }
        List<String> lines = signLines(name);
        SignText.Mutable text = SignText.EMPTY.asMutable();
        int first = lines.size() == 1 ? 1 : 0;
        for (int i = 0; i < lines.size(); i++) {
            text.setLine(first + i, Component.literal(lines.get(i)));
        }
        sign.setText(text.asImmutable(), SignTextSlot.FRONT);
    }

    public static List<String> signLines(String name) {
        List<String> lines = new ArrayList<>();
        StringBuilder line = new StringBuilder();
        for (String word : name.trim().split("\\s+")) {
            while (word.length() > SIGN_LINE_CHARS) {
                if (!line.isEmpty()) {
                    lines.add(line.toString());
                    line.setLength(0);
                }
                lines.add(word.substring(0, SIGN_LINE_CHARS));
                word = word.substring(SIGN_LINE_CHARS);
            }
            if (!line.isEmpty() && line.length() + 1 + word.length() > SIGN_LINE_CHARS) {
                lines.add(line.toString());
                line.setLength(0);
            }
            if (!line.isEmpty()) {
                line.append(' ');
            }
            line.append(word);
        }
        if (!line.isEmpty()) {
            lines.add(line.toString());
        }
        return lines.size() > 4 ? lines.subList(0, 4) : lines;
    }

    private @Nullable ItemStack findSign(boolean hangingSign) {
        return CompanionCrafting.findStack(companion.getBag(),
                s -> hangingSign ? s.is(ItemTags.HANGING_SIGNS) : s.is(ItemTags.SIGNS));
    }

    private boolean craftSign(ServerLevel level, boolean hangingSign) {
        SimpleContainer bag = companion.getBag();
        if (hangingSign) {
            ItemStack stripped = CompanionCrafting.findStack(bag, s -> s.is(ItemTags.LOGS) && s.getCount() >= 6
                    && BuiltInRegistries.ITEM.getKey(s.getItem()).getPath().startsWith("stripped_"));
            if (stripped == null || CompanionCrafting.count(bag, s -> s.is(Items.IRON_CHAIN)) < 2
                    || !CompanionCrafting.ensureTable(companion, level)) {
                return false;
            }
            ItemStack log = stripped.copyWithCount(1);
            ItemStack chain = new ItemStack(Items.IRON_CHAIN);
            List<ItemStack> grid = List.of(chain, ItemStack.EMPTY, chain.copy(),
                    log, log.copy(), log.copy(), log.copy(), log.copy(), log.copy());
            ItemStack result = CompanionCrafting.result(level, 3, 3, grid);
            if (!result.is(ItemTags.HANGING_SIGNS)
                    || !CompanionCrafting.take(bag, s -> ItemStack.isSameItem(s, log), 6)
                    || !CompanionCrafting.take(bag, s -> s.is(Items.IRON_CHAIN), 2)) {
                return false;
            }
            CompanionCrafting.give(companion, result);
            return true;
        }
        if (!CompanionProgression.makePlanks(companion, level, 6) || !CompanionProgression.makeSticks(companion, level, 1)
                || !CompanionCrafting.ensureTable(companion, level)) {
            return false;
        }
        ItemStack plank = CompanionCrafting.findStack(bag, s -> s.is(ItemTags.PLANKS)
                && CompanionCrafting.count(bag, o -> ItemStack.isSameItem(o, s)) >= 6);
        if (plank == null) {
            return false;
        }
        ItemStack p = plank.copyWithCount(1);
        ItemStack stick = new ItemStack(Items.STICK);
        List<ItemStack> grid = List.of(p, p.copy(), p.copy(), p.copy(), p.copy(), p.copy(),
                ItemStack.EMPTY, stick, ItemStack.EMPTY);
        ItemStack result = CompanionCrafting.result(level, 3, 3, grid);
        if (!result.is(ItemTags.SIGNS)
                || !CompanionCrafting.take(bag, s -> ItemStack.isSameItem(s, p), 6)
                || !CompanionCrafting.take(bag, s -> s.is(Items.STICK), 1)) {
            return false;
        }
        CompanionCrafting.give(companion, result);
        return true;
    }

    // ---------- Dẫn đường ----------

    private void tickLead(ServerLevel level, Job job) {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level) {
            companion.setAreaJob(null);
            return;
        }
        Vec3 goal = Vec3.atBottomCenterOf(job.target().pos());
        double dist = Math.sqrt(Math.pow(goal.x - companion.getX(), 2) + Math.pow(goal.z - companion.getZ(), 2));
        if (dist < ARRIVED && Math.abs(goal.y - companion.getY()) < 4.0) {
            companion.gainTeamwork(1.0F);
            finish(Component.translatable("soulfellow.area.lead.arrived", job.name()));
            return;
        }
        if (owner.distanceTo(companion) > LEAD_WAIT_DISTANCE) {
            // Chủ tụt lại: đứng chờ, nhìn chủ.
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(owner, 30.0F, 30.0F);
            if (waitTicks++ % 400 == 200) {
                companion.tellOwner(Component.translatable("soulfellow.area.lead.wait"));
            }
            sinceProgress = 0;
            return;
        }
        waitTicks = 0;
        // Về nhà mà có vết chân: lần ngược đường đã đi (trong hang, qua núi đường thẳng hay bị tắc).
        boolean toHome = companion.getHome() != null && companion.getHome().equals(job.target());
        if (toHome && !companion.trail.isEmpty()) {
            companion.setFollowingTrail(true);
            int left = companion.trail.size();
            if (left < trailLeft) {
                trailLeft = left;
                sinceProgress = 0;
            } else if (++sinceProgress > LOST_TICKS) {
                finish(Component.translatable("soulfellow.area.lead.lost", job.name()));
                return;
            }
            if (--repath > 0 && !companion.getNavigation().isDone()) {
                return;
            }
            repath = 20;
            BlockPos step = companion.trail.farthestReachable(companion, 8);
            if (step == null) {
                step = companion.trail.next(companion);
            }
            if (step != null && !companion.getNavigation().moveTo(step.getX() + 0.5, step.getY(), step.getZ() + 0.5, 1.0)) {
                companion.trail.skip(); // điểm này không tới được (vừa dịch chuyển tới chủ...): bỏ qua
            }
            return;
        }
        if (dist < bestDist - 0.5) {
            bestDist = dist;
            sinceProgress = 0;
        } else if (++sinceProgress > LOST_TICKS) {
            finish(Component.translatable("soulfellow.area.lead.lost", job.name()));
            return;
        }
        if (--repath > 0 && !companion.getNavigation().isDone()) {
            return;
        }
        repath = 20;
        if (dist <= LEAD_STEP + 8) {
            companion.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
            return;
        }
        // Xa: đi từng đoạn về phía khu, chọn chỗ đứng trên mặt đất.
        double sx = companion.getX() + (goal.x - companion.getX()) / dist * LEAD_STEP;
        double sz = companion.getZ() + (goal.z - companion.getZ()) / dist * LEAD_STEP;
        int x = Mth.floor(sx);
        int z = Mth.floor(sz);
        int y = level.getHeight(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, x, z);
        if (Math.abs(y - companion.getY()) > 12 && Math.abs(goal.y - companion.getY()) < Math.abs(y - companion.getY())) {
            y = companion.getBlockY(); // đang dưới đất, khu cũng dưới đất: đi ngang
        }
        if (!companion.getNavigation().moveTo(x + 0.5, y, z + 0.5, 1.0)) {
            companion.getNavigation().moveTo(goal.x, goal.y, goal.z, 1.0);
        }
    }

    // ---------- Chung ----------

    private void finish(@Nullable Component message) {
        companion.setAreaJob(null);
        companion.setFollowingTrail(false);
        companion.getNavigation().stop();
        if (message != null) {
            companion.tellOwner(message);
        }
    }

    private java.util.UUID ownerId() {
        return companion.getOwnerUuid();
    }

    private static CompanionAreas areas(ServerLevel level) {
        return CompanionAreas.get(level.getServer());
    }

    public static int radius() {
        return SoulfellowConfig.get().base.areaRadius;
    }
}
