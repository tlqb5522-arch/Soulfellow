package com.tranquoc.soulfellow.personality;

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

    // "Less Brave", "Brave", "More Brave" (tiếng Việt: "Hơi …" / "Rất …" qua file ngôn ngữ).
    public String label(Trait trait) {
        return prefix.isEmpty() ? trait.displayName() : prefix + " " + trait.displayName();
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
