package com.tranquoc.soulfellow.weather;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.network.ExtremeWeatherPayload;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonClimate;
import com.tranquoc.soulfellow.season.CropSeasonRegistry;
import com.tranquoc.soulfellow.season.SeasonManager;
import com.tranquoc.soulfellow.survival.Temperature;
import it.unimi.dsi.fastutil.longs.LongIterator;
import it.unimi.dsi.fastutil.longs.LongOpenHashSet;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.List;
import java.util.Locale;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.Holder;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.BiomeTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.util.RandomSource;
import net.minecraft.util.datafix.DataFixTypes;
import net.minecraft.world.Difficulty;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.damagesource.DamageType;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.MobCategory;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.entity.item.FallingBlockEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.biome.Biomes;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;
import net.minecraft.world.level.LevelReader;
import net.minecraft.world.level.material.FluidState;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.level.saveddata.SavedData;
import net.minecraft.world.level.saveddata.SavedDataType;
import net.minecraft.world.level.saveddata.WeatherData;
import net.minecraft.util.Mth;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Thời tiết cực đoan ở Thế giới chính (mỗi lúc chỉ một loại, lưu ở data/soulfellow/extreme_weather.dat):
// - Bão cát: sa mạc, đất xấu, trời khô (nhiều nhất mùa Hạ). Sương cát dày, khát nhanh, hơi nóng.
// - Bão tuyết: mùa Đông, lúc đang có tuyết. Sương tuyết dày, lạnh nhanh, đi chậm ngoài trời.
// - Nắng nóng: mùa Hạ, trời khô. Nóng hơn hẳn, khát gấp đôi.
// - Mưa đá: Xuân / Hạ, lúc đang mưa. Ngoài trời không đội mũ giáp thì bị đá ném mất máu.
// - Gió lốc: Xuân / Hạ, chỉ lúc có mưa giông (hết giông là tan). Cột gió đi trên mặt đất, hút và hất tung sinh vật, vật phẩm;
//   mặc định không phá khối (bật storms.tornadoBreaksBlocks thì cuốn khối mềm: lá, cỏ, cát, tuyết...).
// - Bão lớn: vùng biển / ven biển (vào sâu đất liền yếu đi một nửa), cuối Hạ - đầu Thu, lúc có mưa giông. Gió giật đẩy
//   người và sinh vật ngoài trời, mưa rất to, sét đánh dày (chỉ vào chỗ đất tự nhiên), cây trồng ngoài ruộng bị đổ rạp
//   (lùi tuổi); không phá nhà.
// - Lũ lụt: sau mưa to kéo dài (trừ mùa Đông), gần sông. Nước sông hồ tràn lên bờ thấp (cao hơn mặt nước 1 khối), ngập
//   ruộng (cây bị cuốn trôi); chỗ đã đặt nước lưu lại để vài ngày sau rút hết (chỉ rút đúng nước do lũ đặt).
// - Rét đậm rét hại: giữa mùa Đông, lạnh cả vùng ấm; cây ngoài trời ngừng lớn (trong nhà kính chậm một nửa); vật nuôi
//   ngoài trời không có lửa gần thì mất máu.
// - Hạn hán: mùa Hạ lâu ngày không mưa. Đất canh tác chỉ được tưới trong ±1 ô quanh nước (thay vì ±4), cây ngoài trời
//   chậm lớn, khát nhanh hơn. Không làm cạn hố nước.
// Server tính mọi thứ; người chơi bị gió lốc hút do client tự đẩy (chuyển động người chơi do client quyết).
public class ExtremeWeather extends SavedData {
    public enum Kind {
        NONE, SANDSTORM, BLIZZARD, HEATWAVE, HAIL, TORNADO, TYPHOON, FLOOD, COLD_SNAP, DROUGHT;

        public String id() {
            return name().toLowerCase(Locale.ROOT);
        }

        public static Kind byId(int id) {
            Kind[] all = values();
            return id >= 0 && id < all.length ? all[id] : NONE;
        }
    }

    public static final ResourceKey<DamageType> HAIL_DAMAGE =
            ResourceKey.create(Registries.DAMAGE_TYPE, Soulfellow.id("hail"));

    // Gió lốc: bán kính hút, độ cao tối đa bị cuốn lên.
    public static final double TORNADO_RADIUS = 8.0;
    public static final double TORNADO_HEIGHT = 24.0;

    public static final Codec<ExtremeWeather> CODEC = RecordCodecBuilder.create(i -> i.group(
            Codec.INT.fieldOf("kind").forGetter(w -> w.kind.ordinal()),
            Codec.INT.fieldOf("remaining").forGetter(w -> w.remaining),
            Codec.LONG.fieldOf("cooldownUntil").forGetter(w -> w.cooldownUntil),
            Codec.LONG.fieldOf("startedAt").forGetter(w -> w.startedAt),
            Codec.DOUBLE.fieldOf("x").forGetter(w -> w.x),
            Codec.DOUBLE.fieldOf("z").forGetter(w -> w.z),
            Codec.DOUBLE.fieldOf("vx").forGetter(w -> w.vx),
            Codec.DOUBLE.fieldOf("vz").forGetter(w -> w.vz),
            Codec.INT.optionalFieldOf("rainStreak", 0).forGetter(w -> w.rainStreak),
            Codec.INT.optionalFieldOf("dryStreak", 0).forGetter(w -> w.dryStreak),
            Codec.LONG.listOf().optionalFieldOf("flood", List.of()).forGetter(w -> new ArrayList<>(w.flood)),
            Codec.LONG.optionalFieldOf("floodRecedeAt", 0L).forGetter(w -> w.floodRecedeAt)
    ).apply(i, ExtremeWeather::new));

    public static final SavedDataType<ExtremeWeather> TYPE = new SavedDataType<>(
            Soulfellow.id("extreme_weather"), ExtremeWeather::new, CODEC, DataFixTypes.SAVED_DATA_COMMAND_STORAGE);

