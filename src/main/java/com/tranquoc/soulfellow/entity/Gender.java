package com.tranquoc.soulfellow.entity;

public enum Gender {
    MALE("Male", "he"),
    FEMALE("Female", "she");

    private final String displayName;
    private final String pronoun;

    Gender(String displayName, String pronoun) {
        this.displayName = displayName;
        this.pronoun = pronoun;
    }

    public String displayName() { return displayName; }
    public String pronoun() { return pronoun; }

    public static Gender fromName(String name) {
        return "FEMALE".equals(name) ? FEMALE : MALE;
    }
}