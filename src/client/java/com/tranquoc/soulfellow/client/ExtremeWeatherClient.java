package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.network.ExtremeWeatherPayload;
import com.tranquoc.soulfellow.weather.ExtremeWeather;
import com.tranquoc.soulfellow.weather.ExtremeWeather.Kind;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.particles.BlockParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

// Client: thời tiết cực đoan nhìn và nghe thấy. Sương dày đổi màu (bão cát vàng, bão tuyết trắng), hạt cát / tuyết /
// đá bay theo gió, tiếng gió; gió lốc là cột mây xoáy thấy từ xa, người chơi tới gần bị hút và nhấc lên.
// Sương nhạt dần khi vào trong nhà (theo ánh sáng trời chỗ mắt).
public final class ExtremeWeatherClient {
    private static Kind kind = Kind.NONE;
    private static float fog;
    private static int fogColor = 0xFFFFFF;
    private static float fogEnd = 200.0F;
    // Tâm gió lốc: server gửi mỗi giây, client đi tiếp theo vận tốc ước được cho mượt.
    private static double serverX;
    private static double serverZ;
    private static int sinceUpdate;
    private static double cx;
    private static double cz;
    private static double vx;
    private static double vz;

    private ExtremeWeatherClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(ExtremeWeatherPayload.TYPE, (payload, context) -> receive(payload));
        ClientTickEvents.END_CLIENT_TICK.register(ExtremeWeatherClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
    }

    private static void reset() {
        kind = Kind.NONE;
        fog = 0.0F;
    }

    private static void receive(ExtremeWeatherPayload payload) {
        Kind next = Kind.byId(payload.kind());
        if (next == Kind.TORNADO) {
            if (kind == Kind.TORNADO) {
                vx = (payload.x() - serverX) / Math.max(1, sinceUpdate);
                vz = (payload.z() - serverZ) / Math.max(1, sinceUpdate);
            } else {
                cx = payload.x();
                cz = payload.z();
                vx = 0;
                vz = 0;
            }
            serverX = payload.x();
            serverZ = payload.z();
            sinceUpdate = 0;
        }
        kind = next;
    }

    public static Kind kind() {
        return kind;
    }

    // ---------- Mỗi tick ----------

