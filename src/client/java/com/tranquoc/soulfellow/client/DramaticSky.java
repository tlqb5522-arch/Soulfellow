package com.tranquoc.soulfellow.client;

import com.mojang.blaze3d.systems.RenderSystem;
import com.mojang.blaze3d.vertex.BufferBuilder;
import com.mojang.blaze3d.vertex.ByteBufferBuilder;
import com.mojang.blaze3d.vertex.DefaultVertexFormat;
import com.mojang.blaze3d.vertex.MeshData;
import com.mojang.blaze3d.vertex.PoseStack;
import com.mojang.renderpearl.api.buffers.GpuBuffer;
import com.mojang.renderpearl.api.buffers.GpuBufferSlice;
import com.mojang.renderpearl.api.commands.RenderPass;
import com.mojang.renderpearl.api.pipeline.PrimitiveTopology;
import com.mojang.renderpearl.api.textures.FilterMode;
import com.mojang.renderpearl.api.textures.GpuSampler;
import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.renderer.SkyRenderer;
import net.minecraft.client.renderer.pipeline.RenderPipelines;
import net.minecraft.client.renderer.state.level.SkyRenderState;
import net.minecraft.client.renderer.texture.TextureHandle;
import net.minecraft.resources.Identifier;
import net.minecraft.util.Mth;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.MoonPhase;
import net.minecraft.world.level.dimension.DimensionType.Skybox;
import org.joml.Matrix4f;
import org.joml.Matrix4fStack;
import org.joml.Vector3f;
import org.joml.Vector4f;
import org.jspecify.annotations.Nullable;

// Bầu trời kiểu "Dramatic Skys" (ảnh tự vẽ của mod, assets/soulfellow/textures/environment/sky/*.png):
// quả cầu trời gắn ảnh toàn cảnh (equirectangular) vẽ bằng pipeline trời END_SKY (26.4: RenderPipelines.sky) (ảnh x màu, pha trong suốt).
// - Ngày / hoàng hôn / giông: ảnh nửa trên (tới -11,25 độ), mờ dần sát chân trời để hòa vào sương vanilla.
//   Hoàng hôn xoay về phía mặt trời (Đông buổi sáng, Tây buổi chiều).
// - Đêm: cả bầu trời (Dải Ngân Hà, sao), xoay theo sao vanilla.
// - Mặt trăng: thay mặt trăng vanilla (cùng vị trí, cùng tuần trăng) bằng ảnh có biển, miệng núi lửa, mặt tối che sao.
// - Quầng sáng quanh mặt trời.
// Tự tắt khi bật gói tài nguyên bầu trời khác (ambient.dramaticSky = auto), ngoài Thế giới chính, trong sương dày.
public final class DramaticSky {
    private static final String DIR = "textures/environment/sky/";
    private static final Identifier DAY = Soulfellow.id(DIR + "sky_day.png");
    private static final Identifier SUNSET = Soulfellow.id(DIR + "sky_sunset.png");
    private static final Identifier NIGHT = Soulfellow.id(DIR + "sky_night.png");
    private static final Identifier STORM = Soulfellow.id(DIR + "sky_storm.png");
    private static final Identifier MOON = Soulfellow.id(DIR + "moon_phases.png");
    private static final Identifier SUN_GLOW = Soulfellow.id(DIR + "sun_glow.png");
    private static final Identifier SUN = Soulfellow.id(DIR + "sun.png");
    private static final Identifier CLOUDY = Soulfellow.id(DIR + "sky_cloudy.png");

    private static final float RADIUS = 300.0F;      // sau mặt trời, mặt trăng, sao (100)
    private static final float TOP_LOW_DEG = -11.25F; // ảnh nửa trên: hàng cuối ứng với độ cao này
    private static final int AZ_STEPS = 64;
    private static final int EL_STEPS = 32;
    private static final float MOON_SCALE = 21.0F;   // đĩa trăng chiếm 62% ô ảnh: chừng 8 độ, còn lại là quầng sáng
    private static final float SUN_SCALE = 40.0F;    // như vanilla; đĩa mặt trời 20% ô ảnh, còn lại là quầng
    private static final float GLOW_SCALE = 60.0F;

    private static @Nullable GpuBuffer topSphere;
    private static int topIndices;
    private static @Nullable GpuBuffer fullSphere;
    private static int fullIndices;
    private static @Nullable GpuBuffer moonQuads;
    private static @Nullable GpuBuffer glowQuad;
    private static @Nullable GpuSampler sampler;
    private static boolean failed;
    private static final java.util.Map<Identifier, TextureHandle> textures = new java.util.HashMap<>();

