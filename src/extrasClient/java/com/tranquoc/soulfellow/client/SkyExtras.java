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
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.client.mc.McSky;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.dimension.DimensionType.Skybox;
import org.joml.Matrix4f;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

// Vẽ thêm lên bầu trời Thế giới chính (gọi từ SkyRendererMixin, trong lượt vẽ trời của vanilla):
// cầu vồng (ngược phía mặt trời, bán kính 42 độ), cực quang (rèm sáng xanh tím phía Bắc), sao băng.
// Thiên thạch rơi trong thế giới nên là hạt (MeteorParticle), không vẽ ở đây.
// Hình dựng sẵn ngoài lượt vẽ (prepare), trong lượt vẽ chỉ vẽ ra (render).
// QUAN TRỌNG: mọi màu, độ mờ đều nằm trong ảnh, KHÔNG để ở đỉnh. Gói shader (Iris) tô hình trời không có ảnh bằng đúng màu
// trời, còn hình có ảnh thì bỏ màu đỉnh, chỉ giữ ảnh và màu chung của lượt vẽ.
public final class SkyExtras {
    private static final float R = 100.0F;
    private static final String DIR = "textures/environment/sky/";
    private static final Identifier RAINBOW = Soulfellow.id(DIR + "rainbow.png");
    private static final Identifier AURORA = Soulfellow.id(DIR + "aurora.png");
    private static final Identifier STAR = Soulfellow.id(DIR + "shooting_star.png");
    private static final int AURORA_CURTAINS = 3;

    private static final float STAR_TAIL_TICKS = 8.0F;

    // Một hình vuông đặt trên trời khung hình này.
    private record Sprite(Identifier texture, Matrix4f place, float alpha) {}

    private static final List<Sprite> SPRITES = new ArrayList<>();
    private static @Nullable GpuBuffer square;
    private static @Nullable GpuSampler sampler;

    private static @Nullable GpuBuffer rainbowBuffer;
    private static int rainbowIndices;
    private static int rainbowKey = Integer.MIN_VALUE;
    private static float rainbowAlpha;

    private static @Nullable GpuBuffer auroraBuffer;
    private static int auroraIndices;
    private static long auroraTick = Long.MIN_VALUE;
    private static float auroraAlpha;

    private SkyExtras() {}

    // Trước lượt vẽ trời: dựng lại hình khi cần.
    public static void prepare(SkyRenderState state) {
        rainbowAlpha = 0;
        auroraAlpha = 0;
        SPRITES.clear();
        Minecraft mc = Minecraft.getInstance();
        if (mc.level == null || state.skybox == Skybox.NONE || state.skybox == Skybox.END
                || mc.level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        long tick = mc.level.getGameTime();
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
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
                auroraBuffer = replace(auroraBuffer, buildAurora(tick + partial));
            }
            auroraAlpha = auroraShow;
        }

        if (AmbientWeatherClient.skyExtras() && state.starBrightness > 0.05F) {
            for (AmbientWeatherClient.Streak s : AmbientWeatherClient.STREAKS) {
                shootingStar(s, partial);
            }
        }