    private static void tick(Minecraft client) {
        ClientLevel level = client.level;
        LocalPlayer player = client.player;
        if (level == null || player == null) {
            reset();
            return;
        }
        if (client.isPaused()) {
            return;
        }
        if (kind == Kind.TORNADO) {
            sinceUpdate++;
            cx += vx;
            cz += vz;
            cx += (serverX + vx * sinceUpdate - cx) * 0.1;
            cz += (serverZ + vz * sinceUpdate - cz) * 0.1;
        }
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        float target = fogTarget(level, player, eye);
        fog += (target - fog) * 0.02F;
        if (fog < 0.002F && target == 0.0F) {
            fog = 0.0F;
        }
        RandomSource random = level.getRandom();
        switch (kind) {
            case SANDSTORM, BLIZZARD, HAIL -> weatherParticles(level, player, random);
            case TORNADO -> tornado(level, player, random);
            default -> {
            }
        }
        if ((kind == Kind.SANDSTORM || kind == Kind.BLIZZARD) && fog > 0.3F && level.getGameTime() % 60 == 0) {
            level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER,
                    0.35F * fog, 0.5F, false); // tiếng gió rít
        }
    }

    // Độ dày sương mong muốn ở chỗ mắt (0..1), kèm màu và tầm nhìn của loại đang có.
    private static float fogTarget(ClientLevel level, LocalPlayer player, BlockPos eye) {
        float strength;
        switch (kind) {
            case SANDSTORM -> {
                strength = ExtremeWeather.isSandy(level, eye) ? 1.0F : 0.0F;
                fogColor = 0xC9A26B;
                fogEnd = 12.0F;
            }
            case BLIZZARD -> {
                strength = level.precipitationAt(eye) == Biome.Precipitation.SNOW ? 1.0F : 0.0F;
                fogColor = 0xD8E2EA;
                fogEnd = 16.0F;
            }
            case HAIL -> {
                strength = level.precipitationAt(eye) == Biome.Precipitation.RAIN ? 0.4F : 0.0F;
                fogColor = 0x9AA4AE;
                fogEnd = 48.0F;
            }
            case HEATWAVE -> {
                strength = level.isDarkOutside() ? 0.0F : 0.3F;
                fogColor = 0xE8D2A0;
                fogEnd = 120.0F;
            }
            case TORNADO -> {
                double dist = Math.hypot(player.getX() - cx, player.getZ() - cz);
                strength = (float) Math.max(0.0, 1.0 - dist / 48.0) * 0.6F;
                fogColor = 0x7D7F80;
                fogEnd = 40.0F;
            }
            default -> strength = 0.0F;
        }
        if (strength <= 0.0F) {
            return 0.0F;
        }
        return strength * level.getBrightness(LightLayer.SKY, eye) / 15.0F; // trong nhà nhạt đi
    }

    private static Vec3 wind(ClientLevel level) {
        long day = level.getGameTime() / 24000L;
        double angle = Math.floorMod(day * 2654435761L, 360L) * Mth.DEG_TO_RAD; // mỗi ngày gió một hướng
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    private static void weatherParticles(ClientLevel level, LocalPlayer player, RandomSource random) {
        if (fog < 0.05F) {
            return;
        }
        Vec3 wind = wind(level);
        int count = switch (kind) {
            case SANDSTORM -> 14;
            case BLIZZARD -> 10;
            default -> 8;
        };
        int n = Math.round(count * fog / (kind == Kind.HAIL ? 0.4F : 1.0F));
        for (int i = 0; i < n; i++) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 14;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 14;
            double y = player.getEyeY() + random.nextDouble() * 8 - 3;
            if (!level.canSeeSky(BlockPos.containing(x, y, z))) {
                continue;
            }
            switch (kind) {
                case SANDSTORM -> {
                    int color = random.nextBoolean() ? 0xD9B98A : 0xC29A5E;
                    // Hạt bụi tự giảm vận tốc còn 1/10 nên đẩy mạnh tay.
                    level.addParticle(new DustParticleOptions(color, 1.8F), x, y, z, wind.x * 5.0, -0.2, wind.z * 5.0);
                }
                case BLIZZARD -> level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, wind.x * 0.4, -0.12, wind.z * 0.4);
                case HAIL -> level.addParticle(ParticleTypes.ITEM_SNOWBALL, x, y + 4, z, wind.x * 0.05, -1.0, wind.z * 0.05);
                default -> {
                }
            }
        }
        if (kind == Kind.HAIL && fog > 0.1F && level.getGameTime() % 4 == 0) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 6;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 6;
            double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            level.playLocalSound(x, y, z, SoundEvents.SNOW_HIT, SoundSource.WEATHER, 0.35F, 1.8F, false); // lộp độp
        }
    }

    private static void tornado(ClientLevel level, LocalPlayer player, RandomSource random) {
        BlockPos column = BlockPos.containing(cx, player.getY(), cz);
        double dist = Math.hypot(player.getX() - cx, player.getZ() - cz);
        if (dist > 192.0 || !level.hasChunkAt(column)) {
            return;
        }
        double ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ());
        long time = level.getGameTime();
        // Cột mây xoáy, loe dần lên trên.
        for (int i = 0; i < 30; i++) {
            double h = random.nextDouble() * ExtremeWeather.TORNADO_HEIGHT * 1.2;
            double radius = 0.6 + h * 0.2 + random.nextDouble() * 0.6;
            double angle = random.nextDouble() * Math.PI * 2;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            double tx = -Math.sin(angle) * 0.35;
            double tz = Math.cos(angle) * 0.35;
            level.addAlwaysVisibleParticle(ParticleTypes.CLOUD, true, px, ground + h, pz, tx, 0.1, tz);
        }
        // Đất cát bị cuốn ở chân cột gió.
        BlockState groundState = level.getBlockState(BlockPos.containing(cx, ground - 1, cz));
        if (!groundState.isAir()) {
            for (int i = 0; i < 4; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = 1.5 + random.nextDouble() * 3;
                level.addAlwaysVisibleParticle(new BlockParticleOption(ParticleTypes.BLOCK, groundState), true,
                        cx + Math.cos(angle) * radius, ground + 0.2, cz + Math.sin(angle) * radius,
                        -Math.sin(angle) * 0.4, 0.5, Math.cos(angle) * 0.4);
            }
        }
        if (time % 40 == 0 && dist < 96.0) {
            level.playLocalSound(cx, ground + 4, cz, SoundEvents.ELYTRA_FLYING, SoundSource.WEATHER, 4.0F, 0.4F, false);
            level.playLocalSound(cx, ground + 4, cz, SoundEvents.BREEZE_IDLE_AIR, SoundSource.WEATHER, 3.0F, 0.5F, false);
        }
        // Người chơi lại gần thì bị hút, xoáy và nhấc lên (rơi xuống vẫn mất máu như thường).
        if (!player.isSpectator() && !player.getAbilities().flying) {
            Vec3 force = ExtremeWeather.tornadoForce(player.position(), cx, cz, ground);
            if (force != Vec3.ZERO) {
                player.addDeltaMovement(force);
            }
        }
    }

    // ---------- Sương (gọi từ AtmosphericFogMixin) ----------

    public static void applyFog(FogData data) {
        if (fog < 0.01F) {
            return;
        }
        float end = Mth.lerp(fog, data.environmentalEnd, fogEnd);
        float start = Mth.lerp(fog, data.environmentalStart, -fogEnd * 0.1F);
        data.environmentalStart = Math.min(data.environmentalStart, start);
        data.environmentalEnd = Math.min(data.environmentalEnd, end);
        data.skyEnd = Math.min(data.skyEnd, end);
        data.cloudEnd = Math.min(data.cloudEnd, end);
    }

    public static Vector3fc fogColor(Vector3fc base) {
        if (fog < 0.01F) {
            return base;
        }
        // Theo độ sáng trời (đêm thì sương cũng tối), không để sương phát sáng.
        float bright = Mth.clamp(Math.max(base.x(), Math.max(base.y(), base.z())) / 0.7F, 0.12F, 1.0F);
        float r = ((fogColor >> 16) & 0xFF) / 255.0F * bright;
        float g = ((fogColor >> 8) & 0xFF) / 255.0F * bright;
        float b = (fogColor & 0xFF) / 255.0F * bright;
        float t = fog * 0.85F;
        return new Vector3f(Mth.lerp(t, base.x(), r), Mth.lerp(t, base.y(), g), Mth.lerp(t, base.z(), b));
    }
}
