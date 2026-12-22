package com.tranquoc.soulfellow.blueprint;

import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.resources.Identifier;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.Rotation;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.Property;

// Beta 2: một bản vẽ công trình: kích thước và danh sách khối (vị trí trong bản vẽ, trạng thái khối).
// Ô Không khí trong bản vẽ (vd. trong nhà) nằm riêng ở empty: chỗ phải để trống khi xây; Khối cấu trúc trống
// (structure_void) thì bỏ qua (giữ nguyên địa hình). Xếp từ dưới lên, trong một lớp thì khối đặc trước,
// khối bám (Đuốc, Cửa, Thang...) sau, để khi xây thì có chỗ bám.
public record Blueprint(String id, int sizeX, int sizeY, int sizeZ, List<Entry> blocks, List<BlockPos> empty) {
    public record Entry(BlockPos pos, BlockState state) {}

    public int blockCount() {
        return blocks.size();
    }

    // Vị trí thật: góc bản vẽ đặt ở anchor, xoay quanh anchor theo rotation.
    public BlockPos worldPos(BlockPos anchor, Rotation rotation, BlockPos local) {
        return anchor.offset(local.rotate(rotation));
    }

    public BlockState worldState(Rotation rotation, BlockState state) {
        return state.rotate(rotation);
    }

    // ---------- Đọc file ----------

    // Structure .nbt (Khối cấu trúc): size, palette (Name, Properties), blocks (pos, state).
    public static Blueprint fromStructure(String id, Map<String, Object> root) {
        List<Object> size = Nbt.list(root.get("size"));
        List<Object> palette = Nbt.list(root.get("palette"));
        if (palette.isEmpty()) {
            List<Object> palettes = Nbt.list(root.get("palettes"));
            palette = palettes.isEmpty() ? List.of() : Nbt.list(palettes.get(0));
        }
        List<BlockState> states = new ArrayList<>();
        for (Object p : palette) {
            states.add(state(Nbt.map(p)));
        }
        List<Entry> entries = new ArrayList<>();
        List<BlockPos> empty = new ArrayList<>();
        for (Object b : Nbt.list(root.get("blocks"))) {
            Map<String, Object> block = Nbt.map(b);
            List<Object> pos = Nbt.list(block.get("pos"));
            int index = Nbt.num(block.get("state"));
            if (pos.size() < 3 || index < 0 || index >= states.size()) {
                continue;
            }
            add(entries, empty, new BlockPos(Nbt.num(pos.get(0)), Nbt.num(pos.get(1)), Nbt.num(pos.get(2))), states.get(index));
        }
        return finish(id, size.size() >= 3 ? Nbt.num(size.get(0)) : 0, size.size() >= 3 ? Nbt.num(size.get(1)) : 0,
                size.size() >= 3 ? Nbt.num(size.get(2)) : 0, entries, empty);
    }

