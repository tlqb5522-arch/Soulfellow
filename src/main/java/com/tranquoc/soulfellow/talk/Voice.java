package com.tranquoc.soulfellow.talk;

import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;

// Giọng nói của com theo tính cách: chỉ đổi cách nói, không đổi việc làm.
// Giọng lấy theo nét giao tiếp (Cộc cằn > Tinh nghịch > Nghiêm túc > Nói nhiều > Ít nói > mặc định);
// độ hay nói (Nói nhiều / Ít nói) tính riêng ở chattiness().
public enum Voice {
    GRUMPY, PLAYFUL, SERIOUS, TALKATIVE, QUIET, DEFAULT;

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public static Voice of(TraitView view) {
        if (view.hasTrait(Trait.GRUMPY)) return GRUMPY;
        if (view.hasTrait(Trait.PLAYFUL)) return PLAYFUL;
        if (view.hasTrait(Trait.SERIOUS)) return SERIOUS;
        if (view.hasTrait(Trait.TALKATIVE)) return TALKATIVE;
        if (view.hasTrait(Trait.QUIET)) return QUIET;
        return DEFAULT;
    }

    // Hệ số khoảng cách giữa hai câu nói vu vơ: < 1 nói nhiều hơn, > 1 nói ít hơn.
    public static float chattiness(TraitView view) {
        float talkative = view.strength(Trait.TALKATIVE);
        float quiet = view.strength(Trait.QUIET);
        if (talkative > 0.0F) {
            return 1.0F / (1.0F + 0.6F * talkative); // Nhiều: ~0,53; bình thường: ~0,63
        }
        if (quiet > 0.0F) {
            return 1.0F + 0.9F * quiet;               // bình thường: 1,9; Nhiều: 2,35
        }
        return 1.0F;
    }

    // Ít nói thì bỏ qua một phần chuyện vặt (thời tiết, ngày đêm, quần xã).
    public static boolean skipsMinor(TraitView view, float roll) {
        float quiet = view.strength(Trait.QUIET);
        return quiet > 0.0F && roll < 0.3F * quiet;
    }
}
