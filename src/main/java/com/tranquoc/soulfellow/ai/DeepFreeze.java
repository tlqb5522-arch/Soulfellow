package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.level.BlockGetter;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import org.jspecify.annotations.Nullable;

// Đồ mới của 26.4 (Deep Freeze): Băng giòn, Nhũ băng, Frostbite, Quả cầu băng, hiệu ứng Đóng băng.
// Tìm theo tên trong registry, nên cùng một code chạy được ở 26.3: ở đó không có các thứ này, mọi hàm trả "không có"
// và các hành vi liên quan tự tắt.
public final class DeepFreeze {
    private static final Identifier BRITTLE_ICE = Identifier.withDefaultNamespace("brittle_ice");
    private static final Identifier ICICLE = Identifier.withDefaultNamespace("icicle");
    private static final Identifier ICE_BALL = Identifier.withDefaultNamespace("ice_ball");
    private static final Identifier FROSTBITE = Identifier.withDefaultNamespace("frostbite");
    private static final Identifier FREEZING = Identifier.withDefaultNamespace("freezing");

    private static boolean looked;
    private static @Nullable Block brittleIce;
    private static @Nullable Block icicle;
    private static @Nullable Item iceBall;
    private static @Nullable EntityType<?> frostbite;
    private static @Nullable EntityType<?> iceBallEntity;
    private static @Nullable MobEffect freezing;

    private DeepFreeze() {
    }

