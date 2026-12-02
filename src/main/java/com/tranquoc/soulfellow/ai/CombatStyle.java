package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.personality.SurvivalStyle;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;

// Cách đánh theo tính cách. Gom số liệu một chỗ để dễ cân bằng và để GameTest kiểm tra.
// A7b: mọi con số nhân theo mức của nét (Ít 0,5, bình thường 1, Nhiều 1,5).
// - to(...): nét kéo giá trị về một mức đích. Mức bình thường cho đúng giá trị đích (giữ số liệu cũ).
// - add(...): nét cộng thêm một lượng, nhân theo mức.
public final class CombatStyle {

    private CombatStyle() {
    }

    // ---------- Hàm trợ giúp ----------

    private static float to(TraitView v, Trait trait, float value, float target) {
        float s = v.strength(trait);
        if (s <= 0.0F) return value;
        if (s == 1.0F) return target;
        return value + s * (target - value);
    }

    private static double to(TraitView v, Trait trait, double value, double target) {
        float s = v.strength(trait);
        if (s <= 0.0F) return value;
        if (s == 1.0F) return target;
        return value + s * (target - value);
    }

    private static float add(TraitView v, Trait trait, float value, float amount) {
        float s = v.strength(trait);
        return s <= 0.0F ? value : value + s * amount;
    }

    private static double add(TraitView v, Trait trait, double value, double amount) {
        float s = v.strength(trait);
        return s <= 0.0F ? value : value + s * amount;
    }

    // Tỉnh táo theo giờ (Cú đêm / Dậy sớm): dương là tỉnh, âm là uể oải.
    private static float alert(TraitView v) {
        return SurvivalStyle.alertness(v);
    }

    // ---------- Phản xạ, nhắm mục tiêu ----------

    // Số tick chờ trước đòn đầu tiên khi gặp mục tiêu mới (chưa cộng ngẫu nhiên).
    public static int reactionTicks(TraitView v) {
        float ticks = 6.0F;
        ticks = add(v, Trait.SHARP_EYED, ticks, -3.0F);
        ticks = add(v, Trait.BRAVE, ticks, -1.0F);
        ticks = add(v, Trait.CLUMSY, ticks, 4.0F);
        ticks = add(v, Trait.LAZY, ticks, 3.0F);
        ticks = add(v, Trait.COWARDLY, ticks, 2.0F);
        ticks = add(v, Trait.RECKLESS, ticks, -1.0F);
        ticks = add(v, Trait.CAUTIOUS, ticks, 1.0F);
        ticks = add(v, Trait.NEAR_SIGHTED, ticks, 1.0F);
        ticks -= 2.0F * alert(v);
        return Math.max(2, Math.round(ticks));
    }

    // Tỉ lệ nhảy lên để chém chí mạng khi đòn đã nạp đầy.
    public static float critJumpChance(TraitView v) {
        float chance = 0.6F;
        chance = add(v, Trait.BRAVE, chance, 0.15F);
        chance = add(v, Trait.DILIGENT, chance, 0.1F);
        chance = add(v, Trait.CLUMSY, chance, -0.3F);
        chance = add(v, Trait.LAZY, chance, -0.2F);
        chance = add(v, Trait.COWARDLY, chance, -0.15F);
        chance = add(v, Trait.RECKLESS, chance, 0.1F);
        chance = add(v, Trait.CAUTIOUS, chance, -0.05F);
        return Math.clamp(chance, 0.05F, 0.95F);
    }

    // Lùi lại bao nhiêu giữa các đòn (0 = chỉ né ngang, âm = lùi).
    public static float strafeBackward(TraitView v) {
        float back = -0.35F;
        back = to(v, Trait.BRAVE, back, 0.0F);
        back = to(v, Trait.COWARDLY, back, -0.7F);
        back = add(v, Trait.CAUTIOUS, back, -0.15F);
        back = add(v, Trait.RECKLESS, back, 0.15F);
        return Math.clamp(back, -1.0F, 0.0F);
    }

    // A1d: bán kính tự tìm quái quanh chủ (thế trận Chủ động). Tinh mắt thấy xa nhất, Kém mắt thấy gần.
    public static double huntRange(TraitView v) {
        double range = 12.0;
        range = add(v, Trait.SHARP_EYED, range, 6.0);
        range = add(v, Trait.COWARDLY, range, -4.0);
        range = add(v, Trait.NEAR_SIGHTED, range, -5.0);
        range = add(v, Trait.INDEPENDENT, range, 2.0);
        range += 4.0 * alert(v);
        return Math.max(4.0, range);
    }

