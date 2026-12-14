package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonClimate;
import java.util.ArrayList;
import java.util.List;
import java.util.Set;
import net.minecraft.client.Minecraft;
import net.minecraft.client.color.block.BlockColors;
import net.minecraft.client.color.block.BlockTintSource;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.block.BlockAndTintGetter;
import net.minecraft.core.BlockPos;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

// Màu cây cỏ theo mùa: bọc nguồn màu vanilla của lá, cỏ, dây leo, lá rụng (BlockColors).
//   Thu: lá đỏ → cam → vàng như ba loại Lá dương, chuyển dần giữa các mảng (không cắt ô), Bạch dương vàng,
//   Vân sam hơi ngả, cỏ ngả cam.
//   Đông: chỗ đủ lạnh có tuyết thì lá, cỏ phủ trắng (kiểu Bedrock); chỗ ấm thì chỉ xỉn đi.
//   Xuân: xanh non hơn. Hạ: như vanilla.
// Rừng lốm đốm (vốn mùa thu quanh năm) giữ nguyên màu cỏ. Lá có màu sẵn trong texture (Anh đào, Sồi nhạt, Đỗ quyên,
// Dương) không tô màu nên không đổi.
public final class SeasonTint {
    private enum Kind { BROADLEAF, BIRCH, SPRUCE, WARM, MANGROVE, VINE, GRASS, LITTER }

    // Tông màu ba loại Lá dương (26.3).
    private static final int POPLAR_RED = 0xB83A26;
    private static final int POPLAR_ORANGE = 0xD9741E;
    private static final int POPLAR_YELLOW = 0xE3B23C;
    private static final int AUTUMN_GRASS = 0xC8913E;
    private static final int SNOW_LEAVES = 0xF0F4F4;
    private static final int SNOW_GRASS = 0xDCE3DA;
    private static final int DULL = 0x8A8C72;
    private static final int SPRING_GREEN = 0x7CD04B;

    private SeasonTint() {}

    // Gọi một lần sau BlockColors.createDefault().
    public static void wrap(BlockColors colors) {
        wrap(colors, Kind.BROADLEAF, Blocks.OAK_LEAVES, Blocks.DARK_OAK_LEAVES);
        wrap(colors, Kind.BIRCH, Blocks.BIRCH_LEAVES);
        wrap(colors, Kind.SPRUCE, Blocks.SPRUCE_LEAVES);
        wrap(colors, Kind.WARM, Blocks.JUNGLE_LEAVES, Blocks.ACACIA_LEAVES);
        wrap(colors, Kind.MANGROVE, Blocks.MANGROVE_LEAVES);
        wrap(colors, Kind.VINE, Blocks.VINE);
        wrap(colors, Kind.GRASS, Blocks.GRASS_BLOCK, Blocks.SHORT_GRASS, Blocks.FERN, Blocks.TALL_GRASS,
                Blocks.LARGE_FERN, Blocks.BUSH);
        wrap(colors, Kind.LITTER, Blocks.LEAF_LITTER);
    }

    private static void wrap(BlockColors colors, Kind kind, Block... blocks) {
        for (Block block : blocks) {
            List<BlockTintSource> layers = colors.getTintSources(block.defaultBlockState());
            if (layers.isEmpty()) {
                continue;
            }
            List<BlockTintSource> wrapped = new ArrayList<>(layers.size());
            for (BlockTintSource layer : layers) {
                wrapped.add(new Seasonal(layer, kind));
            }
            colors.register(List.copyOf(wrapped), block);
        }
    }

    private record Seasonal(BlockTintSource inner, Kind kind) implements BlockTintSource {
        @Override
        public int color(BlockState state) {
            return inner.color(state);
        }

        @Override
        public int colorInWorld(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            int base = inner.colorInWorld(state, level, pos);
            return base == -1 ? base : seasonal(base, kind, pos);
        }

        @Override
        public int colorAsTerrainParticle(BlockState state, BlockAndTintGetter level, BlockPos pos) {
            int base = inner.colorAsTerrainParticle(state, level, pos);
            return base == -1 ? base : seasonal(base, kind, pos);
        }

        @Override
        public Set<Property<?>> relevantProperties() {
            return inner.relevantProperties();
        }
    }

    private static final int FROST = 0xE8EEF0;

    static int seasonal(int base, Kind kind, BlockPos pos) {
        int color = bySeason(base, kind, pos);
        if (AmbientWeatherClient.frostTint() && kind != Kind.LITTER) { // sương giá buổi sáng: trắng muối
            return SeasonClimate.mix(color, FROST, kind == Kind.GRASS ? 0.55F : 0.45F);
        }
        return color;
    }

    private static int bySeason(int base, Kind kind, BlockPos pos) {
        Season season = SeasonClimate.tintSeason();
        return switch (season) {
            case SUMMER -> base;
            case SPRING -> kind == Kind.LITTER ? base : SeasonClimate.mix(base, SPRING_GREEN, kind == Kind.GRASS ? 0.18F : 0.22F);
            case AUTUMN -> autumn(base, kind, pos);
            case WINTER -> winter(base, kind, pos);
        };
    }