    // Bản sao nhanh cho các chỗ hỏi thường xuyên (thân nhiệt, khát) không phải tra SavedData.
    private static volatile Kind active = Kind.NONE;
    private static volatile long activeId;
    private static volatile double activeX;
    private static volatile double activeZ;
    private static @Nullable Kind override; // gametest

    private Kind kind = Kind.NONE;
    private int remaining;
    private long cooldownUntil;
    private long startedAt;
    private double x;
    private double z;
    private double vx;
    private double vz;
    private Kind lastSent = Kind.NONE;
    // Mưa / nắng liền mấy tick (để biết mưa to kéo dài → lũ, lâu không mưa → hạn).
    private int rainStreak;
    private int dryStreak;
    // Chỗ lũ đã đặt nước (BlockPos.asLong), rút sau vài ngày.
    private final LongOpenHashSet flood = new LongOpenHashSet();
    private long floodRecedeAt;

    public ExtremeWeather() {
    }

    private ExtremeWeather(int kind, int remaining, long cooldownUntil, long startedAt, double x, double z, double vx, double vz,
                           int rainStreak, int dryStreak, List<Long> flood, long floodRecedeAt) {
        this(kind, remaining, cooldownUntil, startedAt, x, z, vx, vz);
        this.rainStreak = rainStreak;
        this.dryStreak = dryStreak;
        for (Long pos : flood) {
            this.flood.add(pos.longValue());
        }
        this.floodRecedeAt = floodRecedeAt;
    }

    private ExtremeWeather(int kind, int remaining, long cooldownUntil, long startedAt, double x, double z, double vx, double vz) {
        this.kind = Kind.byId(kind);
        this.remaining = remaining;
        this.cooldownUntil = cooldownUntil;
        this.startedAt = startedAt;
        this.x = x;
        this.z = z;
        this.vx = vx;
        this.vz = vz;
    }