    // Litematica .litematic: Regions → mỗi vùng có Position, Size (có thể âm), BlockStatePalette, BlockStates (mảng long
    // nén bit, mỗi ô max(2, ceil(log2(số trạng thái))) bit, có thể vắt qua hai long; thứ tự x + z*sx + y*sx*sz).
    public static Blueprint fromLitematic(String id, Map<String, Object> root) {
        List<Entry> entries = new ArrayList<>();
        List<BlockPos> empty = new ArrayList<>();
        int minX = Integer.MAX_VALUE, minY = Integer.MAX_VALUE, minZ = Integer.MAX_VALUE;
        List<Entry> raw = new ArrayList<>();
        for (Object regionObj : Nbt.map(root.get("Regions")).values()) {
            Map<String, Object> region = Nbt.map(regionObj);
            Map<String, Object> position = Nbt.map(region.get("Position"));
            Map<String, Object> size = Nbt.map(region.get("Size"));
            int px = Nbt.num(position.get("x")), py = Nbt.num(position.get("y")), pz = Nbt.num(position.get("z"));
            int sx = Nbt.num(size.get("x")), sy = Nbt.num(size.get("y")), sz = Nbt.num(size.get("z"));
            // Size âm: vùng mở rộng về phía âm.
            int ox = sx < 0 ? px + sx + 1 : px, oy = sy < 0 ? py + sy + 1 : py, oz = sz < 0 ? pz + sz + 1 : pz;
            sx = Math.abs(sx);
            sy = Math.abs(sy);
            sz = Math.abs(sz);
            List<BlockState> states = new ArrayList<>();
            for (Object p : Nbt.list(region.get("BlockStatePalette"))) {
                states.add(state(Nbt.map(p)));
            }
            if (!(region.get("BlockStates") instanceof long[] longs) || states.isEmpty()) {
                continue;
            }
            int bits = Math.max(2, 32 - Integer.numberOfLeadingZeros(states.size() - 1));
            long mask = (1L << bits) - 1L;
            long volume = (long) sx * sy * sz;
            for (long index = 0; index < volume; index++) {
                long bitIndex = index * bits;
                int start = (int) (bitIndex >> 6);
                int end = (int) (((index + 1) * bits - 1) >> 6);
                int offset = (int) (bitIndex & 63);
                if (end >= longs.length) {
                    break;
                }
                long value = start == end ? (longs[start] >>> offset) & mask
                        : ((longs[start] >>> offset) | (longs[end] << (64 - offset))) & mask;
                if (value < 0 || value >= states.size()) {
                    continue;
                }
                int x = (int) (index % sx);
                int z = (int) ((index / sx) % sz);
                int y = (int) (index / ((long) sx * sz));
                BlockPos pos = new BlockPos(ox + x, oy + y, oz + z);
                raw.add(new Entry(pos, states.get((int) value)));
                minX = Math.min(minX, pos.getX());
                minY = Math.min(minY, pos.getY());
                minZ = Math.min(minZ, pos.getZ());
            }
        }
        int maxX = 0, maxY = 0, maxZ = 0;
        for (Entry e : raw) {
            BlockPos p = e.pos().offset(-minX, -minY, -minZ);
            add(entries, empty, p, e.state());
            maxX = Math.max(maxX, p.getX());
            maxY = Math.max(maxY, p.getY());
            maxZ = Math.max(maxZ, p.getZ());
        }
        return finish(id, maxX + 1, maxY + 1, maxZ + 1, entries, empty);
    }

    private static void add(List<Entry> entries, List<BlockPos> empty, BlockPos pos, BlockState state) {
        if (state.isAir()) {
            empty.add(pos);
        } else if (!state.is(Blocks.STRUCTURE_VOID) && !state.is(Blocks.STRUCTURE_BLOCK) && !state.is(Blocks.JIGSAW)) {
            entries.add(new Entry(pos, state));
        }
    }

    private static Blueprint finish(String id, int sx, int sy, int sz, List<Entry> entries, List<BlockPos> empty) {
        entries.sort(Comparator.<Entry>comparingInt(e -> e.pos().getY())
                .thenComparingInt(e -> attached(e.state()) ? 1 : 0)
                .thenComparingInt(e -> e.pos().getX())
                .thenComparingInt(e -> e.pos().getZ()));
        return new Blueprint(id, sx, sy, sz, List.copyOf(entries), List.copyOf(empty));
    }

    // Khối cần bám vào khối khác (đặt sau trong cùng lớp).
    private static boolean attached(BlockState state) {
        return !state.isCollisionShapeFullBlock(net.minecraft.world.level.EmptyBlockGetter.INSTANCE, BlockPos.ZERO);
    }

    // Palette: {Name: "minecraft:oak_stairs", Properties: {facing: "north", ...}} → BlockState; khối lạ thành Không khí.
    @SuppressWarnings({"unchecked", "rawtypes"})
    private static BlockState state(Map<String, Object> entry) {
        Object nameObj = entry.get("Name");
        if (!(nameObj instanceof String name)) {
            return Blocks.AIR.defaultBlockState();
        }
        Identifier key = Identifier.tryParse(name);
        if (key == null || !BuiltInRegistries.BLOCK.containsKey(key)) {
            return Blocks.AIR.defaultBlockState();
        }
        Block block = BuiltInRegistries.BLOCK.getValue(key);
        BlockState state = block.defaultBlockState();
        for (Map.Entry<String, Object> prop : Nbt.map(entry.get("Properties")).entrySet()) {
            Property property = block.getStateDefinition().getProperty(prop.getKey());
            if (property != null && prop.getValue() instanceof String value) {
                java.util.Optional parsed = property.getValue(value);
                if (parsed.isPresent()) {
                    state = state.setValue(property, (Comparable) parsed.get());
                }
            }
        }
        return state;
    }
}
