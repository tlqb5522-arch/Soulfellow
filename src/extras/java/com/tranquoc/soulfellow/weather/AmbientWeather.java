package com.tranquoc.soulfellow.weather;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.network.AmbientWeatherPayload;
import com.tranquoc.soulfellow.network.MeteorLandedPayload;
import com.tranquoc.soulfellow.network.MeteorPayload;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonManager;
import java.util.ArrayList;
import java.util.HashSet;
import java.util.Iterator;
import java.util.List;
import java.util.Set;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerLifecycleEvents;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.BlockTags;
import net.minecraft.util.Mth;
import net.minecraft.util.RandomSource;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.entity.projectile.arrow.AbstractArrow;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.levelgen.Heightmap;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Thời tiết thường ở Thế giới chính (nhiều kiểu cùng lúc được, bốc thăm mỗi ngày theo mùa):
// - Sương mù sáng sớm (Xuân / Thu nhiều, dày nhất ở sông hồ, đầm lầy), sương mù sau mưa.
// - Mưa phùn: một số cơn mưa chỉ lất phất (không sấm), cây ngoài trời lớn nhanh hơn chút.
// - Nồm ẩm (cuối Đông, đầu Xuân): trời mờ ẩm, nhỏ giọt trong nhà; người lạnh ẩm, mau mệt (đói nhanh hơn chút).
// - Ngày gió lớn (nhiều nhất mùa Thu): lá bay ngang trời, tên bắn bị gió đẩy lệch.
// - Sương giá (cuối Thu, Đông): sáng sớm cỏ lá trắng muối, lạnh hơn, cây ngoài trời chậm lớn.
// - Cầu vồng: ban ngày ngay sau mưa. Mưa sao băng: đêm quang, thỉnh thoảng có thiên thạch rơi xuống tạo hố có quặng.
// - Cực quang: đêm mùa Đông (client vẽ ở vùng lạnh).
// Gió thoảng ngày thường (lá rơi bay nhẹ, gió khẽ) do client tự làm, không cần server.
public final class AmbientWeather {
    public static final int FOG_MORNING = 1;
    public static final int FOG_RAIN = 2;
    public static final int DRIZZLE = 4;
    public static final int HUMID = 8;
    public static final int WINDY = 16;
    public static final int FROST = 32;
    public static final int RAINBOW = 64;
    public static final int METEORS = 128;
    public static final int AURORA = 256;

    public static final String[] NAMES = {"fog", "fog_after_rain", "drizzle", "humid", "windy", "frost", "rainbow", "meteors", "aurora"};

    // Lượt ngày (bốc thăm lúc sang ngày mới).
    private static long rolledDay = Long.MIN_VALUE;
    private static int dayFlags;
    // Theo mưa.
    private static boolean wasRaining;
    private static boolean drizzleRain;
    private static long fogRainUntil;
    private static long rainbowUntil;
    // Đang có (đã xét giờ trong ngày, mưa nắng) - gửi client, dùng cho thân nhiệt, cây trồng.
    private static volatile int active;
    private static int override = -1; // gametest / lệnh: ép cờ (-1 = không ép)
    private static int lastSent = -1;
    private static final List<PendingMeteor> METEORS_FALLING = new ArrayList<>();

    private record PendingMeteor(BlockPos landing, long impactAt) {}

