package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.particle.SingleQuadParticle;
import net.minecraft.client.renderer.texture.TextureAtlasSprite;
import net.minecraft.data.AtlasIds;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.phys.Vec3;

// Quả cầu lửa của thiên thạch và đuôi của nó. Là hạt trong thế giới (không vẽ lên trời) nên núi che được, mây của gói shader
// không che mất. Ảnh ở textures/particle, game tự gom vào bộ ảnh hạt nên không phải đăng ký loại hạt mới.
final class MeteorParticle extends SingleQuadParticle {
    private static final float HEAD_SIZE = 4.0F; // khối, nửa cạnh (lõi sáng chừng 1/3)
    private static final int TRAIL_LIFE = 24;
    private static final int PER_TICK = 8;

    private final boolean trail;
    private final float size;
    private final Vec3 step;
    // Chỗ thật trong thế giới. Ở xa thì vẽ gần lại, nhỏ theo đúng tỉ lệ (nhìn y hệt), kẻo sương xa của game và gói shader nuốt mất.
    private Vec3 real;
    private float shrink = 1.0F;
    private float oldShrink = 1.0F;

    private MeteorParticle(ClientLevel level, Vec3 at, Vec3 step, boolean trail, float size, int life) {
        super(level, at.x, at.y, at.z, sprite(trail ? "meteor_glow" : "meteor"));
        this.trail = trail;
        this.size = size;
        this.lifetime = life;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.quadSize = size;
        this.step = step;
        this.real = at;
        approach();
        xo = x;
        yo = y;
        zo = z;
        oldShrink = shrink;
        if (trail) {
            cool(0.0F);
        }
    }

    private static TextureAtlasSprite sprite(String name) {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(Soulfellow.id(name));
    }

    static void head(ClientLevel level, Vec3 start, Vec3 end, int ticks) {
        Minecraft.getInstance().particleEngine.add(
                new MeteorParticle(level, start, end.subtract(start).scale(1.0 / ticks), false, HEAD_SIZE, ticks));
    }

    private void approach() {
        Minecraft mc = Minecraft.getInstance();
        Vec3 eye = mc.gameRenderer.mainCamera().position();
        double far = Math.max(48.0, mc.options.getEffectiveRenderDistance() * 16 * 0.55);
        double distance = real.distanceTo(eye);
        shrink = distance <= far ? 1.0F : (float) (far / distance);
        Vec3 shown = eye.lerp(real, shrink);
        setPos(shown.x, shown.y, shown.z);
    }

    // Rải đuôi trên đoạn vừa bay qua.
    static void trail(ClientLevel level, Vec3 from, Vec3 to, RandomSource random) {
        for (int i = 0; i < PER_TICK; i++) {
            Vec3 at = from.lerp(to, (i + 0.5) / PER_TICK).add(random.nextGaussian() * 0.15, random.nextGaussian() * 0.15,
                    random.nextGaussian() * 0.15);
            Minecraft.getInstance().particleEngine.add(new MeteorParticle(level, at, Vec3.ZERO, true, 2.2F + random.nextFloat() * 0.5F,
                    TRAIL_LIFE - random.nextInt(4)));
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        oldShrink = shrink;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        real = real.add(step);
        approach();
        if (trail) {
            cool((float) age / lifetime);
        }
    }

    // Đuôi nguội dần: vàng sáng -> cam -> đỏ sẫm, mờ đi.
    private void cool(float t) {
        setColor(1.0F - 0.35F * t * t, Mth.lerp(Mth.sqrt(t), 0.86F, 0.12F), Mth.lerp(Math.min(1.0F, t * 2.5F), 0.5F, 0.03F));
        setAlpha(0.8F * (1.0F - t));
    }

    @Override
    public float getQuadSize(float partial) {
        float size = this.size * Mth.lerp(partial, oldShrink, shrink);
        if (!trail) {
            return size * (0.94F + 0.06F * Mth.sin((age + partial) * 2.3F)); // lửa phập phồng
        }
        return size * (1.0F - 0.7F * Math.min(1.0F, (age + partial) / lifetime));
    }

    @Override
    protected int getLightCoords(float partial) {
        return 0xF000F0; // tự sáng
    }

    @Override
    protected Layer getLayer() {
        return Layer.TRANSLUCENT;
    }
}
