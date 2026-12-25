package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.lang.reflect.Method;
import java.util.function.BiPredicate;
import java.util.function.Predicate;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Trimlight (mod trang trí giáp của cùng tác giả, không bắt buộc): có cài thì com mặc giáp có trang trí cũng được hưởng
// khả năng. Phần lớn Trimlight tự lo; ở đây lo những chỗ com làm khác người chơi: đào khối, với xa, đói, thu hoạch,
// chọn giáp cho đủ bộ, dám nhảy xuống cao khi có Xoắn ốc / Làn gió, và cho Trimlight biết com là của ai.
// Gọi qua reflection nên Soulfellow build và chạy được khi không có Trimlight.
public final class TrimlightCompat {
    private static final EquipmentSlot[] ARMOR = {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};
    private static @Nullable Method softLanding;
    private static @Nullable Method hungerFactor;
    private static @Nullable Method miningFactor;
    private static @Nullable Method extraReach;
    private static @Nullable Method afterHarvest;
    private static @Nullable Method patternOf;

    private TrimlightCompat() {}

    public static void init() {
        if (!FabricLoader.getInstance().isModLoaded("trimlight")) {
            return;
        }
        try {
            Class<?> api = Class.forName("com.tranquoc.trimlight.TrimCompanions");
            Method register = api.getMethod("register", BiPredicate.class, Predicate.class, Predicate.class);
            Method soft = api.getMethod("softLanding", LivingEntity.class);
            hungerFactor = api.getMethod("hungerFactor", LivingEntity.class, boolean.class);
            miningFactor = api.getMethod("miningFactor", LivingEntity.class);
            extraReach = api.getMethod("extraReach", LivingEntity.class);
            afterHarvest = api.getMethod("afterHarvest", ServerLevel.class, LivingEntity.class, BlockPos.class, BlockState.class,
                    BlockEntity.class, ItemStack.class);
            patternOf = api.getMethod("patternOf", ItemStack.class);
            register.invoke(null, (BiPredicate<LivingEntity, Player>) TrimlightCompat::owns,
                    (Predicate<LivingEntity>) e -> e instanceof SoulfellowEntity c && c.isRunningOnFoot(),
                    (Predicate<LivingEntity>) e -> e instanceof SoulfellowEntity c && c.getCommand() == Command.STAY
                            && c.getTarget() == null && !c.isDowned() && !c.isPassenger());
            softLanding = soft; // đủ cả mới bật
            Soulfellow.LOGGER.info("Trimlight found: companions use armor trim abilities");
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Trimlight found but its API changed; companions only get the basic trim abilities", e);
            softLanding = null;
        }
    }

    public static boolean available() {
        return softLanding != null;
    }

    private static boolean owns(LivingEntity entity, Player player) {
        return entity instanceof SoulfellowEntity companion && (companion.level().isClientSide()
                ? companion.isOwnedByClient(player.getUUID()) : companion.isOwnedBy(player));
    }

    @SuppressWarnings("unchecked")
    private static <T> T call(@Nullable Method method, T fallback, Object... args) {
        if (!available() || method == null) {
            return fallback;
        }
        try {
            return (T) method.invoke(null, args);
        } catch (ReflectiveOperationException | RuntimeException e) {
            Soulfellow.LOGGER.warn("Trimlight call failed; companions only get the basic trim abilities", e);
            softLanding = null;
            return fallback;
        }
    }

    // Xoắn ốc, Làn gió đủ 4 món: rơi từ đâu xuống cũng không đau.
    public static boolean landsSoftly(LivingEntity entity) {
        return entity instanceof SoulfellowEntity && call(softLanding, false, entity);
    }

    public static float hungerFactor(SoulfellowEntity companion) {
        return call(hungerFactor, 1.0F, companion, companion.isRunningOnFoot());
    }

    public static float miningFactor(SoulfellowEntity companion) {
        return call(miningFactor, 1.0F, companion);
    }

    public static double extraReach(SoulfellowEntity companion) {
        return call(extraReach, 0.0, companion);
    }

    public static void afterHarvest(SoulfellowEntity companion, ServerLevel level, BlockPos pos, BlockState state,
                                    @Nullable BlockEntity blockEntity, ItemStack tool) {
        call(afterHarvest, null, level, companion, pos, state, blockEntity, tool);
    }

    // Điểm cộng khi chọn giáp: có trang trí 0,25, thêm 0,25 cho mỗi món khác đang mặc cùng mẫu (nhiều nhất 1, nhỏ hơn
    // hoặc bằng một điểm giáp, nên giáp tốt hơn hẳn vẫn thắng).
    public static double setBonus(SoulfellowEntity companion, ItemStack stack, EquipmentSlot slot) {
        String pattern = stack.isEmpty() ? null : call(patternOf, null, stack);
        if (pattern == null) {
            return 0.0;
        }
        double bonus = 0.25;
        for (EquipmentSlot other : ARMOR) {
            if (other != slot && pattern.equals(call(patternOf, null, companion.getItemBySlot(other)))) {
                bonus += 0.25;
            }
        }
        return bonus;
    }
}
