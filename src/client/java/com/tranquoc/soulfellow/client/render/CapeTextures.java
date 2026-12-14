package com.tranquoc.soulfellow.client.render;

import com.tranquoc.soulfellow.client.mc.McTextures;
import com.mojang.blaze3d.platform.NativeImage;
import com.tranquoc.soulfellow.Soulfellow;
import java.io.InputStream;
import java.nio.file.Files;
import java.nio.file.Path;
import java.util.HashMap;
import java.util.Map;
import java.util.Optional;
import java.util.UUID;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.client.Minecraft;
import net.minecraft.client.multiplayer.PlayerInfo;
import net.minecraft.core.ClientAsset;
import net.minecraft.resources.Identifier;

// Tìm texture áo choàng cho Companion (chạy ở client):
//  "owner:<uuid>" → áo tài khoản Minecraft của chủ (game đã tải sẵn cho mọi người chơi đang online);
//  "file:<tên>"   → config/soulfellow/capes/<tên>.png trên máy này (64x32 như áo người chơi, ảnh lớn hơn cùng tỉ lệ cũng được).
// Mod không kèm file áo nào. Ảnh đọc một lần rồi nhớ (kể cả khi không có file, để khỏi đọc đĩa mỗi khung hình).
public final class CapeTextures {
    private static final Map<String, Optional<Identifier>> FILES = new HashMap<>();

    private CapeTextures() {}

    public static Identifier resolve(String synced) {
        if (synced == null || synced.isEmpty()) {
            return null;
        }
        if (synced.startsWith("owner:")) {
            return ownerCape(synced.substring(6));
        }
        if (synced.startsWith("file:")) {
            return FILES.computeIfAbsent(synced.substring(5), CapeTextures::load).orElse(null);
        }
        return null;
    }

    private static Identifier ownerCape(String uuid) {
        Minecraft minecraft = Minecraft.getInstance();
        if (minecraft.getConnection() == null) {
            return null;
        }
        try {
            PlayerInfo info = minecraft.getConnection().getPlayerInfo(UUID.fromString(uuid));
            if (info == null) {
                return null; // chủ không online: không thấy áo
            }
            ClientAsset.Texture cape = info.getSkin().cape();
            return cape == null ? null : cape.texturePath();
        } catch (IllegalArgumentException e) {
            return null;
        }
    }

    private static Optional<Identifier> load(String name) {
        if (!name.matches("[a-z0-9_.-]{1,40}")) {
            return Optional.empty();
        }
        Path file = FabricLoader.getInstance().getConfigDir().resolve("soulfellow").resolve("capes").resolve(name + ".png");
        if (!Files.isRegularFile(file)) {
            Soulfellow.LOGGER.info("Cape file not found: {}", file);
            return Optional.empty();
        }
        try (InputStream in = Files.newInputStream(file)) {
            NativeImage image = NativeImage.read(in);
            Identifier id = Soulfellow.id("dynamic/cape/" + name);
            McTextures.registerImage(id, "Soulfellow cape " + name, image); // nhận luôn ảnh, không tự đóng
            return Optional.of(id);
        } catch (Exception e) {
            Soulfellow.LOGGER.warn("Could not load cape {}: {}", file, e.getMessage());
            return Optional.empty();
        }
    }

    // Gọi khi người chơi muốn nạp lại áo (vd. đổi file rồi vào lại thế giới).
    public static void clear() {
        FILES.clear();
        McTextures.releaseAll();
    }
}
