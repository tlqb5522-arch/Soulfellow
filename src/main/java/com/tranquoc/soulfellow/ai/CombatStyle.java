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
}
