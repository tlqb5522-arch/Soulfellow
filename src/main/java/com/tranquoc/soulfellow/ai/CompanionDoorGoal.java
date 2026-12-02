package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.pathfinder.Node;
import net.minecraft.world.level.pathfinder.Path;

// A8a: đi qua cửa như người chơi.
// - Đường đi sắp qua cửa gỗ / Cổng rào đang đóng: tới gần (1,5 block) thì vung tay mở, đi qua.
// - Qua hẳn rồi thì đóng lại sau lưng — trừ khi chủ còn ở phía bên kia, gần cửa (để mở cho chủ).
// - Cửa đã mở sẵn thì để nguyên, không đóng. Cửa sắt không tự mở (cần redstone).
// Không giữ cờ nào nên chạy song song với đi theo / đánh nhau.
public class CompanionDoorGoal extends Goal {
    private static final double REACH_SQR = 2.25;
    private static final double CLEAR_SQR = 1.44;
    private static final double HOLD_FOR_OWNER = 6.0;
    private static final int TIMEOUT_TICKS = 60;

    private final SoulfellowEntity companion;
    private BlockPos doorPos = BlockPos.ZERO;
    private boolean openedByMe;
    private boolean passed;
    private float startDirX;
    private float startDirZ;
    private int timeout;

    public CompanionDoorGoal(SoulfellowEntity companion) {
        this.companion = companion;
    }

    @Override
    public boolean canUse() {
        if (!(companion.level() instanceof ServerLevel) || companion.isDowned()) {
            return false;
        }
        Path path = companion.getNavigation().getPath();
        if (path == null || path.isDone()) {
            return false;
        }
        int from = Math.max(0, path.getNextNodeIndex() - 1);
        int to = Math.min(path.getNextNodeIndex() + 2, path.getNodeCount());
        for (int i = from; i < to; i++) {
            Node node = path.getNode(i);
            for (int dy = 0; dy <= 1; dy++) {
                BlockPos pos = new BlockPos(node.x, node.y + dy, node.z);
                if (DoorAccess.isClosedOpenable(companion.level().getBlockState(pos))
                        && companion.distanceToSqr(pos.getX() + 0.5, companion.getY(), pos.getZ() + 0.5) <= REACH_SQR) {
                    doorPos = pos;
                    return true;
                }
            }
        }
        return false;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        passed = false;
        timeout = TIMEOUT_TICKS;
        startDirX = (float) (doorPos.getX() + 0.5 - companion.getX());
        startDirZ = (float) (doorPos.getZ() + 0.5 - companion.getZ());
        companion.getLookControl().setLookAt(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5);
        openedByMe = DoorAccess.setOpen(companion, doorPos, true);
        if (openedByMe) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
    }

    @Override
    public boolean canContinueToUse() {
        if (!openedByMe || timeout <= 0) {
            return false;
        }
        // Qua cửa rồi thì đợi ra khỏi khung cửa mới đóng.
        return !passed || distanceToDoorSqr() < CLEAR_SQR;
    }

    @Override
    public void tick() {
        timeout--;
        float dirX = (float) (doorPos.getX() + 0.5 - companion.getX());
        float dirZ = (float) (doorPos.getZ() + 0.5 - companion.getZ());
        if (startDirX * dirX + startDirZ * dirZ < 0.0F) {
            passed = true;
        }
    }

    @Override
    public void stop() {
        if (openedByMe && distanceToDoorSqr() >= CLEAR_SQR && !ownerStillComing()) {
            DoorAccess.setOpen(companion, doorPos, false);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        }
        openedByMe = false;
    }

    private double distanceToDoorSqr() {
        return companion.distanceToSqr(doorPos.getX() + 0.5, companion.getY(), doorPos.getZ() + 0.5);
    }

    // Chủ còn ở phía bên kia cửa (phía Companion vừa đi qua), trong 6 block: để cửa mở cho chủ.
    private boolean ownerStillComing() {
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != companion.level()) {
            return false;
        }
        double ox = doorPos.getX() + 0.5 - owner.getX();
        double oz = doorPos.getZ() + 0.5 - owner.getZ();
        boolean ownerOnStartSide = startDirX * ox + startDirZ * oz > 0.0;
        return passed && ownerOnStartSide
                && owner.distanceToSqr(doorPos.getX() + 0.5, doorPos.getY() + 0.5, doorPos.getZ() + 0.5) < HOLD_FOR_OWNER * HOLD_FOR_OWNER;
    }
}