    // A1d: bao lâu thì để ý xung quanh một lần (tick, ngẫu nhiên trung bình).
    public static int huntIntervalTicks(TraitView v) {
        float ticks = 10.0F;
        Trait quick = v.strength(Trait.DILIGENT) >= v.strength(Trait.SHARP_EYED) ? Trait.DILIGENT : Trait.SHARP_EYED;
        ticks = to(v, quick, ticks, 5.0F);
        ticks = to(v, Trait.LAZY, ticks, 30.0F);
        ticks *= 1.0F - 0.3F * alert(v);
        return Math.max(3, Math.round(ticks));
    }

    // Đuổi theo mục tiêu được bao xa tính từ chủ. Dũng cảm đuổi xa nhất; Bảo vệ ở sát chủ, Độc lập đi xa.
    public static double chaseLeash(TraitView v) {
        double leash = 24.0;
        leash = to(v, Trait.BRAVE, leash, 32.0);
        leash = to(v, Trait.COWARDLY, leash, 16.0);
        leash = add(v, Trait.RECKLESS, leash, 6.0);
        leash = add(v, Trait.CAUTIOUS, leash, -4.0);
        leash = add(v, Trait.PROTECTIVE, leash, -6.0);
        leash = add(v, Trait.INDEPENDENT, leash, 6.0);
        leash = add(v, Trait.VENGEFUL, leash, 4.0);
        return Math.max(8.0, leash);
    }

    // Mất dấu mục tiêu bao lâu (tick) thì bỏ cuộc. Dũng cảm, Thù dai bám dai; Bao dung buông sớm.
    public static int unseenMemoryTicks(TraitView v) {
        float ticks = 60.0F;
        ticks = to(v, Trait.BRAVE, ticks, 200.0F);
        ticks = to(v, Trait.COWARDLY, ticks, 30.0F);
        ticks = add(v, Trait.VENGEFUL, ticks, 200.0F);
        float forgiving = v.strength(Trait.FORGIVING);
        if (forgiving > 0.0F) ticks *= Math.max(0.25F, 1.0F - 0.5F * forgiving);
        return Math.max(20, Math.round(ticks));
    }

    // ---------- Khiên ----------

    // A1f: kẻ địch trong bao xa thì coi là sắp đánh tới (Nhát gan, Thận trọng giơ khiên sớm hơn).
    public static double shieldMeleeRange(TraitView v) {
        double range = 3.5;
        range = to(v, Trait.COWARDLY, range, 5.0);
        range = add(v, Trait.CAUTIOUS, range, 0.75);
        range = add(v, Trait.RECKLESS, range, -0.75);
        return Math.max(2.5, range);
    }

    // A1f: Dũng cảm còn trên nửa máu thì không đỡ cận chiến, lao vào chém. Liều lĩnh tính bằng nửa Dũng cảm.
    public static boolean blocksMeleeAtHealth(TraitView v, float healthFraction) {
        float bold = v.strength(Trait.BRAVE) + 0.5F * v.strength(Trait.RECKLESS);
        if (bold <= 0.0F) return true;
        float threshold = Math.clamp(1.0F - 0.5F * bold, 0.2F, 0.75F);
        return healthFraction < threshold;
    }

    // A1f: máu thấp thì rùa trong khiên, chỉ phản đòn sau khi vừa đỡ được.
    public static boolean turtlesAtHealth(TraitView v, float healthFraction) {
        float threshold = 0.3F;
        threshold = to(v, Trait.BRAVE, threshold, 0.0F);
        threshold = to(v, Trait.COWARDLY, threshold, 0.5F);
        threshold = add(v, Trait.CAUTIOUS, threshold, 0.1F);
        threshold = add(v, Trait.RECKLESS, threshold, -0.15F);
        return healthFraction < threshold;
    }

