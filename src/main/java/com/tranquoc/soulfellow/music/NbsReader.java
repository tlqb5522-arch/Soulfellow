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

    public static Song read(String id, InputStream stream) throws IOException {
        DataInputStream in = new DataInputStream(stream);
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
        int layerCount = u16(in);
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
        List<int[]> raw = new ArrayList<>(); // {tick, nhạc cụ trong file, cao độ}
        int tick = -1;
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
                int pitch = key - 33;
                while (pitch < 0) {
                    pitch += 12;
                }
                while (pitch > 24) {
                    pitch -= 12;
                }
                raw.add(new int[] {tick, instrument, pitch});
            }
        }
        // Nhạc cụ tự thêm (sau phần lớp): đọc tên để nhận Kèn đồng (copper trumpet) theo mức oxi hóa.
        List<String> custom = new ArrayList<>();
        try {
            int layers = layerCount;
            for (int i = 0; i < layers; i++) {
                str(in);
                if (version >= 4) {
                    in.readUnsignedByte(); // khóa
                }
                in.readUnsignedByte(); // âm lượng
                if (version >= 2) {
                    in.readUnsignedByte(); // cân bằng
                }
            }
            int count = in.readUnsignedByte();
            for (int i = 0; i < count; i++) {
                custom.add(str(in));
                str(in);
                in.skipNBytes(2);
            }
        } catch (IOException ignored) {
            // file cũ, thiếu phần cuối: không có nhạc cụ tự thêm
        }
        List<Song.Note> notes = new ArrayList<>();
        int last = 0;
        for (int[] n : raw) {
            int gameTick = (int) Math.round(n[0] * 20.0 / tps);
            notes.add(new Song.Note(gameTick, instrument(n[1], vanillaCount, custom), n[2]));
            last = Math.max(last, gameTick);
        }
        if (title.isBlank()) {
            title = id.substring(id.indexOf(':') + 1);
        }
        return new Song(id, title, !author.isBlank() ? author : original, List.copyOf(notes), last + 20);
    }

    // Nhạc cụ thứ 16–19 (bản Note Block Studio có Kèn đồng): Kèn đồng, gỉ nhẹ, gỉ vừa, gỉ hẳn.
    private static final NoteBlockInstrument[] TRUMPETS = {NoteBlockInstrument.TRUMPET,
            NoteBlockInstrument.TRUMPET_EXPOSED, NoteBlockInstrument.TRUMPET_WEATHERED, NoteBlockInstrument.TRUMPET_OXIDIZED};

    private static NoteBlockInstrument instrument(int index, int vanillaCount, List<String> custom) {
        if (index < Math.min(vanillaCount, INSTRUMENTS.length)) {
            return INSTRUMENTS[index];
        }
        if (index < vanillaCount && index - INSTRUMENTS.length < TRUMPETS.length) {
            return TRUMPETS[index - INSTRUMENTS.length];
        }
        int c = index - vanillaCount;
        if (c >= 0 && c < custom.size()) {
            String name = custom.get(c).toLowerCase(java.util.Locale.ROOT);
            if (name.contains("trumpet") || name.contains("copper") || name.contains("horn")) {
                if (name.contains("oxidi")) {
                    return NoteBlockInstrument.TRUMPET_OXIDIZED;
                }
                if (name.contains("weather")) {
                    return NoteBlockInstrument.TRUMPET_WEATHERED;
                }
                if (name.contains("expos")) {
                    return NoteBlockInstrument.TRUMPET_EXPOSED;
                }
                return NoteBlockInstrument.TRUMPET;
            }
            for (NoteBlockInstrument inst : NoteBlockInstrument.values()) {
                if (inst.isTunable() && name.replace(' ', '_').contains(inst.getSerializedName())) {
                    return inst;
                }
            }
        }
        return NoteBlockInstrument.HARP;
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
