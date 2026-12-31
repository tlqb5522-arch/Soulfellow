package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.network.ThirstSyncPayload;
import com.tranquoc.soulfellow.registry.ExtrasItems;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.FluidTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.Difficulty;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.phys.BlockHitResult;
import net.minecraft.world.phys.HitResult;

// Khát nước của người chơi.
// - Cạn theo đúng những việc làm đói (chạy, nhảy, đánh, đào...: Player.causeFoodExhaustion) cộng một chút theo thời gian.
// - Còn từ 3 giọt trở xuống: không chạy nhanh, không hồi máu tự nhiên. Cạn hết: mất máu dần như đói (chết vì khát).
// - Uống: Chai nước (+6), Chai nước bẩn (+4, dễ Buồn nôn), thuốc khác (+2), tay không ở mặt nước (+1 mỗi ngụm, nước bẩn),
//   đồ ăn có nước theo tag soulfellow:hydration/low|medium|high (+1/+2/+4; mod khác thêm vào tag được).
public final class Thirst {
    public static final TagKey<Item> HYDRATION_LOW = TagKey.create(Registries.ITEM, Soulfellow.id("hydration/low"));
    public static final TagKey<Item> HYDRATION_MEDIUM = TagKey.create(Registries.ITEM, Soulfellow.id("hydration/medium"));
    public static final TagKey<Item> HYDRATION_HIGH = TagKey.create(Registries.ITEM, Soulfellow.id("hydration/high"));

    public static final int WATER_BOTTLE = 6;
    public static final int DIRTY_BOTTLE = 4;
    public static final int OTHER_POTION = 2;
    public static final int HAND_SIP = 1;
    private static final double HAND_REACH = 3.0;

