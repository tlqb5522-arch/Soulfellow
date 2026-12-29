package com.tranquoc.soulfellow.survival;

import com.tranquoc.soulfellow.network.TemperatureSyncPayload;
import com.tranquoc.soulfellow.season.SeasonClimate;
import net.fabricmc.fabric.api.event.lifecycle.v1.ServerTickEvents;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.biome.Biome;
import net.minecraft.world.level.block.AbstractFurnaceBlock;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.state.BlockState;

// Thân nhiệt của người chơi.
// Môi trường: nhiệt độ quần xã + mùa, lên cao lạnh đi, đêm lạnh hơn, nắng trưa vùng nóng nóng hơn, mưa / tuyết / ngâm nước
// làm lạnh, trong hang sâu dịu đi; Địa Ngục rất nóng, The End lạnh. Gần Lửa trại, lửa, dung nham, Lò đang cháy, đuốc thì
// ấm; gần băng, tuyết thì lạnh. Giáp da giữ ấm (mỗi món), nhưng trời nóng thì mặc da lại nóng thêm chút.
// Cầm đuốc, đèn lồng (thẻ soulfellow:held_warmth) đỡ lạnh và lạnh đi chậm hơn. Mấy ngày đầu có bảo hộ (Newcomer).
// Thân nhiệt đi dần về mức môi trường. Lạnh: sương giá phủ màn hình, từ -70 chậm đi, -90 trở xuống mất máu (đóng băng).
// Nóng: khát nhanh hơn, 90 trở lên mất máu (say nắng, như chết khát). Thuốc Kháng lửa chặn cái nóng.
public final class Temperature {
    private static final int SOURCE_RADIUS = 5;
    private static final int TICKS_FROZEN_MAX = 140;
    private static final int TORCH_SLOWS = 3;
    private static final int NEWCOMER_SLOWS = 2;

    public static final TagKey<Item> HELD_WARMTH = TagKey.create(Registries.ITEM, com.tranquoc.soulfellow.Soulfellow.id("held_warmth"));

    private Temperature() {}

    public static void register() {
        ServerTickEvents.END_SERVER_TICK.register(Temperature::tick);
    }

    // Bật thân nhiệt: cấu hình chung và luật của thế giới.
    public static boolean on() {
        return cfg().temperature && com.tranquoc.soulfellow.extras.ExtrasRules.temperature();
    }

    private static com.tranquoc.soulfellow.extras.ExtrasConfig.Survival cfg() {
        return com.tranquoc.soulfellow.extras.ExtrasConfig.get().survival;
    }

    public static TemperatureData of(Player player) {
        return ((ThirstHolder) player).soulfellow$temperature();
    }

    public static boolean applies(Player player) {
        return on() && !player.getAbilities().invulnerable && !player.isSpectator();
    }

    private static void tick(MinecraftServer server) {
        for (ServerPlayer player : server.getPlayerList().getPlayers()) {
            tick(player);
        }
    }

    public static void tick(ServerPlayer player) {
        TemperatureData data = of(player);
        if (!applies(player) || !player.isAlive()) {
            if (player.tickCount % 20 == 0) {
                data.stepToward(0);
                Newcomer.hide(player);
            }
        } else {
            Newcomer.tick(player, data);
            if (player.tickCount % 20 == 0) {
                step(player, data, data);
            }
            effects(player, data);
        }
        if (data.needsSync()) {
            data.markSent();
            ServerPlayNetworking.send(player, new TemperatureSyncPayload(on() ? data.body() : Integer.MIN_VALUE));
        }
    }

    // Một nhịp (mỗi giây) đi về mức môi trường. `guard`: dữ liệu của người được bảo hộ (bạn đồng hành thì theo chủ).
    public static void step(net.minecraft.world.entity.LivingEntity entity, TemperatureData data, TemperatureData guard) {
        int slow = (holdsWarmth(entity) ? TORCH_SLOWS : 1) * (Newcomer.covers(guard) ? NEWCOMER_SLOWS : 1);
        data.stepToward(bodyTarget(environment(entity, data) * strength()), slow);
        data.limit(Newcomer.limit(guard));
    }

    // Siêu khó bật luật nhẹ tay: nóng lạnh dịu bớt, chỉ chỗ khắc nghiệt nhất (sát dung nham, bão tuyết đêm Đông) mới tới mức mất máu.
    static float strength() {
        return com.tranquoc.soulfellow.extras.ExtrasRules.gentle() ? cfg().hardcoreTemperatureFactor : 1.0F;
    }

