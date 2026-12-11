package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.personality.SurvivalStyle;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.ai.control.MoveControl;

// A5a: như người chơi, đói (no từ 6 trở xuống) thì không chạy nhanh được.
// Mọi goal đi qua đây khi đặt điểm đến; tốc độ "chạy nhanh" bị hạ về mức đi thường.
// A8b: đang bơi dưới nước (lặn hoặc bơi lên lấy hơi) thì đẩy thẳng về điểm đến theo cả 3 chiều,
//      làm theo DrownedMoveControl của game, nhanh hơn chút cho gần người chơi bơi.
// Beta 1: đang nhảy qua hố thì GapJump điều khiển như người chơi bấm phím.
//      Đang bò thì chậm còn 30% như người chơi bò (mob tăng tốc theo bình phương tốc độ nên nhân căn bậc hai).
public class CompanionMoveControl extends MoveControl<SoulfellowEntity> {
    // Hệ số tốc độ trên mức này coi là chạy nhanh (đi thường 1.0, áp sát đánh 1.2, chạy 1.4).
    public static final double SPRINT_THRESHOLD = 1.25;
    private static final double HUNGRY_MAX_SPEED = 1.2;
    private static final double SWIM_HORIZONTAL = 0.012;
    private static final double SWIM_VERTICAL = 0.06;
    private static final float CRAWL_SPEED_SCALE = (float) Math.sqrt(0.3);
    private final SoulfellowEntity companion;

    public CompanionMoveControl(SoulfellowEntity companion) {
        super(companion);
        this.companion = companion;
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double speedModifier) {
        if (companion.isFarmSafeMode()) {
            speedModifier = Math.min(speedModifier, 1.0);
        }
        if (!companion.getHunger().hasEnoughFood()) {
            speedModifier = Math.min(speedModifier, HUNGRY_MAX_SPEED);
        }
        super.setWantedPosition(x, y, z, speedModifier);
    }

    // Đang chạy nhanh (dùng để tính kiệt sức như người chơi chạy nhanh).
    public boolean isRunningFast() {
        return this.hasWanted() && this.getSpeedModifier() > SPRINT_THRESHOLD;
    }

    @Override
    public void tick() {
        if (companion.getGapJump().drive(companion)) {
            return;
        }
        if (!companion.isSwimmingUnderwater()) {
            super.tick();
            if (companion.isVisuallyCrawling() && companion.getSpeed() > 0.0F) {
                companion.setSpeed(companion.getSpeed() * CRAWL_SPEED_SCALE);
            }
            return;
        }
        if (this.operation != MoveControl.Operation.MOVE_TO || companion.getNavigation().isDone()) {
            companion.setSpeed(0.0F);
            return;
        }
        double xd = this.wantedX - companion.getX();
        double yd = this.wantedY - companion.getY();
        double zd = this.wantedZ - companion.getZ();
        double dd = Math.sqrt(xd * xd + yd * yd + zd * zd);
        if (dd < 1.0E-4) {
            companion.setSpeed(0.0F);
            return;
        }
        yd /= dd;
        float yRotD = (float) (Mth.atan2(zd, xd) * 180.0F / (float) Math.PI) - 90.0F;
        companion.setYRot(this.rotlerp(companion.getYRot(), yRotD, 90.0F));
        companion.yBodyRot = companion.getYRot();
        float scale = SurvivalStyle.swimSpeedScale(companion);
        float targetSpeed = (float) (this.speedModifier * companion.getAttributeValue(Attributes.MOVEMENT_SPEED)) * scale;
        float newSpeed = Mth.lerp(0.125F, companion.getSpeed(), targetSpeed);
        companion.setSpeed(newSpeed);
        companion.setDeltaMovement(companion.getDeltaMovement().add(
                newSpeed * xd * SWIM_HORIZONTAL, newSpeed * yd * SWIM_VERTICAL, newSpeed * zd * SWIM_HORIZONTAL));
        // Không để tốc độ lên/xuống dồn tích (tới mặt nước sẽ vọt lên trời).
        Vec3 v = companion.getDeltaMovement();
        companion.setDeltaMovement(v.x, Math.clamp(v.y, -0.15, 0.08), v.z);    }
}
