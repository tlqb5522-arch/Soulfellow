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

    boolean needsSync() {
        return lastSent != body;
    }

    void markSent() {
        lastSent = body;
    }

    public void copyFrom(TemperatureData other) {
        body = other.body;
        lastSent = Integer.MIN_VALUE;
    }

    public void load(ValueInput input) {
        body = input.getIntOr("soulfellowBodyTemp", 0);
        lastSent = Integer.MIN_VALUE;
    }

    public void save(ValueOutput output) {
        output.putInt("soulfellowBodyTemp", body);
    }
}
