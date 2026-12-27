package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.network.AmbientWeatherPayload;
import com.tranquoc.soulfellow.network.MeteorLandedPayload;
import com.tranquoc.soulfellow.network.MeteorPayload;
import com.tranquoc.soulfellow.registry.ModSounds;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonClimate;
import com.tranquoc.soulfellow.weather.AmbientWeather;
import com.tranquoc.soulfellow.weather.ExtremeWeather;
import java.util.ArrayList;
import java.util.Iterator;
import java.util.List;
import java.util.Locale;
import net.fabricmc.fabric.api.client.event.lifecycle.v1.ClientTickEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayConnectionEvents;
import net.fabricmc.fabric.api.client.networking.v1.ClientPlayNetworking;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.player.LocalPlayer;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.particles.ColorParticleOption;
import net.minecraft.core.particles.DustParticleOptions;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.LightLayer;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;
import org.joml.Vector3f;
import org.joml.Vector3fc;

// Client: thời tiết thường. Sương mù (sáng sớm, sau mưa, nồm, mưa phùn), lá bay (gió thoảng, gió lớn), nhỏ giọt khi
// nồm, sương giá (cỏ lá trắng - SeasonTint), thiên thạch rơi (vệt lửa), sao băng / cực quang / cầu vồng (SkyExtras).
public final class AmbientWeatherClient {
    private static int flags;
    private static float fog;
    private static int fogColor = 0xC9CED2;
    private static float fogEnd = 200.0F;
    private static float rainbow;
    private static float aurora;
    private static boolean frostTint;
    private static int nextGust = 400;
    private static int gustLeft;
    private static boolean skyPack;
    private static final List<Meteor> METEORS = new ArrayList<>();
    private static final List<long[]> IMPACTS = new ArrayList<>(); // {lúc nghe, x, y, z}
    private static int shakeTicks;
    private static float shakePower;
    private static float shakeYaw;
    private static float shakePitch;
    static final List<Streak> STREAKS = new ArrayList<>();

    private static final class Meteor {
        final Vec3 start;
        final Vec3 end;
        final int ticks;
        int age;

        Meteor(MeteorPayload p) {
            start = new Vec3(p.sx(), p.sy(), p.sz());
            end = new Vec3(p.ex(), p.ey(), p.ez());
            ticks = Math.max(1, p.ticks());
        }
    }

    // Sao băng vạch trời: hướng (độ phương vị tính từ Bắc sang Đông, độ cao), hướng bay mỗi tick, tuổi, đời.
    static final class Streak {
        final float az;
        final float el;
        final float dAz;
        final float dEl;
        final int life;
        int age;

        Streak(RandomSource random) {
            az = random.nextFloat() * 360.0F;
            el = 30.0F + random.nextFloat() * 40.0F;
            float heading = random.nextFloat() * Mth.TWO_PI;
            dAz = Mth.cos(heading) * 2.2F;
            dEl = -Math.abs(Mth.sin(heading)) * 1.6F - 0.4F;
            life = 10 + random.nextInt(10);
        }
    }

    private AmbientWeatherClient() {}

    public static void register() {
        ClientPlayNetworking.registerGlobalReceiver(AmbientWeatherPayload.TYPE, (payload, context) -> flags = payload.flags());
        ClientPlayNetworking.registerGlobalReceiver(MeteorPayload.TYPE, (payload, context) -> METEORS.add(new Meteor(payload)));
        ClientPlayNetworking.registerGlobalReceiver(MeteorLandedPayload.TYPE, (payload, context) -> tellMap(payload.pos()));
        ClientTickEvents.END_CLIENT_TICK.register(AmbientWeatherClient::tick);
        ClientPlayConnectionEvents.DISCONNECT.register((handler, client) -> reset());
    }

    // Swift Map để sẵn một chỗ nhận trong ObjectShare; không có mod đó thì thôi.
    @SuppressWarnings("unchecked")
    private static void tellMap(BlockPos crater) {
        if (net.fabricmc.loader.api.FabricLoader.getInstance().getObjectShare().get("swiftmap:meteor")
                instanceof java.util.function.Consumer<?> map) {
            ((java.util.function.Consumer<BlockPos>) map).accept(crater);
        }
    }

