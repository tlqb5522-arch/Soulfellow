package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.extras.ExtrasConfig;
import net.minecraft.ChatFormatting;
import net.minecraft.core.Holder;
import net.minecraft.core.Registry;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.Mth;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;

// Bảo hộ người mới: mấy ngày đầu, nóng lạnh thấm chậm và thân nhiệt không tới mức làm hại người, cũng không thấy khát.
// Mỗi người chơi một lần mỗi thế giới. Thời gian còn lại nằm trong TemperatureData (chết, uống sữa không mất); hiệu ứng chỉ
// để thấy còn bao lâu. Người chơi của thế giới có từ trước bản này chưa có dữ liệu nên cũng được cấp, tính từ lần vào đầu.
public final class Newcomer {
    public static final int DAY = 24000;
    // Dưới mức này thì chưa có tác hại nào (TemperatureData.COLD / HOT).
    private static final int SAFE = 45;
    // Ngày cuối nới dần tới đây: thấy lạnh, đi chậm nhưng chưa mất máu, để kịp chuẩn bị.
    private static final int LAST = 85;

    public static final Holder<MobEffect> EFFECT = Registry.registerForHolder(BuiltInRegistries.MOB_EFFECT,
            Soulfellow.id("newcomer"), new MobEffect(MobEffectCategory.BENEFICIAL, 0xFFB45A) {});

    private Newcomer() {}

    public static void init() {}

    // Thân nhiệt không vượt quá mức này về cả hai phía.
    public static int limit(TemperatureData data) {
        int left = data.newcomerLeft();
        if (!covers(data)) {
            return 100;
        }
        return left >= DAY ? SAFE : Mth.ceil(Mth.lerp((float) left / DAY, LAST, SAFE));
    }

    public static boolean covers(TemperatureData data) {
        return data.newcomerLeft() > 0 && ExtrasConfig.get().survival.newcomerDays > 0;
    }

    // Trong thời gian bảo hộ thì không khát chút nào. Thân nhiệt tắt thì đồng hồ bảo hộ đứng im, nên cũng thôi che.
    public static boolean quenches(net.minecraft.world.entity.player.Player player) {
        return player != null && Temperature.applies(player) && covers(Temperature.of(player));
    }

    // Cấp lại từ đầu (lệnh admin, lần đầu vào thế giới).
    public static boolean grant(ServerPlayer player) {
        int ticks = Math.round(ExtrasConfig.get().survival.newcomerDays * DAY);
        TemperatureData data = Temperature.of(player);
        data.setNewcomerLeft(Math.max(0, ticks));
        player.removeEffect(EFFECT);
        if (ticks <= 0) {
            return false;
        }
        show(player, ticks);
        player.sendSystemMessage(Component.translatable("soulfellow.newcomer.start", Math.max(1, ticks / 1200)).withStyle(ChatFormatting.GOLD));
        return true;
    }

    // Mỗi tick khi thân nhiệt đang áp dụng với người chơi.
    static void tick(ServerPlayer player, TemperatureData data) {
        if (ExtrasConfig.get().survival.newcomerDays <= 0) { // tắt trong cấu hình; bật lại thì chạy tiếp
            hide(player);
            return;
        }
        int left = data.newcomerLeft();
        if (left < 0) {
            grant(player);
            return;
        }
        if (left == 0) {
            return;
        }
        data.setNewcomerLeft(--left);
        if (left == 0) {
            player.removeEffect(EFFECT);
            player.sendSystemMessage(Component.translatable("soulfellow.newcomer.end").withStyle(ChatFormatting.AQUA));
        } else if (left == DAY) {
            player.sendSystemMessage(Component.translatable("soulfellow.newcomer.last_day").withStyle(ChatFormatting.AQUA));
        } else if (left % 20 == 0 && !player.hasEffect(EFFECT)) {
            show(player, left);
        }
    }

    // Tắt thân nhiệt, sang Sáng tạo: cất hiệu ứng, giữ thời gian còn lại.
    static void hide(ServerPlayer player) {
        if (player.hasEffect(EFFECT)) {
            player.removeEffect(EFFECT);
        }
    }

    private static void show(ServerPlayer player, int ticks) {
        player.addEffect(new MobEffectInstance(EFFECT, ticks, 0, true, false, true));
    }
}
