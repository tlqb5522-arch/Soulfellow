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
import net.minecraft.core.particles.ItemParticleOption;
import net.minecraft.core.particles.ParticleTypes;
import com.tranquoc.soulfellow.registry.ModSounds;
import net.minecraft.sounds.SoundSource;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

// Client: thời tiết cực đoan nhìn và nghe thấy. Sương dày đổi màu (bão cát vàng, bão tuyết trắng), hạt cát / tuyết /
// đá bay theo gió; âm thanh riêng (ModSounds); gió lốc là phễu mây xám đen xoáy thấy từ xa, tới gần bị hút và nhấc lên.
// Sương nhạt dần khi vào trong nhà (theo ánh sáng trời chỗ mắt).
public final class ExtremeWeatherClient {
    // 26.4: không còn ParticleTypes.ITEM_SNOWBALL -> hạt vụn Quả cầu tuyết.
    private static final ItemParticleOption SNOWBALL_BITS =
            new ItemParticleOption(ParticleTypes.ITEM, net.minecraft.world.item.Items.SNOWBALL);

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

    // Độ dày sương của thời tiết cực đoan chỗ người chơi (0..1), cho DramaticSky.
    public static float fogAmount() {
        return fog;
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
            case TYPHOON -> typhoon(level, player, random);
            case COLD_SNAP -> coldBreath(level, player, random);
            case DROUGHT -> droughtDust(level, player, random);
            default -> {
            }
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
                strength = level.precipitationAt(eye) == Biome.Precipitation.RAIN ? 0.5F : 0.0F;
                fogColor = 0x8E98A2;
                fogEnd = 40.0F;
            }
            case HEATWAVE -> {
                strength = level.isDarkOutside() ? 0.0F : 0.3F;
                fogColor = 0xE8D2A0;
                fogEnd = 120.0F;
            }
            case TORNADO -> {
                double dist = Math.hypot(player.getX() - cx, player.getZ() - cz);
                strength = (float) Math.max(0.0, 1.0 - dist / 64.0) * 0.7F;
                fogColor = 0x55595D;
                fogEnd = 40.0F;
            }
            case TYPHOON -> {
                strength = (float) (0.55 + 0.25 * coast(level, eye)); // ven biển dày hơn
                fogColor = 0x4A5560;
                fogEnd = 26.0F;
            }
            case FLOOD -> {
                strength = level.isRaining() ? 0.3F : 0.0F;
                fogColor = 0x7D8A94;
                fogEnd = 64.0F;
            }
            case COLD_SNAP -> {
                strength = 0.25F;
                fogColor = 0xC9D6E3;
                fogEnd = 90.0F;
            }
            case DROUGHT -> {
                strength = level.isDarkOutside() ? 0.0F : 0.25F;
                fogColor = 0xD9C08A;
                fogEnd = 110.0F;
            }
            default -> strength = 0.0F;
        }
        if (strength <= 0.0F) {
            return 0.0F;
        }
        return strength * level.getBrightness(LightLayer.SKY, eye) / 15.0F; // trong nhà nhạt đi
    }

    private static Vec3 wind(ClientLevel level) {
        return com.tranquoc.soulfellow.weather.AmbientWeather.wind(level); // mỗi ngày gió một hướng
    }

    private static void weatherParticles(ClientLevel level, LocalPlayer player, RandomSource random) {
        if (fog < 0.05F) {
            return;
        }
        if (kind == Kind.HAIL) {
            hail(level, player, random, fog / 0.5F);
            return;
        }
        Vec3 wind = wind(level);
        int n = Math.round((kind == Kind.SANDSTORM ? 14 : 10) * fog);
        for (int i = 0; i < n; i++) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 14;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 14;
            double y = player.getEyeY() + random.nextDouble() * 8 - 3;
            if (!level.canSeeSky(BlockPos.containing(x, y, z))) {
                continue;
            }
            if (kind == Kind.SANDSTORM) {
                int color = random.nextBoolean() ? 0xD9B98A : 0xC29A5E;
                // Hạt bụi tự giảm vận tốc còn 1/10 nên đẩy mạnh tay.
                level.addParticle(new DustParticleOptions(color, 1.8F), x, y, z, wind.x * 5.0, -0.2, wind.z * 5.0);
            } else {
                level.addParticle(ParticleTypes.SNOWFLAKE, x, y, z, wind.x * 0.4, -0.12, wind.z * 0.4);
            }
        }
        if (fog > 0.3F && level.getGameTime() % 80 == 0) {
            level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), ModSounds.WIND, SoundSource.WEATHER,
                    0.7F * fog, 0.9F + random.nextFloat() * 0.2F, false); // gió rít
        }
    }

    // Mưa đá: viên đá trắng rơi nhanh dày đặc, vỡ vụn nảy lên khi chạm đất, tiếng lộp độp khắp xung quanh.
    private static void hail(ClientLevel level, LocalPlayer player, RandomSource random, float strength) {
        BlockState ice = Blocks.PACKED_ICE.defaultBlockState();
        int falling = Math.round(45 * strength);
        for (int i = 0; i < falling; i++) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 10;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 10;
            double y = player.getEyeY() + 2 + random.nextDouble() * 8;
            if (level.canSeeSky(BlockPos.containing(x, y, z))) {
                level.addParticle(SNOWBALL_BITS, x, y, z, 0.0, -1.4, 0.0);
            }
        }
        int impacts = Math.round(12 * strength);
        for (int i = 0; i < impacts; i++) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 8;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 8;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            if (Math.abs(top - player.getY()) > 8) {
                continue;
            }
            for (int k = 0; k < 2; k++) { // viên đá vỡ, mảnh băng nảy lên
                level.addParticle(new BlockParticleOption(ParticleTypes.BLOCK, ice), x, top + 0.05, z,
                        (random.nextDouble() - 0.5) * 0.3, 0.35, (random.nextDouble() - 0.5) * 0.3);
            }
            level.addParticle(SNOWBALL_BITS, x, top + 0.1, z, (random.nextDouble() - 0.5) * 0.2, 0.2,
                    (random.nextDouble() - 0.5) * 0.2);
        }
        if (strength > 0.2F && level.getGameTime() % 10 == 0) {
            for (int k = 0; k < 2; k++) {
                double x = player.getX() + (random.nextDouble() * 2 - 1) * 6;
                double z = player.getZ() + (random.nextDouble() * 2 - 1) * 6;
                double y = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
                level.playLocalSound(x, y, z, ModSounds.HAIL, SoundSource.WEATHER, 0.9F * Math.min(1.0F, strength),
                        0.9F + random.nextFloat() * 0.3F, false);
            }
        }
    }

    // Gió lốc: phễu mây xám đen xoáy, hẹp ở chân và loe rộng lên tới đám mây đen phía trên; chân phễu cuộn bụi đất,
    // mảnh khối bay quanh. Nhìn thấy từ xa (tới 192 khối), có tiếng gầm riêng.
    private static final double FUNNEL_HEIGHT = 40.0;

    private static void tornado(ClientLevel level, LocalPlayer player, RandomSource random) {
        BlockPos column = BlockPos.containing(cx, player.getY(), cz);
        double dist = Math.hypot(player.getX() - cx, player.getZ() - cz);
        if (dist > 192.0 || !level.hasChunkAt(column)) {
            return;
        }
        double ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ());
        long time = level.getGameTime();
        double spin = time * 0.45;
        // Thân phễu.
        for (int i = 0; i < 70; i++) {
            double f = random.nextDouble();
            double h = f * FUNNEL_HEIGHT;
            double radius = 1.0 + Math.pow(f, 1.7) * 10.0 + random.nextDouble() * 0.8;
            double angle = spin + random.nextDouble() * Math.PI * 2;
            double px = cx + Math.cos(angle) * radius;
            double pz = cz + Math.sin(angle) * radius;
            double tx = -Math.sin(angle);
            double tz = Math.cos(angle);
            double speed = 0.35 + 0.25 * (1 - f);
            if (random.nextInt(3) == 0) {
                int grey = random.nextBoolean() ? 0x3E4246 : 0x5C6166;
                level.addAlwaysVisibleParticle(new DustParticleOptions(grey, 4.0F), true, px, ground + h, pz,
                        tx * speed * 10, 0.6, tz * speed * 10); // bụi: vận tốc tự giảm 1/10
            } else {
                level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, px, ground + h, pz,
                        tx * speed, 0.06, tz * speed);
            }
        }
        // Mây đen trên đỉnh phễu.
        for (int i = 0; i < 16; i++) {
            double angle = spin * 0.5 + random.nextDouble() * Math.PI * 2;
            double radius = 6 + random.nextDouble() * 12;
            level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, cx + Math.cos(angle) * radius,
                    ground + FUNNEL_HEIGHT + random.nextDouble() * 4, cz + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.2, 0.0, Math.cos(angle) * 0.2);
        }
        // Chân phễu: đám bụi cuộn ra và mảnh khối bị hút lên.
        BlockState groundState = level.getBlockState(BlockPos.containing(cx, ground - 1, cz));
        for (int i = 0; i < 6; i++) {
            double angle = random.nextDouble() * Math.PI * 2;
            double radius = 2 + random.nextDouble() * 5;
            level.addAlwaysVisibleParticle(ParticleTypes.CAMPFIRE_COSY_SMOKE, true,
                    cx + Math.cos(angle) * radius, ground + random.nextDouble(), cz + Math.sin(angle) * radius,
                    -Math.sin(angle) * 0.15 + Math.cos(angle) * 0.05, 0.02, Math.cos(angle) * 0.15 + Math.sin(angle) * 0.05);
        }
        if (!groundState.isAir()) {
            for (int i = 0; i < 10; i++) {
                double angle = random.nextDouble() * Math.PI * 2;
                double radius = 1.5 + random.nextDouble() * 4;
                level.addAlwaysVisibleParticle(new BlockParticleOption(ParticleTypes.BLOCK, groundState), true,
                        cx + Math.cos(angle) * radius, ground + 0.2 + random.nextDouble() * 6, cz + Math.sin(angle) * radius,
                        -Math.sin(angle) * 0.6, 0.8, Math.cos(angle) * 0.6);
            }
        }
        if (time % 100 == 0 && dist < 128.0) {
            level.playLocalSound(cx, ground + 6, cz, ModSounds.TORNADO, SoundSource.WEATHER, 1.0F,
                    0.9F + random.nextFloat() * 0.15F, false);
        }
        // Người chơi lại gần thì bị hút, xoáy và nhấc lên (rơi xuống vẫn mất máu như thường).
        if (!player.isSpectator() && !player.getAbilities().flying) {
            Vec3 force = ExtremeWeather.tornadoForce(player.position(), cx, cz, ground);
            if (force != Vec3.ZERO) {
                player.addDeltaMovement(force);
            }
        }
    }

    // Mức ven biển chỗ người chơi (1 hoặc 0.5), tính lại mỗi giây.
    private static double coastCache = 1.0;
    private static long coastAt = Long.MIN_VALUE;

    private static double coast(ClientLevel level, BlockPos pos) {
        long now = level.getGameTime();
        if (now - coastAt >= 20 || now < coastAt) {
            coastAt = now;
            coastCache = ExtremeWeather.coastFactor(level, pos);
        }
        return coastCache;
    }

    // Bão lớn: mưa xiên dày theo gió, bọt nước bắn dưới đất, tiếng gió rít theo cơn giật; ngoài trời bị gió đẩy.
    private static void typhoon(ClientLevel level, LocalPlayer player, RandomSource random) {
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        double coast = coast(level, eye);
        Vec3 gust = ExtremeWeather.gust(level);
        double g = gust.length() / Math.max(1.0E-6, com.tranquoc.soulfellow.config.SoulfellowConfig.get().storms.typhoonGust);
        Vec3 dir = com.tranquoc.soulfellow.weather.AmbientWeather.wind(level);
        if (fog > 0.05F) {
            int n = Math.round(40 * fog);
            for (int i = 0; i < n; i++) { // hạt mưa: bụi xám xanh bay xiên (vận tốc bụi tự giảm 1/10)
                double x = player.getX() + (random.nextDouble() * 2 - 1) * 12 - dir.x * 4;
                double z = player.getZ() + (random.nextDouble() * 2 - 1) * 12 - dir.z * 4;
                double y = player.getEyeY() + random.nextDouble() * 8 - 2;
                if (!level.canSeeSky(BlockPos.containing(x, y, z))) {
                    continue;
                }
                level.addParticle(new DustParticleOptions(0x9FB3C2, 0.7F), x, y, z,
                        dir.x * (6 + 10 * g), -9.0, dir.z * (6 + 10 * g));
            }
            for (int i = 0; i < Math.round(10 * fog); i++) { // bọt nước bắn dưới đất
                double x = player.getX() + (random.nextDouble() * 2 - 1) * 8;
                double z = player.getZ() + (random.nextDouble() * 2 - 1) * 8;
                int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
                if (Math.abs(top - player.getY()) < 6 && level.canSeeSky(BlockPos.containing(x, top, z))) {
                    level.addParticle(ParticleTypes.SPLASH, x, top + 0.05, z, dir.x * 0.1, 0.1, dir.z * 0.1);
                }
            }
        }
        if (g > 0.75 && level.getGameTime() % 40 == 0) {
            level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), ModSounds.WIND, SoundSource.WEATHER,
                    (float) (0.6 + 0.4 * coast), 0.75F + random.nextFloat() * 0.2F, false); // cơn giật rít
        }
        if (!player.isSpectator() && !player.getAbilities().flying && level.canSeeSky(eye)) {
            player.addDeltaMovement(gust.scale(coast * (player.onGround() ? 1.0 : 0.6)));
        }
    }

    // Rét đậm: hơi thở phả khói trắng ngoài trời.
    private static void coldBreath(ClientLevel level, LocalPlayer player, RandomSource random) {
        if (level.getGameTime() % 40 != 0 || player.isUnderWater()) {
            return;
        }
        Vec3 look = player.getLookAngle();
        double x = player.getX() + look.x * 0.4;
        double y = player.getEyeY() - 0.15;
        double z = player.getZ() + look.z * 0.4;
        for (int i = 0; i < 4; i++) {
            level.addParticle(new DustParticleOptions(0xF2F6FA, 0.5F), x, y, z,
                    look.x * 2 + (random.nextDouble() - 0.5), 0.5, look.z * 2 + (random.nextDouble() - 0.5));
        }
    }

    // Hạn hán: bụi đất khô bay lơ thơ sát mặt đất ban ngày.
    private static void droughtDust(ClientLevel level, LocalPlayer player, RandomSource random) {
        if (fog < 0.05F || level.getGameTime() % 2 != 0) {
            return;
        }
        Vec3 wind = wind(level);
        for (int i = 0; i < 2; i++) {
            double x = player.getX() + (random.nextDouble() * 2 - 1) * 12;
            double z = player.getZ() + (random.nextDouble() * 2 - 1) * 12;
            int top = level.getHeight(Heightmap.Types.MOTION_BLOCKING, Mth.floor(x), Mth.floor(z));
            if (Math.abs(top - player.getY()) < 6) {
                level.addParticle(new DustParticleOptions(0xC8A878, 1.0F), x, top + 0.2 + random.nextDouble(), z,
                        wind.x * 3, 0.2, wind.z * 3);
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
        float bright = Math.clamp(Math.max(base.x(), Math.max(base.y(), base.z())) / 0.7F, 0.12F, 1.0F);
        float r = ((fogColor >> 16) & 0xFF) / 255.0F * bright;
        float g = ((fogColor >> 8) & 0xFF) / 255.0F * bright;
        float b = (fogColor & 0xFF) / 255.0F * bright;
        float t = fog * 0.85F;
        return new Vector3f(Mth.lerp(t, base.x(), r), Mth.lerp(t, base.y(), g), Mth.lerp(t, base.z(), b));
    }
}
