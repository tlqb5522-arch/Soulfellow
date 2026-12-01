package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.personality.Trait;
import java.util.List;

// Cách đánh theo tính cách. Gom số liệu một chỗ để dễ cân bằng và để GameTest kiểm tra.
public final class CombatStyle {

    private CombatStyle() {
    }

    // Số tick chờ trước đòn đầu tiên khi gặp mục tiêu mới (chưa cộng ngẫu nhiên).
    public static int reactionTicks(List<Trait> traits) {
        int ticks = 6;
        if (traits.contains(Trait.SHARP_EYED)) ticks -= 3;
        if (traits.contains(Trait.BRAVE)) ticks -= 1;
        if (traits.contains(Trait.CLUMSY)) ticks += 4;
        if (traits.contains(Trait.LAZY)) ticks += 3;
        if (traits.contains(Trait.COWARDLY)) ticks += 2;
        return Math.max(2, ticks);
    }

    // Tỉ lệ nhảy lên để chém chí mạng khi đòn đã nạp đầy.
    public static float critJumpChance(List<Trait> traits) {
        float chance = 0.6F;
        if (traits.contains(Trait.BRAVE)) chance += 0.15F;
        if (traits.contains(Trait.DILIGENT)) chance += 0.1F;
        if (traits.contains(Trait.CLUMSY)) chance -= 0.3F;
        if (traits.contains(Trait.LAZY)) chance -= 0.2F;
        if (traits.contains(Trait.COWARDLY)) chance -= 0.15F;
        return Math.clamp(chance, 0.05F, 0.95F);
    }

    // Lùi lại bao nhiêu giữa các đòn (0 = chỉ né ngang, âm = lùi).
    public static float strafeBackward(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 0.0F;
        if (traits.contains(Trait.COWARDLY)) return -0.7F;
        return -0.35F;
    }

    // A1d: bán kính tự tìm quái quanh chủ (thế trận Chủ động). Tinh mắt thấy xa nhất.
    public static double huntRange(List<Trait> traits) {
        double range = 12.0;
        if (traits.contains(Trait.SHARP_EYED)) range += 6.0;
        if (traits.contains(Trait.COWARDLY)) range -= 4.0;
        return range;
    }

    // A1d: bao lâu thì để ý xung quanh một lần (tick, ngẫu nhiên trung bình).
    public static int huntIntervalTicks(List<Trait> traits) {
        int ticks = 10;
        if (traits.contains(Trait.DILIGENT) || traits.contains(Trait.SHARP_EYED)) ticks = 5;
        if (traits.contains(Trait.LAZY)) ticks = 30;
        return ticks;
    }

    // Đuổi theo mục tiêu được bao xa tính từ chủ. Dũng cảm đuổi xa nhất.
    public static double chaseLeash(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 32.0;
        if (traits.contains(Trait.COWARDLY)) return 16.0;
        return 24.0;
    }

    // Mất dấu mục tiêu bao lâu (tick) thì bỏ cuộc. Dũng cảm bám dai nhất.
    public static int unseenMemoryTicks(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 200;
        if (traits.contains(Trait.COWARDLY)) return 30;
        return 60;
    }

    // A1f: kẻ địch trong bao xa thì coi là sắp đánh tới (Nhát gan giơ khiên sớm hơn).
    public static double shieldMeleeRange(List<Trait> traits) {
        return traits.contains(Trait.COWARDLY) ? 5.0 : 3.5;
    }

    // A1f: Dũng cảm còn trên nửa máu thì không đỡ cận chiến, lao vào chém.
    public static boolean blocksMeleeAtHealth(List<Trait> traits, float healthFraction) {
        return !traits.contains(Trait.BRAVE) || healthFraction < 0.5F;
    }

    // A1f: máu thấp thì rùa trong khiên, chỉ phản đòn sau khi vừa đỡ được.
    public static boolean turtlesAtHealth(List<Trait> traits, float healthFraction) {
        if (traits.contains(Trait.BRAVE)) return false;
        if (traits.contains(Trait.COWARDLY)) return healthFraction < 0.5F;
        return healthFraction < 0.3F;
    }

    // A1f: chậm bao nhiêu tick mới giơ khiên (Hậu đậu hay giơ muộn).
    public static int shieldRaiseDelayTicks(List<Trait> traits) {
        int ticks = 1;
        if (traits.contains(Trait.SHARP_EYED)) ticks = 0;
        if (traits.contains(Trait.CLUMSY)) ticks += 5;
        if (traits.contains(Trait.LAZY)) ticks += 2;
        return ticks;
    }

    // A1f: phát hiện tên bay tới từ bao xa (Tinh mắt thấy sớm).
    public static double projectileWatchRange(List<Trait> traits) {
        return traits.contains(Trait.SHARP_EYED) ? 14.0 : 8.0;
    }

