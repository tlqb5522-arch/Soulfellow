package com.tranquoc.soulfellow.music;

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

// Beta 2: các bài hát bạn đồng hành biết: vài bài có sẵn trong mod (data/soulfellow/songs/*.nbs) và file .nbs
// người chơi bỏ vào config/soulfellow/songs. Đọc lại bằng /companion admin reload.
public final class Songs {
    private static final Map<String, Song> ALL = new TreeMap<>();
    private static boolean loaded;

    private Songs() {}

    public static Path userFolder() {
        return FabricLoader.getInstance().getConfigDir().resolve("soulfellow").resolve("songs");
    }

    public static synchronized void reload() {
        ALL.clear();
        loaded = true;
        FabricLoader.getInstance().getModContainer(Soulfellow.MOD_ID)
                .flatMap(mod -> mod.findPath("data/soulfellow/songs"))
                .ifPresent(dir -> loadFolder(dir, "soulfellow:"));
        Path user = userFolder();
        try {
            Files.createDirectories(user);
        } catch (IOException ignored) {
        }
        loadFolder(user, "file:");
        Soulfellow.LOGGER.info("[Songs] Loaded {} songs", ALL.size());
    }

    private static void loadFolder(Path dir, String prefix) {
        if (!Files.isDirectory(dir)) {
            return;
        }
        try (Stream<Path> files = Files.list(dir)) {
            for (Path file : files.toList()) {
                String name = file.getFileName().toString();
                if (!name.toLowerCase(java.util.Locale.ROOT).endsWith(".nbs")) {
                    continue;
                }
                String id = prefix + name.substring(0, name.length() - 4).toLowerCase(java.util.Locale.ROOT);
                try (InputStream in = Files.newInputStream(file)) {
                    Song song = NbsReader.read(id, in);
                    if (!song.notes().isEmpty()) {
                        ALL.put(id, song);
                    }
                } catch (Exception e) {
                    Soulfellow.LOGGER.warn("[Songs] Cannot read {}: {}", file, e.toString());
                }
            }
        } catch (IOException e) {
            Soulfellow.LOGGER.warn("[Songs] Cannot list {}: {}", dir, e.toString());
        }
    }

    public static synchronized List<Song> all() {
        if (!loaded) {
            reload();
        }
        return new ArrayList<>(ALL.values());
    }

    // Tìm bài theo tên (không dấu, chứa cụm chủ nói); tên trống thì chọn ngẫu nhiên.
    public static Song find(String said, net.minecraft.util.RandomSource random) {
        List<Song> songs = all();
        if (songs.isEmpty()) {
            return null;
        }
        String q = com.tranquoc.soulfellow.command.ChatCommands.normalize(said == null ? "" : said);
        if (q.isEmpty()) {
            return songs.get(random.nextInt(songs.size()));
        }
        for (Song s : songs) {
            String t = com.tranquoc.soulfellow.command.ChatCommands.normalize(s.title());
            String f = com.tranquoc.soulfellow.command.ChatCommands.normalize(s.id().substring(s.id().indexOf(':') + 1));
            if (t.contains(q) || q.contains(t) || f.contains(q)) {
                return s;
            }
        }
        return null;
    }

    public static synchronized Song byId(String id) {
        if (!loaded) {
            reload();
        }
        return ALL.get(id);
    }

    public static String titles() {
        StringBuilder b = new StringBuilder();
        for (Song s : all()) {
            if (b.length() > 0) {
                b.append(", ");
            }
            b.append(s.title());
        }
        return b.toString();
    }
}
