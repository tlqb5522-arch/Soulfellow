package com.tranquoc.soulfellow.blueprint;

import com.tranquoc.soulfellow.Soulfellow;
import java.io.IOException;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.ArrayList;
import java.util.List;
import java.util.Map;
import java.util.TreeMap;
import java.util.stream.Stream;
import net.fabricmc.loader.api.FabricLoader;

// Beta 2: các bản vẽ có thể xây.
// - Mẫu có sẵn trong mod: data/soulfellow/blueprints/*.nbt (id "soulfellow:<tên>").
// - Của người chơi: config/soulfellow/blueprints/*.nbt (Khối cấu trúc) hoặc *.litematic (Litematica), id "file:<tên>".
// Đọc một lần khi máy chủ bật; /companion admin blueprints reload để đọc lại.
public final class Blueprints {
    private static final Map<String, Blueprint> ALL = new TreeMap<>();
    // Bản vẽ tạo lúc chơi (vd. mái kính che ruộng mùa Đông): không có trong vòng chọn mẫu của Bản vẽ.
    private static final Map<String, Blueprint> DYNAMIC = new java.util.HashMap<>();

    public static synchronized void putDynamic(Blueprint bp) {
        DYNAMIC.put(bp.id(), bp);
    }
    private static boolean loaded;

    private Blueprints() {
    }

    public static Path userFolder() {
        return FabricLoader.getInstance().getConfigDir().resolve("soulfellow").resolve("blueprints");
    }

    public static synchronized void reload() {
        ALL.clear();
        loaded = true;
        FabricLoader.getInstance().getModContainer(Soulfellow.MOD_ID)
                .flatMap(mod -> mod.findPath("data/soulfellow/blueprints"))
                .ifPresent(dir -> loadFolder(dir, "soulfellow:"));
        Path user = userFolder();
        try {
            Files.createDirectories(user);
        } catch (IOException ignored) {
        }
        loadFolder(user, "file:");
        Soulfellow.LOGGER.info("[Blueprint] Loaded {} blueprints", ALL.size());
    }

    private static void loadFolder(Path dir, String prefix) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                boolean litematic = name.endsWith(".litematic");
                if (!litematic && !name.endsWith(".nbt")) {
                    continue;
                }
                String id = prefix + name.substring(0, name.lastIndexOf('.')).toLowerCase(java.util.Locale.ROOT);
                try (InputStream in = Files.newInputStream(file)) {
                    Map<String, Object> root = Nbt.readGzip(in);
                    Blueprint bp = litematic ? Blueprint.fromLitematic(id, root) : Blueprint.fromStructure(id, root);
                    if (bp.blockCount() > 0) {
                        ALL.put(id, bp);
                    }
                } catch (Exception e) {
                    Soulfellow.LOGGER.warn("[Blueprint] Cannot read {}: {}", file, e.toString());
                }
            }
        } catch (IOException e) {
            Soulfellow.LOGGER.warn("[Blueprint] Cannot list {}: {}", dir, e.toString());
        }
    }

    public static synchronized List<String> ids() {
        if (!loaded) {
            reload();
        }
        return new ArrayList<>(ALL.keySet());
    }

    public static synchronized Blueprint get(String id) {
        if (!loaded) {
            reload();
        }
        if (id == null) {
            return null;
        }
        Blueprint bp = ALL.get(id);
        if (bp == null) {
            bp = DYNAMIC.get(id);
        }
        if (bp == null && id.startsWith("auto:music_machine:")) {
            // máy nhạc đang xây dở lúc vào lại thế giới: dựng lại bản vẽ từ bài hát
            com.tranquoc.soulfellow.music.Song song = com.tranquoc.soulfellow.music.Songs.byId(id.substring(19));
            if (song != null) {
                bp = com.tranquoc.soulfellow.music.MusicMachine.build(song);
            }
        }
        return bp;
    }

    // Tên hiện cho người chơi: mẫu có sẵn dùng khóa dịch, file thì dùng tên file.
    public static net.minecraft.network.chat.Component displayName(String id) {
        if (id == null) {
            return net.minecraft.network.chat.Component.translatable("soulfellow.blueprint.none");
        }
        if (BuildJournal.isUndo(id)) {
            return displayName(id.substring(BuildJournal.UNDO.length()));
        }
        if (id.startsWith("auto:music_machine:")) {
            com.tranquoc.soulfellow.music.Song song = com.tranquoc.soulfellow.music.Songs.byId(id.substring(19));
            return net.minecraft.network.chat.Component.translatable("soulfellow.blueprint.name.music_machine",
                    song != null ? song.title() : id.substring(19));
        }
        if (id.startsWith("auto:winter_roof")) {
            return net.minecraft.network.chat.Component.translatable("soulfellow.blueprint.name.winter_roof");
        }
        if (id.startsWith("soulfellow:")) {
            return net.minecraft.network.chat.Component.translatable("soulfellow.blueprint.name." + id.substring(11));
        }
        return net.minecraft.network.chat.Component.literal(id.substring(id.indexOf(':') + 1));
    }
}
