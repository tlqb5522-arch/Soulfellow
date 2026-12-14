package com.tranquoc.soulfellow.block;

import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.ChatFormatting;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import net.minecraft.world.item.alchemy.Potions;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.world.level.block.RespawnAnchorBlock;
import net.minecraft.world.level.block.entity.BeaconBeamOwner;
import net.minecraft.world.level.block.entity.BeaconBlockEntity;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A4c2: Nghi lễ hồi sinh theo bậc vòng.
// Bàn tế giữ Vòng liên kết đang chứa linh hồn; 4 Bệ hiến tế đặt chéo ở 4 góc, cách Bàn tế 2 khối mỗi trục,
// mỗi bệ một vai trò và nhận đúng một món theo bậc vòng (OFFERINGS[bậc][vai trò]).
// Đủ đồ + đủ điều kiện thì nghi lễ tự chạy 3 màn. Giao dịch nguyên tử: đồ chỉ bị tiêu ở tick cuối,
// sau khi kiểm tra lại toàn bộ; hủy giữa chừng (lấy đồ, lấy vòng, unload) thì không mất gì.
public final class SoulRitual {
    public static final int MIN_TIER = 1;
    public static final int MAX_TIER = 7;
    public static final int PEDESTAL_DISTANCE = 2;
    public static final int PHASE_TICKS = 40;
    public static final int RITUAL_TICKS = PHASE_TICKS * 3;
    public static final long TICKS_PER_DAY = 24000L;
    private static final int CHECK_INTERVAL = 10;
    // Thông báo đỏ trên thanh công cụ khi thiếu điều kiện: nhắc lại mỗi 2 giây cho người chơi trong 8 khối.
    private static final int HINT_REPEAT_TICKS = 40;
    private static final double HINT_RANGE = 8.0;
    // Mặt hồ linh hồn của mô hình Bàn tế (20.6/16 khối).
    private static final double POOL_HEIGHT = 1.3;
    // Số bình minh linh hồn phải chờ sau nghi lễ (theo đồng hồ Thế giới chính: ngủ qua đêm thì tính luôn).
    private static final int[] REST_DAYS = {1, 2, 3, 4, 5, 6, 8};

    // Bệ hiến tế đặt chéo ở 4 góc, cách Bàn tế 2 khối theo cả hai trục (giữa bệ và Bàn tế chừa 1 ô trống chéo).
    public enum Role {
        THANH_TICH(1, -1, "thanh_tich"),   // Đông Bắc
        SINH_MENH(1, 1, "sinh_menh"),      // Đông Nam
        DAN_HON(-1, 1, "dan_hon"),         // Tây Nam
        CAN_CO(-1, -1, "can_co");          // Tây Bắc

        public final int dx;
        public final int dz;
        // Tên bệ lấy từ tệp ngôn ngữ (soulfellow.ritual.pedestal.<id>).
        public final Component title;

        Role(int dx, int dz, String id) {
            this.dx = dx;
            this.dz = dz;
            this.title = Component.translatable("soulfellow.ritual.pedestal." + id);
        }

        public BlockPos pedestalPos(BlockPos altarPos) {
            return altarPos.offset(dx * PEDESTAL_DISTANCE, 0, dz * PEDESTAL_DISTANCE);
        }

        // Từ vị trí bệ suy ra vị trí Bàn tế mà bệ này phục vụ.
        public BlockPos altarPosFrom(BlockPos pedestalPos) {
            return pedestalPos.offset(-dx * PEDESTAL_DISTANCE, 0, -dz * PEDESTAL_DISTANCE);
        }
    }

    // hint: câu đố lễ vật, lấy từ tệp ngôn ngữ (soulfellow.ritual.offering.<id>).
    public record Offering(Predicate<ItemStack> accepts, Component hint) {
        private static Component hintOf(String id) {
            return Component.translatable("soulfellow.ritual.offering." + id);
        }

        static Offering item(Item item, String id) {
            return new Offering(stack -> stack.is(item), hintOf(id));
        }

        static Offering tag(TagKey<Item> tag, String id) {
            return new Offering(stack -> stack.is(tag), hintOf(id));
        }

        // Chỉ thuốc uống (không tính thuốc ném / thuốc lưu hương).
        static Offering potion(Holder<Potion> potion, String id) {
            return new Offering(stack -> {
                if (!stack.is(Items.POTION)) {
                    return false;
                }
                PotionContents contents = stack.get(DataComponents.POTION_CONTENTS);
                return contents != null && contents.is(potion);
            }, hintOf(id));
        }
    }