    // A1f: chậm bao nhiêu tick mới giơ khiên (Hậu đậu hay giơ muộn).
    public static int shieldRaiseDelayTicks(TraitView v) {
        float ticks = 1.0F;
        ticks = to(v, Trait.SHARP_EYED, ticks, 0.0F);
        ticks = add(v, Trait.CLUMSY, ticks, 5.0F);
        ticks = add(v, Trait.LAZY, ticks, 2.0F);
        ticks = add(v, Trait.NEAR_SIGHTED, ticks, 1.0F);
        return Math.max(0, Math.round(ticks));
    }

    // A1f: phát hiện tên bay tới từ bao xa (Tinh mắt thấy sớm, Kém mắt thấy muộn).
    public static double projectileWatchRange(TraitView v) {
        double range = 8.0;
        range = to(v, Trait.SHARP_EYED, range, 14.0);
        range = to(v, Trait.NEAR_SIGHTED, range, 5.0);
        range = add(v, Trait.CAUTIOUS, range, 2.0);
        return Math.max(3.0, range);
    }

    // ---------- Cung, nỏ, đinh ba, giáo ----------

    // A2: độ lệch khi bắn cung (người chơi ~1.0). Tinh mắt chuẩn, Kém mắt lệch nhiều, Hậu đậu lệch thêm chút.
    public static float bowInaccuracy(TraitView v) {
        float spread = 1.0F;
        spread = to(v, Trait.SHARP_EYED, spread, 0.3F);
        spread = to(v, Trait.NEAR_SIGHTED, spread, 3.0F);
        spread = add(v, Trait.CLUMSY, spread, 0.5F);
        spread = add(v, Trait.RECKLESS, spread, 0.3F);
        return Math.max(0.1F, spread);
    }

    // A2: nghỉ bao nhiêu tick giữa hai lần kéo cung.
    public static int bowShotCooldown(TraitView v) {
        float ticks = 8.0F;
        ticks = to(v, Trait.DILIGENT, ticks, 4.0F);
        ticks = to(v, Trait.LAZY, ticks, 20.0F);
        ticks = add(v, Trait.RECKLESS, ticks, -1.0F);
        ticks = add(v, Trait.CAUTIOUS, ticks, 2.0F);
        return Math.max(2, Math.round(ticks));
    }

    // A2: khoảng cách giữ khi bắn. Nhát gan, Thận trọng đứng xa; Dũng cảm, Liều lĩnh đứng gần.
    public static double bowMinRange(TraitView v) {
        double range = 7.0;
        range = to(v, Trait.COWARDLY, range, 10.0);
        range = to(v, Trait.BRAVE, range, 5.0);
        range = add(v, Trait.CAUTIOUS, range, 1.5);
        range = add(v, Trait.RECKLESS, range, -1.5);
        return Math.max(3.0, range);
    }

    public static double bowMaxRange(TraitView v) {
        double range = 15.0;
        range = to(v, Trait.COWARDLY, range, 18.0);
        range = to(v, Trait.BRAVE, range, 12.0);
        range = add(v, Trait.NEAR_SIGHTED, range, -3.0);
        return Math.max(bowMinRange(v) + 3.0, range);
    }

    // A2c: Riptide — khoảng cách lao. Dũng cảm lao từ gần tới xa hơn.
    public static double riptideMinRange(TraitView v) {
        return to(v, Trait.BRAVE, 4.0, 3.0);
    }

    public static double riptideMaxRange(TraitView v) {
        double range = to(v, Trait.BRAVE, 15.0, 18.0);
        return add(v, Trait.RECKLESS, range, 2.0);
    }

    // A2c: Nhát gan, Thận trọng chỉ lao trong nước, không lao trên cạn dưới mưa.
    public static boolean riptidesOnLand(TraitView v) {
        return !v.hasTrait(Trait.COWARDLY) && !v.hasTrait(Trait.CAUTIOUS);
    }

    // A2d: nghỉ bao lâu giữa hai lần lao giáo. Dũng cảm lao liên tục, Nhát gan ít lao.
    public static int spearChargeCooldown(TraitView v) {
        float ticks = 60.0F;
        if (v.hasTrait(Trait.BRAVE)) {
            ticks = to(v, Trait.BRAVE, ticks, 30.0F);
        } else if (v.hasTrait(Trait.COWARDLY)) {
            ticks = to(v, Trait.COWARDLY, ticks, 100.0F);
        } else {
            ticks = to(v, Trait.LAZY, ticks, 90.0F);
        }
        ticks = add(v, Trait.RECKLESS, ticks, -10.0F);
        ticks = add(v, Trait.CAUTIOUS, ticks, 15.0F);
        return Math.max(20, Math.round(ticks));
    }