    private static void reset() {
        flags = 0;
        fog = 0;
        rainbow = 0;
        aurora = 0;
        METEORS.clear();
        IMPACTS.clear();
        STREAKS.clear();
        shakeTicks = 0;
        shakeYaw = 0;
        shakePitch = 0;
        if (frostTint) {
            frostTint = false;
        }
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Ambient cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().ambient;
    }

    public static boolean has(int flag) {
        return (flags & flag) != 0;
    }

    public static boolean frostTint() {
        return frostTint;
    }

    static float rainbow() {
        return rainbow;
    }

    static float aurora() {
        return aurora;
    }

    // Có vẽ cực quang, sao băng không (tránh trùng gói tài nguyên bầu trời).
    static boolean skyExtras() {
        String mode = cfg().skyExtras;
        if ("off".equalsIgnoreCase(mode)) {
            return false;
        }
        return "on".equalsIgnoreCase(mode) || !skyPack;
    }

    // Có vẽ bầu trời mới của mod không (DramaticSky): "auto" = tự nhường khi bật gói tài nguyên bầu trời khác.
    static boolean dramaticSky() {
        String mode = cfg().dramaticSky;
        if ("off".equalsIgnoreCase(mode)) {
            return false;
        }
        return "on".equalsIgnoreCase(mode) || !skyPack;
    }

    // Hôm nay nồm ẩm / mưa phùn: trời nhiều mây (DramaticSky).
    static boolean overcastDay() {
        return (flags & (AmbientWeather.HUMID | AmbientWeather.DRIZZLE)) != 0;
    }

    // Độ dày sương thường (sương mù sáng sớm, sau mưa...) chỗ người chơi (0..1).
    static float fogAmount() {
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
        long time = level.getGameTime();
        if (time % 100 == 0) {
            skyPack = detectSkyPack(client);
        }
        BlockPos eye = BlockPos.containing(player.getEyePosition());
        float target = fogTarget(level, eye);
        fog += (target - fog) * 0.015F;
        rainbow += ((has(AmbientWeather.RAINBOW) ? 1.0F : 0.0F) - rainbow) * 0.01F;
        boolean cold = level.getBiome(eye).value().coldEnoughToSnow(eye, level.getSeaLevel());
        aurora += ((has(AmbientWeather.AURORA) && cold ? 1.0F : 0.0F) - aurora) * 0.01F;
        boolean frost = has(AmbientWeather.FROST) && com.tranquoc.soulfellow.extras.ExtrasConfig.get().seasons.colors;
        if (frost != frostTint) { // cỏ lá trắng muối / hết sương giá: vẽ lại màu
            frostTint = frost;
            SeasonRefresh.refresh(client);
        }
        RandomSource random = level.getRandom();
        if (has(AmbientWeather.WINDY)) {
            windyLeaves(level, player, random);
        } else {
            breeze(level, player, random);
        }
        if (has(AmbientWeather.HUMID)) {
            humidDrips(level, player, random);
        }
        meteors(level, player);
        impacts(level, player);
        shake(player, random);
        streaks(level, random);
    }