    private static void lookUp() {
        if (looked) {
            return;
        }
        looked = true;
        if (BuiltInRegistries.BLOCK.containsKey(ResourceKey.create(Registries.BLOCK, BRITTLE_ICE))) {
            brittleIce = BuiltInRegistries.BLOCK.getValue(BRITTLE_ICE);
        }
        if (BuiltInRegistries.BLOCK.containsKey(ResourceKey.create(Registries.BLOCK, ICICLE))) {
            icicle = BuiltInRegistries.BLOCK.getValue(ICICLE);
        }
        if (BuiltInRegistries.ITEM.containsKey(ResourceKey.create(Registries.ITEM, ICE_BALL))) {
            iceBall = BuiltInRegistries.ITEM.getValue(ICE_BALL);
        }
        if (BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceKey.create(Registries.ENTITY_TYPE, FROSTBITE))) {
            frostbite = BuiltInRegistries.ENTITY_TYPE.getValue(FROSTBITE);
        }
        if (BuiltInRegistries.ENTITY_TYPE.containsKey(ResourceKey.create(Registries.ENTITY_TYPE, ICE_BALL))) {
            iceBallEntity = BuiltInRegistries.ENTITY_TYPE.getValue(ICE_BALL);
        }
        if (BuiltInRegistries.MOB_EFFECT.containsKey(ResourceKey.create(Registries.MOB_EFFECT, FREEZING))) {
            freezing = BuiltInRegistries.MOB_EFFECT.getValue(FREEZING);
        }
    }

    // ---------- Khối ----------

    public static boolean isBrittleIce(BlockState state) {
        lookUp();
        return brittleIce != null && state.is(brittleIce);
    }

    public static boolean isIcicle(BlockState state) {
        lookUp();
        return icicle != null && state.is(icicle);
    }

    // Có Nhũ băng treo phía trên trong 6 khối (khoảng trống ở giữa): đứng dưới thì có thể bị rơi trúng.
    public static boolean underIcicle(BlockGetter level, BlockPos pos) {
        lookUp();
        if (icicle == null) {
            return false;
        }
        BlockPos.MutableBlockPos p = pos.mutable();
        for (int dy = 1; dy <= 6; dy++) {
            p.setY(pos.getY() + dy);
            BlockState state = level.getBlockState(p);
            if (state.is(icicle)) {
                return true;
            }
            if (!state.isAir()) {
                return false;
            }
        }
        return false;
    }

    // Có Nhũ băng trong tầm `radius` khối: cắm Đuốc ở đây có thể làm nó rơi (ánh sáng khối trên 4 làm Nhũ băng tan rơi).
    public static boolean icicleNear(BlockGetter level, BlockPos center, int radius) {
        lookUp();
        if (icicle == null) {
            return false;
        }
        for (BlockPos p : BlockPos.betweenClosed(center.offset(-radius, -radius, -radius), center.offset(radius, radius, radius))) {
            if (level.getBlockState(p).is(icicle)) {
                return true;
            }
        }
        return false;
    }

    // ---------- Quái, hiệu ứng, đồ ----------

    public static boolean isFrostbite(@Nullable Entity entity) {
        lookUp();
        return frostbite != null && entity != null && entity.getType() == frostbite;
    }

    public static boolean isIceBall(ItemStack stack) {
        lookUp();
        return iceBall != null && stack.is(iceBall);
    }

    public static @Nullable Item iceBallItem() {
        lookUp();
        return iceBall;
    }

    public static @Nullable EntityType<?> iceBallEntity() {
        lookUp();
        return iceBallEntity;
    }

    public static @Nullable Holder<MobEffect> freezingEffect() {
        lookUp();
        return freezing == null ? null : BuiltInRegistries.MOB_EFFECT.wrapAsHolder(freezing);
    }

    public static boolean isFreezing(LivingEntity entity) {
        Holder<MobEffect> effect = freezingEffect();
        return effect != null && entity.hasEffect(effect);
    }

    // Đóng băng được con này không (Frostbite, Thây ma, Thây ma đuối nước, Husk miễn nhiễm theo thẻ của game).
    public static boolean canBeFrozen(LivingEntity entity) {
        Holder<MobEffect> effect = freezingEffect();
        return effect != null && entity.canBeAffected(new MobEffectInstance(effect, 60));
    }

    // Đồ có thuốc Đóng băng (Thuốc / Thuốc lưu lại / Mũi tên đóng băng).
    public static boolean hasFreezing(ItemStack stack) {
        lookUp();
        PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
        if (freezing == null || contents == null) {
            return false;
        }
        for (MobEffectInstance effect : contents.getAllEffects()) {
            if (effect.getEffect().value() == freezing) {
                return true;
            }
        }
        return false;
    }

    public static boolean isFreezingArrow(ItemStack stack) {
        return stack.is(Items.TIPPED_ARROW) && hasFreezing(stack);
    }

    public static boolean isLingeringFreezing(ItemStack stack) {
        return stack.is(Items.LINGERING_POTION) && hasFreezing(stack);
    }

    // Mũi tên đóng băng: 1 Thuốc đóng băng lưu lại + 8 Mũi tên → 8 (như công thức của người chơi).
    public static ItemStack freezingArrows(ItemStack lingering) {
        ItemStack arrows = new ItemStack(Items.TIPPED_ARROW, 8);
        arrows.set(DataComponents.POTION_CONTENTS, lingering.get(DataComponents.POTION_CONTENTS));
        return arrows;
    }

    // ---------- Chỗ lạnh: mặc một món đồ da ----------

    // Vùng tuyết / băng, Hang băng, đang bị Đóng băng, đứng trong Tuyết bột, hoặc có Frostbite quanh đây.
    public static boolean coldPlace(SoulfellowEntity companion) {
        if (isFreezing(companion) || companion.isInPowderSnow || companion.getTicksFrozen() > 0) {
            return true;
        }
        String biome = companion.level().getBiome(companion.blockPosition()).unwrapKey()
                .map(k -> k.identifier().getPath()).orElse("");
        if (biome.contains("snow") || biome.contains("frozen") || biome.contains("ice") || biome.contains("grove")
                || biome.contains("jagged_peaks")) {
            return true;
        }
        lookUp();
        return frostbite != null && !companion.level().getEntities(companion, companion.getBoundingBox().inflate(24.0),
                DeepFreeze::isFrostbite).isEmpty();
    }

    // ---------- Nhắc chủ ----------

    private static final long WARN_TICKS = 600L;

    // Gọi mỗi giây: chủ đứng trên Băng giòn hoặc ngay dưới Nhũ băng thì nhắc (mỗi loại cách nhau ít nhất 30 giây).
    public static void warnOwner(SoulfellowEntity companion, ServerLevel level) {
        lookUp();
        if (brittleIce == null && icicle == null) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || owner.isCreative() || owner.isSpectator()
                || owner.distanceToSqr(companion) > 24.0 * 24.0) {
            return;
        }
        long now = level.getGameTime();
        BlockPos feet = owner.blockPosition();
        if (isBrittleIce(level.getBlockState(feet.below())) || isBrittleIce(level.getBlockState(feet))) {
            if (now - companion.lastBrittleWarn > WARN_TICKS) {
                companion.lastBrittleWarn = now;
                companion.tellOwner(Component.translatable("soulfellow.freeze.warn_brittle"));
            }
        } else if (underIcicle(level, feet.above())) {
            if (now - companion.lastIcicleWarn > WARN_TICKS) {
                companion.lastIcicleWarn = now;
                companion.tellOwner(Component.translatable("soulfellow.freeze.warn_icicle"));
            }
        }
    }
}