    // Hàng: bậc 1..7. Cột: Thánh tích | Sinh mệnh | Dẫn hồn | Căn cơ.
    private static final Offering[][] OFFERINGS = {
            {
                    Offering.item(Items.SOUL_TORCH, "soul_torch"),
                    Offering.item(Items.APPLE, "apple"),
                    Offering.tag(ItemTags.CANDLES, "candle"),
                    Offering.tag(ItemTags.LOGS, "log")
            },
            {
                    Offering.item(Items.EMERALD, "emerald"),
                    Offering.item(Items.HONEY_BOTTLE, "honey_bottle"),
                    Offering.item(Items.SOUL_LANTERN, "soul_lantern"),
                    Offering.item(Items.COPPER_INGOT, "copper_ingot")
            },
            {
                    Offering.item(Items.DIAMOND, "diamond"),
                    Offering.item(Items.GOLDEN_CARROT, "golden_carrot"),
                    Offering.item(Items.COMPASS, "compass"),
                    Offering.item(Items.IRON_INGOT, "iron_ingot")
            },
            {
                    Offering.item(Items.GHAST_TEAR, "ghast_tear"),
                    Offering.item(Items.GOLDEN_APPLE, "golden_apple"),
                    Offering.item(Items.ENDER_EYE, "ender_eye"),
                    Offering.item(Items.GOLD_INGOT, "gold_ingot")
            },
            {
                    Offering.item(Items.HEART_OF_THE_SEA, "heart_of_the_sea"),
                    Offering.potion(Potions.HEALING, "healing_potion"),
                    Offering.item(Items.NAUTILUS_SHELL, "nautilus_shell"),
                    Offering.item(Items.EMERALD_BLOCK, "emerald_block")
            },
            {
                    Offering.item(Items.TOTEM_OF_UNDYING, "totem_of_undying"),
                    Offering.item(Items.ENCHANTED_GOLDEN_APPLE, "enchanted_golden_apple"),
                    Offering.item(Items.ECHO_SHARD, "echo_shard"),
                    Offering.item(Items.DIAMOND_BLOCK, "diamond_block")
            },
            {
                    Offering.item(Items.NETHER_STAR, "nether_star"),
                    Offering.potion(Potions.STRONG_REGENERATION, "strong_regeneration_potion"),
                    Offering.item(Items.DRAGON_BREATH, "dragon_breath"),
                    Offering.item(Items.NETHERITE_INGOT, "netherite_ingot")
            }
    };

    private SoulRitual() {
    }

    public static int clampTier(int tier) {
        return Math.clamp(tier, MIN_TIER, MAX_TIER);
    }

    public static Offering offering(int tier, Role role) {
        return OFFERINGS[clampTier(tier) - 1][role.ordinal()];
    }

    public static int restDays(int tier) {
        return REST_DAYS[clampTier(tier) - 1];
    }

    // Mốc nghỉ xong: bình minh thứ "days" tính từ bây giờ, theo đồng hồ Thế giới chính (0 = xong ngay).
    public static long restUntilClock(Level level, int days) {
        long now = level.getOverworldClockTime();
        return days <= 0 ? now : (now / TICKS_PER_DAY + days) * TICKS_PER_DAY;
    }

    // ---------- Kiểm tra ----------

    // Bản ghi linh hồn của vòng trên Bàn tế; null nếu không phải vòng hoặc vòng không chứa linh hồn.
    public static CompanionRecord soulRecord(ServerLevel level, ItemStack bracelet) {
        if (!(bracelet.getItem() instanceof BondBraceletItem)) {
            return null;
        }
        UUID id = BondBraceletItem.getBoundCompanion(bracelet);
        if (id == null) {
            return null;
        }
        CompanionRecord record = CompanionRegistry.get(level.getServer()).getRecord(id);
        return record != null && record.state() == RecordState.SOUL ? record : null;
    }

    public static boolean pedestalReady(Level level, BlockPos altarPos, int tier, Role role) {
        return level.getBlockEntity(role.pedestalPos(altarPos)) instanceof SoulPedestalBlockEntity pedestal
                && !pedestal.isEmpty()
                && offering(tier, role).accepts().test(pedestal.getItem());
    }

