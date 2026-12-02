package com.tranquoc.soulfellow.personality;

// A7a: 40 nét tính cách, 20 cặp đối lập (bảng chốt 2/12/2026 trong tài liệu "Tính năng tương lai").
// Mỗi nét có cả lợi lẫn hại, không còn chia nét tốt / nét xấu. Một Companion không có hai nét cùng cặp.
// Tên tiếng Việt nằm trong file ngôn ngữ; displayName ở đây là tên tiếng Anh dùng cho log và lệnh debug.
public enum Trait {
    // Chiến đấu
    BRAVE("Brave", 1), COWARDLY("Cowardly", 1),
    RECKLESS("Reckless", 2), CAUTIOUS("Cautious", 2),
    SHARP_EYED("Sharp-eyed", 3), NEAR_SIGHTED("Near-sighted", 3),
    PROTECTIVE("Protective", 4), INDEPENDENT("Independent", 4),
    VENGEFUL("Vengeful", 5), FORGIVING("Forgiving", 5),
    // Sinh tồn
    HARDY("Hardy", 6), FRAIL("Frail", 6),
    GLUTTONOUS("Gluttonous", 7), PICKY("Picky", 7),
    NIGHT_OWL("Night owl", 8), EARLY_BIRD("Early bird", 8),
    WATER_LOVING("Water-loving", 9), HYDROPHOBIC("Hydrophobic", 9),
    // Làm việc
    DILIGENT("Diligent", 10), LAZY("Lazy", 10),
    HANDY("Handy", 11), CLUMSY("Clumsy", 11),
    TIDY("Tidy", 12), MESSY("Messy", 12),
    CURIOUS("Curious", 13), FOCUSED("Focused", 13),
    GENEROUS("Generous", 14), STINGY("Stingy", 14),
    // Giao tiếp
    FRIENDLY("Friendly", 15), GRUMPY("Grumpy", 15),
    LOYAL("Loyal", 16), OPEN("Open", 16),
    SHY("Shy", 17), BOLD("Bold", 17),
    JEALOUS("Jealous", 18), EASYGOING("Easygoing", 18),
    PLAYFUL("Playful", 19), SERIOUS("Serious", 19),
    TALKATIVE("Talkative", 20), QUIET("Quiet", 20);

    private final String displayName;
    private final int pair;

    Trait(String displayName, int pair) {
        this.displayName = displayName;
        this.pair = pair;
    }

    public String displayName() { return displayName; }

    public int pair() { return pair; }

    // Khóa dịch: trait.soulfellow.brave ...
    public String translationKey() {
        return "trait.soulfellow." + name().toLowerCase(java.util.Locale.ROOT);
    }

    // Hai nét cùng cặp đối lập (Dũng cảm – Nhát gan...).
    public boolean conflictsWith(Trait other) {
        return other != this && other.pair == this.pair;
    }

    public Trait opposite() {
        for (Trait t : values()) {
            if (conflictsWith(t)) {
                return t;
            }
        }
        return this;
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
