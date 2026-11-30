package com.tranquoc.soulfellow.entity;

import net.minecraft.world.entity.ai.control.MoveControl;

// A5a: như người chơi, đói (no từ 6 trở xuống) thì không chạy nhanh được.
// Mọi goal đi qua đây khi đặt điểm đến; tốc độ "chạy nhanh" bị hạ về mức đi thường.
public class CompanionMoveControl extends MoveControl<SoulfellowEntity> {
    // Hệ số tốc độ trên mức này coi là chạy nhanh (đi thường 1.0, áp sát đánh 1.2, chạy 1.4).
    public static final double SPRINT_THRESHOLD = 1.25;
    private static final double HUNGRY_MAX_SPEED = 1.2;

    private final SoulfellowEntity companion;

    public CompanionMoveControl(SoulfellowEntity companion) {
        super(companion);
        this.companion = companion;
    }

    @Override
    public void setWantedPosition(double x, double y, double z, double speedModifier) {
        if (!companion.getHunger().hasEnoughFood()) {
            speedModifier = Math.min(speedModifier, HUNGRY_MAX_SPEED);
        }
        super.setWantedPosition(x, y, z, speedModifier);
    }

    // Đang chạy nhanh (dùng để tính kiệt sức như người chơi chạy nhanh).
    public boolean isRunningFast() {
        return this.hasWanted() && this.getSpeedModifier() > SPRINT_THRESHOLD;
    }
}