    // Trạng thái khung hình này (prepare).
    private static boolean active;
    private static float thunder;
    private static float fogDim = 1.0F;
    // Độ dày mây ban ngày (0 = mây thưa của ảnh ngày, 1 = lớp mây dày phủ gần kín), đổi dần theo thời gian.
    private static float cloudiness = -1.0F;

    private DramaticSky() {}

    // ---------- Bật / tắt ----------

    // Gọi ở đầu SkyRenderer.prepare (26.4: trước khi mở lượt vẽ; render nhận lượt vẽ đã mở sẵn).
    public static void prepare(SkyRenderState state) {
        active = false;
        Minecraft mc = Minecraft.getInstance();
        if (failed || mc.level == null || state.skybox != Skybox.OVERWORLD || mc.level.dimension() != Level.OVERWORLD
                || !AmbientWeatherClient.dramaticSky()) {
            return;
        }
        if (topSphere == null && (!texturesPresent(mc) || !build())) {
            return;
        }
        // Nạp ảnh và xin bộ đệm chỉ số đủ lớn ở đây, TRƯỚC lượt vẽ trời: trong lượt vẽ không được tải gì lên GPU
        // ("Close the existing render pass before performing additional commands").
        for (Identifier id : new Identifier[]{DAY, CLOUDY, SUNSET, NIGHT, STORM, MOON, SUN_GLOW, SUN}) {
            textures.put(id, mc.getTextureManager().getTexture(id)); // lấy lại mỗi khung (F3+T nạp lại ảnh)
        }
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        quads.getBuffer(Math.max(fullIndices, topIndices));
        float partial = mc.getDeltaTracker().getGameTimeDeltaPartialTick(false);
        thunder = mc.level.getThunderLevel(partial);
        float target = cloudinessAt(mc.level.getGameTime() + partial);
        if (AmbientWeatherClient.overcastDay()) {
            target = Math.max(target, 0.8F); // nồm ẩm, mưa phùn: trời nhiều mây
        }
        target = Math.max(target, mc.level.getRainLevel(partial)); // sắp mưa / đang mưa: mây kéo đến
        cloudiness = cloudiness < 0.0F ? target : cloudiness + (target - cloudiness) * 0.01F;
        // Sương dày (bão cát, bão tuyết, sương mù sáng sớm...): trời của mod nhạt đi theo, khỏi lộ mây sau màn sương.
        fogDim = 1.0F - Math.clamp(Math.max(ExtremeWeatherClient.fogAmount(), AmbientWeatherClient.fogAmount()), 0.0F, 1.0F);
        active = true;
    }

    // Độ dày mây theo giờ game (giống nhau ở mọi máy): mỗi chặng ~7,5 phút một giá trị ngẫu nhiên, nối mượt.
    // Khoảng 35% thời gian trời thưa mây, 10% gần kín, còn lại mây vừa.
    static float cloudinessAt(double gameTime) {
        double x = gameTime / 9000.0;
        long i = (long) Math.floor(x);
        float f = smooth(0.0F, 1.0F, (float) (x - i));
        float v = Mth.lerp(f, hash01(i), hash01(i + 1));
        return smooth(0.35F, 0.9F, v);
    }

    private static float hash01(long i) {
        long h = i * 0x9E3779B97F4A7C15L + 0x632BE59BD9B4E019L;
        h = (h ^ (h >>> 30)) * 0xBF58476D1CE4E5B9L;
        h = (h ^ (h >>> 27)) * 0x94D049BB133111EBL;
        h ^= h >>> 31;
        return (h >>> 40) / (float) (1L << 24);
    }

    public static boolean active() {
        return active;
    }

    // ---------- Vẽ ----------

