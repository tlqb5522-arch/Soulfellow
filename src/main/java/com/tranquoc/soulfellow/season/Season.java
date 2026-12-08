package com.tranquoc.soulfellow.season;

/** The four agricultural seasons used by Soulfellow's world calendar. */
public enum Season {
    SPRING("Xuân"),
    SUMMER("Hạ"),
    AUTUMN("Thu"),
    WINTER("Đông");

    private final String displayName;

    Season(String displayName) {
        this.displayName = displayName;
    }

    public String displayName() {
        return displayName;
    }

    public Season next() {
        return values()[(ordinal() + 1) % values().length];
    }
}
