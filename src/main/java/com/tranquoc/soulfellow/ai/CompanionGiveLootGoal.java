package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.Vec3;

// Trả đồ thừa cho chủ như người chơi đưa đồ cho bạn: tới gần chủ, nhìn chủ, ném từng chồng về phía chủ (như bấm Q).
// Đồ thừa = chiến lợi phẩm từ quái (thẻ soulfellow:mob_loot) mà com không dùng (BagKeeper.isSurplus).
// Khi nào đưa: túi gần đầy (còn 3 ô trống trở xuống), hoặc đồ thừa đã nhiều (32 món trở lên),
// hoặc chủ ngồi (Shift) ngay cạnh com như ra hiệu "đưa đây". Đang đánh, gục, trốn, quanh có quái thì không đưa.
// Đồ đã ném được ghi nhớ (rememberDropped) nên com không nhặt lại; chủ không nhặt thì đồ nằm đó như đồ rơi thường.
public class CompanionGiveLootGoal extends Goal {
    private static final int CHECK_INTERVAL = 20;
    private static final double OWNER_RANGE = 12.0;     // chủ ở xa hơn thì không đi tìm để đưa
    private static final double GIVE_RANGE = 2.5;       // đứng cách chủ chừng này thì ném
    private static final double ASK_RANGE = 3.0;        // chủ ngồi trong tầm này là xin đồ
    private static final double ENEMY_SCAN = 8.0;
    private static final int FREE_SLOTS_TRIGGER = 3;
    private static final int SURPLUS_COUNT_TRIGGER = 32;
    private static final int TOSS_INTERVAL = 8;
    private static final int PICKUP_DELAY = 20;
    private static final int TIMEOUT = 200;
    private static final int COOLDOWN = 600;            // sau một lần đưa, 30 giây sau mới tự đưa tiếp

    private final SoulfellowEntity companion;
    private Player owner;
    private int checkTimer;
    private int cooldown;
    private int ticks;
    private int tossTimer;
    private boolean gaveAny;

    public CompanionGiveLootGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--; // canUse được gọi mỗi tick khi goal chưa chạy
        }
        if (++checkTimer < CHECK_INTERVAL) {
            return false;
        }
        checkTimer = 0;
        if (!isCalm()) {
            return false;
        }
        Player player = companion.getOwnerPlayer();
        if (player == null || !player.isAlive() || player.isSpectator() || player.level() != companion.level()
                || companion.distanceToSqr(player) > OWNER_RANGE * OWNER_RANGE) {
            return false;
        }
        SimpleContainer bag = companion.getBag();
        int surplus = BagKeeper.surplusCount(companion);
        if (surplus <= 0) {
            return false;
        }
        boolean asked = player.isShiftKeyDown() && companion.distanceToSqr(player) <= ASK_RANGE * ASK_RANGE;
        boolean needed = BagKeeper.freeSlots(bag) <= FREE_SLOTS_TRIGGER || surplus >= SURPLUS_COUNT_TRIGGER;
        if (!asked && (!needed || cooldown > 0)) {
            return false;
        }
        owner = player;
        return true;
    }

    // Như lúc đi nhặt đồ: đang theo chủ, không đánh, không gục / trốn / cố thủ, quanh đây không có quái.
    private boolean isCalm() {
        if (companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isImmobilized()
                || companion.isFortified() || companion.isSheltered() || companion.isQuarantined()) {
            return false;
        }
        return companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(ENEMY_SCAN),
                m -> m instanceof Enemy && m.isAlive()).isEmpty();
    }

    @Override
    public void start() {
        ticks = 0;
        tossTimer = 0;
        gaveAny = false;
        companion.getNavigation().moveTo(owner, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return owner != null && owner.isAlive() && owner.level() == companion.level() && ticks < TIMEOUT
                && companion.getTarget() == null && !companion.isImmobilized()
                && BagKeeper.surplusCount(companion) > 0;
    }

    @Override
    public void tick() {
        ticks++;
        companion.getLookControl().setLookAt(owner, 30.0F, 30.0F);
        if (companion.distanceToSqr(owner) > GIVE_RANGE * GIVE_RANGE || !companion.hasLineOfSight(owner)) {
            if (ticks % 10 == 0) {
                companion.getNavigation().moveTo(owner, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        if (++tossTimer < TOSS_INTERVAL) {
            return;
        }
        tossTimer = 0;
        int slot = BagKeeper.findSurplusSlot(companion);
        if (slot >= 0 && companion.level() instanceof ServerLevel level) {
            if (!gaveAny) {
                companion.tellOwner(Component.translatable("soulfellow.chat.give_loot"));
            }
            toss(level, companion.getBag().removeItemNoUpdate(slot));
            gaveAny = true;
        }
    }

    // Như người chơi bấm Q nhìn về phía chủ: đồ bay ra từ tầm tay, hơi vồng lên, rơi trước chân chủ.
    private void toss(ServerLevel level, ItemStack stack) {
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        double y = companion.getEyeY() - 0.3;
        ItemEntity item = new ItemEntity(level, companion.getX(), y, companion.getZ(), stack);
        Vec3 dir = owner.position().subtract(companion.getX(), y, companion.getZ()).multiply(1.0, 0.0, 1.0).normalize();
        item.setDeltaMovement(dir.x * 0.3, 0.2, dir.z * 0.3);
        item.setThrower(companion);
        item.setPickUpDelay(PICKUP_DELAY);
        level.addFreshEntity(item);
        companion.rememberDropped(item.getUUID());
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        if (gaveAny) {
            cooldown = COOLDOWN;
        }
        owner = null;
    }
}