    // A2: độ lệch khi bắn cung (người chơi ~1.0). Tinh mắt chuẩn, Hậu đậu lệch nhiều.
    public static float bowInaccuracy(List<Trait> traits) {
        if (traits.contains(Trait.SHARP_EYED)) return 0.3F;
        if (traits.contains(Trait.CLUMSY)) return 3.0F;
        return 1.0F;
    }

    // A2: nghỉ bao nhiêu tick giữa hai lần kéo cung.
    public static int bowShotCooldown(List<Trait> traits) {
        if (traits.contains(Trait.DILIGENT)) return 4;
        if (traits.contains(Trait.LAZY)) return 20;
        return 8;
    }

    // A2: khoảng cách giữ khi bắn. Nhát gan đứng xa, Dũng cảm đứng gần.
    public static double bowMinRange(List<Trait> traits) {
        if (traits.contains(Trait.COWARDLY)) return 10.0;
        if (traits.contains(Trait.BRAVE)) return 5.0;
        return 7.0;
    }

    public static double bowMaxRange(List<Trait> traits) {
        if (traits.contains(Trait.COWARDLY)) return 18.0;
        if (traits.contains(Trait.BRAVE)) return 12.0;
        return 15.0;
    }

    // A2c: Riptide — khoảng cách lao. Dũng cảm lao từ gần tới xa hơn.
    public static double riptideMinRange(List<Trait> traits) {
        return traits.contains(Trait.BRAVE) ? 3.0 : 4.0;
    }

    public static double riptideMaxRange(List<Trait> traits) {
        return traits.contains(Trait.BRAVE) ? 18.0 : 15.0;
    }

    // A2c: Nhát gan chỉ lao trong nước, không lao trên cạn dưới mưa.
    public static boolean riptidesOnLand(List<Trait> traits) {
        return !traits.contains(Trait.COWARDLY);
    }

    // A2d: nghỉ bao lâu giữa hai lần lao giáo. Dũng cảm lao liên tục, Nhát gan ít lao.
    public static int spearChargeCooldown(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 30;
        if (traits.contains(Trait.COWARDLY)) return 100;
        if (traits.contains(Trait.LAZY)) return 90;
        return 60;
    }

    // A2e: máu dưới mức này mà địch áp sát thì ném cầu gió đẩy nó ra. Nhát gan ném sớm, Dũng cảm ném muộn.
    public static float windChargePanicHealth(List<Trait> traits) {
        if (traits.contains(Trait.COWARDLY)) return 0.7F;
        if (traits.contains(Trait.BRAVE)) return 0.3F;
        return 0.5F;
    }

    // ---------- A3f: Creeper ----------
    // Tính cách chỉ đổi độ liều: Dũng cảm dám lao vào và chạy muộn, Nhát gan chạy sớm, chạy xa, chờ lâu.
    // Cách đánh (nhảy chém chí mạng, bắn, chọc giáo) thì ai cũng giống nhau.

    // Cộng thêm vào bán kính nổ để ra tầm nguy hiểm (phải chạy).
    public static double creeperSafetyMargin(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 2.0;
        if (traits.contains(Trait.COWARDLY)) return 4.5;
        return 3.0;
    }

    // Cộng thêm vào tầm nguy hiểm để ra tầm theo dõi (đứng chờ, đứng bắn).
    public static double creeperWatchExtra(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 2.5;
        if (traits.contains(Trait.COWARDLY)) return 6.0;
        return 4.0;
    }

    // Creeper đã rít tới mức này mà đòn chém đang sẵn sàng thì vẫn chém xong rồi mới chạy.
    public static float creeperStrikeSwelling(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 0.55F;
        if (traits.contains(Trait.COWARDLY)) return 0.3F;
        return 0.45F;
    }

    // Creeper xẹp hẳn rồi còn chờ thêm bao nhiêu tick mới quay lại.
    public static int creeperCalmTicks(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 10;
        if (traits.contains(Trait.COWARDLY)) return 40;
        return 20;
    }

    // Có chủ động nhận creeper chưa gây nguy hiểm không (Nhát gan: không, chỉ đánh khi nó đe dọa).
    public static boolean huntsCreepers(List<Trait> traits) {
        return !traits.contains(Trait.COWARDLY);
    }

    // A5b3: máu còn bằng tỉ lệ này thì rút lui hồi sức (Dũng cảm 30%, bình thường 40%, Nhát gan 55%).
    public static float retreatHealth(List<Trait> traits) {
        if (traits.contains(Trait.BRAVE)) return 0.3F;
        if (traits.contains(Trait.COWARDLY)) return 0.55F;
        return 0.4F;
    }
}
