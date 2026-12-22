package com.tranquoc.soulfellow.music;

import java.util.List;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;

// Beta 2: một bài hát cho Khối nhạc. Nốt tính theo tick của game (20 tick / giây), cao độ 0–24 như Khối nhạc
// (0 = Fa thăng 3, 24 = Fa thăng 5).
public record Song(String id, String title, String author, List<Note> notes, int lengthTicks) {
    public record Note(int tick, NoteBlockInstrument instrument, int pitch) {}
}