    // Gọi ở đầu renderSunMoonAndStars: các lớp trời (trước mặt trời, mặt trăng, sao vanilla).
    public static void renderLayers(RenderPass pass, float sunAngle, float starAngle, float rainBrightness, float starBrightness) {
        if (!active) {
            return;
        }
        float rain = 1.0F - rainBrightness;
        float sunY = Mth.cos(sunAngle);              // độ cao mặt trời (1 = giữa trưa, -1 = nửa đêm)
        float day = smooth(-0.05F, 0.3F, sunY);
        float dusk = (float) Math.exp(-(sunY * sunY) / (0.2F * 0.2F));
        float night = 1.0F - smooth(-0.3F, 0.02F, sunY);
        float light = 0.12F + 0.88F * smooth(-0.2F, 0.35F, sunY); // trời giông về đêm thì tối

        Matrix4f view = RenderSystem.getModelViewMatrixCopy();

        // Đêm: xoay cùng sao vanilla (Y -90, X theo starAngle).
        float nightAlpha = night * (1.0F - rain) * Math.clamp(starBrightness * 2.0F, 0.0F, 1.0F) * fogDim;
        if (nightAlpha > 0.01F) {
            Matrix4f m = new Matrix4f(view).rotateY(-Mth.HALF_PI).rotateX(starAngle);
            draw(pass, NIGHT, fullSphere, fullIndices, m, 1.0F, 1.0F, 1.0F, nightAlpha);
        }
        float dayAlpha = day * (1.0F - 0.9F * rain) * fogDim;
        if (dayAlpha > 0.01F) {
            draw(pass, DAY, topSphere, topIndices, view, 1.0F, 1.0F, 1.0F, dayAlpha);
        }
        float cloudyAlpha = dayAlpha * cloudiness;
        if (cloudyAlpha > 0.01F) { // lớp mây dày phủ lên trời ngày
            draw(pass, CLOUDY, topSphere, topIndices, view, light, light, light, cloudyAlpha);
        }
        float duskAlpha = dusk * (1.0F - 0.85F * rain) * fogDim;
        if (duskAlpha > 0.01F) {
            // Ảnh hoàng hôn vẽ mặt trời ở hướng Đông (+X). Mặt trời ở x = -sin(sunAngle): chiều thì quay sang Tây.
            Matrix4f m = Mth.sin(sunAngle) > 0.0F ? new Matrix4f(view).rotateY(Mth.PI) : view;
            draw(pass, SUNSET, topSphere, topIndices, m, 1.0F, 1.0F, 1.0F, duskAlpha);
        }
        float stormAlpha = rain * (0.6F + 0.4F * thunder) * fogDim;
        if (stormAlpha > 0.01F) {
            // Không làm tối thêm theo sấm (trời vanilla khi giông đã tối sẵn), để vẫn thấy rõ khối mây.
            float b = Math.max(light, 0.2F) * (1.0F - 0.1F * thunder);
            draw(pass, STORM, topSphere, topIndices, view, b, b, b * 1.03F, stormAlpha);
        }
    }

    // Gọi ở đầu renderSun (poseStack đã xoay theo mặt trời): quầng sáng rộng + mặt trời mới. true = bỏ mặt trời vanilla.
    public static boolean renderSun(RenderPass pass, float rainBrightness, PoseStack poseStack) {
        if (!active || glowQuad == null) {
            return false;
        }
        float alpha = rainBrightness * fogDim;
        if (alpha > 0.01F) {
            drawQuad(pass, SUN_GLOW, glowQuad, 0, celestial(poseStack, 100.0F, GLOW_SCALE), 0.75F * alpha);
            drawQuad(pass, SUN, glowQuad, 0, celestial(poseStack, 99.0F, SUN_SCALE), alpha);
        }
        return true;
    }

    // Ẩn mây khối vanilla (CloudRendererMixin) khi trời mới đang vẽ ở Thế giới chính.
    public static boolean hidesVanillaClouds() {
        return active && com.tranquoc.soulfellow.config.SoulfellowConfig.get().ambient.hideVanillaClouds;
    }

    // Gọi ở đầu renderMoon (poseStack đã xoay theo mặt trăng). true = đã vẽ, bỏ mặt trăng vanilla.
    public static boolean renderMoon(RenderPass pass, MoonPhase phase, float rainBrightness, PoseStack poseStack) {
        if (!active || moonQuads == null) {
            return false;
        }
        float alpha = rainBrightness * fogDim;
        if (alpha > 0.01F) {
            Matrix4f m = celestial(poseStack, 100.0F, MOON_SCALE);
            drawQuad(pass, MOON, moonQuads, Math.floorMod(phase.index(), 8) * 4, m, alpha);
        }
        return true;
    }

    // Giống SkyRenderer.applyCelestialBodyTransform.
    private static Matrix4f celestial(PoseStack poseStack, float height, float scale) {
        Matrix4fStack stack = RenderSystem.getModelViewStack();
        stack.pushMatrix();
        stack.mul(poseStack.last().pose());
        stack.translate(0.0F, height, 0.0F);
        stack.scale(scale, 1.0F, scale);
        Matrix4f m = new Matrix4f(stack);
        stack.popMatrix();
        return m;
    }

