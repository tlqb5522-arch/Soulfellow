package com.tranquoc.soulfellow.entity;

// Cặp tự xưng – gọi chủ, chỉ dùng khi Companion nói tiếng Việt. Tiếng Anh luôn là I / you.
public enum PronounPair {
    MINH_BAN,      // mình – bạn (mặc định)
    TO_CAU,        // tớ – cậu
    EM_ANH_CHI,    // em – anh/chị
    ANH_CHI_EM;    // anh – em (Nam) hoặc chị – em (Nữ)

    public static PronounPair fromName(String name) {
        for (PronounPair p : values()) {
            if (p.name().equals(name)) {
                return p;
            }
        }
        return MINH_BAN;
    }
}