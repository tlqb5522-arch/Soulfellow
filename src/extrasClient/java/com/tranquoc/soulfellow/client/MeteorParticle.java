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
    private static final int TRAIL_LIFE = 26;
    private static final int PER_TICK = 5;

    private final boolean trail;
    private final float size;

    private MeteorParticle(ClientLevel level, Vec3 at, boolean trail, float size, int life) {
        super(level, at.x, at.y, at.z, sprite(trail ? "meteor_glow" : "meteor"));
        this.trail = trail;
        this.size = size;
        this.lifetime = life;
        this.hasPhysics = false;
        this.gravity = 0.0F;
        this.quadSize = size;
        this.xd = 0;
        this.yd = 0;
        this.zd = 0;
        if (trail) {
            cool(0.0F);
        }
    }

    private static TextureAtlasSprite sprite(String name) {
        return Minecraft.getInstance().getAtlasManager().getAtlasOrThrow(AtlasIds.PARTICLES).getSprite(Soulfellow.id(name));
    }

    static void head(ClientLevel level, Vec3 start, Vec3 end, int ticks) {
        MeteorParticle head = new MeteorParticle(level, start, false, HEAD_SIZE, ticks);
        Vec3 step = end.subtract(start).scale(1.0 / ticks);
        head.xd = step.x;
        head.yd = step.y;
        head.zd = step.z;
        Minecraft.getInstance().particleEngine.add(head);
    }

    // Rải đuôi trên đoạn vừa bay qua.
    static void trail(ClientLevel level, Vec3 from, Vec3 to, RandomSource random) {
        for (int i = 0; i < PER_TICK; i++) {
            Vec3 at = from.lerp(to, (i + random.nextDouble()) / PER_TICK).add(random.nextGaussian() * 0.18, random.nextGaussian() * 0.18,
                    random.nextGaussian() * 0.18);
            Minecraft.getInstance().particleEngine.add(new MeteorParticle(level, at, true, 1.7F + random.nextFloat() * 0.8F,
                    TRAIL_LIFE - random.nextInt(8)));
        }
    }

    @Override
    public void tick() {
        xo = x;
        yo = y;
        zo = z;
        if (age++ >= lifetime) {
            remove();
            return;
        }
        if (trail) {
            cool((float) age / lifetime);
        } else {
            setPos(x + xd, y + yd, z + zd);
        }
    }

    // Đuôi nguội dần: vàng sáng -> cam -> đỏ sẫm, mờ đi.
    private void cool(float t) {
        setColor(1.0F - 0.35F * t * t, Mth.lerp(Mth.sqrt(t), 0.86F, 0.12F), Mth.lerp(Math.min(1.0F, t * 2.5F), 0.5F, 0.03F));
        setAlpha(0.8F * (1.0F - t));
    }

    @Override
    public float getQuadSize(float partial) {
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
