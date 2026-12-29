package com.tranquoc.soulfellow.survival;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Thanh nước như thanh đói: 0..20 (10 giọt). Mệt (exhaustion) dồn tới 4 thì mất 1 nấc.
public final class ThirstData {
    public static final int MAX = 20;
    public static final int LOW = 6;            // từ đây trở xuống: không chạy nhanh, không hồi máu tự nhiên
    public static final float EXHAUSTION_DROP = 4.0F;

    private int level = MAX;
    private float exhaustion;
    private int tickTimer;
    private int lastSent = -1;

    public int level() {
        return level;
    }

    public void setLevel(int level) {
        this.level = Math.max(0, Math.min(MAX, level));
    }

    public void drink(int amount) {
        setLevel(level + amount);
    }

    public boolean isLow() {
        return level <= LOW;
    }

    public void addExhaustion(float amount) {
        exhaustion = Math.min(exhaustion + amount, 40.0F);
    }

    // Đầy nước, không còn mệt dồn lại.
    public void refresh() {
        level = MAX;
        exhaustion = 0.0F;
        tickTimer = 0;
    }

    // Trả về true nếu vừa mất 1 nấc.
    public boolean consumeExhaustion() {
        if (exhaustion < EXHAUSTION_DROP) {
            return false;
        }
        exhaustion -= EXHAUSTION_DROP;
        if (level > 0) {
            level--;
        }
        return true;
    }

    int nextTimer() {
        return ++tickTimer;
    }

    void resetTimer() {
        tickTimer = 0;
    }

    boolean needsSync() {
        return lastSent != level;
    }

    void markSent() {
        lastSent = level;
    }

    public void copyFrom(ThirstData other) {
        level = other.level;
        exhaustion = other.exhaustion;
        lastSent = -1;
    }

    public void load(ValueInput input) {
        level = input.getIntOr("soulfellowThirst", MAX);
        exhaustion = input.getFloatOr("soulfellowThirstExhaustion", 0.0F);
        lastSent = -1;
    }

    public void save(ValueOutput output) {
        output.putInt("soulfellowThirst", level);
        output.putFloat("soulfellowThirstExhaustion", exhaustion);
    }
}
