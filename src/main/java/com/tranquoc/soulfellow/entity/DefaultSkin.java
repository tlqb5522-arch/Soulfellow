package com.tranquoc.soulfellow.entity;

import net.minecraft.resources.Identifier;
import net.minecraft.util.RandomSource;

// 9 nhân vật mặc định của Minecraft. Tạm dùng bản tay to; kiểu tay làm ở phần Ngoại hình.
public enum DefaultSkin {
    STEVE, ALEX, ARI, EFE, KAI, MAKENA, NOOR, SUNNY, ZURI;

    private final Identifier texture =
            Identifier.withDefaultNamespace("textures/entity/player/wide/" + name().toLowerCase() + ".png");

    public Identifier texture() { return texture; }

    public String displayName() {
        String n = name().toLowerCase();
        return Character.toUpperCase(n.charAt(0)) + n.substring(1);
    }

    public static DefaultSkin random(RandomSource random) {
        return values()[random.nextInt(values().length)];
    }

    public static DefaultSkin byId(int id) {
        return (id >= 0 && id < values().length) ? values()[id] : STEVE;
    }

    public static DefaultSkin fromName(String name) {
        for (DefaultSkin s : values()) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return STEVE;
    }
}