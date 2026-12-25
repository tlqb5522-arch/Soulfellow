package com.tranquoc.soulfellow.blueprint;

import com.mojang.serialization.Codec;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockTags;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import org.jspecify.annotations.Nullable;

// Nhật ký công trình gần nhất com xây: khối đất đá đã đào, khối đã đặt, để chủ bảo "hoàn tác" thì dỡ ra và lấp lại
// như cũ. Giữ work.undoDays ngày (trong game) từ lần xây cuối; xây công trình khác thì quên cái cũ.
public final class BuildJournal {
    public static final String UNDO = "undo:";
    private static final int MAX = 20000; // bản vẽ khổng lồ: phần vượt quá không hoàn tác được

    // before: khối đất đá phải lấp lại (Không khí: không cần). after: khối com đã đặt (Không khí: chỉ đào).
    public record Change(BlockState before, BlockState after) {}

    private static final BlockState AIR = Blocks.AIR.defaultBlockState();
    private @Nullable String id;
    private @Nullable BlockPos anchor;
    private String dimension = "";
    private long lastChange;
    private final Map<BlockPos, Change> changes = new LinkedHashMap<>();

    public static boolean isUndo(@Nullable String buildId) {
        return buildId != null && buildId.startsWith(UNDO);
    }

    public @Nullable String id() { return id; }

    public @Nullable BlockPos anchor() { return anchor; }

    public Map<BlockPos, Change> changes() { return changes; }

    public boolean in(ServerLevel level) {
        return dimension.equals(dimensionOf(level));
    }

    private static String dimensionOf(ServerLevel level) {
        return level.dimension().identifier().toString();
    }

    public boolean usable(long gameTime, int days) {
        return id != null && anchor != null && !changes.isEmpty() && gameTime - lastChange <= days * 24000L;
    }

    private void open(ServerLevel level, String buildId, BlockPos at) {
        String dim = dimensionOf(level);
        if (!buildId.equals(id) || !at.equals(anchor) || !dim.equals(dimension)) {
            changes.clear();
            id = buildId;
            anchor = at.immutable();
            dimension = dim;
        }
        lastChange = level.getGameTime();
    }

    public void dug(ServerLevel level, String buildId, BlockPos at, BlockPos pos, BlockState was) {
        open(level, buildId, at);
        Change old = changes.get(pos);
        put(pos, old != null ? old.before() : filling(was), AIR);
    }

    public void placed(ServerLevel level, String buildId, BlockPos at, BlockPos pos, BlockState now) {
        open(level, buildId, at);
        Change old = changes.get(pos);
        put(pos, old != null ? old.before() : AIR, now);
    }

    // Đang hoàn tác: đã gỡ khối com đặt ở ô này (còn phải lấp lại thì giữ).
    public void removed(BlockPos pos) {
        Change old = changes.get(pos);
        if (old != null) {
            put(pos, old.before(), AIR);
        }
    }

    private void put(BlockPos pos, BlockState before, BlockState after) {
        if (before.isAir() && after.isAir()) {
            changes.remove(pos);
        } else if (changes.containsKey(pos) || changes.size() < MAX) {
            changes.put(pos.immutable(), new Change(before, after));
        }
    }

    public void clear() {
        changes.clear();
        id = null;
        anchor = null;
    }

    // Lấp lại bằng khối nào: đất, cát, đá (đào ra Đá cuội thì lấp Đá cuội). Cây cỏ, gỗ, tuyết thì không trồng lại.
    private static BlockState filling(BlockState was) {
        if (was.is(Blocks.STONE)) {
            return Blocks.COBBLESTONE.defaultBlockState();
        }
        if (was.is(Blocks.DEEPSLATE)) {
            return Blocks.COBBLED_DEEPSLATE.defaultBlockState();
        }
        if (was.is(Blocks.GRASS_BLOCK) || was.is(Blocks.PODZOL) || was.is(Blocks.MYCELIUM) || was.is(Blocks.DIRT_PATH)
                || was.is(Blocks.FARMLAND) || was.is(Blocks.CLAY)) {
            return Blocks.DIRT.defaultBlockState();
        }
        if (was.is(BlockTags.DIRT) || was.is(BlockTags.SAND) || was.is(Blocks.GRAVEL) || was.is(Blocks.MOSS_BLOCK)
                || was.is(Blocks.MUD) || was.is(Blocks.END_STONE) || was.is(Blocks.COARSE_DIRT) || was.is(Blocks.ROOTED_DIRT)
                || was.is(BlockTags.BASE_STONE_OVERWORLD) || was.is(BlockTags.BASE_STONE_NETHER)) {
            return was.getBlock().defaultBlockState();
        }
        return AIR;
    }

