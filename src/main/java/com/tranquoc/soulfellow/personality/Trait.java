package com.tranquoc.soulfellow.personality;

// Bể thử nghiệm 8 nét. Ở 1.0 sẽ chuyển sang file data.
public enum Trait {
    BRAVE("Brave", true),
    SHARP_EYED("Sharp-eyed", true),
    DILIGENT("Diligent", true),
    FRIENDLY("Friendly", true),
    COWARDLY("Cowardly", false),
    CLUMSY("Clumsy", false),
    LAZY("Lazy", false),
    GRUMPY("Grumpy", false);

    private final String displayName;
    private final boolean good;

    Trait(String displayName, boolean good) {
        this.displayName = displayName;
        this.good = good;
    }

    public String displayName() { return displayName; }
    public boolean isGood() { return good; }

    // Các cặp mâu thuẫn: Dũng cảm – Nhát gan, Chăm chỉ – Lười, Thân thiện – Cộc cằn.
    public boolean conflictsWith(Trait other) {
        return pair(this, other, BRAVE, COWARDLY)
                || pair(this, other, DILIGENT, LAZY)
                || pair(this, other, FRIENDLY, GRUMPY);
    }

    private static boolean pair(Trait a, Trait b, Trait x, Trait y) {
        return (a == x && b == y) || (a == y && b == x);
    }

    public static Trait fromName(String name) {
        for (Trait t : values()) {
            if (t.name().equals(name)) {
                return t;
            }
        }
        return null;
    }
}