    public static boolean allPedestalsReady(Level level, BlockPos altarPos, int tier) {
        for (Role role : Role.values()) {
            if (!pedestalReady(level, altarPos, tier, role)) {
                return false;
            }
        }
        return true;
    }

    // Điều kiện môi trường theo bậc. Đủ thì trả về null, thiếu thì trả về khóa ngôn ngữ của câu báo.
    public static String missingCondition(Level level, BlockPos altarPos, int tier) {
        if (tier >= 2 && tier <= 3 && !hasLitCampfireBeside(level, altarPos)) {
            return "soulfellow.ritual.need.campfire";
        }
        if (tier == 3 && !level.isDarkOutside()) {
            return "soulfellow.ritual.need.night";
        }
        if (tier == 5 && !hasChargedAnchorNearby(level, altarPos)) {
            return "soulfellow.ritual.need.respawn_anchor";
        }
        if (tier >= 6 && !(level.isDarkOutside() && isFullMoon(level))) {
            return "soulfellow.ritual.need.full_moon";
        }
        if (tier == 7 && !isInBeaconBeam(level, altarPos)) {
            return "soulfellow.ritual.need.beacon";
        }
        return null;
    }

    // Lửa trại đang cháy ở một trong 8 ô sát Bàn tế (cùng độ cao).
    private static boolean hasLitCampfireBeside(Level level, BlockPos altarPos) {
        for (int dx = -1; dx <= 1; dx++) {
            for (int dz = -1; dz <= 1; dz++) {
                if ((dx != 0 || dz != 0) && CampfireBlock.isLitCampfire(level.getBlockState(altarPos.offset(dx, 0, dz)))) {
                    return true;
                }
            }
        }
        return false;
    }

    // Neo hồi sinh có ít nhất 1 nạp, trong vòng 3 khối ngang, lệch cao tối đa 1.
    private static boolean hasChargedAnchorNearby(Level level, BlockPos altarPos) {
        for (BlockPos p : BlockPos.betweenClosed(altarPos.offset(-3, -1, -3), altarPos.offset(3, 1, 3))) {
            BlockState state = level.getBlockState(p);
            if (state.getBlock() instanceof RespawnAnchorBlock && state.getValue(RespawnAnchorBlock.CHARGE) > 0) {
                return true;
            }
        }
        return false;
    }

    // Trăng tròn: pha trăng 0 của chu kỳ 8 ngày, tính theo đồng hồ Overworld (như vanilla: ngày % 8 == 0).
    public static boolean isFullMoon(Level level) {
        return (level.getOverworldClockTime() / TICKS_PER_DAY) % 8L == 0L;
    }

    // Có Đèn hiệu ở cùng cột bên dưới, đang hoạt động, và tia sáng của nó cao tới Bàn tế.
    private static boolean isInBeaconBeam(Level level, BlockPos altarPos) {
        BlockPos.MutableBlockPos p = new BlockPos.MutableBlockPos();
        for (int y = altarPos.getY() - 1; y >= level.getMinY(); y--) {
            p.set(altarPos.getX(), y, altarPos.getZ());
            if (level.getBlockEntity(p) instanceof BeaconBlockEntity beacon) {
                int height = 0;
                for (BeaconBeamOwner.Section section : beacon.getBeamSections()) {
                    height += section.getHeight();
                }
                return height > altarPos.getY() - y;
            }
        }
        return false;
    }

    // ---------- Chạy nghi lễ (gọi mỗi tick phía server từ Bàn tế) ----------

    static void tick(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar) {
        if (++altar.checkCooldown >= CHECK_INTERVAL) {
            altar.checkCooldown = 0;
            refreshPedestals(level, pos, altar);
            if (altar.ritualTicks < 0) {
                tryStart(level, pos, altar);
            }
        }
        if (altar.ritualTicks < 0) {
            return;
        }

        CompanionRecord record = soulRecord(level, altar.getItem());
        if (record == null || !record.companionId().equals(altar.ritualCompanion)
                || !allPedestalsReady(level, pos, altar.ritualTier)) {
            abort(level, pos, altar);
            return;
        }

        playPhase(level, pos, altar.ritualTier, altar.ritualTicks);
        altar.ritualTicks++;
        if (altar.ritualTicks >= RITUAL_TICKS) {
            finish(level, pos, altar, record);
        }
    }

