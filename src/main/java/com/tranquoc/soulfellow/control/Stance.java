package com.tranquoc.soulfellow.control;

// Thế trận: cách Companion xử sự với quái.
public enum Stance {
    // Tự tấn công quái thù địch quanh chủ, như người chơi.
    AGGRESSIVE,
    // Chỉ bảo vệ chủ, đánh theo chủ và tự vệ.
    DEFENSIVE;

    public static Stance fromName(String name) {
        for (Stance s : values()) {
            if (s.name().equalsIgnoreCase(name)) {
                return s;
            }
        }
        return AGGRESSIVE;
    }
}
