package com.tranquoc.soulfellow.personality;

import java.util.List;

public enum CoreTrait {
    NONE("None"),
    LUCKY("Lucky"),
    UNLUCKY("Unlucky");

    private final String displayName;

    CoreTrait(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() { return displayName; }

    // Suy ra từ tổ hợp: 3 tốt = May mắn, 1 tốt = Xui xẻo, 2 tốt = không có.
    public static CoreTrait of(List<Trait> traits) {
        long good = traits.stream().filter(Trait::isGood).count();
        if (good >= 3) return LUCKY;
        if (good <= 1) return UNLUCKY;
        return NONE;
    }
}