package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionBond;
import com.tranquoc.soulfellow.entity.CompanionMemories;
import com.tranquoc.soulfellow.entity.DefaultSkin;
import com.tranquoc.soulfellow.entity.Gender;
import com.tranquoc.soulfellow.entity.PronounPair;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.network.OpenSummonScreenPayload;
import com.tranquoc.soulfellow.network.SummonRequestPayload;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.registry.ModEntities;
import com.tranquoc.soulfellow.registry.RecordState;
import java.util.Objects;
import java.util.UUID;
import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;
import net.minecraft.world.level.storage.TagValueInput;
import net.fabricmc.fabric.api.networking.v1.ServerPlayNetworking;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.util.StringUtil;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.entity.EntitySpawnReason;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Inventory;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.Level;
import net.minecraft.world.phys.Vec3;

public class BondBraceletItem extends Item {

    // Mỗi người chơi 1 Companion; mỗi Companion đạt bậc Kim cương mở thêm 1 chỗ (CompanionRegistry.companionSlots).
    public static final int MAX_NAME_LENGTH = 32;
    private static final Component LIMIT_MESSAGE = Component.translatable("soulfellow.bracelet.one_companion");
    private static final String NAME_HOLDING = "soulfellow.bracelet.name.holding";
    private static final String NAME_RESTING = "soulfellow.bracelet.name.resting";
    private static final String NAME_READY = "soulfellow.bracelet.name.ready";

    public BondBraceletItem(final Item.Properties properties) {
        super(properties);
    }

    public static int getTier(final ItemStack stack) {
        return stack.getOrDefault(ModComponents.BOND_TIER, ModComponents.MIN_TIER);
    }

    public static UUID getBoundCompanion(final ItemStack stack) {
        return stack.get(ModComponents.BOND_COMPANION);
    }

    // Màu chữ theo bậc: Gỗ, Đồng, Sắt, Vàng, Lục bảo, Kim cương, Netherite.
    private static final ChatFormatting[] TIER_COLORS = {
            ChatFormatting.GOLD, ChatFormatting.RED, ChatFormatting.WHITE, ChatFormatting.YELLOW,
            ChatFormatting.GREEN, ChatFormatting.AQUA, ChatFormatting.DARK_PURPLE
    };

    public static Component tierName(int tier) {
        return Component.translatable("soulfellow.tier." + Math.max(ModComponents.MIN_TIER, Math.min(ModComponents.MAX_TIER, tier)));
    }

    // Kim loại để nâng lên từng bậc ở Bàn rèn (cùng với Khuôn gắn kết). Chỉ số = bậc đích.
    private static final net.minecraft.world.item.Item[] UPGRADE_MATERIALS = {
            null, null, Items.COPPER_INGOT, Items.IRON_INGOT, Items.GOLD_INGOT,
            Items.EMERALD, Items.DIAMOND, Items.NETHERITE_INGOT
    };

    public static Component upgradeMaterial(int tier) {
        if (tier < 2 || tier >= UPGRADE_MATERIALS.length) {
            return Component.empty();
        }
        return UPGRADE_MATERIALS[tier].getName(new ItemStack(UPGRADE_MATERIALS[tier]));
    }

    public static int getUnlocked(ItemStack stack) {
        return stack.getOrDefault(ModComponents.BOND_UNLOCKED, ModComponents.MIN_TIER);
    }

