package com.tranquoc.soulfellow.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType.Skybox;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

// Vẽ thêm lên bầu trời Thế giới chính (gọi từ SkyRendererMixin, trong lượt vẽ trời của vanilla):
// cầu vồng (ngược phía mặt trời, bán kính 42 độ), cực quang (rèm sáng xanh tím phía Bắc), sao băng.
// Hình dựng sẵn ngoài lượt vẽ (prepare), trong lượt vẽ chỉ vẽ ra (render). Mỗi ô vuông vẽ thành một "quạt" 4 đỉnh,
// cả hai mặt (không phụ thuộc chiều xoay).
public final class SkyExtras {
    private static final float R = 100.0F;
    private static final int[] RAINBOW = {0xFF3B30, 0xFF9500, 0xFFE14D, 0x4CD964, 0x34AADC, 0x5856D6, 0xAF52DE};

    private static @Nullable GpuBuffer rainbowBuffer;
    private static int rainbowFans;
    private static int rainbowKey = Integer.MIN_VALUE;
    private static float rainbowAlpha;

    private static @Nullable GpuBuffer auroraBuffer;
    private static int auroraFans;
    private static long auroraTick = Long.MIN_VALUE;
    private static float auroraAlpha;

    private static @Nullable GpuBuffer streakBuffer;
    private static int streakFans;
    private static long streakTick = Long.MIN_VALUE;
    private static boolean drawStreaks;

    private SkyExtras() {}

    // Trước lượt vẽ trời: dựng lại hình khi cần.
    public static void prepare(SkyRenderState state) {
        rainbowAlpha = 0;
        auroraAlpha = 0;
        drawStreaks = false;
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || state.skybox == Skybox.NONE || state.skybox == Skybox.END
                || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        long tick = mc.level.getGameTime();
        float rain = state.rainBrightness;

        // Cầu vồng.
        float sunY = Mth.cos(state.sunAngle); // độ cao mặt trời (sin của góc cao)
        float show = AmbientWeatherClient.rainbow() * rain
                * Math.clamp((0.62F - sunY) / 0.12F, 0.0F, 1.0F) * Math.clamp(sunY / 0.05F, 0.0F, 1.0F);
        if (show > 0.01F) {
            int key = Math.round(state.sunAngle * 300.0F);
            if (key != rainbowKey || rainbowBuffer == null) {
                rainbowKey = key;
                rainbowBuffer = replace(rainbowBuffer, buildRainbow(state.sunAngle));
            }
            rainbowAlpha = show;
        }

        // Cực quang.
        float auroraShow = AmbientWeatherClient.aurora() * rain * Math.clamp(state.starBrightness * 3.0F, 0.0F, 1.0F);
        if (auroraShow > 0.01F && AmbientWeatherClient.skyExtras()) {
            if (tick != auroraTick || auroraBuffer == null) {
                auroraTick = tick;
                auroraBuffer = replace(auroraBuffer, buildAurora(tick + mc.getDeltaTracker().getGameTimeDeltaPartialTick(false)));
            }
            auroraAlpha = auroraShow;
        }

        // Sao băng.
        if (!AmbientWeatherClient.STREAKS.isEmpty() && AmbientWeatherClient.skyExtras() && state.starBrightness > 0.05F) {
            if (tick != streakTick || streakBuffer == null) {
                streakTick = tick;
                streakBuffer = replace(streakBuffer, buildStreaks());
            }
            drawStreaks = true;
        }
    }

    // Trong lượt vẽ trời (sau mặt trời, mặt trăng, sao).
    public static void render(RenderPass pass) {
        if (rainbowAlpha > 0.01F && rainbowBuffer != null) {
            draw(pass, rainbowBuffer, rainbowFans, rainbowAlpha);
        }
        if (auroraAlpha > 0.01F && auroraBuffer != null) {
            draw(pass, auroraBuffer, auroraFans, auroraAlpha);
        }
        if (drawStreaks && streakFans > 0 && streakBuffer != null) {
            draw(pass, streakBuffer, streakFans, 1.0F);
        }
    }

