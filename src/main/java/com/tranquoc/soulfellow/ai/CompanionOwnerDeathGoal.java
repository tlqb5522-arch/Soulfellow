package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.GlobalPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// Beta 1: chủ chết thì com canh và giữ hộ đồ.
// Chủ chết (SoulfellowEntity ghi chỗ chết): com chạy tới chỗ chết, nhặt hết đồ rơi quanh đó (trong 8 khối) vào túi giữ hộ
// riêng (không lẫn túi mình, không giới hạn ô), đứng canh tới khi nhặt xong. Gặp lại chủ (trong 4 khối) thì trả hết đồ
// vào túi chủ (đầy thì thả xuống chân chủ). Đồ rơi biến mất sau 5 phút như game, nên com đi ngay.
public class CompanionOwnerDeathGoal extends Goal {
    private static final double PICK_RANGE = 8.0;
    private static final int GIVE_UP_TICKS = 6000;

    private final SoulfellowEntity companion;
    private ItemEntity targetItem;
    private int ticks;

    public CompanionOwnerDeathGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        GlobalPos death = companion.getOwnerDeathPos();
        if (death == null || !(companion.level() instanceof ServerLevel level) || companion.isDowned()
                || level.dimension() != death.dimension()) {
            return false;
        }
        if (level.getGameTime() - companion.getOwnerDeathTime() > GIVE_UP_TICKS || drops(level, death).isEmpty()) {
            if (companion.position().distanceTo(Vec3.atCenterOf(death.pos())) < PICK_RANGE) {
                companion.setOwnerDeathPos(null); // nhặt xong (hoặc đồ đã biến mất)
            }
            return companion.position().distanceTo(Vec3.atCenterOf(death.pos())) >= PICK_RANGE
                    && level.getGameTime() - companion.getOwnerDeathTime() <= GIVE_UP_TICKS;
        }
        return true;
    }

    @Override
    public boolean canContinueToUse() {
        return canUse();
    }

    @Override
    public void start() {
        ticks = 0;
        targetItem = null;
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        targetItem = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || companion.getOwnerDeathPos() == null) {
            return;
        }
        ticks++;
        GlobalPos death = companion.getOwnerDeathPos();
        if (targetItem == null || !targetItem.isAlive()) {
            List<ItemEntity> list = drops(level, death);
            targetItem = list.isEmpty() ? null : list.get(0);
            if (targetItem == null) {
                if (ticks % 20 == 1) {
                    companion.getNavigation().moveTo(death.pos().getX() + 0.5, death.pos().getY(), death.pos().getZ() + 0.5, 1.3);
                }
                return;
            }
        }
        if (companion.distanceTo(targetItem) <= 1.6) {
            ItemStack stack = targetItem.getItem().copy();
            companion.take(targetItem, stack.getCount());
            targetItem.discard();
            companion.stashOwnerItem(stack);
            targetItem = null;
            return;
        }
        if (ticks % 10 == 1) {
            companion.getNavigation().moveTo(targetItem, 1.3);
        }
    }

    // Đồ rơi quanh chỗ chủ chết, gần mình trước.
    private List<ItemEntity> drops(ServerLevel level, GlobalPos death) {
        List<ItemEntity> list = new ArrayList<>(level.getEntitiesOfClass(ItemEntity.class,
                new AABB(death.pos()).inflate(PICK_RANGE), e -> e.isAlive() && !e.getItem().isEmpty()));
        list.sort((a, b) -> Double.compare(a.distanceToSqr(companion), b.distanceToSqr(companion)));
        return list;
    }

    // Mỗi giây (SoulfellowEntity): chủ đang chết thì ghi chỗ; gặp lại chủ thì trả đồ.
    public static void tickOwner(SoulfellowEntity companion, ServerLevel level) {
        if (companion.getOwnerUuid() == null) {
            return;
        }
        ServerPlayer owner = level.getServer().getPlayerList().getPlayer(companion.getOwnerUuid());
        if (owner == null) {
            return;
        }
        if (owner.isDeadOrDying()) {
            if (companion.getOwnerDeathPos() == null && owner.level() == level) {
                companion.setOwnerDeathPos(GlobalPos.of(level.dimension(), owner.blockPosition()));
                companion.setOwnerDeathTime(level.getGameTime());
            }
            return;
        }
        List<ItemStack> stash = companion.getOwnerStash();
        if (stash.isEmpty() || owner.level() != level || companion.distanceTo(owner) > 4.0) {
            return;
        }
        for (ItemStack stack : stash) {
            ItemStack give = stack.copy();
            if (!owner.getInventory().add(give) && !give.isEmpty()) {
                level.addFreshEntity(new ItemEntity(level, owner.getX(), owner.getY(), owner.getZ(), give));
            }
        }
        stash.clear();
        companion.tellOwner(Component.translatable("soulfellow.death.returned"));
    }
}