    // Bước 2: báo bậc linh hồn và điều kiện còn thiếu xuống client (để hiện gợi ý) và cho bệ đặt đúng đồ "thức tỉnh".
    private static void refreshPedestals(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar) {
        CompanionRecord record = soulRecord(level, altar.getItem());
        int tier = record == null ? 0 : clampTier(BondBraceletItem.getTier(altar.getItem()));
        altar.setSoulTier(tier);
        notifyMissingCondition(level, pos, altar, tier > 0 && !altar.isRitualRunning() ? missingCondition(level, pos, tier) : null);
        for (Role role : Role.values()) {
            setAwake(level, role.pedestalPos(pos), tier > 0 && pedestalReady(level, pos, tier, role));
        }
    }

    // Gửi câu báo thiếu điều kiện (chữ đỏ, thanh công cụ) cho người chơi gần Bàn tế:
    // ngay khi câu báo đổi, sau đó nhắc lại mỗi HINT_REPEAT_TICKS tick cho tới khi đủ điều kiện.
    private static void notifyMissingCondition(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar, String hint) {
        if (hint == null) {
            altar.lastHint = "";
            altar.hintCooldown = 0;
            return;
        }
        boolean changed = !hint.equals(altar.lastHint);
        altar.hintCooldown -= CHECK_INTERVAL;
        if (!changed && altar.hintCooldown > 0) {
            return;
        }
        altar.lastHint = hint;
        altar.hintCooldown = HINT_REPEAT_TICKS;
        Component message = Component.translatable(hint).withStyle(ChatFormatting.RED);
        for (Player player : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(HINT_RANGE))) {
            player.sendOverlayMessage(message);
        }
    }

    // Đổi blockstate LIT của bệ. Vừa thức tỉnh: tiếng chuông thạch anh tím và lửa linh hồn bùng lên.
    static void setAwake(Level level, BlockPos pedestalPos, boolean awake) {
        BlockState state = level.getBlockState(pedestalPos);
        if (!(state.getBlock() instanceof SoulPedestalBlock) || state.getValue(SoulPedestalBlock.LIT) == awake) {
            return;
        }
        level.setBlock(pedestalPos, state.setValue(SoulPedestalBlock.LIT, awake), 3);
        if (awake && level instanceof ServerLevel serverLevel) {
            Vec3 c = Vec3.atCenterOf(pedestalPos);
            serverLevel.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x, pedestalPos.getY() + 0.85, c.z, 10, 0.2, 0.15, 0.2, 0.02);
            level.playSound(null, pedestalPos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 1.2F);
        }
    }

    private static void tryStart(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar) {
        CompanionRecord record = soulRecord(level, altar.getItem());
        if (record == null) {
            return;
        }
        int tier = clampTier(BondBraceletItem.getTier(altar.getItem()));
        if (!allPedestalsReady(level, pos, tier) || missingCondition(level, pos, tier) != null) {
            return;
        }
        altar.ritualTicks = 0;
        altar.ritualTier = tier;
        altar.ritualCompanion = record.companionId();
        level.playSound(null, pos, SoundEvents.RESPAWN_ANCHOR_CHARGE, SoundSource.BLOCKS, 1.0F, 0.6F);
    }

    private static void abort(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar) {
        altar.resetRitual();
        Vec3 c = Vec3.atCenterOf(pos);
        level.sendParticles(ParticleTypes.SMOKE, c.x, pos.getY() + POOL_HEIGHT, c.z, 12, 0.3, 0.2, 0.3, 0.01);
        level.playSound(null, pos, SoundEvents.FIRE_EXTINGUISH, SoundSource.BLOCKS, 0.8F, 0.8F);
    }

    // Tick cuối: kiểm tra lại điều kiện rồi mới tiêu đồ và chuyển linh hồn sang nghỉ, cùng một tick.
    private static void finish(ServerLevel level, BlockPos pos, SoulAltarBlockEntity altar, CompanionRecord record) {
        int tier = altar.ritualTier;
        if (missingCondition(level, pos, tier) != null) {
            abort(level, pos, altar);
            return;
        }
        long now = level.getOverworldClockTime();
        long restUntil = restUntilClock(level, restDays(tier));
        if (!CompanionRegistry.get(level.getServer()).beginRest(record.companionId(), restUntil)) {
            abort(level, pos, altar);
            return;
        }
        for (Role role : Role.values()) {
            if (level.getBlockEntity(role.pedestalPos(pos)) instanceof SoulPedestalBlockEntity pedestal) {
                pedestal.takeItem();
            }
        }
        altar.resetRitual();

        // A4c3: vòng trên Bàn tế chuyển sang "đang nghỉ" (có thanh nghỉ), hoặc "đã sẵn sàng" nếu bậc không phải nghỉ.
        ItemStack bracelet = altar.getItem();
        if (restUntil > now) {
            bracelet.set(ModComponents.REST_TOTAL, (int) Math.ceil((restUntil - now) / 20.0));
        } else {
            bracelet.remove(ModComponents.REST_TOTAL);
        }
        BondBraceletItem.refreshRestAppearance(bracelet, record, now);
        altar.markUpdated();

        level.playSound(null, pos, SoundEvents.BEACON_ACTIVATE, SoundSource.BLOCKS, 1.0F, 1.2F);
        int days = restDays(tier);
        Component message = days == 0
                ? Component.translatable("soulfellow.ritual.complete.ready")
                : days == 1
                ? Component.translatable("soulfellow.ritual.complete.dawn")
                : Component.translatable("soulfellow.ritual.complete.days", days);
        for (Player player : level.getEntitiesOfClass(Player.class, new AABB(pos).inflate(16.0))) {
            player.sendOverlayMessage(message);
        }
        Soulfellow.LOGGER.debug("[Ritual] Companion {} revived at tier {}, resting {} dawn(s)", record.companionId(), tier, days);
        ModAdvancements.award(level.getServer(), record.owner(), ModAdvancements.RITUAL);
        if (tier >= MAX_TIER) {
            ModAdvancements.award(level.getServer(), record.owner(), ModAdvancements.RITUAL_MAX);
        }
    }

    // ---------- Hiệu ứng 3 màn ----------

    private static void playPhase(ServerLevel level, BlockPos pos, int tier, int t) {
        Vec3 c = Vec3.atCenterOf(pos);
        double top = pos.getY() + POOL_HEIGHT;

        if (t < PHASE_TICKS) {
            // Màn 1: hồn từ 4 bệ trôi về Bàn tế.
            if (t % 4 == 0) {
                double k = t / (double) PHASE_TICKS;
                for (Role role : Role.values()) {
                    Vec3 from = Vec3.atCenterOf(role.pedestalPos(pos));
                    level.sendParticles(ParticleTypes.SOUL, Mth.lerp(k, from.x, c.x), top, Mth.lerp(k, from.z, c.z),
                            1, 0.05, 0.05, 0.05, 0.0);
                }
            }
        } else if (t < PHASE_TICKS * 2) {
            // Màn 2: lửa linh hồn xoáy lên, bậc càng cao càng dày.
            int k = t - PHASE_TICKS;
            if (k == 0) {
                level.playSound(null, pos, SoundEvents.AMETHYST_BLOCK_CHIME, SoundSource.BLOCKS, 1.0F, 0.6F);
            }
            double angle = k * 0.4;
            double y = top + k * 0.04;
            int count = 1 + tier / 3;
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x + Math.cos(angle) * 0.8, y, c.z + Math.sin(angle) * 0.8,
                    count, 0.02, 0.02, 0.02, 0.0);
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, c.x - Math.cos(angle) * 0.8, y, c.z - Math.sin(angle) * 0.8,
                    count, 0.02, 0.02, 0.02, 0.0);
        } else {
            // Màn 3: bùng sáng. Bậc 4+ thêm tia sáng, bậc 6+ thêm bùng hạt Vật tổ ở tick cuối.
            int k = t - PHASE_TICKS * 2;
            if (k % 10 == 0) {
                level.sendParticles(ParticleTypes.SOUL, c.x, top + 0.5, c.z, 4 + tier * 2, 0.3, 0.6, 0.3, 0.02);
            }
            if (tier >= 4 && k % 5 == 0) {
                level.sendParticles(ParticleTypes.END_ROD, c.x, top + 0.8, c.z, tier, 0.2, 0.8, 0.2, 0.03);
            }
            if (tier >= 6 && k == PHASE_TICKS - 1) {
                level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, c.x, top + 0.8, c.z, 30 + tier * 10, 0.4, 0.8, 0.4, 0.4);
            }
        }
    }
}
