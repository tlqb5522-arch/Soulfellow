package com.tranquoc.soulfellow.survival;

import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Thân nhiệt: -100 (đóng băng) .. 0 (dễ chịu) .. 100 (say nóng). Đi dần về mức của môi trường.
public final class TemperatureData {
    public static final int COLD = -50;
    public static final int FREEZING = -90;
    public static final int HOT = 50;
    public static final int BURNING = 90;

    private int body;
    private int lastSent = Integer.MIN_VALUE;
    // Bảo hộ người mới còn bao nhiêu tick (-1 = chưa cấp lần nào, 0 = đã hết).
    private int newcomerLeft = -1;
    private int coolingWait;
    double cachedSources;
    int sourcesAge = 1000;

    public int body() {
        return body;
    }

    public void setBody(int body) {
        this.body = Math.max(-100, Math.min(100, body));
    }

    // Đi dần về `target`: lệch càng xa đi càng nhanh (1..6 mỗi giây).
    public void stepToward(int target) {
        int diff = target - body;
        if (diff == 0) {
            return;
        }
        int step = Math.max(1, Math.min(6, Math.abs(diff) / 10));
        setBody(body + Integer.signum(diff) * Math.min(step, Math.abs(diff)));
    }

    // Như trên, nhưng khi đang lạnh đi thì chậm lại `slow` lần (cầm đuốc, bảo hộ người mới). Ấm lên thì vẫn như thường.
    public void stepToward(int target, int slow) {
        if (target < body && body <= 0 && ++coolingWait % slow != 0) {
            return;
        }
        stepToward(target);
    }

    // Giữ thân nhiệt trong khoảng -limit..limit.
    public void limit(int limit) {
        setBody(Math.max(-limit, Math.min(limit, body)));
    }

    public int newcomerLeft() {
        return newcomerLeft;
    }

    public void setNewcomerLeft(int ticks) {
        newcomerLeft = ticks;
    }

    boolean needsSync() {
        return lastSent != body;
    }

    void markSent() {
        lastSent = body;
    }

    public void copyFrom(TemperatureData other) {
        body = other.body;
        newcomerLeft = other.newcomerLeft;
        lastSent = Integer.MIN_VALUE;
    }

    public void load(ValueInput input) {
        body = input.getIntOr("soulfellowBodyTemp", 0);
        newcomerLeft = input.getIntOr("soulfellowNewcomer", -1);
        lastSent = Integer.MIN_VALUE;
    }

    public void save(ValueOutput output) {
        output.putInt("soulfellowBodyTemp", body);
        output.putInt("soulfellowNewcomer", newcomerLeft);
    }
}
