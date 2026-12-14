package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.util.Mth;

// Áo choàng mềm: mỗi đoạn là một con lắc lò xo đuổi theo góc mục tiêu, đoạn dưới mềm hơn và trễ hơn đoạn trên,
// nên chạy thì áo bay lên thành đường cong, dừng thì rủ xuống từ từ, quay người thì vạt áo văng ra ngoài,
// đứng yên thì đung đưa nhẹ theo gió. Người chơi thường chỉ có một tấm cứng xoay quanh vai.
// Chạy hoàn toàn ở client, tính trong lúc lấy render state (không cần đồng bộ từ server).
// Góc tính bằng độ: back = vạt áo ra sau (dương), side = sang trái của Companion (dương). Góc của từng đoạn là góc
// tuyệt đối so với thân; mô hình đổi sang góc tương đối giữa hai đoạn.
public final class CapePhysics {
    private static final int N = SoulfellowModelLayers.CAPE_SEGMENTS;
    private static final float STEP = 0.5F; // bước tính, tính bằng tick
    // Độ cứng lò xo từng đoạn (trên cứng, dưới mềm) và độ hãm.
    private static final float[] STIFF = {0.30F, 0.22F, 0.16F, 0.11F};
    private static final float DAMP = 0.30F;
    // Đoạn dưới bay nhiều hơn đoạn trên khi chạy.
    private static final float[] REACH = {0.55F, 0.8F, 1.0F, 1.15F};

    private final float[] back = new float[N];
    private final float[] backVel = new float[N];
    private final float[] side = new float[N];
    private final float[] sideVel = new float[N];
    private float lastTime = Float.NaN;
    private double lastX;
    private double lastY;
    private double lastZ;
    private float lastYaw;

    // Tiến mô phỏng tới thời điểm hiện tại rồi ghi góc tương đối (radian) vào render state.
    public void update(SoulfellowEntity entity, SoulfellowRenderState state, float partialTicks) {
        float now = entity.tickCount + partialTicks;
        double x = Mth.lerp(partialTicks, entity.xo, entity.getX());
        double y = Mth.lerp(partialTicks, entity.yo, entity.getY());
        double z = Mth.lerp(partialTicks, entity.zo, entity.getZ());
        float yaw = Mth.rotLerp(partialTicks, entity.yBodyRotO, entity.yBodyRot);
        float elapsed = now - lastTime;
        if (Float.isNaN(lastTime) || elapsed < 0.0F || elapsed > 10.0F) {
            reset();
            elapsed = 0.0F; // mới thấy lại / dịch chuyển: không tính vận tốc giả
        }
        if (elapsed > 0.0F) {
            double vx = (x - lastX) / elapsed;
            double vy = (y - lastY) / elapsed;
            double vz = (z - lastZ) / elapsed;
            if (vx * vx + vy * vy + vz * vz > 4.0) { // hơn 2 block mỗi tick: dịch chuyển, không phải chạy
                vx = vy = vz = 0.0;
            }
            float turn = Mth.wrapDegrees(yaw - lastYaw) / elapsed;
            float rad = yaw * Mth.DEG_TO_RAD;
            double fx = -Mth.sin(rad);
            double fz = Mth.cos(rad);
            float forward = (float) (vx * fx + vz * fz);
            float right = (float) (vx * -fz + vz * fx);
            float steps = Math.min(elapsed, 6.0F);
            for (float t = 0.0F; t < steps; t += STEP) {
                step(Math.min(STEP, steps - t), now - steps + t, forward, right, (float) vy, turn, state);
            }
        }
        lastTime = now;
        lastX = x;
        lastY = y;
        lastZ = z;
        lastYaw = yaw;
        write(state);
    }

    private void reset() {
        for (int i = 0; i < N; i++) {
            back[i] = 4.0F;
            backVel[i] = 0.0F;
            side[i] = 0.0F;
            sideVel[i] = 0.0F;
        }
    }

    private void step(float dt, float time, float forward, float right, float vy, float turn, SoulfellowRenderState state) {
        float speed = Mth.sqrt(forward * forward + right * right);
        // Gió đung đưa nhẹ lúc đứng; chạy thì vạt áo phấp phới nhanh hơn.
        float flutter = 1.2F + Math.clamp(speed * 30.0F, 0.0F, 5.0F);
        float lift = Math.clamp(Math.max(0.0F, forward) * 260.0F, 0.0F, 70.0F); // chạy về trước: áo bay ra sau
        float fall = Math.clamp(-vy * 60.0F, -8.0F, 35.0F);                     // rơi: áo bay lên; nhảy lên: áo rủ sát
        float walk = Mth.sin(state.walkAnimationPos * 0.6662F) * 6.0F * state.walkAnimationSpeed;
        // Quay người sang phải thì vạt áo văng sang phải (trễ theo hướng cũ); đi ngang thì áo bay ngược hướng đi.
        float sideTarget = Math.clamp(right * 120.0F - turn * 0.5F, -25.0F, 25.0F);

        // Quỳ / gục: thân đổ về trước, áo rủ theo trọng lực (bù độ nghiêng của thân), nhưng không xuyên vào lưng.
        float leanDeg = state.kneel * 0.45F * Mth.RAD_TO_DEG;
        // Chân vung ra sau lúc đi: đoạn dưới phải đủ xa lưng để không xuyên qua đùi.
        float legSwing = Math.min(1.4F * state.walkAnimationSpeed, 1.2F);
        float legFloor = (float) Math.toDegrees(Math.asin(0.3F * Mth.sin(legSwing)));
        int backSegments = 3; // 12 pixel đầu áo nằm dọc lưng (thân dài 12)

        for (int i = 0; i < N; i++) {
            float wave = Mth.sin(time * (0.09F + speed * 0.5F) - i * 0.9F) * flutter * (0.3F + 0.25F * i);
            float target = 5.0F + (lift + fall) * REACH[i] + walk * (0.4F + 0.2F * i) + wave - leanDeg;
            float floor = i < backSegments ? 0.0F : -leanDeg;
            if (i >= 2) {
                floor = Math.max(floor, legFloor);
                if (state.isPassenger) {
                    floor = Math.max(floor, 10.0F * (i - 1)); // ngồi Đệm: vạt dưới xòe ra sau trên đệm, không cắm xuống đất
                }
            }
            target = Math.max(target, floor);
            backVel[i] += ((target - back[i]) * STIFF[i] - backVel[i] * DAMP) * dt * 2.0F;
            back[i] += backVel[i] * dt;
            if (back[i] < floor) {
                back[i] = floor;
                backVel[i] = Math.max(0.0F, backVel[i]);
            }
            back[i] = Math.min(back[i], 100.0F);

            float sTarget = sideTarget * (0.4F + 0.25F * i);
            sideVel[i] += ((sTarget - side[i]) * STIFF[i] - sideVel[i] * DAMP) * dt * 2.0F;
            side[i] += sideVel[i] * dt;
        }
    }

    // Góc tương đối giữa hai đoạn liền nhau. Áo đã xoay 180 độ quanh trục dọc nên ra sau là xRot âm.
    private void write(SoulfellowRenderState state) {
        float prevBack = 0.0F;
        float prevSide = 0.0F;
        for (int i = 0; i < N; i++) {
            state.capeXRot[i] = -(back[i] - prevBack) * Mth.DEG_TO_RAD;
            state.capeZRot[i] = (side[i] - prevSide) * Mth.DEG_TO_RAD;
            prevBack = back[i];
            prevSide = side[i];
        }
    }
}
