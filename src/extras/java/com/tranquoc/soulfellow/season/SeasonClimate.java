package com.tranquoc.soulfellow.season;

import net.minecraft.core.BlockPos;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.SnowLayerBlock;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Khí hậu theo mùa: nhiệt độ quần xã (Đông lạnh đi nên vùng ôn đới có tuyết, nước đóng băng), màu lá / cỏ (client),
// mưa nắng theo mùa, và sang mùa ấm thì tuyết / băng do mùa Đông tạo ra tan dần. Băng tuyết của quần xã vốn lạnh
// (Đồng bằng tuyết, Rừng taiga tuyết...) giữ nguyên.
// Mùa đọc từ đồng hồ thế giới (SeasonManager): server cập nhật mỗi tick, client tự tính từ thế giới của mình.
public final class SeasonClimate {
    private static volatile Season current = Season.SPRING;
    private static volatile Season tint = Season.SUMMER; // client: màu đang vẽ (Hạ = như vanilla)
    private static @Nullable Season override; // gametest
    private static final ThreadLocal<Boolean> RAW = ThreadLocal.withInitial(() -> false);

    private SeasonClimate() {}

    // ---------- Mùa hiện tại ----------

    public static void serverTick(MinecraftServer server) {
        ServerLevel overworld = server.overworld();
        if (overworld != null) {
            current = SeasonManager.currentSeason(overworld);
        }
    }

    // Client: gọi mỗi tick với thế giới đang chơi. Trả về true khi màu cần vẽ lại (vừa sang mùa / bật tắt config).
    public static boolean clientTick(net.minecraft.world.level.Level level) {
        Season season = SeasonManager.currentSeason(level);
        current = season;
        Season wanted = cfg().colors && com.tranquoc.soulfellow.extras.ExtrasRules.seasons() ? season : Season.SUMMER;
        if (wanted != tint) {
            tint = wanted;
            return true;
        }
        return false;
    }

    public static Season season() {
        return override != null ? override : current;
    }

    // Gametest: ép một mùa (null = bỏ ép).
    public static void setOverride(@Nullable Season season) {
        override = season;
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Seasons cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().seasons;
    }

    // ---------- Nhiệt độ ----------

    // Cộng vào nhiệt độ quần xã. Mưa thành tuyết dưới 0,15: Đồng bằng (0,8) mùa Đông còn 0,05 nên có tuyết; Sa mạc,
    // Xavan (2,0) vẫn nóng; Rừng rậm (0,95) còn 0,2: vẫn mưa (cả trên ngọn cây cao), không lấm tấm tuyết.
    public static float temperatureOffset(Season season) {
        return switch (season) {
            case SPRING -> 0.0F;
            case SUMMER -> 0.2F;
            case AUTUMN -> -0.2F;
            case WINTER -> -0.75F;
        };
    }

    public static float adjust(float temperature) {
        if (RAW.get() || !cfg().winterSnow || !com.tranquoc.soulfellow.extras.ExtrasRules.seasons()) {
            return temperature;
        }
        return temperature + temperatureOffset(season());
    }

    // Quần xã này (không tính mùa) có ấm đủ để mưa không: ấm thì băng tuyết ở đây là do mùa, sang mùa ấm thì tan.
    public static boolean warmWithoutSeason(Biome biome, BlockPos pos, int seaLevel) {
        RAW.set(true);
        try {
            return biome.warmEnoughToRain(pos, seaLevel);
        } finally {
            RAW.set(false);
        }
    }

    // ---------- Tan băng tuyết ----------

    // Gọi ở đầu ServerLevel.tickPrecipitation: cột này hết lạnh thì tuyết mỏng đi một lớp, băng mặt nước tan ra nước.
    public static void meltAt(ServerLevel level, BlockPos top, BlockPos below) {
        if (!cfg().winterSnow) {
            return;
        }
        Biome biome = level.getBiome(top).value();
        int sea = level.getSeaLevel();
        if (!biome.warmEnoughToRain(top, sea) || !warmWithoutSeason(biome, top, sea)) {
            return; // còn lạnh (Đông, hoặc quần xã vốn lạnh)
        }
        BlockState state = level.getBlockState(top);
        if (state.is(Blocks.SNOW)) {
            int layers = state.getValue(SnowLayerBlock.LAYERS);
            level.setBlockAndUpdate(top, layers > 1 ? state.setValue(SnowLayerBlock.LAYERS, layers - 1)
                    : Blocks.AIR.defaultBlockState());
        }
        if (level.getBlockState(below).is(Blocks.ICE)) {
            level.setBlockAndUpdate(below, Blocks.WATER.defaultBlockState()); // như IceBlock tan (26.4 đổi meltsInto thành hàm thường)
        }
    }