    private Thirst() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Thirst::tick);
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Survival cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().survival;
    }

    public static boolean enabled() {
        return cfg().thirst && com.tranquoc.soulfellow.extras.ExtrasRules.thirst();
    }

    private static boolean lastEnabled = true;

    public static ThirstData of(Player player) {
        return ((ThirstHolder) player).soulfellow$thirst();
    }

    // Người chơi này có bị khát không (tắt config, Sáng tạo, Khán giả thì không).
    public static boolean applies(Player player) {
        return enabled() && !player.getAbilities().invulnerable && !player.isSpectator();
    }

    private static void tick(MinecraftServer server) {
        boolean on = enabled();
        boolean flipped = on != lastEnabled; // vừa bật/tắt luật: gửi lại thanh nước cho mọi người
        lastEnabled = on;
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tick(player);
            if (flipped) {
                ServerPlayNetworking.send(player, new ThirstSyncPayload(on ? of(player).level() : -1));
            }
        }
    }

    // Trời mưa tại chỗ, mưa phùn hay nồm ẩm (Thế giới chính): khát theo thời gian chậm lại.
    public static float weatherFactor(net.minecraft.world.level.Level level, net.minecraft.core.BlockPos pos) {
        if (level.dimension() != net.minecraft.world.level.Level.OVERWORLD) {
            return 1.0F;
        }
        boolean wet = level.isRainingAt(pos.above())
                || com.tranquoc.soulfellow.weather.AmbientWeather.has(com.tranquoc.soulfellow.weather.AmbientWeather.HUMID | com.tranquoc.soulfellow.weather.AmbientWeather.DRIZZLE);
        return wet ? cfg().humidThirstFactor : 1.0F;
    }

    // Yên bình: đói không tụt nên khát cũng rất chậm; Siêu khó bật luật nhẹ tay cũng chậm lại. Dùng cho cả người chơi lẫn bạn đồng hành.
    public static float calm(net.minecraft.world.level.Level level) {
        return level.getDifficulty() == Difficulty.PEACEFUL ? cfg().peacefulThirstFactor
                : com.tranquoc.soulfellow.extras.ExtrasRules.gentle() ? cfg().hardcoreThirstFactor : 1.0F;
    }

    // Khát, say nắng có rút thêm máu không: như đói của game (Dễ dừng ở 5 tim, Thường dừng ở nửa tim, Khó thì chết).
    // Siêu khó bật luật nhẹ tay: dừng ở hardcoreSafeHealth.
    public static boolean hurts(float health, Difficulty difficulty, boolean gentle) {
        if (difficulty == Difficulty.PEACEFUL) {
            return false;
        }
        if (gentle) {
            return health > cfg().hardcoreSafeHealth;
        }
        return health > 10.0F || difficulty == Difficulty.HARD || health > 1.0F && difficulty == Difficulty.NORMAL;
    }

    public static void tick(ServerPlayer player) {
        ThirstData data = of(player);
        if (applies(player) && player.isAlive() && Newcomer.quenches(player)) {
            data.refresh();
        } else if (applies(player) && player.isAlive()) {
            data.addExhaustion(calm(player.level()) * (cfg().thirstPerTick * weatherFactor(player.level(), player.blockPosition()) // mưa, nồm: khát chậm; nắng nóng, bão cát: khát thêm
                    + com.tranquoc.soulfellow.weather.ExtremeWeather.extraThirst(player.level(), player.blockPosition())));
            data.consumeExhaustion();
            ServerLevel level = player.level();
            Difficulty difficulty = level.getDifficulty();
            if (data.level() <= 0 && difficulty != Difficulty.PEACEFUL) { // Yên bình: không chết khát, như không chết đói
                if (data.nextTimer() >= 80) {
                    if (hurts(player.getHealth(), difficulty, com.tranquoc.soulfellow.extras.ExtrasRules.gentle())) {
                        player.hurtServer(level, player.damageSources().dryOut(), 1.0F); // "chết vì mất nước"
                    }
                    data.resetTimer();
                }
            } else {
                data.resetTimer();
            }
        }
        if (data.needsSync()) {
            data.markSent();
            ServerPlayNetworking.send(player, new ThirstSyncPayload(enabled() ? data.level() : -1));
        }
    }

    // Từ Player.causeFoodExhaustion: việc nào làm đói thì cũng làm khát.
    public static void onExhaustion(Player player, float amount) {
        if (!player.level().isClientSide() && applies(player)) {
            of(player).addExhaustion(amount * cfg().thirstFromActivity * calm(player.level()));
        }
    }

    // Uống / ăn xong một món (Consumable.onConsume).
    public static void onConsumed(Player player, ItemStack stack) {
        if (player.level().isClientSide() || !applies(player)) {
            return;
        }
        int amount = hydration(stack);
        if (amount <= 0) {
            return;
        }
        of(player).drink(amount);
        if (stack.is(ExtrasItems.DIRTY_WATER)) {
            dirty(player, cfg().dirtyBottleNauseaChance);
        }
    }

    // Đang khát và món này có nước: cho ăn / uống dù đang no.
    public static boolean canDrinkFrom(Player player, ItemStack stack) {
        return applies(player) && of(player).level() < ThirstData.MAX && hydration(stack) > 0;
    }

    public static int hydration(ItemStack stack) {
        if (stack.is(ExtrasItems.DIRTY_WATER)) {
            return DIRTY_BOTTLE;
        }
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        if (potion != null && stack.is(Items.POTION)) {
            return potion.is(Potions.WATER) ? WATER_BOTTLE : OTHER_POTION;
        }
        if (stack.is(HYDRATION_HIGH)) {
            return 4;
        }
        if (stack.is(HYDRATION_MEDIUM)) {
            return 2;
        }
        return stack.is(HYDRATION_LOW) ? 1 : 0;
    }

    static boolean isCleanBottle(ItemStack stack) {
        PotionContents potion = stack.get(DataComponents.POTION_CONTENTS);
        return potion != null && stack.is(Items.POTION) && potion.is(Potions.WATER);
    }

    private static void dirty(Player player, float chance) {
        if (player.getRandom().nextFloat() < chance) {
            player.addEffect(new MobEffectInstance(MobEffects.NAUSEA, 300));
        }
    }

    // Tay không bấm chuột phải vào mặt nước (client gửi DrinkWaterPayload): uống một ngụm nước bẩn.
    public static void drinkByHand(ServerPlayer player) {
        if (!applies(player) || !cfg().handDrinking || !player.getMainHandItem().isEmpty()
                || !player.getOffhandItem().isEmpty() || of(player).level() >= ThirstData.MAX) {
            return;
        }
        HitResult hit = player.pick(HAND_REACH, 1.0F, true);
        if (!(hit instanceof BlockHitResult block) || hit.getType() != HitResult.Type.BLOCK
                || !player.level().getFluidState(block.getBlockPos()).is(FluidTags.WATER)) {
            return;
        }
        of(player).drink(HAND_SIP);
        player.level().playSound(null, player.getX(), player.getY(), player.getZ(), SoundEvents.GENERIC_DRINK.value(),
                SoundSource.PLAYERS, 0.5F, 0.9F + player.getRandom().nextFloat() * 0.2F);
        dirty(player, cfg().handNauseaChance);
    }

    // Chai thủy tinh múc ở sông hồ: thành Chai nước bẩn (tắt config thì như vanilla).
    public static boolean dirtyWaterEnabled() {
        return enabled() && cfg().dirtyWater;
    }

    public static ItemStack dirtyBottle() {
        return new ItemStack(ExtrasItems.DIRTY_WATER);
    }
}
