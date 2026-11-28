package com.tranquoc.soulfellow.personality;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.util.RandomSource;

public final class TraitRoller {
    // Tỉ lệ (sẽ đưa vào config): 75% 2/2, 15% 1 tốt + 3 xấu, 10% 3 tốt + 1 xấu.
    private static final int CHANCE_BALANCED = 75;
    private static final int CHANCE_UNLUCKY = 15;

    private TraitRoller() {
    }

    public static List<Trait> roll(RandomSource random) {
        int r = random.nextInt(100);
        int goodCount;
        if (r < CHANCE_BALANCED) {
            goodCount = 2;
        } else if (r < CHANCE_BALANCED + CHANCE_UNLUCKY) {
            goodCount = 1;
        } else {
            goodCount = 3;
        }
        int badCount = 4 - goodCount;

        // Thử lại vài lần phòng khi bốc phải tổ hợp không đủ nét hợp lệ.
        for (int attempt = 0; attempt < 20; attempt++) {
            List<Trait> picked = new ArrayList<>();
            // Bốc nhóm đông hơn trước để nhóm ít hơn luôn còn chỗ.
            boolean goodFirst = goodCount >= badCount;
            pick(random, picked, goodFirst, goodFirst ? goodCount : badCount);
            pick(random, picked, !goodFirst, goodFirst ? badCount : goodCount);
            if (picked.size() == 4) {
                return picked;
            }
        }
        return List.of(Trait.BRAVE, Trait.DILIGENT, Trait.CLUMSY, Trait.GRUMPY);
    }

    private static void pick(RandomSource random, List<Trait> picked, boolean good, int count) {
        List<Trait> candidates = new ArrayList<>();
        for (Trait t : Trait.values()) {
            if (t.isGood() == good && !picked.contains(t) && picked.stream().noneMatch(t::conflictsWith)) {
                candidates.add(t);
            }
        }
        for (int i = 0; i < count && !candidates.isEmpty(); i++) {
            Trait chosen = candidates.remove(random.nextInt(candidates.size()));
            picked.add(chosen);
            candidates.removeIf(chosen::conflictsWith);
        }
    }
}