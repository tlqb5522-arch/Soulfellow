package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.talk.Voice;

// Cặp tự xưng – gọi chủ, chỉ dùng khi bạn đồng hành nói tiếng Việt. Tiếng Anh luôn là I / you.
// Chọn ở màn hình gọi (mặc định "theo tính cách"), đổi được bằng chat ("gọi mình là chị", "xưng tớ đi")
// hoặc tự đổi theo cách chủ xưng hô ("em đi theo anh" → em – anh).
public enum PronounPair {
    AUTO,          // theo tính cách, chốt lại lúc gọi ra
    MINH_BAN,      // mình – bạn
    TOI_BAN,       // tôi – bạn
    TO_CAU,        // tớ – cậu
    TAO_MAY,       // tao – mày
    EM_ANH_CHI,    // em – anh/chị (theo cách chủ muốn được gọi)
    ANH_CHI_EM;    // anh – em (Nam) hoặc chị – em (Nữ)

    public static PronounPair fromName(String name) {
        for (PronounPair p : values()) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return MINH_BAN;
    }

    // Mặc định theo tính cách: Cộc cằn tao – mày, Tinh nghịch / Nói nhiều tớ – cậu, Nghiêm túc tôi – bạn, còn lại mình – bạn.
    public static PronounPair byTraits(Voice voice) {
        return switch (voice) {
            case GRUMPY -> TAO_MAY;
            case PLAYFUL, TALKATIVE -> TO_CAU;
            case SERIOUS -> TOI_BAN;
            default -> MINH_BAN;
        };
    }

    // Từ bạn đồng hành tự xưng.
    public String self(Gender gender) {
        return switch (this) {
            case TOI_BAN -> "tôi";
            case TO_CAU -> "tớ";
            case TAO_MAY -> "tao";
            case EM_ANH_CHI -> "em";
            case ANH_CHI_EM -> gender == Gender.FEMALE ? "chị" : "anh";
            default -> "mình";
        };
    }

    // Từ bạn đồng hành gọi chủ; ownerTitle là "anh" hoặc "chị" (chủ muốn được gọi), trống thì coi là "anh".
    public String other(String ownerTitle) {
        return switch (this) {
            case TO_CAU -> "cậu";
            case TAO_MAY -> "mày";
            case EM_ANH_CHI -> ownerTitle == null || ownerTitle.isBlank() ? "anh" : ownerTitle;
            case ANH_CHI_EM -> "em";
            default -> "bạn";
        };
    }
}
