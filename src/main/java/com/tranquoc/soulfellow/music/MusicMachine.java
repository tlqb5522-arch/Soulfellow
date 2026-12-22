package com.tranquoc.soulfellow.music;

import com.tranquoc.soulfellow.blueprint.Blueprint;
import com.tranquoc.soulfellow.blueprint.Blueprints;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.ButtonBlock;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.RepeaterBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.AttachFace;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;

// Beta 2: dựng bản vẽ máy nhạc từ một bài hát, để bạn đồng hành xây (CompanionBuildGoal).
// Một đường Bộ lặp chạy vòng rắn (hàng dài 16 ô theo +X, hết hàng rẽ xuống 3 ô theo +Z rồi chạy ngược lại):
// - Mỗi nhịp có nốt là một "trạm": khối đặc nhận tín hiệu từ Bộ lặp phía sau; Khối nhạc đặt cạnh khối đó (một bên)
//   và trên nóc khối đó. Khối bên dưới Khối nhạc quyết định nhạc cụ: Khối nhạc bên cạnh đứng trên khối nhạc cụ,
//   Khối nhạc trên nóc thì chính khối trạm là khối nhạc cụ (chỉ dùng khối dẫn tín hiệu được).
// - Giữa hai trạm là các Bộ lặp chỉnh độ trễ (1–4 nhịp redstone = 0,1–0,4 giây) cho đúng thời gian giữa hai nốt.
// - Đầu máy là một Nút bấm (có Đuốc cắm cạnh để dễ thấy): bấm là phát cả bài. Khối nhạc đặt sẵn đúng nốt.
// Mỗi trạm chơi tối đa 2 nốt cùng lúc (bài nhiều bè hơn thì bỏ bớt). Thời gian làm tròn theo nhịp redstone.
public final class MusicMachine {
    private static final int ROW = 16;
    private static final int CONNECTOR = 2;

    private MusicMachine() {}

    // Khối đặt dưới Khối nhạc để ra nhạc cụ (khối Đồng đã đánh sáp để không gỉ thêm).
    public static Block baseFor(NoteBlockInstrument inst) {
        return switch (inst) {
            case BASS -> Blocks.OAK_PLANKS;
            case BASEDRUM -> Blocks.COBBLESTONE;
            case SNARE -> Blocks.SAND;
            case HAT -> Blocks.GLASS;
            case FLUTE -> Blocks.CLAY;
            case BELL -> Blocks.GOLD_BLOCK;
            case GUITAR -> byId("white_wool");
            case CHIME -> Blocks.PACKED_ICE;
            case XYLOPHONE -> Blocks.BONE_BLOCK;
            case IRON_XYLOPHONE -> Blocks.IRON_BLOCK;
            case COW_BELL -> Blocks.SOUL_SAND;
            case DIDGERIDOO -> Blocks.PUMPKIN;
            case BIT -> Blocks.EMERALD_BLOCK;
            case BANJO -> Blocks.HAY_BLOCK;
            case PLING -> Blocks.GLOWSTONE;
            case TRUMPET -> byId("waxed_copper_block");
            case TRUMPET_EXPOSED -> byId("waxed_exposed_copper");
            case TRUMPET_WEATHERED -> byId("waxed_weathered_copper");
            case TRUMPET_OXIDIZED -> byId("waxed_oxidized_copper");
            default -> Blocks.DIRT; // Đàn hạc
        };
    }

    // Tra khối theo id (tên hằng số trong Blocks đổi theo bản game; id thì giữ nguyên). Không có thì dùng Đất (Đàn hạc).
    private static Block byId(String id) {
        Block b = net.minecraft.core.registries.BuiltInRegistries.BLOCK.getValue(
                net.minecraft.resources.Identifier.withDefaultNamespace(id));
        return b == Blocks.AIR ? Blocks.DIRT : b;
    }

    // Khối trạm phải dẫn được tín hiệu (Kính, Đá phát sáng thì không).
    private static boolean conducts(Block b) {
        return b != Blocks.GLASS && b != Blocks.GLOWSTONE && b != Blocks.SAND;
    }

    public static String idFor(Song song) {
        return "auto:music_machine:" + song.id();
    }