    // A2e: máu dưới mức này mà địch áp sát thì ném cầu gió đẩy nó ra. Nhát gan ném sớm, Dũng cảm ném muộn.
    public static float windChargePanicHealth(TraitView v) {
        float health = 0.5F;
        health = to(v, Trait.COWARDLY, health, 0.7F);
        health = to(v, Trait.BRAVE, health, 0.3F);
        health = add(v, Trait.CAUTIOUS, health, 0.1F);
        health = add(v, Trait.RECKLESS, health, -0.1F);
        return Math.clamp(health, 0.1F, 0.85F);
    }

    // ---------- A3f: Creeper ----------
    // Tính cách chỉ đổi độ liều: Dũng cảm / Liều lĩnh dám lao vào và chạy muộn; Nhát gan / Thận trọng chạy sớm, chạy xa, chờ lâu.
    // Cách đánh (nhảy chém chí mạng, bắn, chọc giáo) thì ai cũng giống nhau.

    // Cộng thêm vào bán kính nổ để ra tầm nguy hiểm (phải chạy).
    public static double creeperSafetyMargin(TraitView v) {
        double margin = 3.0;
        margin = to(v, Trait.BRAVE, margin, 2.0);
        margin = to(v, Trait.COWARDLY, margin, 4.5);
        margin = add(v, Trait.CAUTIOUS, margin, 1.0);
        margin = add(v, Trait.RECKLESS, margin, -0.75);
        return Math.max(1.25, margin);
    }

    // Cộng thêm vào tầm nguy hiểm để ra tầm theo dõi (đứng chờ, đứng bắn).
    public static double creeperWatchExtra(TraitView v) {
        double extra = 4.0;
        extra = to(v, Trait.BRAVE, extra, 2.5);
        extra = to(v, Trait.COWARDLY, extra, 6.0);
        extra = add(v, Trait.CAUTIOUS, extra, 1.0);
        extra = add(v, Trait.RECKLESS, extra, -1.0);
        return Math.max(1.5, extra);
    }

    // Creeper đã rít tới mức này mà đòn chém đang sẵn sàng thì vẫn chém xong rồi mới chạy.
    public static float creeperStrikeSwelling(TraitView v) {
        float swelling = 0.45F;
        swelling = to(v, Trait.BRAVE, swelling, 0.55F);
        swelling = to(v, Trait.COWARDLY, swelling, 0.3F);
        swelling = add(v, Trait.RECKLESS, swelling, 0.1F);
        swelling = add(v, Trait.CAUTIOUS, swelling, -0.1F);
        return Math.clamp(swelling, 0.15F, 0.75F);
    }

    // Creeper xẹp hẳn rồi còn chờ thêm bao nhiêu tick mới quay lại.
    public static int creeperCalmTicks(TraitView v) {
        float ticks = 20.0F;
        ticks = to(v, Trait.BRAVE, ticks, 10.0F);
        ticks = to(v, Trait.COWARDLY, ticks, 40.0F);
        ticks = add(v, Trait.CAUTIOUS, ticks, 10.0F);
        ticks = add(v, Trait.RECKLESS, ticks, -5.0F);
        return Math.max(5, Math.round(ticks));
    }

    // Có chủ động nhận creeper chưa gây nguy hiểm không (Nhát gan: không, chỉ đánh khi nó đe dọa).
    public static boolean huntsCreepers(TraitView v) {
        return !v.hasTrait(Trait.COWARDLY);
    }

    // A5b3: máu còn bằng tỉ lệ này thì rút lui hồi sức (Dũng cảm 30%, bình thường 40%, Nhát gan 55%).
    // A7b: Liều lĩnh rút muộn hơn 10%, Thận trọng rút sớm hơn 10%.
    public static float retreatHealth(TraitView v) {
        float health = 0.4F;
        health = to(v, Trait.BRAVE, health, 0.3F);
        health = to(v, Trait.COWARDLY, health, 0.55F);
        health = add(v, Trait.RECKLESS, health, -0.1F);
        health = add(v, Trait.CAUTIOUS, health, 0.1F);
        return Math.clamp(health, 0.15F, 0.7F);
    }
}
