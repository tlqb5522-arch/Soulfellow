package com.tranquoc.soulfellow.personality;

import net.minecraft.network.chat.Component;

// A7a: mức của một nét. Nhân vào cả mặt lợi lẫn mặt hại (Less một nửa, More gấp rưỡi).
// Nét gốc thấp nhất là Less, không bao giờ mất; nét mới (từ hảo cảm, trải nghiệm) bắt đầu ở Less.
public enum TraitLevel {
    LESS("Less", 0.5F),
    NORMAL("", 1.0F),
    MORE("More", 1.5F);

    private final String prefix;
    private final float strength;

    TraitLevel(String prefix, float strength) {
        this.prefix = prefix;
        this.strength = strength;
    }

    public float strength() { return strength; }

    public TraitLevel up() { return this == LESS ? NORMAL : MORE; }

    public TraitLevel down() { return this == MORE ? NORMAL : LESS; }

    // "Less Brave", "Brave", "More Brave" — tiếng Anh cố định, dùng cho log và lệnh debug.
    public String label(Trait trait) {
        return prefix.isEmpty() ? trait.displayName() : prefix + " " + trait.displayName();
    }

    // Bản hiển thị cho người chơi, theo file ngôn ngữ: "Hơi Dũng cảm" / "Dũng cảm" / "Rất Dũng cảm".
    public Component displayLabel(Trait trait) {
        Component name = Component.translatable(trait.translationKey());
        return switch (this) {
            case LESS -> Component.translatable("soulfellow.trait_level.less", name);
            case NORMAL -> name;
            case MORE -> Component.translatable("soulfellow.trait_level.more", name);
        };
    }

    public static TraitLevel fromName(String name) {
        for (TraitLevel l : values()) {
            if (l.name().equals(name)) {
                return l;
            }
        }
        return NORMAL;
    }
}