        if (rainbowAlpha <= 0 && auroraAlpha <= 0 && SPRITES.isEmpty()) {
            return;
        }
        // Trong lượt vẽ không được tải gì lên GPU: nạp ảnh, xin bộ đệm chỉ số ở đây.
        for (Identifier id : new Identifier[]{RAINBOW, AURORA, STAR}) {
            McSky.loadTexture(id);
        }
        RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS).getBuffer(Math.max(12, Math.max(rainbowIndices, auroraIndices)));
        if (sampler == null) {
            sampler = McSky.linearRepeatSampler();
        }
        if (square == null) {
            Quads quads = new Quads(1);
            quads.add(new Vector3f(-1, 0, -1), 0, 0, new Vector3f(1, 0, -1), 1, 0, new Vector3f(1, 0, 1), 1, 1, new Vector3f(-1, 0, 1), 0, 1);
            square = upload(quads, "Soulfellow sky sprite", n -> {});
        }
    }

    // Trong lượt vẽ trời (sau các lớp trời, trước mặt trời và mặt trăng: lúc này shader coi đây là ảnh trời, không phải mặt trăng).
    public static void render(RenderPass pass) {
        Matrix4f view = RenderSystem.getModelViewMatrixCopy();
        if (rainbowAlpha > 0.01F) {
            draw(pass, RAINBOW, rainbowBuffer, rainbowIndices, view, rainbowAlpha);
        }
        if (auroraAlpha > 0.01F) {
            draw(pass, AURORA, auroraBuffer, auroraIndices, view, auroraAlpha);
        }
        for (Sprite sprite : SPRITES) {
            draw(pass, sprite.texture(), square, 12, new Matrix4f(view).mul(sprite.place()), sprite.alpha());
        }
    }

    private static void draw(RenderPass pass, Identifier texture, @Nullable GpuBuffer buffer, int indices, Matrix4f matrix, float alpha) {
        if (buffer == null || indices == 0) {
            return;
        }
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(matrix, new Vector4f(1.0F, 1.0F, 1.0F, alpha));
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.pushDebugGroup(() -> "Soulfellow sky");
        McSky.usePipeline(pass, McSky.Element.END_SKY);
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        if (McSky.bindTexture(pass, "Sampler0", texture, sampler)) {
            pass.setVertexBuffer(0, buffer.slice());
            pass.setIndexBuffer(quads.getBuffer(indices), quads.type());
            pass.drawIndexed(indices, 1, 0, 0, 0);
        }
        pass.popDebugGroup();
    }

    // ---------- Sao băng ----------

    private static void shootingStar(AmbientWeatherClient.Streak s, float partial) {
        float age = s.age + partial;
        float fade = Math.clamp(1.0F - age / (s.life + 1), 0.0F, 1.0F);
        float back = Math.max(0.0F, age - STAR_TAIL_TICKS);
        // Bừng sáng nhanh, tắt dần về cuối.
        streak(STAR, dir(s.az + s.dAz * back, s.el + s.dEl * back), dir(s.az + s.dAz * age, s.el + s.dEl * age),
                1.0F, Math.min(1.0F, age / 2.0F) * Mth.sqrt(fade));
    }

    // Vệt từ đuôi tới đầu, rộng `half` mỗi bên.
    private static void streak(Identifier texture, Vector3f tail, Vector3f head, float half, float alpha) {
        Vector3f along = new Vector3f(head).sub(tail).mul(0.5F);
        Vector3f side = new Vector3f(head).cross(along);
        if (alpha < 0.01F || side.lengthSquared() < 1.0E-4F) {
            return; // bay thẳng vào mắt: không có vệt
        }
        Sprite sprite = new Sprite(texture, place(side.normalize(half), along, new Vector3f(head).add(tail).mul(0.5F)), alpha);
        SPRITES.add(sprite);
        SPRITES.add(sprite); // chồng hai lớp: gói shader làm tối ảnh trời ban đêm
    }

    // Đặt hình vuông (x: ngang ảnh, z: dọc ảnh, đều từ -1 tới 1) vào mặt phẳng side-along quanh center.
    private static Matrix4f place(Vector3f side, Vector3f along, Vector3f center) {
        Vector3f normal = new Vector3f(side).cross(along).normalize();
        return new Matrix4f(side.x, side.y, side.z, 0, normal.x, normal.y, normal.z, 0, along.x, along.y, along.z, 0,
                center.x, center.y, center.z, 1);
    }

    // ---------- Dựng hình ----------

    // Gom các ô vuông (4 đỉnh kèm tọa độ ảnh) thành bộ đệm; mỗi ô thêm một bản lật mặt nên không phụ thuộc chiều xoay.
    private static final class Quads {
        final float[] data;
        int count;

        Quads(int max) {
            data = new float[max * 20];
        }

        void add(Vector3f a, float au, float av, Vector3f b, float bu, float bv, Vector3f c, float cu, float cv, Vector3f d, float du, float dv) {
            int at = count++ * 20;
            put(at, a, au, av);
            put(at + 5, b, bu, bv);
            put(at + 10, c, cu, cv);
            put(at + 15, d, du, dv);
        }

        private void put(int at, Vector3f p, float u, float v) {
            data[at] = p.x;
            data[at + 1] = p.y;
            data[at + 2] = p.z;
            data[at + 3] = u;
            data[at + 4] = v;
        }
    }

    private static @Nullable GpuBuffer upload(Quads quads, String name, java.util.function.IntConsumer indices) {
        indices.accept(quads.count * 12);
        if (quads.count == 0) {
            return null;
        }
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(quads.count * 8 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int q = 0; q < quads.count; q++) {
                for (int k = 0; k < 4; k++) { // mặt xuôi
                    vertex(builder, quads.data, q * 20 + k * 5);
                }
                for (int k = 3; k >= 0; k--) { // mặt ngược
                    vertex(builder, quads.data, q * 20 + k * 5);
                }
            }
            try (MeshData mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> name, 40, mesh.vertexBuffer());
            }
        }
    }

    private static void vertex(BufferBuilder builder, float[] data, int at) {
        builder.addVertex(data[at], data[at + 1], data[at + 2]).setUv(data[at + 3], data[at + 4]).setColor(0xFFFFFFFF);
    }

    private static @Nullable GpuBuffer replace(@Nullable GpuBuffer old, @Nullable GpuBuffer fresh) {
        if (old != null) {
            old.close();
        }
        return fresh;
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
        int segments = 60;
        float outer = 42.8F * Mth.DEG_TO_RAD;
        float inner = 39.2F * Mth.DEG_TO_RAD;
        Quads quads = new Quads(segments);
        for (int s = 0; s < segments; s++) {
            float t0 = s * Mth.TWO_PI / segments;
            float t1 = (s + 1) * Mth.TWO_PI / segments;
            Vector3f a = ring(anti, u, v, outer, t0);
            Vector3f b = ring(anti, u, v, outer, t1);
            if (a.y < -5 && b.y < -5) {
                continue; // dưới đường chân trời
            }
            quads.add(a, 0.5F, 0.01F, b, 0.5F, 0.01F, ring(anti, u, v, inner, t1), 0.5F, 0.99F, ring(anti, u, v, inner, t0), 0.5F, 0.99F);
        }
        return upload(quads, "Soulfellow rainbow", n -> rainbowIndices = n);
    }

    private static Vector3f ring(Vector3f axis, Vector3f u, Vector3f v, float radius, float theta) {
        float c = Mth.cos(radius);
        float s = Mth.sin(radius);
        return new Vector3f(axis).mul(c)
                .add(new Vector3f(u).mul(Mth.cos(theta) * s))
                .add(new Vector3f(v).mul(Mth.sin(theta) * s))
                .normalize().mul(R);
    }

    // Ảnh cực quang: mỗi rèm một ô ngang, trong ô thì trái mờ, phải sáng; trên là ngọn tím, dưới là chân xanh.
    private static @Nullable GpuBuffer buildAurora(float time) {
        int columns = 30;
        Quads quads = new Quads(AURORA_CURTAINS * columns * 3);
        for (int curtain = 0; curtain < AURORA_CURTAINS; curtain++) {
            float shift = curtain * 2.1F;
            for (int i = 0; i < columns; i++) {
                float az0 = azimuth(i, columns, time, shift);
                float az1 = azimuth(i + 1, columns, time, shift);
                float b0 = base(i, time, curtain);
                float b1 = base(i + 1, time, curtain);
                float h0 = b0 + height(i, time, curtain);
                float h1 = b1 + height(i + 1, time, curtain);
                float u0 = glow(i, time, shift, curtain);
                float u1 = glow(i + 1, time, shift, curtain);
                float[] e0 = {b0, (b0 + h0) * 0.5F - 3, h0, h0 + 6};
                float[] e1 = {b1, (b1 + h1) * 0.5F - 3, h1, h1 + 6};
                float[] v = {0.995F, 0.6F, 0.2F, 0.005F};
                for (int k = 0; k < 3; k++) { // chân, thân, ngọn
                    quads.add(dir(az0, e0[k]), u0, v[k], dir(az1, e1[k]), u1, v[k],
                            dir(az1, e1[k + 1]), u1, v[k + 1], dir(az0, e0[k + 1]), u0, v[k + 1]);
                }
            }
        }
        return upload(quads, "Soulfellow aurora", n -> auroraIndices = n);
    }

    private static float glow(int i, float time, float shift, int curtain) {
        float glow = 0.75F + 0.25F * Mth.sin(time * 0.06F + i * 0.5F + shift);
        return (curtain + Math.clamp(glow, 0.03F, 0.97F)) / AURORA_CURTAINS;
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
}