    // ---------- Nước ruộng mùa Đông ----------

    public enum Frost { NONE, AT_RISK, FROZEN }

    // Nước trong ruộng (tâm `center`, nửa rộng hx / hz, lệch cao dy) mùa Đông có đóng băng không: nước lộ trời (khối cao
    // nhất của cột) mà đèn chiếu dưới 10 thì đóng băng (như vanilla). Mái che hoặc đèn sát mặt nước là giữ được.
    // FROZEN: đã có Băng ở mặt ruộng; AT_RISK: có nước sẽ đóng băng khi vào Đông; NONE: quần xã ấm hoặc đã che chắn.
    public static Frost farmFrost(ServerLevel level, BlockPos center, int hx, int hz, int dy) {
        Biome biome = level.getBiome(center).value();
        if (biome.getBaseTemperature() + temperatureOffset(Season.WINTER) >= 0.15F
                || !warmWithoutSeason(biome, center, level.getSeaLevel())) {
            return Frost.NONE; // mùa Đông ở đây vẫn ấm, hoặc quần xã vốn lạnh (ruộng vốn phải che)
        }
        Frost result = Frost.NONE;
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-hx, -dy, -hz), center.offset(hx, dy, hz))) {
            BlockState state = level.getBlockState(pos);
            boolean ice = state.is(Blocks.ICE);
            boolean water = !ice && level.getFluidState(pos).isSourceOfType(net.minecraft.world.level.material.Fluids.WATER);
            if (!ice && !water) {
                continue;
            }
            if (!level.getHeightmapPos(net.minecraft.world.level.levelgen.Heightmap.Types.MOTION_BLOCKING, pos).below().equals(pos)
                    || level.getBrightness(net.minecraft.world.level.LightLayer.BLOCK, pos) >= 10) {
                continue; // có mái che, hoặc có đèn
            }
            if (ice) {
                return Frost.FROZEN;
            }
            result = Frost.AT_RISK;
        }
        return result;
    }

    // ---------- Màu lá, cỏ (client) ----------

    // Client: mùa đang dùng để tô màu (Hạ = như vanilla, cũng là khi tắt seasons.colors).
    public static Season tintSeason() {
        return tint;
    }

    // Trộn màu RGB (giữ kênh alpha của màu gốc).
    public static int mix(int from, int to, float t) {
        int a = from & 0xFF000000;
        int r = Math.round(((from >> 16) & 0xFF) * (1 - t) + ((to >> 16) & 0xFF) * t);
        int g = Math.round(((from >> 8) & 0xFF) * (1 - t) + ((to >> 8) & 0xFF) * t);
        int b = Math.round((from & 0xFF) * (1 - t) + (to & 0xFF) * t);
        return a | r << 16 | g << 8 | b;
    }

    // ---------- Mưa nắng ----------

    // Hệ số nhân cho khoảng thời gian vừa bốc thăm: chờ mưa / mưa kéo dài / chờ giông / giông kéo dài.
    public static double rainDelay(Season season) {
        return switch (season) {
            case SPRING -> 0.6;
            case SUMMER -> 1.6;
            case AUTUMN -> 1.0;
            case WINTER -> 1.2;
        };
    }

    public static double rainDuration(Season season) {
        return switch (season) {
            case SPRING -> 1.4;
            case SUMMER -> 0.7;
            default -> 1.0;
        };
    }

    public static double thunderDelay(Season season) {
        return switch (season) {
            case SPRING -> 1.5;
            case SUMMER -> 0.4;
            case AUTUMN -> 1.0;
            case WINTER -> 4.0; // gần như không có giông (vẫn gọi /weather thunder được)
        };
    }

    public static int scale(int ticks, double factor) {
        return Math.max(1, (int) Math.round(ticks * factor));
    }

    public static boolean weatherEnabled() {
        return cfg().weather && com.tranquoc.soulfellow.extras.ExtrasRules.seasons();
    }

    public static boolean snowEnabled() {
        return cfg().winterSnow && com.tranquoc.soulfellow.extras.ExtrasRules.seasons();
    }

    // Chưa dùng: để dành nếu cần ngẫu nhiên theo mùa.
    static int sample(RandomSource random, int min, int max) {
        return min + random.nextInt(Math.max(1, max - min + 1));
    }
}
