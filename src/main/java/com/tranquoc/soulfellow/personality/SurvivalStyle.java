package com.tranquoc.soulfellow.personality;

// A7b: số liệu sinh tồn theo tính cách.
public final class SurvivalStyle {

    private SurvivalStyle() {
    }

    // Giây cộng thêm vào thời gian chờ cứu khi gục. Dẻo dai +20 giây, Mảnh mai −10 giây (nhân theo mức).
    public static int downedBonusSeconds(TraitView view) {
        return Math.round(20.0F * view.strength(Trait.HARDY) - 10.0F * view.strength(Trait.FRAIL));
    }

    // Nhân vào kiệt sức (đói nhanh hay chậm). Dẻo dai −20%, Mảnh mai +25%, Phàm ăn +15% (nhân theo mức).
    public static float exhaustionScale(TraitView view) {
        float scale = 1.0F - 0.2F * view.strength(Trait.HARDY) + 0.25F * view.strength(Trait.FRAIL)
                + 0.15F * view.strength(Trait.GLUTTONOUS);
        return Math.max(0.5F, scale);
    }

    // Độ tỉnh táo theo giờ: dương là tỉnh, âm là uể oải.
    // Cú đêm: đêm +1, ngày −0,5. Dậy sớm: ngày +0,5, đêm −1 (nhân theo mức).
    public static float alertness(TraitView view) {
        boolean night = view.isNightTime();
        float owl = view.strength(Trait.NIGHT_OWL);
        float lark = view.strength(Trait.EARLY_BIRD);
        return night ? owl - lark : 0.5F * lark - 0.5F * owl;
    }
}