    private static float fogTarget(ClientLevel level, BlockPos eye) {
        float strength = 0.0F;
        float sky = level.getBrightness(LightLayer.SKY, eye) / 15.0F;
        if (has(AmbientWeather.FOG_MORNING)) {
            Holder<Biome> biome = level.getBiome(eye);
            boolean wet = biome.is(BiomeTags.IS_RIVER) || biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH)
                    || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP);
            strength = pick(strength, (wet ? 1.0F : 0.6F) * sky, 0xC9CED2, 20.0F);
        }
        if (has(AmbientWeather.FOG_RAIN)) {
            strength = pick(strength, 0.6F * sky, 0xBFC6CA, 36.0F);
        }
        if (has(AmbientWeather.HUMID)) {
            strength = pick(strength, 0.35F * Math.max(0.6F, sky), 0xC7CAC2, 70.0F);
        }
        if (has(AmbientWeather.DRIZZLE)) {
            strength = pick(strength, 0.25F * sky, 0xA9B0B5, 90.0F);
        }
        return strength;
    }

    private static float pick(float current, float strength, int color, float end) {
        if (strength > current) {
            fogColor = color;
            fogEnd = end;
            return strength;
        }
        return current;
    }

    private static boolean detectSkyPack(Minecraft client) {
        for (String id : client.getResourcePackRepository().getSelectedIds()) {
            String lower = id.toLowerCase(Locale.ROOT);
            if (lower.contains("dramatic") || lower.contains("sky")) {
                return true;
            }
        }
        return false;
    }

    // ---------- Lá bay ----------

    private static ParticleOptions leaf(ClientLevel level, BlockState state, RandomSource random) {
        if (state.is(Blocks.CHERRY_LEAVES)) {
            return ParticleTypes.CHERRY_LEAVES;
        }
        if (state.is(Blocks.PALE_OAK_LEAVES)) {
            return ParticleTypes.PALE_OAK_LEAVES;
        }
        Season season = SeasonClimate.tintSeason();
        if (season == Season.AUTUMN) {
            return switch (random.nextInt(3)) {
                case 0 -> ParticleTypes.RED_POPLAR_LEAVES;
                case 1 -> ParticleTypes.ORANGE_POPLAR_LEAVES;
                default -> ParticleTypes.YELLOW_POPLAR_LEAVES;
            };
        }
        int color = switch (season) {
            case SPRING -> 0x6DB33F;
            case SUMMER -> 0x4F8F2A;
            default -> 0x8A8C72;
        };
        return ColorParticleOption.create(ParticleTypes.TINTED_LEAVES, 0xFF000000 | color);
    }

    // Gió thoảng: lâu lâu một cơn gió nhẹ, lá cây gần đó rơi bay, tiếng gió khẽ.
    private static void breeze(ClientLevel level, LocalPlayer player, RandomSource random) {
        if (!cfg().breeze || level.isRaining() || ExtremeWeatherClient.kind() != ExtremeWeather.Kind.NONE
                || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        if (gustLeft <= 0 && --nextGust <= 0) {
            gustLeft = 60;
            nextGust = 300 + random.nextInt(600);
            if (level.canSeeSky(BlockPos.containing(player.getEyePosition()))) {
                level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), ModSounds.BREEZE, SoundSource.AMBIENT,
                        0.3F, 0.9F + random.nextFloat() * 0.2F, false);
            }
        }
        if (gustLeft > 0) {
            gustLeft--;
            for (int i = 0; i < 4; i++) {
                BlockPos pos = player.blockPosition().offset(random.nextInt(21) - 10, random.nextInt(11) - 2, random.nextInt(21) - 10);
                BlockState state = level.getBlockState(pos);
                if (state.is(BlockTags.LEAVES) && level.getBlockState(pos.below()).isAir()) {
                    level.addParticle(leaf(level, state, random), pos.getX() + random.nextDouble(), pos.getY() - 0.05,
                            pos.getZ() + random.nextDouble(), 0, 0, 0);
                    break;
                }
            }
        }
    }

    // Gió lớn: lá bị gió giật khỏi tán cây gần đó, bay theo hướng gió (chỗ trống không có cây thì chỉ nghe gió).
    private static void windyLeaves(ClientLevel level, LocalPlayer player, RandomSource random) {
        Vec3 wind = AmbientWeather.wind(level);
        for (int i = 0; i < 14; i++) {
            BlockPos pos = player.blockPosition().offset(random.nextInt(33) - 16, random.nextInt(17) - 4, random.nextInt(33) - 16);
            BlockState state = level.getBlockState(pos);
            if (!state.is(BlockTags.LEAVES)) {
                continue;
            }
            // Mặt khuất gió của tán lá phải thông ra ngoài trời.
            BlockPos out = BlockPos.containing(pos.getX() + 0.5 + wind.x, pos.getY() + 0.5, pos.getZ() + 0.5 + wind.z);
            if (!level.getBlockState(out).isAir() || !level.canSeeSky(out)) {
                continue;
            }
            double x = out.getX() + random.nextDouble();
            double y = out.getY() + random.nextDouble();
            double z = out.getZ() + random.nextDouble();
            if (random.nextBoolean()) {
                level.addParticle(leaf(level, state, random), x, y, z, 0, 0, 0);
            }
            // Mảnh lá vụn bị thổi đi xa (hạt bụi tự giảm vận tốc còn 1/10).
            int color = SeasonClimate.tintSeason() == Season.AUTUMN ? 0xC8913E : 0x5E8C34;
            level.addParticle(new DustParticleOptions(color, 0.8F), x, y, z, wind.x * 9.0, 0.15, wind.z * 9.0);
        }
        if (level.getGameTime() % 120 == 0 && level.canSeeSky(BlockPos.containing(player.getEyePosition()))) {
            level.playLocalSound(player.getX(), player.getEyeY(), player.getZ(), ModSounds.WIND, SoundSource.WEATHER,
                    0.3F, 1.1F, false);
        }
    }

    // Nồm ẩm: trần, mặt dưới khối trong nhà đọng nước nhỏ giọt.
    private static void humidDrips(ClientLevel level, LocalPlayer player, RandomSource random) {
        for (int i = 0; i < 3; i++) {
            BlockPos pos = player.blockPosition().offset(random.nextInt(13) - 6, random.nextInt(7) - 1, random.nextInt(13) - 6);
            BlockState state = level.getBlockState(pos);
            BlockPos below = pos.below();
            if (state.isSolid() && level.getBlockState(below).isAir() && !level.canSeeSky(below)) {
                level.addParticle(ParticleTypes.DRIPPING_WATER, pos.getX() + random.nextDouble(), pos.getY() - 0.05,
                        pos.getZ() + random.nextDouble(), 0, 0, 0);
            }
        }
    }

    // ---------- Thiên thạch, sao băng ----------

    private static void meteors(ClientLevel level, LocalPlayer player) {
        RandomSource random = level.getRandom();
        Iterator<Meteor> it = METEORS.iterator();
        while (it.hasNext()) {
            Meteor m = it.next();
            if (m.age == 0) { // tiếng rít: đặt ở phía thiên thạch, gần người chơi cho nghe rõ
                Vec3 hear = toward(player, m.start.lerp(m.end, 0.5), 12.0);
                level.playLocalSound(hear.x, hear.y, hear.z, ModSounds.METEOR, SoundSource.WEATHER, 1.0F, 1.0F, false);
            }
            double t = (double) m.age / m.ticks;
            Vec3 pos = m.start.lerp(m.end, t);
            if (m.age == 0) {
                MeteorParticle.head(level, m.start, m.end, m.ticks);
            } else if (m.age > 1) { // chậm một nhịp: đầu lửa đang được vẽ trên đường từ nhịp trước tới nhịp này
                MeteorParticle.trail(level, m.start.lerp(m.end, (double) (m.age - 2) / m.ticks),
                        m.start.lerp(m.end, (double) (m.age - 1) / m.ticks), random);
            }
            Vec3 back = m.start.subtract(m.end).normalize();
            // Hạt chỉ thêm khi ở gần; ở xa thì li ti, khói thành chấm đen trên nền trời.
            boolean near = player.getEyePosition().distanceToSqr(pos) < 48 * 48;
            for (int i = 0; near && i < 6; i++) {
                double s = random.nextDouble() * 2.0;
                level.addAlwaysVisibleParticle(ParticleTypes.FLAME, true, pos.x + back.x * s + random.nextGaussian() * 0.3,
                        pos.y + back.y * s + random.nextGaussian() * 0.3, pos.z + back.z * s + random.nextGaussian() * 0.3, 0, 0, 0);
            }
            for (int i = 0; near && i < 4; i++) {
                double s = 1.0 + random.nextDouble() * 4.0;
                level.addAlwaysVisibleParticle(ParticleTypes.LARGE_SMOKE, true, pos.x + back.x * s, pos.y + back.y * s,
                        pos.z + back.z * s, 0, 0.02, 0);
            }
            if (near) {
                level.addAlwaysVisibleParticle(ParticleTypes.LAVA, true, pos.x, pos.y, pos.z, 0, 0, 0);
            }
            if (++m.age > m.ticks) {
                it.remove();
                // Tiếng nổ tới chậm theo khoảng cách (âm thanh đi chừng 17 khối mỗi tick), kèm rung màn hình.
                double dist = player.position().distanceTo(m.end);
                IMPACTS.add(new long[]{level.getGameTime() + Math.round(dist / 17.0), Double.doubleToLongBits(m.end.x),
                        Double.doubleToLongBits(m.end.y), Double.doubleToLongBits(m.end.z)});
            }
        }
    }

    // Chỗ cách người chơi `dist` khối theo hướng tới `target` (nếu target gần hơn thì lấy luôn target).
    private static Vec3 toward(LocalPlayer player, Vec3 target, double dist) {
        Vec3 eye = player.getEyePosition();
        Vec3 delta = target.subtract(eye);
        double len = delta.length();
        return len <= dist ? target : eye.add(delta.scale(dist / len));
    }

    private static void impacts(ClientLevel level, LocalPlayer player) {
        Iterator<long[]> it = IMPACTS.iterator();
        while (it.hasNext()) {
            long[] e = it.next();
            if (level.getGameTime() < e[0]) {
                continue;
            }
            it.remove();
            Vec3 at = new Vec3(Double.longBitsToDouble(e[1]), Double.longBitsToDouble(e[2]), Double.longBitsToDouble(e[3]));
            double dist = player.getEyePosition().distanceTo(at);
            if (dist > 320) {
                continue;
            }
            Vec3 hear = toward(player, at, 24.0);
            float volume = (float) Math.clamp(1.3 - dist / 260.0, 0.25, 1.3);
            level.playLocalSound(hear.x, hear.y, hear.z, ModSounds.METEOR_IMPACT, SoundSource.WEATHER, volume, 0.95F, false);
            float strength = (float) Math.clamp(1.0 - dist / 160.0, 0.0, 1.0);
            if (strength > 0) {
                shakeTicks = Math.max(shakeTicks, 12 + Math.round(30 * strength));
                shakePower = Math.max(shakePower, 0.6F + 3.0F * strength);
            }
        }
    }

    // Rung màn hình: lệch góc nhìn chút ít mỗi tick rồi trả lại, nhỏ dần.
    private static void shake(LocalPlayer player, RandomSource random) {
        player.setYRot(player.getYRot() - shakeYaw);
        player.setXRot(player.getXRot() - shakePitch);
        shakeYaw = 0;
        shakePitch = 0;
        if (shakeTicks <= 0) {
            shakePower = 0;
            return;
        }
        shakeTicks--;
        float power = shakePower * Math.min(1.0F, shakeTicks / 15.0F);
        shakeYaw = (random.nextFloat() * 2 - 1) * power;
        shakePitch = (random.nextFloat() * 2 - 1) * power * 0.7F;
        player.setYRot(player.getYRot() + shakeYaw);
        player.setXRot(Math.clamp(player.getXRot() + shakePitch, -90.0F, 90.0F));
    }

    private static void streaks(ClientLevel level, RandomSource random) {
        STREAKS.removeIf(s -> ++s.age > s.life);
        if (!skyExtras() || level.isRaining() || level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return;
        }
        int time = AmbientWeather.timeOfDay(level);
        if (!AmbientWeather.isNight(time)) {
            return;
        }
        boolean shower = has(AmbientWeather.METEORS);
        if ((shower && random.nextInt(12) == 0) || (!shower && random.nextInt(1800) == 0)) {
            STREAKS.add(new Streak(random));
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
        float bright = Math.clamp(Math.max(base.x(), Math.max(base.y(), base.z())) / 0.7F, 0.12F, 1.0F);
        float r = ((fogColor >> 16) & 0xFF) / 255.0F * bright;
        float g = ((fogColor >> 8) & 0xFF) / 255.0F * bright;
        float b = (fogColor & 0xFF) / 255.0F * bright;
        float t = fog * 0.8F;
        return new Vector3f(Mth.lerp(t, base.x(), r), Mth.lerp(t, base.y(), g), Mth.lerp(t, base.z(), b));
    }
}
