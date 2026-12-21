package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.music.Song;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.NoteBlock;
import net.minecraft.world.level.block.entity.JukeboxBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 2: chơi nhạc như người chơi.
// - Khối nhạc: tìm dãy Khối nhạc quanh đây (12 khối), đứng giữa, chỉnh nốt từng khối (bấm chuột phải, mỗi lần lên
//   một nửa cung) cho khớp bài, rồi gõ theo bài. Nhạc cụ do khối bên dưới quyết định (khối Đồng theo mức gỉ ra Kèn
//   đồng bốn tiếng): bài cần nhạc cụ không có thì chơi bằng nhạc cụ cùng nhóm tiếng (trống thì bỏ). Ít khối hơn số nốt thì gom nốt gần nhau chơi tạm.
// - Máy hát đĩa: lấy Đĩa nhạc trong túi (không có thì lấy ở rương nhà), đi tới Máy hát đĩa gần nhất, có đĩa cũ thì lấy
//   ra, bỏ đĩa vào.
// Chủ phải ở gần (24 khối); đánh nhau, gục thì thôi. "tắt nhạc" thì dừng.
public class CompanionMusicGoal extends Goal {
    public enum Kind { NOTE_BLOCKS, JUKEBOX }

    public record Request(Kind kind, @Nullable Song song) {}

    private enum Phase { GO, TUNE, PLAY, FETCH_DISC, GO_JUKEBOX }

    private static final int SEARCH = 12;
    private static final double OWNER_RANGE = 24.0;
    private static final int TUNE_INTERVAL = 2;
    private static final int GIVE_UP = 600;

    private final SoulfellowEntity companion;
    private @Nullable Request request;
    private Phase phase = Phase.GO;
    private int phaseTicks;
    private BlockPos stage = BlockPos.ZERO;
    private final Map<Integer, BlockPos> blockFor = new HashMap<>(); // khóa nốt (nhạc cụ * 25 + cao độ) -> khối
    private final List<Integer> keyOf = new ArrayList<>();           // khóa đã sửa cho từng nốt của bài
    private final List<BlockPos> toTune = new ArrayList<>();
    private int noteIndex;
    private @Nullable BlockPos target;   // Máy hát đĩa / rương
    private boolean done;

