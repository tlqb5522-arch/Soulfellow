package com.tranquoc.soulfellow.music;

import java.io.DataInputStream;
import java.io.IOException;
import java.io.InputStream;
import java.nio.charset.StandardCharsets;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.level.block.state.properties.NoteBlockInstrument;

// Đọc file Note Block Studio (.nbs), cả định dạng cũ và mới (phiên bản 1–5). Số trong file theo kiểu little-endian.
// Nhạc cụ của Note Block Studio (0–15) trùng thứ tự nhạc cụ Khối nhạc; nhạc cụ tự thêm thì chơi bằng Đàn hạc.
// Nốt ngoài tầm Khối nhạc (2 quãng tám) thì dời từng quãng tám cho vừa.
public final class NbsReader {
    private static final NoteBlockInstrument[] INSTRUMENTS = {
            NoteBlockInstrument.HARP, NoteBlockInstrument.BASS, NoteBlockInstrument.BASEDRUM, NoteBlockInstrument.SNARE,
            NoteBlockInstrument.HAT, NoteBlockInstrument.GUITAR, NoteBlockInstrument.FLUTE, NoteBlockInstrument.BELL,
            NoteBlockInstrument.CHIME, NoteBlockInstrument.XYLOPHONE, NoteBlockInstrument.IRON_XYLOPHONE,
            NoteBlockInstrument.COW_BELL, NoteBlockInstrument.DIDGERIDOO, NoteBlockInstrument.BIT,
            NoteBlockInstrument.BANJO, NoteBlockInstrument.PLING};

    private NbsReader() {}

    public static Song read(String id, InputStream raw) throws IOException {
        DataInputStream in = new DataInputStream(raw);
        int first = u16(in);
        int version = 0;
        int vanillaCount = 10;
        if (first == 0) {
            version = in.readUnsignedByte();
            vanillaCount = in.readUnsignedByte();
            if (version >= 3) {
                u16(in); // độ dài bài
            }
        }
        u16(in); // số lớp
        String title = str(in);
        String author = str(in);
        String original = str(in);
        str(in); // mô tả
        double tps = Math.max(1.0, u16(in) / 100.0);
        in.skipNBytes(3); // tự lưu, thời gian tự lưu, nhịp
        in.skipNBytes(20); // phút soạn, số lần bấm, khối thêm / bớt
        str(in); // tên file nhập
        if (version >= 4) {
            in.skipNBytes(4); // lặp
        }
        List<Song.Note> notes = new ArrayList<>();
        int tick = -1;
        int last = 0;
        while (true) {
            int jump = u16(in);
            if (jump == 0) {
                break;
            }
            tick += jump;
            while (true) {
                int layerJump = u16(in);
                if (layerJump == 0) {
                    break;
                }
                int instrument = in.readUnsignedByte();
                int key = in.readUnsignedByte();
                if (version >= 4) {
                    in.skipNBytes(4); // âm lượng, cân bằng, lệch cao độ
                }
                NoteBlockInstrument inst = instrument < Math.min(vanillaCount, INSTRUMENTS.length)
                        ? INSTRUMENTS[instrument] : NoteBlockInstrument.HARP;
                int pitch = key - 33;
                while (pitch < 0) {
                    pitch += 12;
                }
                while (pitch > 24) {
                    pitch -= 12;
                }
                int gameTick = (int) Math.round(tick * 20.0 / tps);
                notes.add(new Song.Note(gameTick, inst, pitch));
                last = Math.max(last, gameTick);
            }
        }
        if (title.isBlank()) {
            title = id.substring(id.indexOf(':') + 1);
        }
        return new Song(id, title, !author.isBlank() ? author : original, List.copyOf(notes), last + 20);
    }

    private static int u16(DataInputStream in) throws IOException {
        int lo = in.readUnsignedByte();
        int hi = in.readUnsignedByte();
        return lo | (hi << 8);
    }

    private static String str(DataInputStream in) throws IOException {
        int len = in.readUnsignedByte() | (in.readUnsignedByte() << 8) | (in.readUnsignedByte() << 16)
                | (in.readUnsignedByte() << 24);
        if (len < 0 || len > 65536) {
            throw new IOException("bad string length " + len);
        }
        return new String(in.readNBytes(len), StandardCharsets.UTF_8);
    }
}
