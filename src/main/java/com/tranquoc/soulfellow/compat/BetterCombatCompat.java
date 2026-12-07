package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Constructor;
import java.lang.reflect.Method;
import java.lang.reflect.Proxy;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Better Combat (ZsoltMolnarrr, không bắt buộc). Gọi qua reflection nên Soulfellow build và chạy được khi không có mod.
//  1. Đòn của chủ: Better Combat coi com là "khác" (thù địch) nên chém quét trúng com. Đăng ký một TeamMatcher:
//     com của chính người đánh là đồng đội có bật sát thương đồng đội → quan hệ "đồng đội" (mặc định NEUTRAL):
//     chém thẳng vào com vẫn trúng, chém quét / nhiều mục tiêu thì không (như thú cưng của mình).
//  2. Vũ khí: com đánh bằng vũ khí có thuộc tính Better Combat như người chơi cài mod này: tầm cộng thêm (range_bonus),
//     chuỗi đòn (combo, hệ số sát thương từng đòn), một nhát trúng nhiều con trong vùng chém, vũ khí hai tay thì
//     không dùng tay trái (không giơ khiên).
public final class BetterCombatCompat {
    public static final double BASE_RANGE = 3.0;  // tầm tương tác thực thể gốc của người chơi
    public static final double SWEEP_PENALTY = 0.5;      // reworked_sweeping_maximum_damage_penalty mặc định
    public static final int SWEEP_TARGETS = 4;           // reworked_sweeping_extra_target_count mặc định
    public static final double COMBO_RESET_RATE = 3.0;   // combo_reset_rate mặc định

    // Một đòn trong chuỗi: hệ số sát thương, góc chém, kiểu vùng chém (FORWARD_BOX / VERTICAL_PLANE / HORIZONTAL_PLANE).
    public record Attack(double damageMultiplier, double angle, String hitbox) {}

    private static boolean checked;
    private static Method getAttributes;

    private BetterCombatCompat() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            if (FabricLoader.getInstance().isModLoaded("bettercombat")) {
                try {
                    getAttributes = Class.forName("net.bettercombat.logic.WeaponRegistry").getMethod("getAttributes", ItemStack.class);
                } catch (ReflectiveOperationException | RuntimeException e) {
                    Soulfellow.LOGGER.warn("Better Combat found but its API changed; companions fight the vanilla way", e);
                    getAttributes = null;
                }
            }
        }
        return getAttributes != null;
    }

    // Gọi một lần lúc khởi động mod.
    public static void init() {
        if (!available()) {
            return;
        }
        try {
            Class<?> helper = Class.forName("net.bettercombat.logic.TargetHelper");
            Class<?> matcher = Class.forName("net.bettercombat.logic.TargetHelper$TeamMatcher");
            Class<?> relation = Class.forName("net.bettercombat.logic.TargetHelper$TeamRelation");
            Constructor<?> teamRelation = relation.getConstructor(boolean.class, boolean.class);
            Object teammate = teamRelation.newInstance(true, true);
            Object proxy = Proxy.newProxyInstance(matcher.getClassLoader(), new Class<?>[] {matcher}, (self, method, args) -> {
                if (method.getName().equals("getRelation") && args != null && args.length == 2) {
                    return isOwnCompanion((Entity) args[0], (Entity) args[1]) ? teammate : null;
                }
                return switch (method.getName()) {
                    case "hashCode" -> System.identityHashCode(self);
                    case "equals" -> self == args[0];
                    case "toString" -> "SoulfellowTeamMatcher";
                    default -> null;
                };
            });
            helper.getMethod("registerTeamMatcher", String.class, matcher).invoke(null, "soulfellow", proxy);
            Soulfellow.LOGGER.info("Better Combat found: owners' sweeping attacks no longer hit their companions");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Better Combat found but its team API changed", e);
        }
    }

    private static boolean isOwnCompanion(Entity attacker, Entity target) {
        return target instanceof SoulfellowEntity companion && companion.getOwnerUuid() != null
                && companion.getOwnerUuid().equals(attacker.getUUID());
    }

    private static @Nullable Object attributes(ItemStack stack) {
        if (stack.isEmpty() || !available()) {
            return null;
        }
        try {
            return getAttributes.invoke(null, stack);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    private static @Nullable Object call(Object target, String name) {
        try {
            return target.getClass().getMethod(name).invoke(target);
        } catch (ReflectiveOperationException | RuntimeException e) {
            return null;
        }
    }

    // Có thuộc tính Better Combat (vũ khí được mod này hỗ trợ).
    public static boolean isWeapon(ItemStack stack) {
        Object a = attributes(stack);
        return a != null && call(a, "attacks") instanceof Object[] attacks && attacks.length > 0;
    }

    // Tầm cộng thêm so với tầm gốc 3 khối (attack_range cũ là tầm tuyệt đối).
    public static double rangeBonus(ItemStack stack) {
        Object a = attributes(stack);
        if (a == null) {
            return 0.0;
        }
        if (call(a, "attackRange") instanceof Double absolute && absolute > 0.0) {
            return absolute - BASE_RANGE;
        }
        return call(a, "rangeBonus") instanceof Double bonus ? bonus : 0.0;
    }

    public static boolean isTwoHanded(ItemStack stack) {
        Object a = attributes(stack);
        return a != null && Boolean.TRUE.equals(call(a, "isTwoHanded"));
    }

    // Đòn thứ `combo` trong chuỗi (lặp lại khi hết chuỗi); null nếu vũ khí không có thuộc tính Better Combat.
    public static @Nullable Attack attack(ItemStack stack, int combo) {
        Object a = attributes(stack);
        if (a == null || !(call(a, "attacks") instanceof Object[] attacks) || attacks.length == 0) {
            return null;
        }
        Object attack = attacks[Math.floorMod(combo, attacks.length)];
        double multiplier = call(attack, "damageMultiplier") instanceof Double d ? d : 1.0;
        double angle = call(attack, "angle") instanceof Double d ? d : 0.0;
        Object hitbox = call(attack, "hitbox");
        return new Attack(multiplier, angle, hitbox == null ? "FORWARD_BOX" : hitbox.toString());
    }
}
