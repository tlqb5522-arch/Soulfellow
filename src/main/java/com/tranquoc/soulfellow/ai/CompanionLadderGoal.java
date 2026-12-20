package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.mc.McSounds;
import java.util.EnumSet;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.LadderBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;

// Beta 2: bắc Thang khi chủ nhờ ("bắc thang"). Chủ đứng sát vách, mặt nhìn vào vách: bạn đồng hành gắn một cột Thang
// lên vách đó từ chỗ chủ đứng tới hết vách (tối đa 64), để lại luôn. Thiếu Thang thì làm từ Que (7 Que → 3), hết gỗ thì báo.
// Thang chỉ dùng khi chủ nhờ (và khi xây theo bản vẽ sau này), không tự bắc lúc đi theo.
public class CompanionLadderGoal extends Goal {
    private static final int MAX_HEIGHT = 64;
    private static final int PLACE_INTERVAL = 5;
    private static final int GIVE_UP_TICKS = 400;

    private record Request(BlockPos base, Direction wall) {}

    private static final Map<SoulfellowEntity, Request> REQUESTS = new WeakHashMap<>();

    private final SoulfellowEntity companion;
    private Request request;
    private int placed;
    private int ticks;
    private int cooldown;

    public CompanionLadderGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // Chat: lấy vách trước mặt chủ.
    public static void request(SoulfellowEntity companion, Player owner) {
        Direction facing = owner.getDirection();
        BlockPos base = owner.blockPosition();
        if (!supports(owner.level(), base, facing)) {
            companion.tellOwner(Component.translatable("soulfellow.ladder.no_wall"));
            return;
        }
        REQUESTS.put(companion, new Request(base, facing));
        companion.tellOwner(Component.translatable("soulfellow.ladder.start"));
    }

    // Ô này gắn Thang được: ô trống, vách phía trước đặc.
    private static boolean supports(net.minecraft.world.level.Level level, BlockPos pos, Direction wall) {
        BlockState here = level.getBlockState(pos);
        BlockPos wallPos = pos.relative(wall);
        return (here.isAir() || here.is(Blocks.LADDER))
                && level.getBlockState(wallPos).isFaceSturdy(level, wallPos, wall.getOpposite());
    }

    @Override
    public boolean canUse() {
        request = REQUESTS.get(companion);
        return request != null && !companion.isDowned() && companion.getTarget() == null && !companion.isPassenger();
    }

    @Override
    public boolean canContinueToUse() {
        return request != null && REQUESTS.get(companion) == request && !companion.isDowned()
                && companion.getTarget() == null && ticks < GIVE_UP_TICKS;
    }

    @Override
    public void start() {
        placed = 0;
        ticks = 0;
        cooldown = 0;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        ticks++;
        BlockPos base = request.base();
        Vec3 center = Vec3.atBottomCenterOf(base);
        if (companion.distanceToSqr(center) > 3.0 * 3.0) {
            if (ticks % 20 == 1) {
                companion.getNavigation().moveTo(center.x, center.y, center.z, 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        if (--cooldown > 0) {
            return;
        }
        cooldown = PLACE_INTERVAL;
        // Ô kế tiếp chưa có Thang.
        BlockPos pos = base;
        int height = 0;
        while (height < MAX_HEIGHT && level.getBlockState(pos).is(Blocks.LADDER)) {
            pos = pos.above();
            height++;
        }
        if (height >= MAX_HEIGHT || !supports(level, pos, request.wall())) {
            finish(height > 0 ? "soulfellow.ladder.done" : "soulfellow.ladder.no_wall");
            return;
        }
        if (CompanionCrafting.count(companion.getBag(), s -> s.is(Items.LADDER)) == 0
                && CompanionProgression.craftLadders(companion, level).isEmpty()) {
            finish("soulfellow.ladder.no_sticks");
            return;
        }
        BlockState state = Blocks.LADDER.defaultBlockState().setValue(LadderBlock.FACING, request.wall().getOpposite());
        if (!state.canSurvive(level, pos) || !CompanionCrafting.take(companion.getBag(), s -> s.is(Items.LADDER), 1)) {
            finish("soulfellow.ladder.done");
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        level.setBlock(pos, state, 3);
        level.gameEvent(GameEvent.BLOCK_PLACE, pos, GameEvent.Context.of(companion, state));
        McSounds.playPlace(level, pos, state);
        placed++;
        ticks = 0;
    }

    private void finish(String key) {
        REQUESTS.remove(companion);
        companion.tellOwner(Component.translatable(key, placed));
        request = null;
    }

    @Override
    public void stop() {
        if (request != null && ticks >= GIVE_UP_TICKS) {
            REQUESTS.remove(companion);
            companion.tellOwner(Component.translatable("soulfellow.ladder.cant_reach"));
        }
        request = null;
    }
}