    public CompanionMusicGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        Request req = companion.getMusicRequest();
        if (req == null || !ok()) {
            return false;
        }
        request = req;
        companion.setMusicRequest(null);
        return true;
    }

    private boolean ok() {
        Player owner = companion.getOwnerPlayer();
        return owner != null && owner.level() == companion.level() && companion.distanceToSqr(owner) < OWNER_RANGE * OWNER_RANGE
                && companion.getTarget() == null && !companion.isDowned() && !companion.isPassenger();
    }

    @Override
    public boolean canContinueToUse() {
        return !done && request != null && ok() && !companion.isMusicStopped();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        done = false;
        companion.clearMusicStop();
        if (!(companion.level() instanceof ServerLevel level) || request == null) {
            done = true;
            return;
        }
        if (request.kind() == Kind.JUKEBOX) {
            startJukebox(level);
        } else {
            startNoteBlocks(level);
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        request = null;
        blockFor.clear();
        keyOf.clear();
        toTune.clear();
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || request == null) {
            done = true;
            return;
        }
        phaseTicks++;
        if (phaseTicks > GIVE_UP && phase != Phase.PLAY) {
            done = true; // không tới được chỗ: thôi
            return;
        }
        switch (phase) {
            case GO -> tickGo();
            case TUNE -> tickTune(level);
            case PLAY -> tickPlay(level);
            case FETCH_DISC -> tickFetchDisc(level);
            case GO_JUKEBOX -> tickJukebox(level);
        }
    }

    private void setPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
    }

    // ---------- Khối nhạc ----------

    private void startNoteBlocks(ServerLevel level) {
        Song song = request.song();
        List<BlockPos> blocks = new ArrayList<>();
        BlockPos center = companion.blockPosition();
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-SEARCH, -4, -SEARCH), center.offset(SEARCH, 4, SEARCH))) {
            if (level.getBlockState(p).getBlock() instanceof NoteBlock) {
                blocks.add(p.immutable());
            }
        }
        if (song == null || blocks.isEmpty()) {
            companion.tellOwner(Component.translatable("soulfellow.music.no_blocks"));
            done = true;
            return;
        }
        // Gom các khối gần nhau nhất (quanh khối gần mình nhất), đủ gần để đứng giữa mà với tới hết.
        blocks.sort(Comparator.comparingDouble(p -> p.distSqr(companion.blockPosition())));
        BlockPos seed = blocks.get(0);
        blocks.removeIf(p -> p.distSqr(seed) > 6 * 6);
        double x = 0;
        double y = 0;
        double z = 0;
        for (BlockPos p : blocks) {
            x += p.getX();
            y += p.getY();
            z += p.getZ();
        }
        stage = BlockPos.containing(x / blocks.size(), y / blocks.size(), z / blocks.size());
        plan(level, song, blocks);
        companion.tellOwner(Component.translatable("soulfellow.music.start", song.title()));
        setPhase(Phase.GO);
    }

    // Nốt nào gõ khối nào: theo nhạc cụ của khối (khối bên dưới), mỗi khối một cao độ; thiếu khối thì gom về nốt gần nhất.
    private void plan(ServerLevel level, Song song, List<BlockPos> blocks) {
        Map<NoteBlockInstrument, List<BlockPos>> byInst = new HashMap<>();
        for (BlockPos p : blocks) {
            NoteBlockInstrument inst = level.getBlockState(p).getValue(NoteBlock.INSTRUMENT);
            if (inst.isTunable()) {
                byInst.computeIfAbsent(inst, k -> new ArrayList<>()).add(p);
            }
        }
        NoteBlockInstrument fallback = byInst.containsKey(NoteBlockInstrument.HARP) ? NoteBlockInstrument.HARP
                : byInst.keySet().stream().max(Comparator.comparingInt(i -> byInst.get(i).size())).orElse(null);
        // Đếm nốt theo nhạc cụ thật sẽ dùng.
        Map<NoteBlockInstrument, Map<Integer, Integer>> want = new HashMap<>();
        List<NoteBlockInstrument> used = new ArrayList<>();
        for (Song.Note n : song.notes()) {
            NoteBlockInstrument inst = byInst.containsKey(n.instrument()) ? n.instrument()
                    : substitute(n.instrument(), byInst.keySet(), fallback);
            used.add(inst);
            if (inst != null) {
                want.computeIfAbsent(inst, k -> new LinkedHashMap<>()).merge(n.pitch(), 1, Integer::sum);
            }
        }
        int needed = 0;
        for (Map.Entry<NoteBlockInstrument, Map<Integer, Integer>> e : want.entrySet()) {
            List<BlockPos> free = new ArrayList<>(byInst.get(e.getKey()));
            needed += e.getValue().size();
            // Cao độ dùng nhiều trước; khối đang đúng cao độ thì giữ nguyên, khỏi chỉnh.
            List<Integer> pitches = new ArrayList<>(e.getValue().keySet());
            pitches.sort(Comparator.comparingInt((Integer p) -> -e.getValue().get(p)));
            for (Integer pitch : pitches) {
                if (free.isEmpty()) {
                    break;
                }
                BlockPos pick = free.stream().filter(b -> level.getBlockState(b).getValue(NoteBlock.NOTE).intValue() == pitch)
                        .findFirst().orElse(free.get(0));
                free.remove(pick);
                blockFor.put(key(e.getKey(), pitch), pick);
                if (level.getBlockState(pick).getValue(NoteBlock.NOTE) != pitch.intValue()) {
                    toTune.add(pick);
                }
                tunedTo.put(pick, pitch);
            }
        }
        for (int i = 0; i < song.notes().size(); i++) {
            NoteBlockInstrument inst = used.get(i);
            int pitch = song.notes().get(i).pitch();
            if (inst == null) {
                keyOf.add(-1); // trống mà không có khối trống: bỏ
                continue;
            }
            int k = key(inst, pitch);
            if (!blockFor.containsKey(k)) {
                // gom về nốt gần nhất đã có khối
                int best = -1;
                int bestDist = Integer.MAX_VALUE;
                for (int p = 0; p <= 24; p++) {
                    if (blockFor.containsKey(key(inst, p)) && Math.abs(p - pitch) < bestDist) {
                        bestDist = Math.abs(p - pitch);
                        best = p;
                    }
                }
                k = best < 0 ? -1 : key(inst, best);
            }
            keyOf.add(k);
        }
        if (needed > blockFor.size()) {
            companion.tellOwner(Component.translatable("soulfellow.music.few_blocks", blocks.size(), needed));
        }
    }

    private final Map<BlockPos, Integer> tunedTo = new HashMap<>();

    // Nhạc cụ thay thế khi không có khối đúng nhạc cụ: cùng nhóm tiếng trước (Kèn đồng các mức gỉ thay nhau;
    // đàn dây; chuông; tiếng trầm; trống), không có thì Đàn hạc / nhạc cụ có nhiều khối nhất. Trống mà không có
    // khối trống thì bỏ.
    private static final List<List<NoteBlockInstrument>> GROUPS = List.of(
            List.of(NoteBlockInstrument.TRUMPET, NoteBlockInstrument.TRUMPET_EXPOSED, NoteBlockInstrument.TRUMPET_WEATHERED,
                    NoteBlockInstrument.TRUMPET_OXIDIZED, NoteBlockInstrument.FLUTE, NoteBlockInstrument.DIDGERIDOO),
            List.of(NoteBlockInstrument.HARP, NoteBlockInstrument.PLING, NoteBlockInstrument.GUITAR, NoteBlockInstrument.BANJO),
            List.of(NoteBlockInstrument.BELL, NoteBlockInstrument.CHIME, NoteBlockInstrument.IRON_XYLOPHONE,
                    NoteBlockInstrument.XYLOPHONE, NoteBlockInstrument.COW_BELL),
            List.of(NoteBlockInstrument.BASS, NoteBlockInstrument.DIDGERIDOO, NoteBlockInstrument.GUITAR),
            List.of(NoteBlockInstrument.FLUTE, NoteBlockInstrument.TRUMPET, NoteBlockInstrument.TRUMPET_EXPOSED),
            List.of(NoteBlockInstrument.BIT, NoteBlockInstrument.PLING, NoteBlockInstrument.HARP));
    private static final java.util.Set<NoteBlockInstrument> DRUMS = java.util.Set.of(
            NoteBlockInstrument.BASEDRUM, NoteBlockInstrument.SNARE, NoteBlockInstrument.HAT);

    private static @Nullable NoteBlockInstrument substitute(NoteBlockInstrument want, java.util.Set<NoteBlockInstrument> have,
                                                            @Nullable NoteBlockInstrument fallback) {
        if (DRUMS.contains(want)) {
            for (NoteBlockInstrument d : DRUMS) {
                if (have.contains(d)) {
                    return d;
                }
            }
            return null;
        }
        for (List<NoteBlockInstrument> group : GROUPS) {
            if (group.get(0) == want || group.contains(want)) {
                for (NoteBlockInstrument alt : group) {
                    if (have.contains(alt)) {
                        return alt;
                    }
                }
            }
        }
        return want.isTunable() ? fallback : null;
    }

    private static int key(NoteBlockInstrument inst, int pitch) {
        return inst.ordinal() * 25 + pitch;
    }

    private void tickGo() {
        if (allReachable()) {
            companion.getNavigation().stop();
            if (!toTune.isEmpty()) {
                companion.tellOwner(Component.translatable("soulfellow.music.tune"));
            }
            setPhase(toTune.isEmpty() ? Phase.PLAY : Phase.TUNE);
            noteIndex = 0;
            return;
        }
        if (phaseTicks % 20 == 1 || companion.getNavigation().isDone()) {
            companion.getNavigation().moveTo(stage.getX() + 0.5, stage.getY(), stage.getZ() + 0.5, 1.0);
        }
    }

    private boolean allReachable() {
        for (BlockPos p : blockFor.values()) {
            if (!BlockBreaking.canReachToPlace(companion, p)) {
                return false;
            }
        }
        return true;
    }

    // Chỉnh nốt: mỗi lần bấm lên nửa cung (24 thì quay về 0), khối kêu nốt mới như lúc người chơi chỉnh.
    private void tickTune(ServerLevel level) {
        if (toTune.isEmpty()) {
            setPhase(Phase.PLAY);
            noteIndex = 0;
            return;
        }
        if (phaseTicks % TUNE_INTERVAL != 0) {
            return;
        }
        BlockPos pos = toTune.get(0);
        BlockState state = level.getBlockState(pos);
        if (!(state.getBlock() instanceof NoteBlock)) {
            toTune.remove(0);
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
        int wanted = tunedTo.getOrDefault(pos, state.getValue(NoteBlock.NOTE));
        if (state.getValue(NoteBlock.NOTE) == wanted) {
            toTune.remove(0);
            return;
        }
        BlockState next = state.cycle(NoteBlock.NOTE);
        level.setBlock(pos, next, 3);
        ring(level, pos, next);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
    }

    private void tickPlay(ServerLevel level) {
        Song song = request.song();
        int t = phaseTicks - 1;
        boolean swung = false;
        while (noteIndex < song.notes().size() && song.notes().get(noteIndex).tick() <= t) {
            int k = keyOf.get(noteIndex);
            noteIndex++;
            BlockPos pos = k < 0 ? null : blockFor.get(k);
            if (pos == null) {
                continue;
            }
            BlockState state = level.getBlockState(pos);
            if (state.getBlock() instanceof NoteBlock) {
                companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
                ring(level, pos, state);
                if (!swung) {
                    companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                    swung = true;
                }
            }
        }
        if (noteIndex >= song.notes().size() && t > song.lengthTicks()) {
            companion.tellOwner(Component.translatable("soulfellow.music.done"));
            companion.gainTeamwork(0.5F);
            done = true;
        }
    }

    // Gõ khối như người chơi đánh vào: chỉ kêu khi bên trên trống (trừ đầu mob).
    private static void ring(ServerLevel level, BlockPos pos, BlockState state) {
        NoteBlockInstrument inst = state.getValue(NoteBlock.INSTRUMENT);
        if (inst.worksAboveNoteBlock() || level.getBlockState(pos.above()).isAir()) {
            level.blockEvent(pos, state.getBlock(), 0, 0);
            level.gameEvent(null, GameEvent.NOTE_BLOCK_PLAY, pos);
        }
    }

    // ---------- Máy hát đĩa ----------

    private void startJukebox(ServerLevel level) {
        target = findJukebox(level);
        if (target == null) {
            companion.tellOwner(Component.translatable("soulfellow.music.jukebox.none"));
            done = true;
            return;
        }
        if (discSlot() >= 0) {
            setPhase(Phase.GO_JUKEBOX);
            return;
        }
        BlockPos chest = chestWithDisc(level);
        if (chest == null) {
            companion.tellOwner(Component.translatable("soulfellow.music.jukebox.no_disc"));
            done = true;
            return;
        }
        jukebox = target;
        target = chest;
        setPhase(Phase.FETCH_DISC);
    }

    private @Nullable BlockPos jukebox;

    private @Nullable BlockPos findJukebox(ServerLevel level) {
        BlockPos c = companion.blockPosition();
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        for (BlockPos p : BlockPos.betweenClosed(c.offset(-16, -6, -16), c.offset(16, 6, 16))) {
            if (level.getBlockState(p).is(Blocks.JUKEBOX) && p.distSqr(c) < bestDist) {
                bestDist = p.distSqr(c);
                best = p.immutable();
            }
        }
        return best;
    }

    private int discSlot() {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).has(DataComponents.JUKEBOX_PLAYABLE)) {
                return i;
            }
        }
        return -1;
    }

    private @Nullable BlockPos chestWithDisc(ServerLevel level) {
        if (companion.getHome() == null || companion.getHome().dimension() != level.dimension()) {
            return null;
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(companion, level)) {
            if (level.getBlockEntity(pos) instanceof Container c) {
                for (int i = 0; i < c.getContainerSize(); i++) {
                    if (c.getItem(i).has(DataComponents.JUKEBOX_PLAYABLE)) {
                        return pos;
                    }
                }
            }
        }
        return null;
    }

    private boolean walkTo(BlockPos pos) {
        if (companion.distanceToSqr(Vec3.atCenterOf(pos)) <= 6.25 && BlockBreaking.canReachToPlace(companion, pos)) {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
            return true;
        }
        if (phaseTicks % 20 == 1 || companion.getNavigation().isDone()) {
            companion.getNavigation().moveTo(pos.getX() + 0.5, pos.getY(), pos.getZ() + 0.5, 1.0);
        }
        return false;
    }

    private void tickFetchDisc(ServerLevel level) {
        if (!walkTo(target)) {
            return;
        }
        if (level.getBlockEntity(target) instanceof Container c) {
            List<Integer> discs = new ArrayList<>();
            for (int i = 0; i < c.getContainerSize(); i++) {
                if (c.getItem(i).has(DataComponents.JUKEBOX_PLAYABLE)) {
                    discs.add(i);
                }
            }
            if (!discs.isEmpty()) {
                int slot = discs.get(companion.getRandom().nextInt(discs.size()));
                ItemStack left = companion.getBag().addItem(c.getItem(slot).split(1));
                if (!left.isEmpty()) {
                    c.getItem(slot).grow(left.getCount());
                }
                c.setChanged();
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            }
        }
        if (discSlot() < 0) {
            companion.tellOwner(Component.translatable("soulfellow.music.jukebox.no_disc"));
            done = true;
            return;
        }
        target = jukebox;
        setPhase(Phase.GO_JUKEBOX);
    }

    private void tickJukebox(ServerLevel level) {
        if (!walkTo(target)) {
            return;
        }
        if (!(level.getBlockEntity(target) instanceof JukeboxBlockEntity box)) {
            done = true;
            return;
        }
        int slot = discSlot();
        if (slot < 0) {
            done = true;
            return;
        }
        if (!box.getTheItem().isEmpty()) {
            ItemStack old = box.splitTheItem(1); // đĩa đang có: lấy ra cất vào túi
            ItemStack left = companion.getBag().addItem(old);
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
        ItemStack disc = companion.getBag().getItem(slot).split(1);
        box.setTheItem(disc);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.tellOwner(Component.translatable("soulfellow.music.jukebox.play", disc.getHoverName()));
        done = true;
    }
}