    private static void draw(RenderPass pass, Identifier texture, @Nullable GpuBuffer buffer, int indices, Matrix4f matrix,
                             float r, float g, float b, float a) {
        if (buffer == null) {
            return;
        }
        TextureHandle tex = textures.get(texture);
        if (tex == null) {
            return;
        }
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(matrix, new Vector4f(r, g, b, a));
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.pushDebugGroup(() -> "Soulfellow dramatic sky");
        pass.setPipeline(RenderSystem.getCompiledPipeline(
                RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.END_SKY)), pass.activeSubpass()));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        pass.setUniform("Sampler0", tex.textureView(), sampler);
        pass.setVertexBuffer(0, buffer.slice());
        pass.setIndexBuffer(quads.getBuffer(indices), quads.type());
        pass.drawIndexed(indices, 1, 0, 0, 0);
        pass.popDebugGroup();
    }

    private static void drawQuad(RenderPass pass, Identifier texture, GpuBuffer buffer, int baseVertex, Matrix4f matrix, float alpha) {
        TextureHandle tex = textures.get(texture);
        if (tex == null) {
            return;
        }
        GpuBufferSlice transforms = RenderSystem.getDynamicUniforms().writeTransform(matrix, new Vector4f(1.0F, 1.0F, 1.0F, alpha));
        RenderSystem.AutoStorageIndexBuffer quads = RenderSystem.getSequentialBuffer(PrimitiveTopology.QUADS);
        pass.pushDebugGroup(() -> "Soulfellow sky body");
        pass.setPipeline(RenderSystem.getCompiledPipeline(
                RenderPipelines.sky(new RenderPipelines.SkyParameters(SkyRenderer.SkyElement.END_SKY)), pass.activeSubpass()));
        RenderSystem.bindDefaultUniforms(pass);
        pass.setUniform("DynamicTransforms", transforms);
        pass.setUniform("Sampler0", tex.textureView(), sampler);
        pass.setVertexBuffer(0, buffer.slice());
        pass.setIndexBuffer(quads.getBuffer(6), quads.type());
        pass.drawIndexed(6, 1, 0, baseVertex, 0);
        pass.popDebugGroup();
    }

    // Đủ 6 ảnh trong gói tài nguyên không; thiếu thì ghi log tên ảnh và để trời vanilla (khỏi vẽ ô cờ tím đen).
    private static boolean texturesPresent(Minecraft mc) {
        boolean ok = true;
        for (Identifier id : new Identifier[]{DAY, CLOUDY, SUNSET, NIGHT, STORM, MOON, SUN_GLOW, SUN}) {
            if (mc.getResourceManager().getResource(id).isEmpty()) {
                Soulfellow.LOGGER.error("[Sky] Missing sky texture {}, using vanilla sky", id);
                ok = false;
            }
        }
        if (!ok) {
            failed = true;
        } else {
            Soulfellow.LOGGER.info("[Sky] Dramatic sky textures found");
        }
        return ok;
    }

    // ---------- Dựng hình (một lần) ----------

    private static boolean build() {
        try {
            sampler = RenderSystem.getSamplerCache().getRepeat(FilterMode.LINEAR);
            topSphere = sphere("Soulfellow sky (top)", 90.0F, TOP_LOW_DEG, n -> topIndices = n);
            fullSphere = sphere("Soulfellow sky (full)", 90.0F, -90.0F, n -> fullIndices = n);
            moonQuads = moonPhases();
            glowQuad = flatQuad("Soulfellow sun glow", 0.0F, 0.0F, 1.0F, 1.0F);
            return true;
        } catch (RuntimeException e) {
            failed = true; // không vẽ được thì để trời vanilla
            Soulfellow.LOGGER.error("[Sky] Could not build dramatic sky, falling back to vanilla", e);
            return false;
        }
    }

    // Quả cầu từ độ cao `top` xuống `bottom`; v = 0 ở `top`, 1 ở `bottom`; u theo phương vị (0 = Bắc, 0,25 = Đông).
    // Mặt quay vào trong (ngược chiều kim đồng hồ khi nhìn từ tâm).
    private static GpuBuffer sphere(String name, float top, float bottom, java.util.function.IntConsumer indexCount) {
        int quads = AZ_STEPS * EL_STEPS;
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(quads * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int j = 0; j < EL_STEPS; j++) {
                float v0 = (float) j / EL_STEPS;
                float v1 = (float) (j + 1) / EL_STEPS;
                float e0 = Mth.lerp(v0, top, bottom);
                float e1 = Mth.lerp(v1, top, bottom);
                for (int i = 0; i < AZ_STEPS; i++) {
                    float u0 = (float) i / AZ_STEPS;
                    float u1 = (float) (i + 1) / AZ_STEPS;
                    Vector3f a = dir(u0, e0);
                    Vector3f b = dir(u1, e0);
                    Vector3f c = dir(u1, e1);
                    Vector3f d = dir(u0, e1);
                    if (facesCenter(a, b, c, d)) { // mặt trước khi nhìn từ trong; không thì đảo thứ tự
                        put(builder, a, u0, v0); put(builder, b, u1, v0); put(builder, c, u1, v1); put(builder, d, u0, v1);
                    } else {
                        put(builder, d, u0, v1); put(builder, c, u1, v1); put(builder, b, u1, v0); put(builder, a, u0, v0);
                    }
                }
            }
            try (MeshData mesh = builder.buildOrThrow()) {
                indexCount.accept(mesh.drawState().indexCount());
                return RenderSystem.getDevice().createBuffer(() -> name, 40, mesh.vertexBuffer());
            }
        }
    }

    // Tứ giác a-b-c-d nhìn từ tâm có ngược chiều kim đồng hồ không (pháp tuyến theo thứ tự hướng về tâm).
    private static boolean facesCenter(Vector3f a, Vector3f b, Vector3f c, Vector3f d) {
        Vector3f center = new Vector3f(a).add(b).add(c).add(d).mul(0.25F);
        Vector3f n = new Vector3f(c).sub(a).cross(new Vector3f(d).sub(b)); // pháp tuyến theo hai đường chéo
        return n.dot(center) < 0.0F;
    }

    private static Vector3f dir(float u, float elDeg) {
        float az = u * Mth.TWO_PI;
        float el = elDeg * Mth.DEG_TO_RAD;
        return new Vector3f(Mth.sin(az) * Mth.cos(el), Mth.sin(el), -Mth.cos(az) * Mth.cos(el)).mul(RADIUS);
    }

    private static void put(BufferBuilder builder, Vector3f p, float u, float v) {
        builder.addVertex(p.x, p.y, p.z).setUv(u, v).setColor(0xFFFFFFFF);
    }

    // 8 tuần trăng trong ảnh 4 x 2 ô (0 = trăng tròn, như MoonPhase.index()). Lật UV giống vanilla.
    private static GpuBuffer moonPhases() {
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(8 * 4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            for (int i = 0; i < 8; i++) {
                float u0 = (i % 4) / 4.0F;
                float u1 = u0 + 0.25F;
                float v0 = (i / 4) / 2.0F;
                float v1 = v0 + 0.5F;
                builder.addVertex(-1.0F, 0.0F, -1.0F).setUv(u1, v1).setColor(0xFFFFFFFF);
                builder.addVertex(1.0F, 0.0F, -1.0F).setUv(u0, v1).setColor(0xFFFFFFFF);
                builder.addVertex(1.0F, 0.0F, 1.0F).setUv(u0, v0).setColor(0xFFFFFFFF);
                builder.addVertex(-1.0F, 0.0F, 1.0F).setUv(u1, v0).setColor(0xFFFFFFFF);
            }
            try (MeshData mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> "Soulfellow moon phases", 40, mesh.vertexBuffer());
            }
        }
    }

    private static GpuBuffer flatQuad(String name, float u0, float v0, float u1, float v1) {
        try (ByteBufferBuilder bytes = ByteBufferBuilder.exactlySized(4 * DefaultVertexFormat.POSITION_TEX_COLOR.getVertexSize())) {
            BufferBuilder builder = new BufferBuilder(bytes, PrimitiveTopology.QUADS, DefaultVertexFormat.POSITION_TEX_COLOR);
            builder.addVertex(-1.0F, 0.0F, -1.0F).setUv(u0, v0).setColor(0xFFFFFFFF);
            builder.addVertex(1.0F, 0.0F, -1.0F).setUv(u1, v0).setColor(0xFFFFFFFF);
            builder.addVertex(1.0F, 0.0F, 1.0F).setUv(u1, v1).setColor(0xFFFFFFFF);
            builder.addVertex(-1.0F, 0.0F, 1.0F).setUv(u0, v1).setColor(0xFFFFFFFF);
            try (MeshData mesh = builder.buildOrThrow()) {
                return RenderSystem.getDevice().createBuffer(() -> name, 40, mesh.vertexBuffer());
            }
        }
    }

    private static float smooth(float a, float b, float x) {
        float t = Math.clamp((x - a) / (b - a), 0.0F, 1.0F);
        return t * t * (3.0F - 2.0F * t);
    }
}