    private AmbientWeather() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(AmbientWeather::tick);
        ServerLifecycleEvents.SERVER_STARTED.register(server -> reset());
    }

    private static void reset() {
        rolledDay = Long.MIN_VALUE;
        dayFlags = 0;
        wasRaining = false;
        drizzleRain = false;
        fogRainUntil = 0;
        rainbowUntil = 0;
        active = 0;
        lastSent = -1;
        METEORS_FALLING.clear();
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Ambient cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().ambient;
    }

    public static int active() {
        return override >= 0 ? override : active;
    }

    public static boolean has(int flag) {
        return (active() & flag) != 0;
    }

    // Gametest / lệnh: ép bộ cờ (-1 = thôi ép).
    public static void setOverride(int flags) {
        override = flags;
    }

    // Giờ trong ngày (0 = mặt trời mọc, 6000 = trưa, 12000 = lặn, 18000 = nửa đêm).
    public static int timeOfDay(Level level) {
        return (int) Math.floorMod(level.getOverworldClockTime(), SeasonManager.TICKS_PER_DAY);
    }

    public static boolean isMorning(int time) {
        return time >= 23000 || time < 2500;
    }

    public static boolean isNight(int time) {
        return time >= 13000 && time < 23000;
    }

    // Hướng gió mỗi ngày một khác (dùng chung server - client).
    public static Vec3 wind(Level level) {
        long day = Math.floorDiv(level.getOverworldClockTime(), SeasonManager.TICKS_PER_DAY);
        double angle = Math.toRadians(Math.floorMod(day * 2654435761L, 360L));
        return new Vec3(Math.cos(angle), 0, Math.sin(angle));
    }

    // ---------- Vòng chạy ----------

    private static void tick(MinecraftServer server) {
        ServerLevel level = server.overworld();
        if (level == null) {
            return;
        }
        if (!cfg().enabled || !com.tranquoc.soulfellow.extras.ExtrasRules.ambientWeather()) {
            active = 0;
            sync(server, level);
            return;
        }
        long now = level.getGameTime();
        long day = SeasonManager.worldDay(level);
        if (day != rolledDay) {
            rolledDay = day;
            dayFlags = rollDay(level, level.getRandom());
        }
        // Đọc cờ thời tiết thật, KHÔNG dùng level.isRaining() (= mức mưa > 0,2): mưa phùn ép mức mưa trên 0,2 nên isRaining()
        // luôn đúng, /weather clear xong vẫn mưa mãi.
        boolean raining = level.getWeatherData().isRaining();
        if (raining && !wasRaining) { // mưa bắt đầu: có phải mưa phùn không
            drizzleRain = cfg().drizzle && level.getRandom().nextFloat() < chance(drizzleChance(SeasonManager.currentSeason(level)));
        } else if (!raining && wasRaining) { // vừa tạnh
            if (cfg().fog && level.getRandom().nextFloat() < chance(0.5F)) {
                fogRainUntil = now + 2400;
            }
            int time = timeOfDay(level);
            if (cfg().rainbow && time > 500 && time < 10500 && level.getRandom().nextFloat() < chance(0.7F)) {
                rainbowUntil = now + 3600;
                for (ServerPlayer player : level.players()) {
                    player.sendSystemMessage(Component.translatable("soulfellow.ambient.start.rainbow").withStyle(ChatFormatting.AQUA));
                }
            }
        }
        wasRaining = raining;
        if (!raining) {
            drizzleRain = false;
        }
        if (raining && drizzleRain && level.isThundering()) {
            drizzleRain = false; // nổi giông thì thôi mưa phùn
        }
        if (raining && drizzleRain) {
            level.setRainLevel(Math.clamp(cfg().drizzleLevel, 0.21F, 1.0F)); // mưa lất phất (client nhận mức mưa này)
        }

        int time = timeOfDay(level);
        int flags = 0;
        if ((dayFlags & FOG_MORNING) != 0 && isMorning(time) && !raining) {
            flags |= FOG_MORNING;
        }
        if (now < fogRainUntil && !raining) {
            flags |= FOG_RAIN;
        }
        if (raining && drizzleRain) {
            flags |= DRIZZLE;
        }
        if ((dayFlags & HUMID) != 0) {
            flags |= HUMID;
        }
        if ((dayFlags & WINDY) != 0 && !level.isThundering()) {
            flags |= WINDY;
        }
        if ((dayFlags & FROST) != 0 && isMorning(time) && !raining) {
            flags |= FROST;
        }
        if (now < rainbowUntil && !raining && !level.isDarkOutside()) {
            flags |= RAINBOW;
        }
        if ((dayFlags & METEORS) != 0 && isNight(time) && !raining) {
            flags |= METEORS;
        }
        if ((dayFlags & AURORA) != 0 && isNight(time) && !raining) {
            flags |= AURORA;
        }
        int before = active;
        active = flags;
        announce(level, before, flags);
        effects(level, now);
        sync(server, level);
    }

    private static float chance(float base) {
        return Math.min(1.0F, base * cfg().frequency);
    }

    private static float drizzleChance(Season season) {
        return switch (season) {
            case SPRING -> 0.6F;
            case AUTUMN -> 0.35F;
            case WINTER -> 0.25F;
            case SUMMER -> 0.2F;
        };
    }

    // Bốc thăm các kiểu theo ngày.
    private static int rollDay(ServerLevel level, RandomSource random) {
        Season season = SeasonManager.currentSeason(level);
        int dayOfSeason = SeasonManager.dayOfSeason(level);
        int flags = 0;
        if (cfg().fog && random.nextFloat() < chance(switch (season) {
            case SPRING -> 0.35F;
            case SUMMER -> 0.1F;
            case AUTUMN -> 0.45F;
            case WINTER -> 0.25F;
        })) {
            flags |= FOG_MORNING;
        }
        boolean humidSeason = (season == Season.WINTER && dayOfSeason > 16) || (season == Season.SPRING && dayOfSeason <= 8);
        if (cfg().humid && humidSeason && random.nextFloat() < chance(0.4F)) {
            flags |= HUMID;
        }
        if (cfg().windy && random.nextFloat() < chance(switch (season) {
            case AUTUMN -> 0.35F;
            case SPRING, WINTER -> 0.15F;
            case SUMMER -> 0.05F;
        })) {
            flags |= WINDY;
        }
        boolean frostSeason = (season == Season.AUTUMN && dayOfSeason > 12) || season == Season.WINTER;
        if (cfg().frost && frostSeason && random.nextFloat() < chance(0.45F)) {
            flags |= FROST;
        }
        if (cfg().meteors && random.nextFloat() < chance(season == Season.SUMMER ? 0.12F : season == Season.AUTUMN ? 0.1F : 0.05F)) {
            flags |= METEORS;
        }
        if (cfg().aurora && season == Season.WINTER && random.nextFloat() < chance(0.45F)) {
            flags |= AURORA;
        }
        if (flags != 0) {
            Soulfellow.LOGGER.info("[Weather] Day {} ambient: {}", SeasonManager.worldDay(level), describe(flags));
        }
        return flags;
    }

    public static String describe(int flags) {
        StringBuilder sb = new StringBuilder();
        for (int i = 0; i < NAMES.length; i++) {
            if ((flags & (1 << i)) != 0) {
                sb.append(sb.isEmpty() ? "" : ", ").append(NAMES[i]);
            }
        }
        return sb.isEmpty() ? "none" : sb.toString();
    }

    // Báo trong khung chat khi một kiểu đáng chú ý vừa bắt đầu.
    private static void announce(ServerLevel level, int before, int now) {
        int started = now & ~before;
        for (int flag : new int[]{HUMID, WINDY, METEORS, AURORA}) {
            if ((started & flag) == 0) {
                continue;
            }
            String key = "soulfellow.ambient.start." + NAMES[Integer.numberOfTrailingZeros(flag)];
            for (ServerPlayer player : level.players()) {
                player.sendSystemMessage(Component.translatable(key).withStyle(ChatFormatting.AQUA));
            }
        }
    }

    private static void sync(MinecraftServer server, ServerLevel overworld) {
        int flags = active();
        if (flags == lastSent && server.getTickCount() % 40 != 0) {
            return;
        }
        lastSent = flags;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            ServerPlayNetworking.send(player, new AmbientWeatherPayload(player.level() == overworld ? flags : 0));
        }
    }

    // ---------- Tác động ----------

    private static void effects(ServerLevel level, long now) {
        if (has(HUMID) && now % 20 == 0) {
            for (ServerPlayer player : level.players()) {
                if (!player.isSpectator() && !player.getAbilities().invulnerable && !player.isInWater()) {
                    player.causeFoodExhaustion(cfg().humidExhaustion * 20); // bức bối, mau mệt
                }
            }
        }
        if (has(WINDY)) {
            windOnArrows(level);
        }
        if (has(METEORS) && cfg().meteorImpacts && now % 600 == 0 && level.getRandom().nextFloat() < 0.35F) {
            launchMeteor(level, null);
        }
        Iterator<PendingMeteor> it = METEORS_FALLING.iterator();
        while (it.hasNext()) {
            PendingMeteor meteor = it.next();
            if (now >= meteor.impactAt()) {
                it.remove();
                impact(level, meteor.landing());
            }
        }
    }

    // Gió lớn: tên đang bay bị đẩy lệch theo hướng gió (tên đã cắm thì thôi).
    private static void windOnArrows(ServerLevel level) {
        Vec3 push = wind(level).scale(cfg().windOnArrows);
        Set<AbstractArrow> seen = new HashSet<>();
        for (ServerPlayer player : level.players()) {
            AABB area = player.getBoundingBox().inflate(64.0);
            for (AbstractArrow arrow : level.getEntitiesOfClass(AbstractArrow.class, area,
                    a -> a.getDeltaMovement().lengthSqr() > 0.04 && level.canSeeSky(a.blockPosition()))) {
                if (seen.add(arrow)) {
                    arrow.addDeltaMovement(push);
                }
            }
        }
    }

    // ---------- Thân nhiệt, cây trồng ----------

    // Cộng vào nhiệt độ môi trường (Temperature.environment).
    public static double temperatureShift(Level level, BlockPos pos) {
        int flags = active();
        if (flags == 0 || level.dimension() != Level.OVERWORLD) {
            return 0.0;
        }
        boolean sky = level.canSeeSky(pos.above());
        double shift = 0.0;
        if ((flags & HUMID) != 0) {
            shift -= 3.0; // lạnh ẩm, cả trong nhà
        }
        if (sky && (flags & FROST) != 0) {
            shift -= 5.0;
        }
        if (sky && (flags & (FOG_MORNING | FOG_RAIN)) != 0) {
            shift -= 2.0;
        }
        return shift;
    }

    // Sương giá: cây ngoài trời chậm lớn buổi sáng.
    public static boolean frostSlows(Level level, BlockPos pos) {
        return has(FROST) && level.dimension() == Level.OVERWORLD && level.canSeeSky(pos.above());
    }

    // Mưa phùn: cây ngoài trời đang được mưa thì lớn thêm.
    public static boolean drizzleHelps(Level level, BlockPos pos) {
        return has(DRIZZLE) && level.dimension() == Level.OVERWORLD && level.isRainingAt(pos.above());
    }

    // ---------- Thiên thạch ----------

    // Phóng một thiên thạch rơi xuống cách người chơi 50-110 khối (near = null: chọn người chơi ngẫu nhiên ngoài trời).
    // Trả về chỗ rơi (null nếu không có ai).
    public static @Nullable BlockPos launchMeteor(ServerLevel level, @Nullable Player near) {
        RandomSource random = level.getRandom();
        if (near == null) {
            List<ServerPlayer> outside = level.getPlayers(p -> p.isAlive() && !p.isSpectator() && level.canSeeSky(p.blockPosition().above()));
            if (outside.isEmpty()) {
                return null;
            }
            near = outside.get(random.nextInt(outside.size()));
        }
        double angle = random.nextDouble() * Math.PI * 2;
        double dist = 50 + random.nextDouble() * 60;
        int x = (int) Math.floor(near.getX() + Math.cos(angle) * dist);
        int z = (int) Math.floor(near.getZ() + Math.sin(angle) * dist);
        BlockPos landing = new BlockPos(x, level.getHeight(Heightmap.Types.WORLD_SURFACE, x, z), z);
        double from = random.nextDouble() * Math.PI * 2;
        Vec3 start = new Vec3(x + Math.cos(from) * 120, landing.getY() + 140, z + Math.sin(from) * 120);
        Vec3 end = Vec3.atCenterOf(landing);
        int ticks = 60;
        METEORS_FALLING.add(new PendingMeteor(landing, level.getGameTime() + ticks));
        MeteorPayload payload = new MeteorPayload((float) start.x, (float) start.y, (float) start.z,
                (float) end.x, (float) end.y, (float) end.z, ticks);
        for (ServerPlayer player : level.players()) {
            if (player.distanceToSqr(end) < 320.0 * 320.0) {
                ServerPlayNetworking.send(player, payload);
            }
        }
        return landing;
    }

    private static void impact(ServerLevel level, BlockPos landing) {
        if (!level.hasChunkAt(landing)) {
            return;
        }
        boolean crater = isNatural(level, landing);
        if (crater) {
            makeCrater(level, landing, level.getRandom());
        }
        // Tiếng nổ, khói, đẩy lùi (không phá khối: hố tự đào ở trên, cháy hết trên không nếu gần nhà).
        level.explode(null, landing.getX() + 0.5, landing.getY() + 0.5, landing.getZ() + 0.5, crater ? 2.5F : 1.5F,
                Level.ExplosionInteraction.NONE);
        for (ServerPlayer player : level.players()) {
            double dist = Math.sqrt(player.distanceToSqr(Vec3.atCenterOf(landing)));
            if (dist < 200) {
                player.sendSystemMessage(Component.translatable(crater ? "soulfellow.ambient.meteor_landed" : "soulfellow.ambient.meteor_burned",
                        (int) dist).withStyle(ChatFormatting.GOLD));
            }
            if (crater && dist < 320 && ServerPlayNetworking.canSend(player, MeteorLandedPayload.TYPE)) {
                ServerPlayNetworking.send(player, new MeteorLandedPayload(landing));
            }
        }
        Soulfellow.LOGGER.info("[Weather] Meteorite {} at {}", crater ? "landed" : "burned up", landing);
    }

    // Chỗ rơi là đất tự nhiên, không có nhà cửa, rương, ruộng... trong bán kính 7 khối.
    public static boolean isNatural(ServerLevel level, BlockPos center) {
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-7, -3, -7), center.offset(7, 6, 7))) {
            if (level.getBlockEntity(pos) != null) {
                return false;
            }
            BlockState state = level.getBlockState(pos);
            if (state.is(BlockTags.PLANKS) || state.is(BlockTags.WOOL) || state.is(BlockTags.BEDS) || state.is(BlockTags.DOORS)
                    || state.is(BlockTags.FENCES) || state.is(Blocks.FARMLAND) || state.is(Blocks.GLASS) || state.is(Blocks.GLASS_PANE)
                    || state.is(Blocks.COBBLESTONE) || state.is(Blocks.STONE_BRICKS) || state.is(Blocks.TORCH)
                    || state.is(Blocks.WALL_TORCH) || state.is(Blocks.DIRT_PATH)) {
                return false;
            }
        }
        return true;
    }

    // Hố thiên thạch: lòng chảo sâu chừng 3 khối, viền Đá magma, Hắc diện thạch; giữa đáy là khối thiên thạch có quặng.
    public static void makeCrater(ServerLevel level, BlockPos surface, RandomSource random) {
        BlockPos center = surface.below();
        double radius = 3.5;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-5, -4, -5), center.offset(5, 4, 5))) {
            double dx = pos.getX() - center.getX();
            double dy = (pos.getY() - center.getY()) * 1.4; // lòng chảo dẹt
            double dz = pos.getZ() - center.getZ();
            double d = Math.sqrt(dx * dx + dy * dy + dz * dz);
            BlockState state = level.getBlockState(pos);
            if (state.is(Blocks.BEDROCK) || !level.getFluidState(pos).isEmpty()) {
                continue;
            }
            if (d <= radius) {
                level.setBlock(pos, Blocks.AIR.defaultBlockState(), 3);
            } else if (d <= radius + 1.0 && pos.getY() < center.getY() && !state.isAir()) {
                float r = random.nextFloat();
                if (r < 0.25F) {
                    level.setBlock(pos, Blocks.MAGMA_BLOCK.defaultBlockState(), 3);
                } else if (r < 0.4F) {
                    level.setBlock(pos, Blocks.OBSIDIAN.defaultBlockState(), 3);
                } else if (r < 0.55F) {
                    level.setBlock(pos, Blocks.BLACKSTONE.defaultBlockState(), 3);
                }
            }
        }
        // Khối thiên thạch 2x2x2 ở đáy hố.
        BlockPos core = center.below(2);
        boolean diamond = random.nextFloat() < cfg().meteorDiamondChance;
        boolean debris = random.nextFloat() < cfg().meteorDebrisChance;
        int i = 0;
        for (BlockPos pos : BlockPos.betweenClosed(core, core.offset(1, 1, 1))) {
            if (level.getBlockState(pos).is(Blocks.BEDROCK)) {
                continue;
            }
            BlockState block;
            if (i == 0) {
                block = Blocks.RAW_IRON_BLOCK.defaultBlockState();
            } else if (i == 1 && diamond) {
                block = Blocks.DEEPSLATE_DIAMOND_ORE.defaultBlockState();
            } else if (i == 2 && debris) {
                block = Blocks.ANCIENT_DEBRIS.defaultBlockState();
            } else if (i % 3 == 0) {
                block = Blocks.CRYING_OBSIDIAN.defaultBlockState();
            } else {
                block = random.nextBoolean() ? Blocks.IRON_ORE.defaultBlockState() : Blocks.MAGMA_BLOCK.defaultBlockState();
            }
            level.setBlock(pos.immutable(), block, 3);
            i++;
        }
        if (cfg().meteorFire) {
            for (int k = 0; k < 6; k++) {
                int fx = surface.getX() + random.nextInt(11) - 5;
                int fz = surface.getZ() + random.nextInt(11) - 5;
                BlockPos top = new BlockPos(fx, level.getHeight(Heightmap.Types.MOTION_BLOCKING, fx, fz), fz);
                if (level.getBlockState(top).isAir() && level.getBlockState(top.below()).isSolid()) {
                    level.setBlock(top, Blocks.FIRE.defaultBlockState(), 3);
                }
            }
        }
    }

    // ---------- Lệnh admin ----------

    // Bật ngay một kiểu (theo tên trong NAMES); "meteor" = phóng ngay một thiên thạch. Trả về lỗi (null = được).
    public static @Nullable Component command(ServerLevel level, String name, @Nullable Player near) {
        if (name.equals("meteor")) {
            return launchMeteor(level, near) == null ? Component.translatable("soulfellow.ambient.cmd.no_player") : null;
        }
        long now = level.getGameTime();
        switch (name) {
            case "fog" -> dayFlags |= FOG_MORNING;
            case "fog_after_rain" -> fogRainUntil = now + 2400;
            case "drizzle" -> {
                if (!level.isRaining()) {
                    return Component.translatable("soulfellow.storm.cmd.need_rain");
                }
                drizzleRain = true;
            }
            case "humid" -> dayFlags |= HUMID;
            case "windy" -> dayFlags |= WINDY;
            case "frost" -> dayFlags |= FROST;
            case "rainbow" -> rainbowUntil = now + 3600;
            case "meteors" -> dayFlags |= METEORS;
            case "aurora" -> dayFlags |= AURORA;
            case "calm" -> {
                dayFlags = 0;
                drizzleRain = false;
                fogRainUntil = 0;
                rainbowUntil = 0;
            }
            default -> {
                return Component.translatable("soulfellow.storm.cmd.unknown", name);
            }
        }
        return null;
    }

    // Kiểu nào cần đúng giờ mới hiện (để lệnh nhắc).
    public static @Nullable String needsTime(String name) {
        return switch (name) {
            case "fog", "frost" -> "soulfellow.ambient.cmd.morning";
            case "meteors", "aurora" -> "soulfellow.ambient.cmd.night";
            case "rainbow" -> "soulfellow.ambient.cmd.day";
            default -> null;
        };
    }
}