    // Đất đá dùng lấp hố được.
    public static boolean earth(BlockState state) {
        return state.is(Blocks.COBBLESTONE) || state.is(Blocks.COBBLED_DEEPSLATE) || !filling(state).isAir();
    }

    // Khối ở đây còn đúng là khối com đã đặt (Đất đã mọc cỏ vẫn tính). Chủ thay khối khác thì để yên.
    public static boolean stillThere(BlockState placed, BlockState here) {
        return !placed.isAir() && (here.is(placed.getBlock()) || placed.is(Blocks.DIRT) && here.is(Blocks.GRASS_BLOCK));
    }

    // ---------- Lưu / đọc: bảng khối dùng chung + ba dãy số, mỗi ô chỉ tốn 16 byte ----------

    public void save(ValueOutput output) {
        if (id == null || anchor == null || changes.isEmpty()) {
            return;
        }
        List<BlockState> palette = new ArrayList<>();
        Map<BlockState, Integer> index = new LinkedHashMap<>();
        List<Long> cells = new ArrayList<>();
        List<Integer> before = new ArrayList<>();
        List<Integer> after = new ArrayList<>();
        for (Map.Entry<BlockPos, Change> e : changes.entrySet()) {
            cells.add(e.getKey().asLong());
            before.add(indexOf(e.getValue().before(), palette, index));
            after.add(indexOf(e.getValue().after(), palette, index));
        }
        ValueOutput out = output.child("BuildJournal");
        out.putString("Id", id);
        out.store("Anchor", BlockPos.CODEC, anchor);
        out.putString("Dimension", dimension);
        out.putLong("Time", lastChange);
        out.store("Palette", BlockState.CODEC.listOf(), palette);
        out.store("Cells", Codec.LONG.listOf(), cells);
        out.store("Before", Codec.INT.listOf(), before);
        out.store("After", Codec.INT.listOf(), after);
    }

    private static int indexOf(BlockState state, List<BlockState> palette, Map<BlockState, Integer> index) {
        return index.computeIfAbsent(state, s -> {
            palette.add(s);
            return palette.size() - 1;
        });
    }

    public void load(ValueInput input) {
        clear();
        ValueInput in = input.child("BuildJournal").orElse(null);
        if (in == null) {
            return;
        }
        List<BlockState> palette = in.read("Palette", BlockState.CODEC.listOf()).orElse(List.of());
        List<Long> cells = in.read("Cells", Codec.LONG.listOf()).orElse(List.of());
        List<Integer> before = in.read("Before", Codec.INT.listOf()).orElse(List.of());
        List<Integer> after = in.read("After", Codec.INT.listOf()).orElse(List.of());
        String savedId = in.getStringOr("Id", "");
        BlockPos savedAnchor = in.read("Anchor", BlockPos.CODEC).orElse(null);
        if (savedId.isEmpty() || savedAnchor == null || before.size() != cells.size() || after.size() != cells.size()) {
            return; // gỡ mod nên mất khối trong bảng...: không đoán, coi như không có nhật ký
        }
        for (int i = 0; i < cells.size(); i++) {
            int b = before.get(i);
            int a = after.get(i);
            if (b >= 0 && a >= 0 && b < palette.size() && a < palette.size()) {
                put(BlockPos.of(cells.get(i)), palette.get(b), palette.get(a));
            }
        }
        id = savedId;
        anchor = savedAnchor;
        dimension = in.getStringOr("Dimension", "");
        lastChange = in.getLongOr("Time", 0L);
    }

    // Đồ gắn vào khối khác (Đuốc, Cửa, Thang...) gỡ trước khối đặc cùng lớp.
    public static boolean solid(BlockState state) {
        return state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }
}