    public static ExtremeWeather get(MinecraftServer server) {
        return server.getDataStorage().computeIfAbsent(TYPE);
    }

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(ExtremeWeather::tick);
    }

    private static SoulfellowConfig.Storms cfg() {
        return SoulfellowConfig.get().storms;
    }

    // ---------- Trạng thái nhanh ----------

    public static Kind active() {
        return override != null ? override : active;
    }

    // Mã của đợt đang diễn ra (để bạn đồng hành chỉ nhắc một lần mỗi đợt).
    public static long eventId() {
        return activeId;
    }

    public static Vec3 tornadoCenter() {
        return new Vec3(activeX, 0, activeZ);
    }

    // Gametest: ép một loại (null = bỏ ép). Gió lốc đặt tâm tại (x, z).
    public static void setOverride(@Nullable Kind kind, double x, double z) {
        override = kind;
        if (kind == Kind.TORNADO) {
            activeX = x;
            activeZ = z;
        }
    }

    // ---------- Vòng chạy ----------

    private static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level == null) {
            return;
        }
        ExtremeWeather w = get(server);
        if (level.isRaining()) {
            w.rainStreak = Math.min(w.rainStreak + 1, 10_000_000);
            w.dryStreak = 0;
        } else {
            w.dryStreak = Math.min(w.dryStreak + 1, 10_000_000);
            w.rainStreak = 0;
        }
        if (server.getTickCount() % 1200 == 0) {
            w.setDirty();
        }
        if (!w.flood.isEmpty() && w.kind != Kind.FLOOD && level.getGameTime() >= w.floodRecedeAt) {
            w.recede(level, 64); // nước lũ rút dần
        }
        if (!cfg().enabled) {
            if (w.kind != Kind.NONE) {
                w.stop(level, false);
            }
        } else if (w.kind == Kind.NONE) {
            if (server.getTickCount() % 1200 == 0 && level.getGameTime() >= w.cooldownUntil
                    && level.getRandom().nextFloat() < cfg().chancePerMinute) {
                w.tryStart(level);
            }
        } else {
            w.remaining--;
            if (w.remaining <= 0 || !w.stillValid(level)) {
                w.stop(level, true);
            } else {
                if (w.kind == Kind.TORNADO) {
                    w.moveTornado(level);
                }
                if ((w.kind == Kind.TYPHOON || w.kind == Kind.FLOOD) && w.remaining % 100 == 0) {
                    w.keepWeather(level);
                }
                if (w.remaining % 100 == 0) {
                    w.setDirty();
                }
            }
        }
        active = w.kind;
        activeId = w.startedAt;
        activeX = w.x;
        activeZ = w.z;
        w.applyEffects(level);
        if (server.getTickCount() % 20 == 0 || w.kind != w.lastSent) {
            w.lastSent = w.kind;
            for (ServerPlayer player : server.getPlayerList().getPlayers()) {
                Kind seen = player.level() == level ? w.kind : Kind.NONE;
                ServerPlayNetworking.send(player, new ExtremeWeatherPayload(seen.ordinal(), (float) w.x, (float) w.z));
            }
        }
    }

    // Đợt này còn hợp thời tiết không (bão tuyết / mưa đá cần mưa; bão cát, nắng nóng hết khi trời mưa).
    private boolean stillValid(ServerLevel level) {
        return switch (kind) {
            case BLIZZARD, HAIL -> raining(level);
            case SANDSTORM, HEATWAVE -> !raining(level);
            case TORNADO -> thundering(level) && nearestPlayer(level, x, z, 192.0) != null; // hết giông là tan
            case TYPHOON -> thundering(level);
            case FLOOD -> raining(level); // tạnh thì thôi dâng (nước vẫn còn tới lúc rút)
            case COLD_SNAP -> true; // chỉ tự nổi giữa mùa Đông; gọi bằng lệnh thì chạy hết thời gian
            case DROUGHT -> !raining(level); // mưa là hết hạn
            case NONE -> false;
        };
    }

    // Trời đang mưa / có giông theo cờ thời tiết (mức mưa, giông hiển thị còn tăng dần vài giây sau /weather).
    private static boolean raining(ServerLevel level) {
        return level.isRaining() || level.getWeatherData().isRaining();
    }

    private static boolean thundering(ServerLevel level) {
        return level.isThundering() || level.getWeatherData().isThundering();
    }

    // Bão lớn / lũ: giữ mưa (và giông) tới hết đợt. Chỉ kéo dài, không tự bật mưa.
    private void keepWeather(ServerLevel level) {
        WeatherData data = level.getWeatherData();
        if (data.getRainTime() < remaining + 100) {
            data.setRainTime(remaining + 200);
        }
        if (kind == Kind.TYPHOON && data.getThunderTime() < remaining + 100) {
            data.setThunderTime(remaining + 200);
        }
    }

    // Mùa bão: nửa cuối mùa Hạ tới nửa đầu mùa Thu.
    public static boolean typhoonSeason(Season season, int dayOfSeason) {
        int half = SeasonManager.DAYS_PER_SEASON / 2;
        return (season == Season.SUMMER && dayOfSeason > half) || (season == Season.AUTUMN && dayOfSeason <= half);
    }

    // Giữa mùa Đông (ngày 7 - 18 của 24).
    public static boolean deepWinter(Season season, int dayOfSeason) {
        return season == Season.WINTER && dayOfSeason >= 7 && dayOfSeason <= 18;
    }

    // Bốc thăm một loại hợp với mùa và thời tiết, và có người chơi đang ở nơi nó xảy ra.
    private void tryStart(ServerLevel level) {
        Season season = SeasonClimate.season();
        boolean raining = level.isRaining();
        boolean warm = season == Season.SPRING || season == Season.SUMMER;
        List<Kind> pool = new ArrayList<>();
        List<ServerPlayer> players = level.getPlayers(p -> p.isAlive() && !p.isSpectator());
        if (players.isEmpty()) {
            return;
        }
        ServerPlayer sandy = null;
        ServerPlayer snowy = null;
        ServerPlayer rainy = null;
        ServerPlayer outside = null;
        ServerPlayer coast = null;
        ServerPlayer river = null;
        for (ServerPlayer p : players) {
            BlockPos head = p.blockPosition().above();
            if (sandy == null && isSandy(level, head)) {
                sandy = p;
            }
            Biome.Precipitation weather = level.precipitationAt(head);
            if (snowy == null && weather == Biome.Precipitation.SNOW) {
                snowy = p;
            }
            if (rainy == null && weather == Biome.Precipitation.RAIN) {
                rainy = p;
            }
            if (outside == null && level.canSeeSky(head) && !level.getBiome(head).is(BiomeTags.IS_OCEAN)) {
                outside = p;
            }
            if (coast == null && coastFactor(level, head) >= 1.0) {
                coast = p;
            }
            if (river == null && nearRiver(level, head)) {
                river = p;
            }
        }
        int day = SeasonManager.dayOfSeason(level);
        if (cfg().typhoon && level.isThundering() && coast != null && typhoonSeason(season, day)) {
            add(pool, Kind.TYPHOON, 4);
        }
        if (cfg().flood && raining && river != null && season != Season.WINTER && rainStreak >= cfg().floodAfterRainTicks) {
            add(pool, Kind.FLOOD, 4);
        }
        if (cfg().coldSnap && deepWinter(season, day)) {
            add(pool, Kind.COLD_SNAP, 3);
        }
        if (cfg().drought && !raining && season == Season.SUMMER && dryStreak >= cfg().droughtAfterDryTicks) {
            add(pool, Kind.DROUGHT, 4);
        }
        if (cfg().sandstorm && !raining && sandy != null && season != Season.WINTER) {
            add(pool, Kind.SANDSTORM, season == Season.SUMMER ? 4 : 1);
        }
        if (cfg().heatwave && !raining && season == Season.SUMMER) {
            add(pool, Kind.HEATWAVE, 2);
        }
        if (cfg().blizzard && raining && snowy != null && season == Season.WINTER) {
            add(pool, Kind.BLIZZARD, 4);
        }
        if (cfg().hail && raining && rainy != null && warm) {
            add(pool, Kind.HAIL, level.isThundering() ? 3 : 2);
        }
        if (cfg().tornado && level.isThundering() && outside != null && warm) { // chỉ khi có mưa giông
            add(pool, Kind.TORNADO, 3);
        }
        if (pool.isEmpty()) {
            return;
        }
        Kind pick = pool.get(level.getRandom().nextInt(pool.size()));
        ServerPlayer near = switch (pick) {
            case SANDSTORM -> sandy;
            case BLIZZARD -> snowy;
            case HAIL -> rainy;
            case TORNADO -> outside;
            case TYPHOON -> coast;
            case FLOOD -> river;
            default -> players.get(0);
        };
        start(level, pick, defaultDuration(pick, level), near.blockPosition());
    }

    private static void add(List<Kind> pool, Kind kind, int weight) {
        for (int i = 0; i < weight; i++) {
            pool.add(kind);
        }
    }

    private static int defaultDuration(Kind kind, ServerLevel level) {
        int base = switch (kind) {
            case SANDSTORM -> 3600;
            case BLIZZARD -> 3600;
            case HEATWAVE -> 12000;
            case HAIL -> 1200;
            case TORNADO -> 2400;
            case TYPHOON -> 3600;
            case FLOOD -> 6000;
            case COLD_SNAP -> 24000;
            case DROUGHT -> 36000;
            case NONE -> 0;
        };
        return base + level.getRandom().nextInt(base / 2 + 1);
    }

    // Bắt đầu một đợt (`near`: chỗ người chơi, gió lốc sinh ra cách đó 40-56 khối và đi về phía đó).
    public void start(ServerLevel level, Kind kind, int ticks, BlockPos near) {
        this.kind = kind;
        this.remaining = ticks;
        this.startedAt = level.getGameTime();
        if (kind == Kind.TORNADO) {
            double angle = level.getRandom().nextDouble() * Math.PI * 2;
            double dist = 40 + level.getRandom().nextDouble() * 16;
            this.x = near.getX() + 0.5 + Math.cos(angle) * dist;
            this.z = near.getZ() + 0.5 + Math.sin(angle) * dist;
            double heading = Math.atan2(near.getZ() + 0.5 - this.z, near.getX() + 0.5 - this.x)
                    + (level.getRandom().nextDouble() - 0.5) * Math.toRadians(70);
            double speed = cfg().tornadoSpeed;
            this.vx = Math.cos(heading) * speed;
            this.vz = Math.sin(heading) * speed;
        }
        active = kind;
        activeId = startedAt;
        activeX = x;
        activeZ = z;
        setDirty();
        if (kind == Kind.TYPHOON || kind == Kind.FLOOD) {
            keepWeather(level);
        }
        Soulfellow.LOGGER.info("[Weather] {} started for {} ticks", kind, ticks);
        for (ServerPlayer player : level.players()) {
            Component msg = Component.translatable("soulfellow.storm.start." + kind.id()).withStyle(ChatFormatting.GOLD);
            if (kind == Kind.TORNADO) {
                int dist = (int) Math.round(Math.hypot(player.getX() - x, player.getZ() - z));
                msg = msg.copy().append(Component.literal(" "))
                        .append(Component.translatable("soulfellow.storm.tornado_where", dist, direction(player, x, z))
                                .withStyle(ChatFormatting.GRAY));
            }
            player.sendSystemMessage(msg);
        }
    }

    public void stop(ServerLevel level, boolean announce) {
        Kind was = kind;
        kind = Kind.NONE;
        remaining = 0;
        cooldownUntil = level.getGameTime() + cfg().cooldownTicks;
        active = Kind.NONE;
        if (was == Kind.FLOOD) {
            floodRecedeAt = level.getGameTime() + Math.max(0, cfg().floodRecedeDays) * SeasonManager.TICKS_PER_DAY;
        }
        setDirty();
        if (announce && was != Kind.NONE) {
            Soulfellow.LOGGER.info("[Weather] {} ended", was);
            for (ServerPlayer player : level.players()) {
                player.sendSystemMessage(Component.translatable("soulfellow.storm.end." + was.id()).withStyle(ChatFormatting.GRAY));
            }
        }
    }

    public Kind kind() {
        return kind;
    }

    // Hướng từ người chơi tới (x, z), theo 8 hướng la bàn (Bắc = -Z).
    private static Component direction(Player player, double x, double z) {
        double angle = Math.toDegrees(Math.atan2(x - player.getX(), -(z - player.getZ()))); // 0 = Bắc, 90 = Đông
        int idx = (int) Math.floorMod(Math.round(angle / 45.0), 8);
        String[] names = {"north", "northeast", "east", "southeast", "south", "southwest", "west", "northwest"};
        return Component.translatable("soulfellow.storm.dir." + names[idx]);
    }

    // ---------- Gió lốc di chuyển ----------

    private void moveTornado(ServerLevel level) {
        x += vx;
        z += vz;
        if (remaining % 100 == 0) {
            double speed = Math.hypot(vx, vz);
            double heading = Math.atan2(vz, vx) + (level.getRandom().nextDouble() - 0.5) * Math.toRadians(40);
            Player target = nearestPlayer(level, x, z, 128.0);
            if (target != null) { // hơi lái về phía người chơi gần nhất
                double want = Math.atan2(target.getZ() - z, target.getX() - x);
                double diff = Math.atan2(Math.sin(want - heading), Math.cos(want - heading));
                heading += diff * 0.25;
            }
            vx = Math.cos(heading) * speed;
            vz = Math.sin(heading) * speed;
        }
    }

    private static @Nullable Player nearestPlayer(ServerLevel level, double x, double z, double range) {
        Player best = null;
        double bestSq = range * range;
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator()) {
                continue;
            }
            double dx = p.getX() - x;
            double dz = p.getZ() - z;
            double sq = dx * dx + dz * dz;
            if (sq < bestSq) {
                bestSq = sq;
                best = p;
            }
        }
        return best;
    }

    // Lực gió lốc lên một vật ở `pos` (tâm cột gió `cx, cz`, mặt đất `ground`): xoáy quanh tâm, hút vào trong, nhấc lên.
    // Vec3.ZERO nếu ở ngoài cột gió. Dùng chung cho server (sinh vật) và client (người chơi).
    public static Vec3 tornadoForce(Vec3 pos, double cx, double cz, double ground) {
        double dx = cx - pos.x;
        double dz = cz - pos.z;
        double dist = Math.sqrt(dx * dx + dz * dz);
        double height = pos.y - ground;
        if (dist > TORNADO_RADIUS || height < -2.0 || height > TORNADO_HEIGHT) {
            return Vec3.ZERO;
        }
        double s = 1.0 - dist / TORNADO_RADIUS;
        double nx = dist > 0.01 ? dx / dist : 0;
        double nz = dist > 0.01 ? dz / dist : 0;
        double spin = 0.14 * s;
        double pull = dist > 1.5 ? 0.05 * s : -0.02; // sát tâm thì văng nhẹ ra
        double lift = height < TORNADO_HEIGHT * 0.75 ? 0.11 * s + 0.04 : 0.0;
        return new Vec3(-nz * spin + nx * pull, lift, nx * spin + nz * pull);
    }

    // ---------- Tác động ----------

    private void applyEffects(ServerLevel level) {
        if (kind == Kind.NONE) {
            return;
        }
        boolean second = level.getGameTime() % 20 == 0;
        if (kind == Kind.TORNADO) {
            tornadoTick(level);
        }
        switch (kind) {
            case TYPHOON -> typhoonTick(level);
            case FLOOD -> {
                if (level.getGameTime() % 5 == 0) {
                    floodTick(level);
                }
            }
            case COLD_SNAP -> {
                if (level.getGameTime() % 100 == 0) {
                    coldSnapAnimals(level);
                }
            }
            default -> {
            }
        }
        if (!second) {
            return;
        }
        List<LivingEntity> targets = new ArrayList<>(level.players());
        for (Entity e : level.getAllEntities()) {
            if (e instanceof SoulfellowEntity companion && companion.isAlive()) {
                targets.add(companion);
            }
        }
        for (LivingEntity entity : targets) {
            if (entity instanceof Player p && (p.isSpectator() || p.getAbilities().invulnerable)) {
                continue;
            }
            BlockPos head = BlockPos.containing(entity.getEyePosition());
            if (!level.canSeeSky(head)) {
                continue;
            }
            if (kind == Kind.BLIZZARD && level.precipitationAt(head) == Biome.Precipitation.SNOW) {
                entity.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, true, false));
            } else if (kind == Kind.HAIL && level.precipitationAt(head) == Biome.Precipitation.RAIN) {
                hail(level, entity);
            }
        }
    }

    private void hail(ServerLevel level, LivingEntity entity) {
        if (level.getRandom().nextFloat() >= cfg().hailChance) {
            return;
        }
        // 26.4: tiếng khối nằm trong BlockSoundSet của khối (không còn SoundEvents.SNOW_HIT).
        Blocks.SNOW_BLOCK.defaultBlockState().getSounds(level).hitSound()
                .ifPresent(sound -> level.playSound(null, entity.blockPosition(), sound, SoundSource.WEATHER, 0.8F, 1.6F));
        if (!entity.getItemBySlot(EquipmentSlot.HEAD).isEmpty() || level.getDifficulty() == Difficulty.PEACEFUL) {
            return; // đội mũ giáp: đá chỉ lộp độp
        }
        entity.hurtServer(level, hailSource(level), cfg().hailDamage);
    }

    public static DamageSource hailSource(ServerLevel level) {
        Holder<DamageType> type = level.registryAccess().lookupOrThrow(Registries.DAMAGE_TYPE).getOrThrow(HAIL_DAMAGE);
        return new DamageSource(type);
    }

    private void tornadoTick(ServerLevel level) {
        BlockPos column = BlockPos.containing(x, 0, z);
        if (!level.hasChunkAt(column)) {
            return; // không ai ở gần: cột gió vẫn đi nhưng không đụng gì
        }
        double ground = level.getHeight(Heightmap.Types.WORLD_SURFACE, column.getX(), column.getZ());
        AABB box = new AABB(x - TORNADO_RADIUS, ground - 2, z - TORNADO_RADIUS,
                x + TORNADO_RADIUS, ground + TORNADO_HEIGHT, z + TORNADO_RADIUS);
        for (Entity e : level.getEntitiesOfClass(Entity.class, box, e -> !(e instanceof Player) && !e.isSpectator()
                && !e.isPassenger())) {
            Vec3 force = tornadoForce(e.position(), x, z, ground);
            if (force == Vec3.ZERO) {
                continue;
            }
            if (e instanceof LivingEntity living) {
                double resist = living.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                force = force.scale(Math.max(0.0, 1.0 - resist));
            }
            e.addDeltaMovement(force);
        }
        if (cfg().tornadoBreaksBlocks && level.getGameTime() % 4 == 0) {
            int bx = column.getX() + level.getRandom().nextInt(11) - 5;
            int bz = column.getZ() + level.getRandom().nextInt(11) - 5;
            BlockPos pos = new BlockPos(bx, level.getHeight(Heightmap.Types.WORLD_SURFACE, bx, bz) - 1, bz);
            BlockState state = level.getBlockState(pos);
            float hardness = state.getDestroySpeed(level, pos);
            if (!state.isAir() && !state.hasBlockEntity() && hardness >= 0.0F && hardness <= cfg().tornadoMaxHardness
                    && level.getFluidState(pos).isEmpty()) {
                FallingBlockEntity block = FallingBlockEntity.fall(level, pos, state);
                block.setDeltaMovement((level.getRandom().nextDouble() - 0.5) * 0.6, 0.9, (level.getRandom().nextDouble() - 0.5) * 0.6);
            }
        }
    }

    // ---------- Bão lớn ----------

    // Mức "ven biển" ở chỗ `pos`: 1 nếu biển / bãi biển trong khoảng 64 khối, 0.5 nếu sâu trong đất liền.
    public static double coastFactor(Level level, BlockPos pos) {
        for (int r = 0; r <= 64; r += 32) {
            for (int i = 0; i < (r == 0 ? 1 : 8); i++) {
                double a = Math.PI / 4 * i;
                BlockPos p = BlockPos.containing(pos.getX() + Math.cos(a) * r, pos.getY(), pos.getZ() + Math.sin(a) * r);
                Holder<Biome> biome = level.getBiome(p);
                if (biome.is(BiomeTags.IS_OCEAN) || biome.is(BiomeTags.IS_BEACH)) {
                    return 1.0;
                }
            }
        }
        return 0.5;
    }

    // Gió giật của bão (khối / tick cộng vào vận tốc), theo hướng gió trong ngày; mạnh yếu từng đợt. Server và client
    // tính giống nhau theo giờ game.
    public static Vec3 gust(Level level) {
        long t = level.getGameTime();
        double pulse = 0.5 + 0.5 * Math.sin(t * 0.045);               // từng cơn chừng 7 giây
        double burst = 0.4 + 0.6 * Math.max(0.0, Math.sin(t * 0.011 + 1.3)); // có lúc dồn dập, có lúc dịu
        double strength = cfg().typhoonGust * (0.3 + 0.7 * pulse * burst);
        return AmbientWeather.wind(level).scale(strength);
    }

    private void typhoonTick(ServerLevel level) {
        long time = level.getGameTime();
        RandomSource random = level.getRandom();
        List<ServerPlayer> players = level.getPlayers(p -> p.isAlive() && !p.isSpectator());
        if (players.isEmpty()) {
            return;
        }
        if (time % 2 == 0) { // gió đẩy sinh vật ngoài trời (người chơi do client tự đẩy)
            Vec3 gust = gust(level).scale(2.0);
            Set<Entity> seen = new HashSet<>();
            for (ServerPlayer p : players) {
                double coast = coastFactor(level, p.blockPosition());
                for (LivingEntity e : level.getEntitiesOfClass(LivingEntity.class, p.getBoundingBox().inflate(48.0),
                        e -> !(e instanceof Player) && e.isAlive() && !e.isPassenger())) {
                    if (!seen.add(e) || !level.canSeeSky(BlockPos.containing(e.getEyePosition()))) {
                        continue;
                    }
                    double resist = e.getAttributeValue(Attributes.KNOCKBACK_RESISTANCE);
                    double scale = coast * Math.max(0.0, 1.0 - resist) * (e.onGround() ? 1.0 : 0.6);
                    if (scale > 0.0) {
                        e.addDeltaMovement(gust.scale(scale));
                    }
                }
            }
        }
        if (time % 20 == 0 && random.nextFloat() < cfg().typhoonLightningChance) { // sét đánh dày
            ServerPlayer p = players.get(random.nextInt(players.size()));
            double angle = random.nextDouble() * Math.PI * 2;
            double dist = 12 + random.nextDouble() * 52;
            int bx = Mth.floor(p.getX() + Math.cos(angle) * dist);
            int bz = Mth.floor(p.getZ() + Math.sin(angle) * dist);
            BlockPos strike = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING, new BlockPos(bx, 0, bz));
            if (level.hasChunkAt(strike) && level.canSeeSky(strike) && AmbientWeather.isNatural(level, strike)) {
                var bolt = EntityTypes.LIGHTNING_BOLT.create(level, EntitySpawnReason.EVENT);
                if (bolt != null) {
                    bolt.snapTo(Vec3.atBottomCenterOf(strike), 0.0F, 0.0F);
                    level.addFreshEntity(bolt);
                }
            }
        }
        if (time % 10 == 0) { // cây trồng ngoài ruộng đổ rạp
            for (ServerPlayer p : players) {
                double coast = coastFactor(level, p.blockPosition());
                for (int i = 0; i < 6; i++) {
                    int bx = p.getBlockX() + random.nextInt(65) - 32;
                    int bz = p.getBlockZ() + random.nextInt(65) - 32;
                    BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(bx, 0, bz));
                    if (level.hasChunkAt(top) && random.nextFloat() < cfg().typhoonCropChance * coast) {
                        flattenCrop(level, top, random);
                    }
                }
            }
        }
    }

    // Cây trồng ngoài trời bị gió quật: lùi 1-2 tuổi (cây non thì thôi). Không phá khối.
    public static boolean flattenCrop(ServerLevel level, BlockPos pos, RandomSource random) {
        BlockState state = level.getBlockState(pos);
        if (!CropSeasonRegistry.isKnown(state) || !level.canSeeSky(pos)) {
            return false;
        }
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty ages && property.getName().equals("age")) {
                int age = state.getValue(ages);
                int lower = Math.max(0, age - 1 - random.nextInt(2));
                if (lower == age || !ages.getPossibleValues().contains(lower)) {
                    return false;
                }
                level.setBlock(pos, state.setValue(ages, lower), 3);
                state.getSounds(level).breakSound() // tiếng gãy của chính cây đó
                        .ifPresent(sound -> level.playSound(null, pos, sound, SoundSource.BLOCKS, 0.6F, 0.8F));
                return true;
            }
        }
        return false;
    }

    // ---------- Lũ lụt ----------

    // Gần sông / đầm lầy (lấy mẫu quần xã quanh 48 khối).
    public static boolean nearRiver(Level level, BlockPos pos) {
        for (int r = 0; r <= 48; r += 24) {
            for (int i = 0; i < (r == 0 ? 1 : 8); i++) {
                double a = Math.PI / 4 * i;
                BlockPos p = BlockPos.containing(pos.getX() + Math.cos(a) * r, pos.getY(), pos.getZ() + Math.sin(a) * r);
                Holder<Biome> biome = level.getBiome(p);
                if (biome.is(BiomeTags.IS_RIVER) || biome.is(Biomes.SWAMP) || biome.is(Biomes.MANGROVE_SWAMP)) {
                    return true;
                }
            }
        }
        return false;
    }

    private void floodTick(ServerLevel level) {
        if (flood.size() >= cfg().floodMaxBlocks) {
            return;
        }
        RandomSource random = level.getRandom();
        for (ServerPlayer p : level.players()) {
            if (!p.isAlive() || p.isSpectator()) {
                continue;
            }
            for (int i = 0; i < 24 && flood.size() < cfg().floodMaxBlocks; i++) {
                int bx = p.getBlockX() + random.nextInt(81) - 40;
                int bz = p.getBlockZ() + random.nextInt(81) - 40;
                BlockPos top = level.getHeightmapPos(Heightmap.Types.MOTION_BLOCKING_NO_LEAVES, new BlockPos(bx, 0, bz));
                if (level.hasChunkAt(top)) {
                    floodAt(level, top, true);
                }
            }
        }
    }

    // Đặt nước lũ ở `pos` nếu là bờ thấp: đất rắn bên dưới, chỗ trống / cây trồng, ngay cạnh mặt sông (thấp hơn 1 khối)
    // hoặc cạnh nước lũ đã đặt, và có nước sông hồ thật trong `floodReach` khối. Không ở biển, không vào trong nhà.
    public boolean floodAt(ServerLevel level, BlockPos pos, boolean checkSky) {
        if (flood.contains(pos.asLong()) || level.getBiome(pos).is(BiomeTags.IS_OCEAN) || (checkSky && !level.canSeeSky(pos))) {
            return false;
        }
        BlockState state = level.getBlockState(pos);
        if (!level.getFluidState(pos).isEmpty() || level.getBlockEntity(pos) != null) {
            return false;
        }
        boolean crop = CropSeasonRegistry.isKnown(state) && state.getCollisionShape(level, pos).isEmpty();
        if (!state.isAir() && !state.canBeReplaced() && !crop) {
            return false;
        }
        BlockPos below = pos.below();
        if (level.getBlockState(below).getCollisionShape(level, below).isEmpty() || !level.getFluidState(below).isEmpty()) {
            return false; // chỉ ngập trên đất rắn (kể cả Đất canh tác)
        }
        boolean touches = false;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            BlockPos side = pos.relative(dir);
            if (flood.contains(side.asLong())) {
                touches = true; // lan tiếp trên mặt nước đã dâng
                break;
            }
            FluidState river = level.getFluidState(side.below());
            if (river.is(FluidTags.WATER) && river.isSource() && level.getFluidState(side).isEmpty()
                    && level.getBlockState(side).isAir()) {
                touches = true; // tràn bờ: mặt sông ngay cạnh, thấp hơn 1 khối
                break;
            }
        }
        if (!touches || !riverWithin(level, below, cfg().floodReach)) {
            return false;
        }
        if (crop) {
            level.destroyBlock(pos, true); // cây bị nước cuốn
        }
        level.setBlock(pos, Blocks.WATER.defaultBlockState(), 3);
        flood.add(pos.asLong());
        setDirty();
        return true;
    }

    // Có nước sông hồ thật (không phải nước lũ) ở cùng độ cao `pos` trong bán kính `reach`.
    private boolean riverWithin(LevelReader level, BlockPos pos, int reach) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int dx = -reach; dx <= reach; dx++) {
            for (int dz = -reach; dz <= reach; dz++) {
                p.set(pos.getX() + dx, pos.getY(), pos.getZ() + dz);
                FluidState fluid = level.getFluidState(p);
                if (fluid.is(FluidTags.WATER) && fluid.isSource() && !flood.contains(p.asLong())) {
                    return true;
                }
            }
        }
        return false;
    }

    // Rút nước lũ: mỗi chỗ lũ đã đặt (chunk đang nạp) xóa cả mảng nước liền nó ở cùng độ cao, gồm cả nguồn nước mới
    // tự sinh giữa hai nguồn lũ (luật nước vô hạn) và dòng chảy. Nước sông thật thấp hơn 1 khối không bị đụng.
    // Dừng khi đã xóa khoảng `max` khối. Trả về số khối đã rút.
    public int recede(ServerLevel level, int max) {
        int done = 0;
        LongIterator it = flood.iterator();
        while (it.hasNext() && done < max) {
            BlockPos pos = BlockPos.of(it.nextLong());
            if (!level.hasChunkAt(pos)) {
                continue; // chưa nạp: để lần sau
            }
            done += drainAround(level, pos);
            it.remove();
        }
        if (done > 0 || flood.isEmpty()) {
            setDirty();
        }
        return done;
    }

    // Xóa mảng nước liền `start` ở cùng độ cao (trong 12 khối, tối đa 1024 khối).
    private static int drainAround(ServerLevel level, BlockPos start) {
        int removed = 0;
        LongOpenHashSet seen = new LongOpenHashSet();
        java.util.ArrayDeque<BlockPos> queue = new java.util.ArrayDeque<>();
        queue.add(start);
        seen.add(start.asLong());
        while (!queue.isEmpty() && removed < 1024) {
            BlockPos p = queue.poll();
            if (!level.hasChunkAt(p) || !level.getBlockState(p).is(Blocks.WATER)) {
                continue;
            }
            level.setBlock(p, Blocks.AIR.defaultBlockState(), 3);
            removed++;
            for (Direction dir : Direction.Plane.HORIZONTAL) {
                BlockPos n = p.relative(dir);
                if (Math.abs(n.getX() - start.getX()) <= 12 && Math.abs(n.getZ() - start.getZ()) <= 12 && seen.add(n.asLong())) {
                    queue.add(n);
                }
            }
        }
        return removed;
    }

    public int floodSize() {
        return flood.size();
    }

    // ---------- Rét đậm rét hại ----------

    // Vật nuôi ngoài trời, không có lửa gần thì mất máu (mặc định không chết: giữ lại 2 máu).
    private void coldSnapAnimals(ServerLevel level) {
        if (level.getDifficulty() == Difficulty.PEACEFUL) {
            return;
        }
        Set<Entity> seen = new HashSet<>();
        for (ServerPlayer p : level.players()) {
            if (p.isSpectator()) {
                continue;
            }
            for (Mob mob : level.getEntitiesOfClass(Mob.class, p.getBoundingBox().inflate(64.0),
                    m -> m.isAlive() && m.getType().getCategory() == MobCategory.CREATURE && !(m instanceof SoulfellowEntity)
                            && m.getType() != EntityTypes.POLAR_BEAR)) {
                if (!seen.add(mob) || !level.canSeeSky(BlockPos.containing(mob.getEyePosition()))) {
                    continue;
                }
                if (Temperature.sourcesAround(level, mob.blockPosition()) >= 8.0) {
                    continue; // cạnh Lửa trại, lò: ấm
                }
                if (mob.getHealth() <= 2.0F && !cfg().coldSnapKillsAnimals) {
                    continue;
                }
                mob.hurtServer(level, level.damageSources().freeze(), 1.0F);
            }
        }
    }

    // ---------- Cây lớn, tưới ruộng (BlockStateBaseMixin, FarmlandDroughtMixin) ----------

    // Lần tick ngẫu nhiên này cây có bị chặn không (rét đậm: ngoài trời ngừng, nhà kính chậm một nửa; hạn: ngoài trời
    // chậm một nửa).
    public static boolean blocksGrowth(Level level, BlockPos pos, BlockState state, RandomSource random) {
        Kind kind = active();
        if ((kind != Kind.COLD_SNAP && kind != Kind.DROUGHT) || level.dimension() != Level.OVERWORLD
                || !CropSeasonRegistry.isKnown(state)) {
            return false;
        }
        return blocksGrowth(kind, level.canSeeSky(pos.above()), random);
    }

    public static boolean blocksGrowth(Kind kind, boolean openSky, RandomSource random) {
        return switch (kind) {
            case COLD_SNAP -> openSky || random.nextBoolean();
            case DROUGHT -> openSky && random.nextBoolean();
            default -> false;
        };
    }

    // Bán kính tưới của nước quanh Đất canh tác (vanilla ±4; hạn hán ±1).
    public static int irrigationRadius() {
        return active() == Kind.DROUGHT ? Math.max(0, cfg().droughtIrrigation) : 4;
    }

    // Có nước trong ±r ngang, 0..1 cao quanh Đất canh tác (giống vanilla, chỉ đổi bán kính).
    public static boolean nearWater(LevelReader level, BlockPos pos, int r) {
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-r, 0, -r), pos.offset(r, 1, r))) {
            if (level.getFluidState(p).is(FluidTags.WATER)) {
                return true;
            }
        }
        return false;
    }

    // ---------- Cho thân nhiệt, khát nước, lời nhắc ----------

    public static boolean isSandy(Level level, BlockPos pos) {
        Holder<Biome> biome = level.getBiome(pos);
        return biome.is(Biomes.DESERT) || biome.is(BiomeTags.IS_BADLANDS);
    }

    // Đợt đang diễn ra có đụng tới chỗ `pos` không (ngoài trời, đúng vùng).
    public static boolean affects(Level level, BlockPos pos) {
        Kind kind = active();
        if (kind == Kind.NONE || level.dimension() != Level.OVERWORLD) {
            return false;
        }
        BlockPos head = pos.above();
        boolean sky = level.canSeeSky(head);
        return switch (kind) {
            case SANDSTORM -> sky && isSandy(level, head);
            case BLIZZARD -> sky && level.precipitationAt(head) == Biome.Precipitation.SNOW;
            case HAIL -> sky && level.precipitationAt(head) == Biome.Precipitation.RAIN;
            case HEATWAVE -> sky;
            case TORNADO -> Math.hypot(pos.getX() + 0.5 - activeX, pos.getZ() + 0.5 - activeZ) < 64.0;
            case TYPHOON, FLOOD -> sky;
            case COLD_SNAP, DROUGHT -> true;
            case NONE -> false;
        };
    }

    // Cộng vào nhiệt độ môi trường (Temperature.environment).
    public static double temperatureShift(Level level, BlockPos pos) {
        Kind kind = active();
        if (kind == Kind.NONE || level.dimension() != Level.OVERWORLD) {
            return 0.0;
        }
        BlockPos head = pos.above();
        boolean sky = level.canSeeSky(head);
        return switch (kind) {
            case BLIZZARD -> sky && level.precipitationAt(head) == Biome.Precipitation.SNOW ? -cfg().blizzardCold : 0.0;
            case HEATWAVE -> {
                float base = level.getBiome(head).value().getBaseTemperature();
                double heat = base < 0.3F ? cfg().heatwaveHeat * 0.4 : cfg().heatwaveHeat; // vùng lạnh chỉ ấm lên chút
                yield sky ? (level.isDarkOutside() ? heat * 0.5 : heat) : heat * 0.4;
            }
            case SANDSTORM -> sky && isSandy(level, head) ? 4.0 : 0.0;
            case TYPHOON -> sky ? -4.0 : 0.0; // gió mưa lạnh người
            case COLD_SNAP -> sky ? -cfg().coldSnapCold : -cfg().coldSnapCold * 0.5; // trong nhà đỡ hơn, vẫn rét
            case DROUGHT -> sky && !level.isDarkOutside() ? cfg().droughtHeat : 0.0;
            default -> 0.0;
        };
    }

    // Khát thêm mỗi tick (Thirst, CompanionSurvival).
    public static float extraThirst(Level level, BlockPos pos) {
        Kind kind = active();
        if (kind == Kind.NONE || level.dimension() != Level.OVERWORLD) {
            return 0.0F;
        }
        return switch (kind) {
            case HEATWAVE -> SoulfellowConfig.get().survival.thirstPerTick; // khát gấp đôi
            case SANDSTORM -> level.canSeeSky(pos.above()) && isSandy(level, pos) ? cfg().sandstormThirst : 0.0F;
            case DROUGHT -> SoulfellowConfig.get().survival.thirstPerTick * (level.canSeeSky(pos.above()) ? 0.5F : 0.25F);
            default -> 0.0F;
        };
    }

    // Lệnh admin: bắt đầu ngay một loại ở chỗ người gõ (null = dừng đợt đang có). Trả về lý do không được (null = được).
    public static @Nullable Component command(ServerLevel level, @Nullable Kind kind, BlockPos near) {
        ExtremeWeather w = get(level.getServer());
        if (kind == null || kind == Kind.NONE) {
            w.stop(level, true);
            w.cooldownUntil = 0;
            return null;
        }
        if ((kind == Kind.BLIZZARD || kind == Kind.HAIL) && !raining(level)) {
            return Component.translatable("soulfellow.storm.cmd.need_rain");
        }
        if ((kind == Kind.TORNADO || kind == Kind.TYPHOON) && !thundering(level)) {
            return Component.translatable("soulfellow.storm.cmd.need_thunder");
        }
        if (kind == Kind.FLOOD && !raining(level)) {
            return Component.translatable("soulfellow.storm.cmd.need_rain");
        }
        if ((kind == Kind.SANDSTORM || kind == Kind.HEATWAVE || kind == Kind.DROUGHT) && raining(level)) {
            return Component.translatable("soulfellow.storm.cmd.need_clear");
        }
        if (w.kind != Kind.NONE) {
            w.stop(level, false);
        }
        w.start(level, kind, defaultDuration(kind, level), near);
        return null;
    }

    // Lệnh admin: rút hết nước lũ ngay (chunk đang nạp). Trả về số khối đã rút.
    public static int recedeNow(ServerLevel level) {
        ExtremeWeather w = get(level.getServer());
        if (w.kind == Kind.FLOOD) {
            w.stop(level, true);
        }
        w.floodRecedeAt = 0;
        return w.recede(level, Integer.MAX_VALUE);
    }
}