    // Cóng có rút thêm máu không: luật nhẹ tay thì dừng ở hardcoreSafeHealth.
    static boolean freezes(net.minecraft.world.entity.LivingEntity entity) {
        return !com.tranquoc.soulfellow.extras.ExtrasRules.gentle() || entity.getHealth() > cfg().hardcoreSafeHealth;
    }

    // Cầm lửa trên tay (tay nào cũng được, hai tay không cộng dồn). Lặn dưới nước thì không ấm.
    public static boolean holdsWarmth(net.minecraft.world.entity.LivingEntity entity) {
        return !entity.isUnderWater() && (entity.getMainHandItem().is(HELD_WARMTH) || entity.getOffhandItem().is(HELD_WARMTH));
    }

    // Thân nhiệt hướng tới, theo nhiệt độ môi trường (khoảng -60..60).
    public static int bodyTarget(double environment) {
        return (int) Math.round(Math.max(-100, Math.min(100, environment * 2.0)));
    }

    // Nhiệt độ môi trường chỗ người chơi đứng (0 = dễ chịu, âm lạnh, dương nóng).
    public static double environment(Player player) {
        return environment(player, of(player));
    }

    public static double environment(net.minecraft.world.entity.LivingEntity player, TemperatureData data) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos pos = player.blockPosition();
        double env;
        if (level.dimension() == Level.NETHER) {
            env = 40.0;
        } else if (level.dimension() == Level.END) {
            env = -12.0;
        } else {
            Biome biome = level.getBiome(pos).value();
            int sea = level.getSeaLevel();
            double climate = biome.getBaseTemperature() + SeasonClimate.temperatureOffset(SeasonClimate.season());
            if (pos.getY() > sea + 17) {
                climate -= (pos.getY() - sea - 17) * 0.004; // núi cao lạnh đi
            }
            env = (climate - 0.8) * 25.0;
            boolean sky = level.canSeeSky(pos.above());
            if (!sky && pos.getY() < sea - 8) {
                env *= 0.3; // hang sâu: dịu, ít theo mùa
            } else {
                if (level.isDarkOutside()) {
                    env -= sky ? 6.0 : 4.0; // đêm lạnh cả dưới tán cây, mái hiên (chỉ đỡ hơn chút)
                } else if (sky && climate > 1.0) {
                    env += 4.0; // nắng trưa vùng nóng
                }
                Biome.Precipitation weather = sky ? level.precipitationAt(pos.above()) : Biome.Precipitation.NONE;
                if (weather == Biome.Precipitation.RAIN) {
                    env -= 5.0;
                } else if (weather == Biome.Precipitation.SNOW) {
                    env -= 8.0;
                }
            }
            env += com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, pos); // bão tuyết, nắng nóng...
            env += com.tranquoc.soulfellow.weather.AmbientWeather.temperatureShift(level, pos); // sương giá, nồm ẩm...
        }
        if (player.isInWater()) {
            env -= 10.0;
        }
        env += sources(data, level, pos);
        int leather = leatherPieces(player);
        if (env < 0) {
            env = Math.min(0.0, env + leather * cfg().leatherWarmthPerPiece + (holdsWarmth(player) ? cfg().heldTorchWarmth : 0.0F));
        } else {
            env += leather * 1.5;
        }
        if (env > 10.0 && player.hasEffect(MobEffects.FIRE_RESISTANCE)) {
            env = 10.0;
        }
        return Math.max(-60.0, Math.min(60.0, env));
    }

    // Lệnh /companion admin temp: chỗ đứng lạnh nóng vì sao (để dò khi thấy lạ).
    public static String explain(net.minecraft.world.entity.LivingEntity player, TemperatureData data) {
        ServerLevel level = (ServerLevel) player.level();
        BlockPos pos = player.blockPosition();
        double env = environment(player, data);
        return String.format(java.util.Locale.ROOT,
                "env=%.1f (target body %d, body now %d) | sources=%.1f | sky=%s night=%s weather=%s | leather=%d torch=%s newcomer=%d | storm=%.1f ambient=%.1f",
                env, bodyTarget(env * strength()), data.body(), sourcesAround(level, pos), level.canSeeSky(pos.above()), level.isDarkOutside(),
                level.precipitationAt(pos.above()), leatherPieces(player), holdsWarmth(player), data.newcomerLeft(),
                com.tranquoc.soulfellow.weather.ExtremeWeather.temperatureShift(level, pos),
                com.tranquoc.soulfellow.weather.AmbientWeather.temperatureShift(level, pos));
    }

    public static int leatherPieces(net.minecraft.world.entity.LivingEntity player) {
        int count = 0;
        for (EquipmentSlot slot : new EquipmentSlot[]{EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack stack = player.getItemBySlot(slot);
            if (stack.is(Items.LEATHER_HELMET) || stack.is(Items.LEATHER_CHESTPLATE) || stack.is(Items.LEATHER_LEGGINGS)
                    || stack.is(Items.LEATHER_BOOTS)) {
                count++;
            }
        }
        return count;
    }

    // Nguồn nóng / lạnh quanh người (bán kính 5, cao thấp 3), quét lại mỗi 2 giây.
    private static double sources(TemperatureData data, ServerLevel level, BlockPos pos) {
        if (++data.sourcesAge < 2) {
            return data.cachedSources;
        }
        data.sourcesAge = 0;
        data.cachedSources = sourcesAround(level, pos);
        return data.cachedSources;
    }

    public static double sourcesAround(Level level, BlockPos pos) {
        double total = 0.0;
        // Cao thấp 3 khối: Lửa trại đặt dưới dốc, trên bậc thềm vẫn sưởi được.
        for (BlockPos p : BlockPos.betweenClosed(pos.offset(-SOURCE_RADIUS, -3, -SOURCE_RADIUS),
                pos.offset(SOURCE_RADIUS, 3, SOURCE_RADIUS))) {
            double heat = heatOf(level.getBlockState(p));
            if (heat != 0.0) {
                double dist = Math.sqrt(p.distSqr(pos));
                total += heat * Math.max(0.0, 1.0 - dist / 6.5);
            }
        }
        return Math.max(-30.0, Math.min(45.0, total));
    }

    static double heatOf(BlockState state) {
        if (state.is(Blocks.LAVA) || state.is(Blocks.LAVA_CAULDRON)) {
            return 30.0;
        }
        if (state.is(Blocks.FIRE) || state.is(Blocks.SOUL_FIRE) || CampfireBlock.isLitCampfire(state)) {
            return 25.0; // đứng sát Lửa trại ấm hẳn lên, cả đêm Đông
        }
        if (state.is(Blocks.MAGMA_BLOCK)) {
            return 10.0;
        }
        if (state.getBlock() instanceof AbstractFurnaceBlock && state.getValue(AbstractFurnaceBlock.LIT)) {
            return 12.0;
        }
        if (state.is(Blocks.TORCH) || state.is(Blocks.WALL_TORCH) || state.is(Blocks.COPPER_TORCH) || state.is(Blocks.COPPER_WALL_TORCH)
                || state.getBlock() instanceof net.minecraft.world.level.block.LanternBlock || state.is(Blocks.SOUL_TORCH)
                || state.is(Blocks.SOUL_WALL_TORCH) || state.is(Blocks.JACK_O_LANTERN)) {
            return 3.0;
        }
        if (state.is(Blocks.BLUE_ICE)) {
            return -6.0;
        }
        if (state.is(Blocks.PACKED_ICE) || state.is(Blocks.POWDER_SNOW)) {
            return -4.0;
        }
        if (state.is(Blocks.ICE)) {
            return -3.0;
        }
        return state.is(Blocks.SNOW_BLOCK) ? -2.0 : 0.0;
    }

    private static void effects(ServerPlayer player, TemperatureData data) {
        int body = data.body();
        ServerLevel level = player.level();
        if (body <= TemperatureData.COLD) {
            // Sương giá phủ màn hình (như đứng trong Tuyết bột), đậm dần tới khi đóng băng.
            int frost = (int) ((TemperatureData.COLD - body) / 50.0 * TICKS_FROZEN_MAX);
            player.setTicksFrozen(Math.max(player.getTicksFrozen(), Math.min(TICKS_FROZEN_MAX, frost)));
            if (body <= -70 && player.tickCount % 20 == 0) {
                player.addEffect(new MobEffectInstance(MobEffects.SLOWNESS, 40, 0, true, false));
            }
            if (body <= TemperatureData.FREEZING && player.tickCount % 40 == 0 && freezes(player)) {
                player.hurtServer(level, player.damageSources().freeze(), 1.0F);
            }
        } else if (body >= TemperatureData.HOT) {
            Thirst.of(player).addExhaustion(Thirst.calm(player.level()) * cfg().hotThirstPerTick * (body >= 70 ? 2 : 1));
            if (body >= TemperatureData.BURNING && player.tickCount % 40 == 0) {
                if (Thirst.hurts(player.getHealth(), level.getDifficulty(), com.tranquoc.soulfellow.extras.ExtrasRules.gentle())) {
                    player.hurtServer(level, player.damageSources().dryOut(), 1.0F);
                }
            }
        }
    }
}
