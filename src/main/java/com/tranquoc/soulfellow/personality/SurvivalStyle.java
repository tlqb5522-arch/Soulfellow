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

    // A8b: hơi còn tỉ lệ này thì bơi lên lấy hơi. Bình thường ⅓, Thích nước 1/5, Sợ nước ½ (nhân theo mức).
    public static float surfaceAirFraction(TraitView view) {
        float fraction = 0.35F - 0.15F * view.strength(Trait.WATER_LOVING) + 0.15F * view.strength(Trait.HYDROPHOBIC);
        return Math.clamp(fraction, 0.1F, 0.75F);
    }

    // A8b: giá tìm đường qua nước (game mặc định 8). Thích nước coi như đường thường hơn, Sợ nước tránh hẳn nếu có đường khác.
    public static float waterPathMalus(TraitView view) {
        float malus = 8.0F - 4.0F * view.strength(Trait.WATER_LOVING) + 8.0F * view.strength(Trait.HYDROPHOBIC);
        return Math.max(1.0F, malus);
    }

    // A8b: nhân vào tốc độ bơi dưới nước. Thích nước +10%, Sợ nước −10%.
    public static float swimSpeedScale(TraitView view) {
        return 1.0F + 0.1F * view.strength(Trait.WATER_LOVING) - 0.1F * view.strength(Trait.HYDROPHOBIC);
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