    // Dựng (và ghi nhớ) bản vẽ máy cho bài; trả về số khối.
    public static Blueprint build(Song song) {
        // Gom nốt theo nhịp redstone (2 tick game).
        TreeMap<Integer, List<Song.Note>> steps = new TreeMap<>();
        for (Song.Note n : song.notes()) {
            if (!n.instrument().isTunable()) {
                continue;
            }
            steps.computeIfAbsent(Math.round(n.tick() / 2.0F), k -> new ArrayList<>()).add(n);
        }
        Map<BlockPos, BlockState> blocks = new HashMap<>();
        List<Integer> times = new ArrayList<>(steps.keySet());
        Block floor = Blocks.STRUCTURE_VOID; // chỗ đỡ: đất / đá sẵn có là được, trống thì đặt khối lót

        BlockPos pos = new BlockPos(0, 1, 0);
        Direction dir = Direction.EAST;
        Direction rowDir = Direction.EAST;
        int segLen = 0;
        boolean prevRepeater = false;
        int next = 0;
        int rem = times.isEmpty() ? 0 : times.get(0);
        // Đầu máy: khối + Nút bấm phía sau.
        blocks.put(new BlockPos(-1, 1, 0), Blocks.STONE_BUTTON.defaultBlockState()
                .setValue(ButtonBlock.FACE, AttachFace.WALL).setValue(ButtonBlock.FACING, Direction.WEST));
        blocks.put(new BlockPos(-1, 0, 0), floor.defaultBlockState());
        // Đánh dấu đầu máy: Đuốc đứng cạnh Nút (Đuốc không làm khối nào bên cạnh có tín hiệu).
        blocks.put(new BlockPos(-1, 1, 1), Blocks.TORCH.defaultBlockState());
        blocks.put(new BlockPos(-1, 0, 1), floor.defaultBlockState());
        boolean first = true;
        int guard = 0;
        while (next < times.size() && guard++ < 4000) {
            if (!first) {
                pos = pos.relative(dir);
                segLen++;
            }
            boolean corner = !first && prevRepeater
                    && ((dir == rowDir && segLen >= ROW) || (dir == Direction.SOUTH && segLen >= CONNECTOR + 1));
            blocks.put(pos.below(), floor.defaultBlockState());
            if (first || corner || rem == 0) {
                // Khối: đầu máy, chỗ rẽ, hoặc trạm.
                Direction side = corner || dir == Direction.SOUTH
                        ? rowDir : Direction.NORTH; // bên đặt Khối nhạc
                if (rem == 0) {
                    station(blocks, pos, side, steps.get(times.get(next)));
                    next++;
                    rem = next < times.size() ? times.get(next) - times.get(next - 1) : 0;
                } else {
                    blocks.put(pos, Blocks.COBBLESTONE.defaultBlockState()); // khối rẽ / đầu máy: phải dẫn tín hiệu
                }
                prevRepeater = false;
                if (corner) {
                    if (dir == rowDir) {
                        dir = Direction.SOUTH;
                    } else {
                        rowDir = rowDir.getOpposite();
                        dir = rowDir;
                    }
                    segLen = 0;
                }
                first = false;
                continue;
            }
            int delay = Math.min(4, rem);
            rem -= delay;
            blocks.put(pos, Blocks.REPEATER.defaultBlockState()
                    .setValue(RepeaterBlock.FACING, dir.getOpposite()).setValue(RepeaterBlock.DELAY, delay));
            prevRepeater = true;
        }
        int minX = 0, minY = 0, minZ = 0, maxX = 0, maxY = 0, maxZ = 0;
        for (BlockPos p : blocks.keySet()) {
            minX = Math.min(minX, p.getX()); minY = Math.min(minY, p.getY()); minZ = Math.min(minZ, p.getZ());
            maxX = Math.max(maxX, p.getX()); maxY = Math.max(maxY, p.getY()); maxZ = Math.max(maxZ, p.getZ());
        }
        BlockPos shift = new BlockPos(-minX, -minY, -minZ);
        List<Blueprint.Entry> entries = new ArrayList<>();
        for (Map.Entry<BlockPos, BlockState> e : blocks.entrySet()) {
            entries.add(new Blueprint.Entry(e.getKey().offset(shift), e.getValue()));
        }
        // Dưới lên trên; trong một lớp: khối đặc trước, Bộ lặp / Nút / Khối nhạc sau (cần khối đỡ).
        entries.sort(java.util.Comparator.comparingInt((Blueprint.Entry e) -> e.pos().getY())
                .thenComparingInt(e -> e.state().isSolid() && !(e.state().getBlock() instanceof NoteBlock) ? 0 : 1)
                .thenComparingInt(e -> e.pos().getX()).thenComparingInt(e -> e.pos().getZ()));
        Blueprint bp = new Blueprint(idFor(song), maxX - minX + 1, maxY - minY + 1, maxZ - minZ + 1, entries, List.of());
        Blueprints.putDynamic(bp);
        return bp;
    }

    // Trạm: khối đặc (là khối nhạc cụ của Khối nhạc trên nóc), Khối nhạc bên cạnh đứng trên khối nhạc cụ của nó.
    private static void station(Map<BlockPos, BlockState> blocks, BlockPos pos, Direction side, List<Song.Note> notes) {
        Song.Note top = null;
        Song.Note beside = null;
        for (Song.Note n : notes) {
            if (top == null && conducts(baseFor(n.instrument()))) {
                top = n;
            } else if (beside == null) {
                beside = n;
            }
        }
        Block stationBlock = top != null ? baseFor(top.instrument()) : Blocks.COBBLESTONE;
        blocks.put(pos, stationBlock.defaultBlockState());
        if (top != null) {
            blocks.put(pos.above(), noteBlock(top));
        }
        if (beside != null) {
            BlockPos at = pos.relative(side);
            // Đàn hạc: khối thường nào cũng ra Đàn hạc, chỉ cần chỗ đỡ.
            blocks.put(at.below(), beside.instrument() == NoteBlockInstrument.HARP
                    ? Blocks.STRUCTURE_VOID.defaultBlockState() : baseFor(beside.instrument()).defaultBlockState());
            blocks.put(at, noteBlock(beside));
        }
    }

    private static BlockState noteBlock(Song.Note n) {
        return Blocks.NOTE_BLOCK.defaultBlockState().setValue(NoteBlock.INSTRUMENT, n.instrument())
                .setValue(NoteBlock.NOTE, n.pitch());
    }
}
