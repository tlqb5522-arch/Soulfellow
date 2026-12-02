package com.tranquoc.soulfellow.personality;

import java.util.List;
import java.util.Set;
import net.minecraft.util.RandomSource;

// Đặc tính cốt lõi. A7a: bốc riêng lúc triệu hồi (không còn suy từ số nét tốt / xấu).
public enum CoreTrait {
    NONE("None"),
    LUCKY("Lucky"),
    UNLUCKY("Unlucky");

    // Tỉ lệ (sẽ đưa vào config).
    public static final int CHANCE_LUCKY = 10;
    public static final int CHANCE_UNLUCKY = 15;

    private final String displayName;

    CoreTrait(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() { return displayName; }

    public static CoreTrait roll(RandomSource random) {
        int r = random.nextInt(100);
        if (r < CHANCE_LUCKY) return LUCKY;
        if (r < CHANCE_LUCKY + CHANCE_UNLUCKY) return UNLUCKY;
        return NONE;
    }

    // Companion lưu từ trước A7a (4 nét của bể thử, chưa lưu đặc tính cốt lõi): suy như luật cũ để không đổi vận.
    private static final Set<Trait> LEGACY_GOOD = Set.of(Trait.BRAVE, Trait.SHARP_EYED, Trait.DILIGENT, Trait.FRIENDLY);

    public static CoreTrait fromLegacy(List<Trait> traits) {
        if (traits.size() != 4) {
            return NONE;
        }
        long good = traits.stream().filter(LEGACY_GOOD::contains).count();
        if (good >= 3) return LUCKY;
        if (good <= 1) return UNLUCKY;
        return NONE;
    }

    public static CoreTrait fromName(String name) {
        for (CoreTrait c : values()) {
            if (c.name().equals(name)) {
                return c;
            }
        }
        return NONE;
    }
}