    private static int autumn(int base, Kind kind, BlockPos pos) {
        return switch (kind) {
            case BROADLEAF -> SeasonClimate.mix(base, autumnLeaf(blend(pos)), 0.85F);
            case BIRCH -> SeasonClimate.mix(base, autumnLeaf(0.65F + 0.35F * blend(pos)), 0.85F); // cam vàng → vàng
            case WARM -> SeasonClimate.mix(base, autumnLeaf(0.5F + 0.5F * blend(pos)), 0.7F);    // cam → vàng
            case MANGROVE -> SeasonClimate.mix(base, POPLAR_ORANGE, 0.35F);
            case SPRUCE -> SeasonClimate.mix(base, 0x7A6E3A, 0.2F);
            case VINE -> SeasonClimate.mix(base, autumnLeaf(0.25F * blend(pos)), 0.6F);           // đỏ → đỏ cam
            case GRASS -> isDappled(pos) ? base : SeasonClimate.mix(base, AUTUMN_GRASS, 0.5F);
            case LITTER -> SeasonClimate.mix(base, autumnLeaf(blend(pos)), 0.45F);
        };
    }

    // Dải màu lá Thu: 0 = đỏ, 0,5 = cam, 1 = vàng (tông ba loại Lá dương), chuyển dần qua các màu giữa.
    private static int autumnLeaf(float t) {
        return t < 0.5F ? SeasonClimate.mix(POPLAR_RED, POPLAR_ORANGE, t * 2.0F)
                : SeasonClimate.mix(POPLAR_ORANGE, POPLAR_YELLOW, (t - 0.5F) * 2.0F);
    }

    // Nhiễu mượt 0..1 theo vị trí: mảng màu cỡ vài cây chuyển dần sang nhau (không cắt ô), thêm lớp nhỏ cho lốm đốm
    // nhẹ và lệch chút theo độ cao để tán cây có chỗ đậm chỗ nhạt.
    private static float blend(BlockPos pos) {
        float big = noise(pos.getX() + pos.getY() * 0.35F, pos.getZ() - pos.getY() * 0.25F, 7.0F, 0);
        float small = noise(pos.getX(), pos.getZ() + pos.getY(), 2.5F, 1);
        return Math.max(0.0F, Math.min(1.0F, big * 0.8F + small * 0.2F));
    }

    private static float noise(float x, float z, float scale, int seed) {
        float fx = x / scale;
        float fz = z / scale;
        int x0 = (int) Math.floor(fx);
        int z0 = (int) Math.floor(fz);
        float tx = smooth(fx - x0);
        float tz = smooth(fz - z0);
        float a = corner(x0, z0, seed);
        float b = corner(x0 + 1, z0, seed);
        float c = corner(x0, z0 + 1, seed);
        float d = corner(x0 + 1, z0 + 1, seed);
        float top = a + (b - a) * tx;
        float bottom = c + (d - c) * tx;
        return top + (bottom - top) * tz;
    }

    private static float smooth(float t) {
        return t * t * (3.0F - 2.0F * t);
    }

    private static float corner(int x, int z, int seed) {
        int h = x * 73856093 ^ z * 19349663 ^ seed * 83492791;
        h ^= h >>> 13;
        h *= 0x5bd1e995;
        h ^= h >>> 15;
        return (h & 0xFFFF) / 65535.0F;
    }

    private static int winter(int base, Kind kind, BlockPos pos) {
        if (snowy(pos)) {
            return switch (kind) {
                case GRASS -> SeasonClimate.mix(base, SNOW_GRASS, 0.6F);
                case LITTER -> SeasonClimate.mix(base, SNOW_GRASS, 0.5F);
                default -> SeasonClimate.mix(base, SNOW_LEAVES, 0.8F);
            };
        }
        return kind == Kind.SPRUCE ? base : SeasonClimate.mix(base, DULL, 0.35F);
    }

    // Thông tin theo cột (x, z): lạnh có tuyết không, có phải Rừng lốm đốm không. Tra quần xã cho từng mặt của từng khối
    // lá rất tốn (mỗi khối gọi nhiều lần lúc dựng chunk), nên nhớ theo cột; sang mùa / đổi config thì xóa (clear).
    private static final int COMPUTED = 1;
    private static final int SNOWY = 2;
    private static final int DAPPLED = 4;
    private static final int MAX_COLUMNS = 262_144;
    private static final java.util.concurrent.ConcurrentHashMap<Long, Integer> COLUMNS = new java.util.concurrent.ConcurrentHashMap<>();

    public static void clear() {
        COLUMNS.clear();
    }

    private static int column(BlockPos pos) {
        long key = (pos.getX() & 0xFFFFFFFFL) | ((long) pos.getZ() << 32);
        Integer cached = COLUMNS.get(key);
        if (cached != null) {
            return cached;
        }
        ClientLevel level = Minecraft.getInstance().level;
        if (level == null) {
            return COMPUTED;
        }
        // Xét ở mực nước biển chứ không ở đúng độ cao của khối: game lạnh dần theo độ cao, xét từng khối thì cùng một
        // cây ngọn trắng gốc xanh.
        int sea = level.getSeaLevel();
        BlockPos ground = new BlockPos(pos.getX(), sea, pos.getZ());
        var holder = level.getBiome(ground);
        Biome biome = holder.value();
        int flags = COMPUTED;
        if (biome.hasPrecipitation() && biome.coldEnoughToSnow(ground, sea)) {
            flags |= SNOWY;
        }
        if (holder.unwrapKey().map(key2 -> key2.identifier().getPath().equals("dappled_forest")).orElse(false)) {
            flags |= DAPPLED;
        }
        if (COLUMNS.size() > MAX_COLUMNS) {
            COLUMNS.clear();
        }
        COLUMNS.put(key, flags);
        return flags;
    }

    private static boolean snowy(BlockPos pos) {
        return (column(pos) & SNOWY) != 0;
    }

    private static boolean isDappled(BlockPos pos) {
        return (column(pos) & DAPPLED) != 0;
    }
}
