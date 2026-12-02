package com.tranquoc.soulfellow.personality;

import java.util.List;

// A7b: cách nhìn tính cách của một Companion để tính số liệu (CombatStyle, SurvivalStyle).
// strength: 0 nếu không có nét đó; Ít 0,5, bình thường 1, Nhiều 1,5.
public interface TraitView {

    float strength(Trait trait);

    default boolean hasTrait(Trait trait) {
        return strength(trait) > 0.0F;
    }

    // Cú đêm / Dậy sớm dùng. Mặc định coi là ban ngày.
    default boolean isNightTime() {
        return false;
    }

    // Mọi nét ở mức bình thường (dùng cho GameTest và chỗ chỉ có danh sách nét).
    static TraitView of(Trait... traits) {
        return of(false, List.of(traits));
    }

    static TraitView of(List<Trait> traits) {
        return of(false, traits);
    }

    static TraitView atNight(Trait... traits) {
        return of(true, List.of(traits));
    }

    static TraitView of(boolean night, List<Trait> traits) {
        List<Trait> copy = List.copyOf(traits);
        return new TraitView() {
            @Override
            public float strength(Trait trait) {
                return copy.contains(trait) ? 1.0F : 0.0F;
            }

            @Override
            public boolean isNightTime() {
                return night;
            }
        };
    }

    // Có sẵn mức: dùng để test mức Ít / Nhiều.
    static TraitView withLevel(Trait trait, TraitLevel level) {
        return t -> t == trait ? level.strength() : 0.0F;
    }
}