    // Hảo cảm mở bậc mới: ghi lên mọi vòng gắn với Companion đó trong túi chủ (Bàn rèn đọc giá trị này).
    public static void updateUnlocked(Player player, UUID companionId, int unlocked) {
        Inventory inventory = player.getInventory();
        int value = Math.max(ModComponents.MIN_TIER, Math.min(ModComponents.MAX_TIER, unlocked));
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof BondBraceletItem && companionId.equals(getBoundCompanion(stack))
                    && getUnlocked(stack) != value) {
                stack.set(ModComponents.BOND_UNLOCKED, value);
            }
        }
    }

    // Companion lên bậc: đổi mọi vòng gắn với Companion đó trong túi chủ.
    public static void updateTier(Player player, UUID companionId, int tier) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (stack.getItem() instanceof BondBraceletItem && companionId.equals(getBoundCompanion(stack))
                    && getTier(stack) < tier) {
                stack.set(ModComponents.BOND_TIER, Math.min(ModComponents.MAX_TIER, tier));
            }
        }
    }

    // ---------- Right-click lên không trung ----------

    @Override
    public InteractionResult use(final Level level, final Player player, final InteractionHand hand) {
        if (!(level instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        CompanionRegistry registry = CompanionRegistry.get(serverLevel.getServer());
        UUID bound = getBoundCompanion(stack);

        if (bound == null) {
            // Kiểm tra giới hạn trước khi mở màn hình, để không bắt người chơi chọn xong mới báo không được.
            if (!registry.hasFreeSlot(player.getUUID())) {
                player.sendOverlayMessage(LIMIT_MESSAGE);
            } else if (player instanceof ServerPlayer serverPlayer) {
                ServerPlayNetworking.send(serverPlayer, new OpenSummonScreenPayload(hand == InteractionHand.MAIN_HAND));
            }
            return InteractionResult.SUCCESS;
        }

        CompanionRecord record = registry.getRecord(bound);
        // A4c3: nghi lễ xong, linh hồn đang nghỉ. Nghỉ xong thì dùng vòng ở đâu cũng gọi về được.
        if (record != null && record.state() == RecordState.RESTING && player.getUUID().equals(record.owner())) {
            long now = serverLevel.getOverworldClockTime();
            refreshRestAppearance(stack, record, now);
            if (now < record.restUntil()) {
                player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.resting", soulName(record),
                        describeRest(stack.getOrDefault(ModComponents.REST_LEFT, 0))));
            } else {
                reviveFromSoul(serverLevel, player, stack, registry, record);
            }
            return InteractionResult.SUCCESS;
        }
        // A4b: linh hồn đang ở trong vòng — nhắc mang tới Bàn tế linh hồn để hồi sinh.
        if (record != null && record.state() == RecordState.SOUL && player.getUUID().equals(record.owner())) {
            String soulName = soulName(record);
            updateSoulAppearance(player, bound, soulName, true);
            BlockPos at = record.lastPos();
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.holds_soul", soulName, at.getX(), at.getY(), at.getZ()));
            return InteractionResult.SUCCESS;
        }
        if (record == null || record.state() == RecordState.DEAD) {
            stack.remove(ModComponents.BOND_COMPANION);
            stack.remove(ModComponents.BOND_TIER); // vòng nhạt về bậc Gỗ
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.faded"));
            return InteractionResult.SUCCESS;
        }

        if (!player.getUUID().equals(record.owner())) {
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.other_owner"));
            return InteractionResult.SUCCESS;
        }

        String where = switch (record.state()) {
            case LOADED -> "nearby";
            case QUARANTINED -> "frozen";
            default -> "far";
        };
        BlockPos pos = record.lastPos();
        // Gọn cho vừa thanh action bar: "Netherite · ở gần · -4 -61 -11"; chỉ ghi chiều không gian khi khác chỗ chủ.
        Component dimension = record.dimension().equals(player.level().dimension())
                ? Component.empty()
                : Component.literal(" · ").append(Component.translatableWithFallback("soulfellow.dimension."
                        + record.dimension().identifier().getPath(), record.dimension().identifier().getPath()));
        player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.status",
                tierName(getTier(stack)), Component.translatable("soulfellow.bracelet.where." + where),
                pos.getX(), pos.getY(), pos.getZ(), dimension));
        return InteractionResult.SUCCESS;
    }

    // ---------- A4b: vòng chứa linh hồn ----------

    // Tên Companion lưu trong linh hồn (tên đặt riêng); không có thì gọi chung.
    private static String soulName(CompanionRecord record) {
        CompoundTag soul = record.soul();
        if (soul != null) {
            String raw = soul.getStringOr("CustomName", "");
            if (!raw.isEmpty()) {
                return raw.replaceAll("^\"|\"$", "");
            }
        }
        return "Soulfellow";
    }

    // Đổi vẻ ngoài mọi vòng tay gắn với Companion này trong túi người chơi:
    // chứa linh hồn thì phát sáng (ánh phù phép) và đổi tên; hồi sinh xong thì trả lại như cũ.
    public static void updateSoulAppearance(Player player, UUID companionId, String name, boolean holdingSoul) {
        Inventory inventory = player.getInventory();
        for (int i = 0; i < inventory.getContainerSize(); i++) {
            ItemStack stack = inventory.getItem(i);
            if (!(stack.getItem() instanceof BondBraceletItem) || !companionId.equals(getBoundCompanion(stack))) {
                continue;
            }
            if (holdingSoul) {
                stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
                stack.set(DataComponents.ITEM_NAME, Component.translatable(NAME_HOLDING, name));
            } else {
                stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
                stack.remove(DataComponents.ITEM_NAME);
                stack.remove(ModComponents.REST_LEFT);
                stack.remove(ModComponents.REST_TOTAL);
            }
        }
    }

    // ---------- A4c3: linh hồn nghỉ sau nghi lễ ----------

    // Đổi vẻ ngoài vòng theo thời gian nghỉ: đang nghỉ thì có thanh nghỉ, nghỉ xong thì phát sáng.
    // clockTime: đồng hồ Thế giới chính (getOverworldClockTime) — ngủ qua đêm thì nhảy tới luôn.
    public static void refreshRestAppearance(ItemStack stack, CompanionRecord record, long clockTime) {
        long left = record.restUntil() - clockTime;
        String name = soulName(record);
        if (left > 0) {
            int seconds = (int) Math.ceil(left / 20.0);
            if (stack.getOrDefault(ModComponents.REST_TOTAL, 0) < seconds) {
                stack.set(ModComponents.REST_TOTAL, seconds);
            }
            stack.set(ModComponents.REST_LEFT, seconds);
            stack.remove(DataComponents.ENCHANTMENT_GLINT_OVERRIDE);
            stack.set(DataComponents.ITEM_NAME, Component.translatable(NAME_RESTING, name));
        } else {
            stack.remove(ModComponents.REST_LEFT);
            stack.remove(ModComponents.REST_TOTAL);
            stack.set(DataComponents.ENCHANTMENT_GLINT_OVERRIDE, true);
            stack.set(DataComponents.ITEM_NAME, Component.translatable(NAME_READY, name));
        }
    }

    // Vòng nằm trong túi: mỗi giây đọc sổ đăng ký để cập nhật thanh nghỉ.
    @Override
    public void inventoryTick(final ItemStack itemStack, final ServerLevel level, final Entity owner, final EquipmentSlot slot) {
        if (level.getGameTime() % 20L != 0L) {
            return;
        }
        UUID bound = getBoundCompanion(itemStack);
        if (bound == null) {
            return;
        }
        CompanionRecord record = CompanionRegistry.get(level.getServer()).getRecord(bound);
        // Đồng bộ bậc giữa vòng của chủ và Companion (mỗi giây):
        // vòng vừa nâng ở Bàn rèn thì Companion lên bậc theo; Companion bậc cao hơn (vòng cũ) thì vòng theo Companion.
        if (record != null && owner instanceof Player player && player.getUUID().equals(record.owner())
                && level.getGameTime() % 20L == 0L) {
            SoulfellowEntity loaded = CompanionRegistry.get(level.getServer()).findLoaded(level.getServer(), bound);
            if (loaded != null) {
                if (getTier(itemStack) > loaded.getBondTier()) {
                    loaded.applyBondTier(getTier(itemStack));
                } else if (loaded.getBondTier() > getTier(itemStack)) {
                    itemStack.set(ModComponents.BOND_TIER, Math.min(ModComponents.MAX_TIER, loaded.getBondTier()));
                }
                int unlocked = Math.max(ModComponents.MIN_TIER, loaded.getUnlockedTier());
                if (getUnlocked(itemStack) != unlocked) {
                    itemStack.set(ModComponents.BOND_UNLOCKED, unlocked);
                }
                updateAffinity(itemStack, loaded.getAffinity());
                String style = BraceletStyle.of(itemStack);
                if (!style.equals(loaded.getBraceletStyle())) {
                    loaded.setBraceletStyle(style);
                }
            } else if (record.bondTier() > getTier(itemStack)) {
                itemStack.set(ModComponents.BOND_TIER, Math.min(ModComponents.MAX_TIER, record.bondTier()));
            }
        }
        if (record != null && record.state() == RecordState.RESTING) {
            refreshRestAppearance(itemStack, record, level.getOverworldClockTime());
        } else if (itemStack.has(ModComponents.REST_LEFT) || itemStack.has(ModComponents.REST_TOTAL)) {
            itemStack.remove(ModComponents.REST_LEFT);
            itemStack.remove(ModComponents.REST_TOTAL);
        }
    }

    // Thanh nghỉ cập nhật mỗi giây: không chạy hoạt ảnh "rút ra cầm lại" khi chỉ số đếm thay đổi.
    // Chỉ chạy khi đổi sang vòng của Companion khác (như đổi món đồ thật).
    @Override
    public boolean allowComponentsUpdateAnimation(final Player player, final InteractionHand hand,
                                                  final ItemStack oldStack, final ItemStack newStack) {
        return !Objects.equals(oldStack.get(ModComponents.BOND_COMPANION), newStack.get(ModComponents.BOND_COMPANION));
    }

    // Ghi hảo cảm và mốc bậc đang đi lên vòng (chỉ ghi khi đổi, để không gửi gói thừa).
    public static void updateAffinity(ItemStack stack, int affinity) {
        int[] thresholds = SoulfellowConfig.get().bond.tierThresholds;
        int tier = CompanionBond.tierFor(affinity);
        int from = thresholds[Math.max(0, tier - 1)];
        int next = tier < thresholds.length ? thresholds[tier] : from;
        if (stack.getOrDefault(ModComponents.BOND_AFFINITY, -1) != affinity) {
            stack.set(ModComponents.BOND_AFFINITY, affinity);
        }
        if (stack.getOrDefault(ModComponents.BOND_FROM, -1) != from) {
            stack.set(ModComponents.BOND_FROM, from);
        }
        if (stack.getOrDefault(ModComponents.BOND_NEXT, -1) != next) {
            stack.set(ModComponents.BOND_NEXT, next);
        }
    }

    private static boolean resting(ItemStack stack) {
        return stack.getOrDefault(ModComponents.REST_LEFT, 0) > 0 && stack.getOrDefault(ModComponents.REST_TOTAL, 0) > 0;
    }

    // Thanh trên vòng: đang nghỉ thì thanh nghỉ (đầy dần theo thời gian nghỉ, màu xanh linh hồn);
    // còn lại là thanh hảo cảm (đầy dần tới mốc bậc kế tiếp, màu hồng; đã tối đa thì đầy).
    @Override
    public boolean isBarVisible(final ItemStack stack) {
        return resting(stack) || (getBoundCompanion(stack) != null && stack.has(ModComponents.BOND_AFFINITY));
    }

    @Override
    public int getBarWidth(final ItemStack stack) {
        if (resting(stack)) {
            int total = stack.getOrDefault(ModComponents.REST_TOTAL, 1);
            int left = stack.getOrDefault(ModComponents.REST_LEFT, 0);
            return Math.clamp(Math.round(13.0F * (total - left) / Math.max(1, total)), 0, 13);
        }
        int affinity = stack.getOrDefault(ModComponents.BOND_AFFINITY, 0);
        int from = stack.getOrDefault(ModComponents.BOND_FROM, 0);
        int next = stack.getOrDefault(ModComponents.BOND_NEXT, 0);
        if (next <= from) {
            return 13;
        }
        return Math.clamp(Math.round(13.0F * (affinity - from) / (next - from)), 0, 13);
    }

    @Override
    public int getBarColor(final ItemStack stack) {
        return resting(stack) ? 0x5FD8E6 : 0xF27BB0;
    }

    @Override
    public void appendHoverText(final ItemStack itemStack, final Item.TooltipContext context, final TooltipDisplay display,
                                final Consumer<Component> builder, final TooltipFlag tooltipFlag) {
        // Chỉ vòng đã chế mới có kiểu; vòng mẫu trong sách công thức (chưa có kiểu) không hiện dòng này.
        if (itemStack.has(ModComponents.BRACELET_STYLE)) {
            builder.accept(BraceletStyle.describe(BraceletStyle.of(itemStack)).withStyle(ChatFormatting.GRAY));
        }
        if (getBoundCompanion(itemStack) != null) {
            int tier = getTier(itemStack);
            builder.accept(Component.translatable("soulfellow.bracelet.tooltip.tier", tierName(tier))
                    .withStyle(TIER_COLORS[Math.max(0, Math.min(TIER_COLORS.length, tier) - 1)]));
            if (itemStack.has(ModComponents.BOND_AFFINITY)) {
                int affinity = itemStack.getOrDefault(ModComponents.BOND_AFFINITY, 0);
                int from = itemStack.getOrDefault(ModComponents.BOND_FROM, 0);
                int next = itemStack.getOrDefault(ModComponents.BOND_NEXT, 0);
                builder.accept((next <= from
                        ? Component.translatable("soulfellow.bracelet.tooltip.affinity_max", affinity)
                        : Component.translatable("soulfellow.bracelet.tooltip.affinity", affinity, next,
                                tierName(Math.min(ModComponents.MAX_TIER, getUnlocked(itemStack) + 1))))
                        .withStyle(ChatFormatting.LIGHT_PURPLE));
            }
            if (tier < ModComponents.MAX_TIER && getUnlocked(itemStack) > tier) {
                builder.accept(Component.translatable("soulfellow.bracelet.tooltip.upgrade",
                        tierName(tier + 1), upgradeMaterial(tier + 1)).withStyle(ChatFormatting.LIGHT_PURPLE));
            }
        }
        int left = itemStack.getOrDefault(ModComponents.REST_LEFT, 0);
        if (left > 0) {
            builder.accept(Component.translatable("soulfellow.bracelet.tooltip.resting", describeRest(left)).withStyle(ChatFormatting.AQUA));
            builder.accept(Component.translatable("soulfellow.bracelet.tooltip.sleep").withStyle(ChatFormatting.GRAY));
        } else if (Boolean.TRUE.equals(itemStack.get(DataComponents.ENCHANTMENT_GLINT_OVERRIDE)) && hasNameKey(itemStack, NAME_READY)) {
            builder.accept(Component.translatable("soulfellow.bracelet.tooltip.ready").withStyle(ChatFormatting.AQUA));
        }
    }

    // Nhận trạng thái vòng theo khóa ngôn ngữ của tên (không so chữ hiển thị, vì chữ đổi theo ngôn ngữ).
    private static boolean hasNameKey(ItemStack stack, String key) {
        Component name = stack.get(DataComponents.ITEM_NAME);
        return name != null && name.getContents() instanceof TranslatableContents contents && key.equals(contents.getKey());
    }

    // "còn 2 bình minh (khoảng 23 phút 10 giây)". Mốc nghỉ luôn rơi đúng bình minh, mỗi ngày 1200 giây.
    public static Component describeRest(int seconds) {
        int dawns = Math.max(1, (int) Math.ceil(seconds / 1200.0));
        Component when = dawns == 1
                ? Component.translatable("soulfellow.bracelet.rest.until_dawn")
                : Component.translatable("soulfellow.bracelet.rest.dawns", dawns);
        return Component.translatable("soulfellow.bracelet.rest.with_time", when, formatSeconds(seconds));
    }

    public static Component formatSeconds(int seconds) {
        int h = seconds / 3600;
        int m = (seconds % 3600) / 60;
        int s = seconds % 60;
        if (h > 0) {
            return Component.translatable("soulfellow.time.hours_minutes", h, m);
        }
        if (m > 0) {
            return Component.translatable("soulfellow.time.minutes_seconds", m, s);
        }
        return Component.translatable("soulfellow.time.seconds", s);
    }

    // Nghỉ xong: tạo lại Companion từ dữ liệu linh hồn, hiện ra cạnh chủ.
    private static void reviveFromSoul(ServerLevel level, Player player, ItemStack stack, CompanionRegistry registry, CompanionRecord record) {
        CompoundTag soul = record.soul();
        if (soul == null) {
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.no_soul_data"));
            return;
        }
        SoulfellowEntity companion = ModEntities.SOULFELLOW.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (companion == null) {
            return;
        }
        companion.load(TagValueInput.create(ProblemReporter.DISCARDING, level.registryAccess(), soul));
        companion.setUUID(UUID.randomUUID());
        placeNear(level, player, companion);
        companion.reviveFromSoul();
        companion.setBondTier(Math.max(companion.getBondTier(), getTier(stack)));
        companion.setBraceletStyle(BraceletStyle.of(stack));
        record.setSoul(null);
        record.setRestUntil(0L);
        level.addFreshEntity(companion);
        registry.onEntityLoaded(companion);
        updateSoulAppearance(player, companion.getCompanionId(), soulName(record), false);
        companion.gainAffinity(CompanionBond.Source.RESCUE, SoulfellowConfig.get().bond.ritualRevive); // hảo cảm: được hồi sinh
        companion.remember(CompanionMemories.Kind.REVIVED, "");
        player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.returned", companion.getDisplayName()));
    }

    // Xuất hiện cách người chơi 1,5 block theo hướng nhìn; vướng khối thì xuất hiện ngay chỗ người chơi.
    private static void placeNear(ServerLevel level, Player player, SoulfellowEntity companion) {
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        Vec3 spot = flat.lengthSqr() > 1.0E-4 ? player.position().add(flat.normalize().scale(1.5)) : player.position();
        companion.setPos(spot.x, spot.y, spot.z);
        if (!level.noCollision(companion)) {
            companion.setPos(player.getX(), player.getY(), player.getZ());
        }
        float yaw = player.getYRot() + 180.0F;
        companion.setYRot(yaw);
        companion.setYHeadRot(yaw);
        companion.setYBodyRot(yaw);
    }

    // ---------- Nhận lựa chọn từ màn hình Gọi Companion ----------

    // Chạy trên luồng server. Không tin dữ liệu client gửi: kiểm tra lại mọi thứ.
    public static void handleSummonRequest(final ServerPlayer player, final SummonRequestPayload payload) {
        if (!(player.level() instanceof ServerLevel level)) {
            return;
        }
        InteractionHand hand = payload.mainHand() ? InteractionHand.MAIN_HAND : InteractionHand.OFF_HAND;
        ItemStack stack = player.getItemInHand(hand);
        if (!(stack.getItem() instanceof BondBraceletItem) || getBoundCompanion(stack) != null) {
            return; // vòng tay đã bị cất đi hoặc đã gắn trong lúc mở màn hình
        }

        Gender gender;
        if ("MALE".equals(payload.gender())) {
            gender = Gender.MALE;
        } else if ("FEMALE".equals(payload.gender())) {
            gender = Gender.FEMALE;
        } else {
            return; // giới tính là bắt buộc
        }

        String name = StringUtil.filterText(payload.name()).strip();
        if (name.length() > MAX_NAME_LENGTH) {
            name = name.substring(0, MAX_NAME_LENGTH);
        }

        CompanionRegistry registry = CompanionRegistry.get(level.getServer());
        summon(level, player, stack, registry, gender,
                PronounPair.fromName(payload.pronouns()), name, DefaultSkin.fromName(payload.skin()));
    }

    private static void summon(final ServerLevel level, final Player player, final ItemStack stack,
                               final CompanionRegistry registry, final Gender gender,
                               final PronounPair pronouns, final String name, final DefaultSkin skin) {
        if (!registry.hasFreeSlot(player.getUUID())) {
            player.sendOverlayMessage(LIMIT_MESSAGE);
            return;
        }

        SoulfellowEntity companion = ModEntities.SOULFELLOW.create(level, EntitySpawnReason.MOB_SUMMONED);
        if (companion == null) {
            return;
        }

        // Xuất hiện cách người chơi 1,5 block theo hướng nhìn; vướng khối thì xuất hiện ngay chỗ người chơi.
        Vec3 look = player.getLookAngle();
        Vec3 flat = new Vec3(look.x, 0.0, look.z);
        Vec3 spot = flat.lengthSqr() > 1.0E-4 ? player.position().add(flat.normalize().scale(1.5)) : player.position();
        companion.setPos(spot.x, spot.y, spot.z);
        if (!level.noCollision(companion)) {
            companion.setPos(player.getX(), player.getY(), player.getZ());
        }
        float yaw = player.getYRot() + 180.0F;
        companion.setYRot(yaw);
        companion.setYHeadRot(yaw);
        companion.setYBodyRot(yaw);

        companion.setupIdentity(gender, pronouns, name, skin);
        companion.bindTo(player);
        companion.setBondTier(ModComponents.MIN_TIER); // Companion mới luôn bắt đầu ở bậc Gỗ
        companion.setBraceletStyle(BraceletStyle.of(stack));
        stack.set(ModComponents.BOND_TIER, ModComponents.MIN_TIER);
        level.addFreshEntity(companion);
        registry.onEntityLoaded(companion); // ghi sổ ngay để luật giới hạn tính đúng
        stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
        player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.arrived", companion.getDisplayName()));
    }

    // ---------- Right-click lên Companion ----------

    @Override
    public InteractionResult interactLivingEntity(final ItemStack itemStack, final Player player,
                                                  final LivingEntity target, final InteractionHand hand) {
        if (!(target instanceof SoulfellowEntity companion)) {
            return InteractionResult.PASS;
        }
        if (!(player.level() instanceof ServerLevel serverLevel)) {
            return InteractionResult.SUCCESS;
        }
        ItemStack stack = player.getItemInHand(hand);
        UUID bound = getBoundCompanion(stack);

        if (companion.isQuarantined()) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.frozen"));
            return InteractionResult.SUCCESS;
        }

        if (companion.getOwnerUuid() == null) {
            if (bound != null) {
                player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.bound_other"));
                return InteractionResult.SUCCESS;
            }
            CompanionRegistry registry = CompanionRegistry.get(serverLevel.getServer());
            if (!registry.hasFreeSlot(player.getUUID())) {
                player.sendOverlayMessage(LIMIT_MESSAGE);
                return InteractionResult.SUCCESS;
            }
            companion.bindTo(player);
            registry.touch(companion);
            stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
            stack.set(ModComponents.BOND_TIER, Math.max(ModComponents.MIN_TIER, companion.getBondTier()));
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.befriended"));
            return InteractionResult.SUCCESS;
        }

        if (!companion.isOwnedBy(player)) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.has_owner"));
        } else if (companion.getCompanionId().equals(bound)) {
            if (player.isShiftKeyDown()) {
                // Tạm thời: tab Ngoại hình sẽ thay cho thao tác này.
                companion.setShowBracelet(!companion.isShowBracelet());
                player.sendOverlayMessage(Component.translatable(companion.isShowBracelet() ? "soulfellow.bracelet.shown" : "soulfellow.bracelet.hidden"));
            } else {
                player.sendSystemMessage(Component.translatable("soulfellow.bracelet.bond_tier", tierName(companion.getBondTier()), companion.describeIdentity()));
            }
        } else if (bound == null) {
            // Vòng tay chưa gắn (mất vòng cũ hoặc vừa được chuyển chủ): gắn với Companion của mình.
            stack.set(ModComponents.BOND_COMPANION, companion.getCompanionId());
            stack.set(ModComponents.BOND_TIER, Math.max(1, companion.getBondTier()));
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.linked", companion.getDisplayName()));
        } else {
            player.sendOverlayMessage(Component.translatable("soulfellow.bracelet.not_this"));
        }
        return InteractionResult.SUCCESS;
    }
}