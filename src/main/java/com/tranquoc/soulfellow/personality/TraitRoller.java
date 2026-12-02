package com.tranquoc.soulfellow.personality;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;

// A7a: khi triệu hồi bốc 2 nét gốc ngẫu nhiên từ 40 nét, không trùng, không cùng cặp đối lập.
public final class TraitRoller {
    public static final int ROOT_TRAITS = 2;

    private TraitRoller() {
    }

    public static List<Trait> roll(RandomSource random) {
        List<Trait> candidates = new ArrayList<>(List.of(Trait.values()));
        List<Trait> picked = new ArrayList<>();
        while (picked.size() < ROOT_TRAITS && !candidates.isEmpty()) {
            Trait chosen = candidates.remove(random.nextInt(candidates.size()));
            picked.add(chosen);
            candidates.removeIf(chosen::conflictsWith);
        }
        return picked;
    }
}