    private static void draw(RenderPass pass, GpuBuffer buffer, int fans, float alpha) {
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms()
                .writeTransform(RenderSystem.getModelViewMatrixCopy(), new Vector4f(1.0F, 1.0F, 1.0F, alpha));
        pass.pushDebugGroup(() -> "Soulfellow sky");
        pass.setPipeline(RenderSystem.getCompiledPipeline(
                RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.SUNRISE_SUNSET)), pass.activeSubpass()));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        pass.setVertexBuffer(0, buffer.slice());
        for (int i = 0; i < fans; i++) {
            pass.draw(4, 1, i * 4, 0);
        }
        pass.popDebugGroup();
    }

    // ---------- Dựng hình ----------

    // Gom các ô vuông (4 đỉnh, mỗi đỉnh một màu ARGB) thành bộ đệm; mỗi ô thêm một bản lật mặt.
    private static final class Quads {
        final float[] pos;
        final int[] color;
        int count;

        Quads(int max) {
            pos = new float[max * 12];
            color = new int[max * 4];
        }

        void add(Vector3f a, int ca, Vector3f b, int cb, Vector3f c, int cc, Vector3f d, int cd) {
            if (count * 4 + 4 > color.length) {
                return;
            }
            put(count * 4, a, ca);
            put(count * 4 + 1, b, cb);
            put(count * 4 + 2, c, cc);
            put(count * 4 + 3, d, cd);
            count++;
        }

        private void put(int v, Vector3f p, int c) {
            pos[v * 3] = p.x;
            pos[v * 3 + 1] = p.y;
            pos[v * 3 + 2] = p.z;
            color[v] = c;
        }
    }

    private static @Nullable GpuBuffer upload(Quads quads, String name, java.util.function.IntConsumer fans) {
        int fanCount = quads.count * 2;
        fans.accept(fanCount);
        if (fanCount == 0) {
            return null;
        }
        int vertices = fanCount * 4;
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(vertices * DefaultVertexFormat.POSITION_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.TRIANGLE_FAN, DefaultVertexFormat.POSITION_COLOR);
            for (int q = 0; q < quads.count; q++) {
                for (int k = 0; k < 4; k++) { // mặt xuôi
                    vertex(builder, quads, q * 4 + k);
                }
                for (int k = 3; k >= 0; k--) { // mặt ngược
                    vertex(builder, quads, q * 4 + k);
                }
            }
            try (MeshData mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> name, 32, mesh.vertexBuffer());
            }
        }
    }

    private static void vertex(BufferBuilder builder, Quads quads, int v) {
        builder.addVertex(quads.pos[v * 3], quads.pos[v * 3 + 1], quads.pos[v * 3 + 2]).setColor(quads.color[v]);
    }

    private static @Nullable GpuBuffer replace(@Nullable GpuBuffer old, @Nullable GpuBuffer fresh) {
        if (old != null) {
            old.close();
        }
        return fresh;
    }

    private static int argb(int rgb, float alpha) {
        return (Math.clamp(Math.round(alpha * 255.0F), 0, 255) << 24) | (rgb & 0xFFFFFF);
    }

    // Hướng theo phương vị (độ, 0 = Bắc, 90 = Đông) và độ cao (độ).
    private static Vector3f dir(float az, float el) {
        float a = az * Mth.DEG_TO_RAD;
        float e = el * Mth.DEG_TO_RAD;
        return new Vector3f(Mth.sin(a) * Mth.cos(e), Mth.sin(e), -Mth.cos(a) * Mth.cos(e)).mul(R);
    }

    private static @Nullable GpuBuffer buildRainbow(float sunAngle) {
        // Mặt trời ở (-sin a, cos a, 0): tâm cầu vồng là điểm đối diện.
        Vector3f anti = new Vector3f(Mth.sin(sunAngle), -Mth.cos(sunAngle), 0.0F).normalize();
        Vector3f u = new Vector3f(0.0F, 0.0F, 1.0F);
        Vector3f v = new Vector3f(anti).cross(u).normalize();
        int segments = 40;
        Quads quads = new Quads(RAINBOW.length * segments);
        for (int band = 0; band < RAINBOW.length; band++) {
            float outer = (42.6F - band * 0.45F) * Mth.DEG_TO_RAD;
            float inner = outer - 0.45F * Mth.DEG_TO_RAD;
            float edge = band == 0 || band == RAINBOW.length - 1 ? 0.22F : 0.32F;
            for (int s = 0; s < segments; s++) {
                float t0 = s * Mth.TWO_PI / segments;
                float t1 = (s + 1) * Mth.TWO_PI / segments;
                Vector3f a = ring(anti, u, v, outer, t0);
                Vector3f b = ring(anti, u, v, outer, t1);
                Vector3f c = ring(anti, u, v, inner, t1);
                Vector3f d = ring(anti, u, v, inner, t0);
                if (a.y < -5 && b.y < -5) {
                    continue; // dưới đường chân trời
                }
                int col = argb(RAINBOW[band], edge);
                quads.add(a, col, b, col, c, col, d, col);
            }
        }
        return upload(quads, "Soulfellow rainbow", n -> rainbowFans = n);
    }

    private static Vector3f ring(Vector3f axis, Vector3f u, Vector3f v, float radius, float theta) {
        float c = Mth.cos(radius);
        float s = Mth.sin(radius);
        return new Vector3f(axis).mul(c)
                .add(new Vector3f(u).mul(Mth.cos(theta) * s))
                .add(new Vector3f(v).mul(Mth.sin(theta) * s))
                .normalize().mul(R);
    }

    private static @Nullable GpuBuffer buildAurora(float time) {
        int columns = 30;
        Quads quads = new Quads(3 * columns * 3);
        for (int curtain = 0; curtain < 3; curtain++) {
            float shift = curtain * 2.1F;
            // Màu đậm: xanh lục rực ở chân, ngả tím / hồng ở đỉnh; rèm thứ ba mảnh hơn, xanh ngọc.
            int low = curtain == 0 ? 0x18FF6A : curtain == 1 ? 0x10F0B0 : 0x22FFD0;
            int high = curtain == 0 ? 0x6A2CFF : curtain == 1 ? 0xC02CFF : 0xFF3CA8;
            for (int i = 0; i < columns; i++) {
                float az0 = azimuth(i, columns, time, shift);
                float az1 = azimuth(i + 1, columns, time, shift);
                float b0 = base(i, time, curtain);
                float b1 = base(i + 1, time, curtain);
                float h0 = b0 + height(i, time, curtain);
                float h1 = b1 + height(i + 1, time, curtain);
                float m0 = (b0 + h0) * 0.5F - 3;
                float m1 = (b1 + h1) * 0.5F - 3;
                float strong = curtain == 2 ? 0.6F : 1.0F;
                float glow0 = strong * Math.clamp(0.75F + 0.25F * Mth.sin(time * 0.06F + i * 0.5F + shift), 0.0F, 1.0F);
                float glow1 = strong * Math.clamp(0.75F + 0.25F * Mth.sin(time * 0.06F + (i + 1) * 0.5F + shift), 0.0F, 1.0F);
                // Dưới: chân rèm mờ -> giữa sáng xanh.
                quads.add(dir(az0, b0), argb(low, 0.2F), dir(az1, b1), argb(low, 0.2F),
                        dir(az1, m1), argb(low, glow1), dir(az0, m0), argb(low, glow0));
                // Trên: giữa xanh -> đỉnh tím tan dần.
                quads.add(dir(az0, m0), argb(low, glow0), dir(az1, m1), argb(low, glow1),
                        dir(az1, h1), argb(high, 0.25F), dir(az0, h0), argb(high, 0.25F));
                // Ngọn: tím tan dần lên trời.
                quads.add(dir(az0, h0), argb(high, 0.25F), dir(az1, h1), argb(high, 0.25F),
                        dir(az1, h1 + 6), argb(high, 0.0F), dir(az0, h0 + 6), argb(high, 0.0F));
            }
        }
        return upload(quads, "Soulfellow aurora", n -> auroraFans = n);
    }

    private static float azimuth(int i, int columns, float time, float shift) {
        float base = -75.0F + i * (150.0F / columns);
        return base + Mth.sin(time * 0.02F + i * 0.35F + shift) * 4.0F + Mth.sin(time * 0.007F + i * 0.11F) * 6.0F;
    }

    private static float base(int i, float time, int curtain) {
        return 10.0F + curtain * 7.0F + Mth.sin(i * 0.45F + time * 0.015F + curtain) * 2.5F;
    }

    private static float height(int i, float time, int curtain) {
        return 16.0F + Mth.sin(i * 0.6F + time * 0.025F + curtain * 3) * 6.0F + Mth.sin(i * 0.23F - time * 0.01F) * 4.0F;
    }

    private static @Nullable GpuBuffer buildStreaks() {
        Quads quads = new Quads(AmbientWeatherClient.STREAKS.size());
        for (AmbientWeatherClient.Streak s : AmbientWeatherClient.STREAKS) {
            float headAz = s.az + s.dAz * s.age;
            float headEl = s.el + s.dEl * s.age;
            float tailAz = s.az + s.dAz * Math.max(0, s.age - 5);
            float tailEl = s.el + s.dEl * Math.max(0, s.age - 5);
            Vector3f head = dir(headAz, headEl);
            Vector3f tail = dir(tailAz, tailEl);
            Vector3f side = new Vector3f(head).cross(tail);
            if (side.lengthSquared() < 1.0E-6F) {
                continue;
            }
            side.normalize().mul(0.22F);
            float fade = 1.0F - (float) s.age / s.life;
            int bright = argb(0xFFFFFF, 0.95F * fade);
            int dim = argb(0xCFE6FF, 0.0F);
            quads.add(new Vector3f(tail).sub(side), dim, new Vector3f(tail).add(side), dim,
                    new Vector3f(head).add(side), bright, new Vector3f(head).sub(side), bright);
        }
        return upload(quads, "Soulfellow shooting stars", n -> streakFans = n);
    }
}
