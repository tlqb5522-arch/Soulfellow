package com.tranquoc.soulfellow.talk;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.entity.CompanionMemories;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.season.Season;
import com.tranquoc.soulfellow.season.SeasonAnnouncer;
import com.tranquoc.soulfellow.season.SeasonManager;
import java.util.EnumMap;
import java.util.HashMap;
import java.util.LinkedHashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import net.fabricmc.fabric.api.event.player.PlayerBlockBreakEvents;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.BlockItemTags;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Trò chuyện tầng 1 (không cần AI): com tự lên tiếng khi có chuyện (chủ sắp chết, trời mưa, trời tối,
// tới quần xã mới, thấy kim cương, sang mùa), thỉnh thoảng nói vu vơ hoặc nhắc kỷ niệm.
// Giọng theo tính cách (Voice), độ hay nói cố định theo Nói nhiều / Ít nói, chỉnh nhịp trong config talk.
public final class CompanionTalk {
    private static final int CHECK_INTERVAL = 20;       // 1 giây
    private static final int BIOME_INTERVAL = 100;      // 5 giây
    private static final double NEAR_OWNER = 24.0;
    private static final double IDLE_NEAR_OWNER = 16.0;
    private static final float LOW_HEALTH = 6.0F;       // 3 tim
    private static final float BIG_HIT = 6.0F;
    private static final int MAX_BIOMES = 128;
    private static final int SHARED_WINDOW = 200;       // 10 giây: com khác cùng chủ vừa nói chuyện này thì thôi
    private static final int IDLE_RETRY = 600;          // chưa nói được thì 30 giây sau thử lại

    // Chuyện chung đã nói: chủ → chuyện → lúc nói (gameTime).
    private static final Map<UUID, Map<Topic, Long>> SHARED = new HashMap<>();

    private final Map<Topic, Long> lastSaid = new EnumMap<>(Topic.class);
    private final Set<String> seenBiomes = new LinkedHashSet<>();
    private long lastAnyLine = -100000L;
    private long nextIdle = -1L;
    private int lastVariant = -1;
    // Trạng thái lần kiểm tra trước (chưa có thì -1 / null: lần đầu chỉ ghi nhận, không nói).
    private float lastOwnerHealth = -1.0F;
    private float lastSelfHealth = -1.0F;
    private int rain = -1;
    private int thunder = -1;
    private int dark = -1;
    private Season season;
    private int frostCheck;
    private String frostWarned = ""; // "năm/mùa/loại" đã nhắc
    private int greetIn = -1; // số lần kiểm tra (giây) nữa thì chào lần đầu

    public static void register() {
        // Chủ tự đào được kim cương: com gần đó reo lên.
        PlayerBlockBreakEvents.AFTER.register((level, player, pos, state, blockEntity) -> {
            if (level instanceof ServerLevel serverLevel && isDiamond(state)) {
                for (SoulfellowEntity companion : serverLevel.getEntitiesOfClass(SoulfellowEntity.class,
                        player.getBoundingBox().inflate(NEAR_OWNER), c -> c.isOwnedBy(player))) {
                    companion.getTalk().event(companion, Topic.DIAMOND);
                    break;
                }
            }
        });
    }

    public static boolean isDiamond(BlockState state) {
        return state.is(BlockItemTags.DIAMOND_ORES.block());
    }

    private static SoulfellowConfig.Talk cfg() {
        return SoulfellowConfig.get().talk;
    }

    // ---------- Nói ----------

    // Chuyện xảy ra (com đào được kim cương, sang mùa...). Trả về true nếu đã nói.
    public boolean event(SoulfellowEntity companion, Topic topic, Object... args) {
        if (!cfg().enabled || !cfg().eventLines || !(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        long now = level.getGameTime();
        Long last = lastSaid.get(topic);
        if (last != null && now - last < topic.cooldownTicks()) {
            return false;
        }
        if (!topic.important() && now - lastAnyLine < cfg().minGapSeconds * 20L) {
            return false;
        }
        if (!topic.important() && Voice.skipsMinor(companion, companion.getRandom().nextFloat())) {
            lastSaid.put(topic, now); // Ít nói: lần này im, cũng tính là đã qua
            return false;
        }
        if (topic.shared() && companion.getOwnerUuid() != null) {
            Map<Topic, Long> shared = SHARED.computeIfAbsent(companion.getOwnerUuid(), k -> new EnumMap<>(Topic.class));
            Long other = shared.get(topic);
            if (other != null && now - other >= 0 && now - other < SHARED_WINDOW) {
                lastSaid.put(topic, now);
                return false;
            }
            shared.put(topic, now);
        }
        say(companion, topic, args);
        return true;
    }

    // Câu trả lời chủ (lệnh chat xã giao): luôn nói.
    public void reply(SoulfellowEntity companion, Topic topic, Object... args) {
        say(companion, topic, args);
    }

    private void say(SoulfellowEntity companion, Topic topic, Object... args) {
        Voice voice = Voice.of(companion);
        int variant = pickVariant(companion, topic);
        companion.tellOwner(Component.translatable(topic.langKey(voice, variant), args));
        long now = companion.level().getGameTime();
        lastSaid.put(topic, now);
        lastAnyLine = now;
        Soulfellow.LOGGER.debug("[Talk] {} said {}.{}.{}", companion.getDisplayName().getString(), topic.key(), voice.key(), variant);
    }

    private int pickVariant(SoulfellowEntity companion, Topic topic) {
        int n = topic.variants();
        if (n <= 1) {
            return 1;
        }
        int v = companion.getRandom().nextInt(n) + 1;
        if (v == lastVariant) {
            v = v % n + 1; // không lặp y câu vừa nói
        }
        lastVariant = v;
        return v;
    }

    // Lần đầu được triệu hồi / kết bạn: chào chủ sau khoảng 2 giây (không lưu: lỡ bị dỡ thì thôi).
    public void greetSoon() {
        greetIn = 2;
    }

    // ---------- Mỗi giây ----------

    public void tick(SoulfellowEntity companion, ServerLevel level) {
        if (companion.tickCount % CHECK_INTERVAL != 0 || companion.isDowned() || companion.isQuarantined()) {
            return;
        }
        if (greetIn > 0 && --greetIn == 0) {
            if (cfg().enabled) {
                say(companion, Topic.FIRST_MEET);
                companion.tellOwner(Component.translatable("soulfellow.talk.first_meet.hint", companion.getName()));
            }
            // Quyển sổ đầu tiên: đưa sau câu chào.
            com.tranquoc.soulfellow.item.Handbook.unlock(companion, com.tranquoc.soulfellow.item.Handbook.Book.COMPANION);
        }
        if (!cfg().enabled) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        boolean ownerNear = owner != null && owner.level() == level && owner.isAlive()
                && owner.distanceToSqr(companion) < NEAR_OWNER * NEAR_OWNER;

        // Máu của com.
        float self = companion.getHealth();
        if (lastSelfHealth > LOW_HEALTH && self <= LOW_HEALTH && self > 0.0F) {
            event(companion, Topic.SELF_LOW);
        }
        lastSelfHealth = self;

        if (!ownerNear) {
            lastOwnerHealth = -1.0F;
            return;
        }

        // Máu của chủ.
        float hp = owner.getHealth();
        if (lastOwnerHealth > 0.0F && !owner.isCreative() && !owner.isSpectator()) {
            if (lastOwnerHealth > LOW_HEALTH && hp <= LOW_HEALTH && hp > 0.0F) {
                event(companion, Topic.OWNER_LOW);
            } else if (lastOwnerHealth - hp >= BIG_HIT && hp > LOW_HEALTH) {
                event(companion, Topic.OWNER_HURT);
            }
        }
        lastOwnerHealth = hp;

        if (level.dimension() == Level.OVERWORLD) {
            tickOverworld(companion, level, owner);
        }
        if (companion.tickCount % BIOME_INTERVAL == 0) {
            tickBiome(companion, level, owner);
        }
        tickIdle(companion, level, owner);
    }

    private void tickOverworld(SoulfellowEntity companion, ServerLevel level, Player owner) {
        int nowRain = level.isRaining() ? 1 : 0;
        int nowThunder = level.isThundering() ? 1 : 0;
        int nowDark = level.isDarkOutside() ? 1 : 0;
        if (thunder == 0 && nowThunder == 1) {
            event(companion, Topic.THUNDER);
        } else if (rain == 0 && nowRain == 1 && level.isRainingAt(owner.blockPosition().above())) {
            event(companion, Topic.RAIN);
        }
        if (dark == 0 && nowDark == 1) {
            event(companion, Topic.NIGHT);
        } else if (dark == 1 && nowDark == 0) {
            event(companion, Topic.MORNING);
        }
        rain = nowRain;
        thunder = nowThunder;
        dark = nowDark;

        Season now = SeasonManager.currentSeason(level);
        if (season != null && now != season) {
            event(companion, Topic.SEASON, SeasonAnnouncer.seasonName(now));
        }
        season = now;
        tickFarmFrost(companion, level, now);
    }

    // Ruộng của mình: cuối Thu nhắc nước ruộng ngoài trời sắp đóng băng; vào Đông thấy đã đóng băng thì báo.
    // Mỗi loại nhắc một lần mỗi mùa. (Tự làm mái che / cắm đèn thì để gộp vào phần xây theo bản vẽ.)
    private void tickFarmFrost(SoulfellowEntity companion, ServerLevel level, Season now) {
        if (++frostCheck < 30 || companion.getFarmPlots().isEmpty()
                || !com.tranquoc.soulfellow.season.SeasonClimate.snowEnabled()) {
            return;
        }
        frostCheck = 0;
        boolean autumnEnd = now == Season.AUTUMN
                && SeasonManager.dayOfSeason(level) > SeasonManager.DAYS_PER_SEASON - 3;
        if (!autumnEnd && now != Season.WINTER) {
            return;
        }
        var worst = com.tranquoc.soulfellow.season.SeasonClimate.Frost.NONE;
        for (BlockPos center : companion.getFarmPlots()) {
            if (!level.isLoaded(center)) {
                continue;
            }
            var frost = com.tranquoc.soulfellow.season.SeasonClimate.farmFrost(level, center,
                    com.tranquoc.soulfellow.ai.FarmPlots.HALF_X, com.tranquoc.soulfellow.ai.FarmPlots.HALF_Z,
                    com.tranquoc.soulfellow.ai.FarmPlots.MAX_DY);
            if (frost.ordinal() > worst.ordinal()) {
                worst = frost;
            }
        }
        String kind = worst == com.tranquoc.soulfellow.season.SeasonClimate.Frost.FROZEN ? "frozen"
                : worst == com.tranquoc.soulfellow.season.SeasonClimate.Frost.AT_RISK && autumnEnd ? "soon" : null;
        if (kind == null) {
            return;
        }
        String key = SeasonManager.year(level) + "/" + now + "/" + kind;
        if (key.equals(frostWarned)) {
            return;
        }
        frostWarned = key;
        companion.tellOwner(Component.translatable("soulfellow.farm.frost." + kind));
    }

    private void tickBiome(SoulfellowEntity companion, ServerLevel level, Player owner) {
        BlockPos pos = owner.blockPosition();
        var key = level.getBiome(pos).unwrapKey().orElse(null);
        if (key == null) {
            return;
        }
        String id = key.identifier().toString();
        if (seenBiomes.contains(id)) {
            return;
        }
        boolean first = seenBiomes.isEmpty(); // com mới / bản cũ: nơi đang đứng coi như đã biết
        if (seenBiomes.size() >= MAX_BIOMES) {
            seenBiomes.remove(seenBiomes.iterator().next());
        }
        seenBiomes.add(id);
        if (!first) {
            Component name = Component.translatable("biome." + key.identifier().getNamespace() + "." + key.identifier().getPath());
            event(companion, Topic.BIOME, name);
        }
    }

    // Nói vu vơ / nhắc kỷ niệm khi đang yên ổn bên chủ.
    private void tickIdle(SoulfellowEntity companion, ServerLevel level, Player owner) {
        int minutes = cfg().idleMinutes;
        long now = level.getGameTime();
        if (minutes <= 0) {
            return;
        }
        if (nextIdle < 0) {
            scheduleIdle(companion, now);
            return;
        }
        if (now < nextIdle) {
            return;
        }
        boolean calm = companion.getTarget() == null && owner.distanceToSqr(companion) < IDLE_NEAR_OWNER * IDLE_NEAR_OWNER
                && now - lastAnyLine >= cfg().minGapSeconds * 20L && !owner.isSleeping();
        if (!calm) {
            nextIdle = now + IDLE_RETRY;
            return;
        }
        if (!recall(companion)) {
            Topic topic = level.dimension() == Level.NETHER ? Topic.IDLE_NETHER
                    : level.dimension() == Level.OVERWORLD && level.isDarkOutside() ? Topic.IDLE_NIGHT : Topic.IDLE;
            say(companion, topic);
        }
        scheduleIdle(companion, now);
    }

    private void scheduleIdle(SoulfellowEntity companion, long now) {
        float factor = Voice.chattiness(companion) * (0.75F + companion.getRandom().nextFloat() * 0.5F);
        nextIdle = now + Math.max(600L, (long) (cfg().idleMinutes * 1200L * factor));
    }

    // Một phần ba số lần nói vu vơ là nhắc lại một kỷ niệm (đã qua ít nhất một ngày).
    private boolean recall(SoulfellowEntity companion) {
        if (companion.getRandom().nextInt(3) != 0) {
            return false;
        }
        long today = companion.currentDay();
        List<CompanionMemories.Memory> old = companion.getMemories().memories().stream()
                .filter(m -> m.day() >= 0 && today - m.day() >= 1).toList();
        if (old.isEmpty()) {
            return false;
        }
        CompanionMemories.Memory m = old.get(companion.getRandom().nextInt(old.size()));
        Object arg = m.kind() == CompanionMemories.Kind.TIER
                ? Component.translatable("soulfellow.tier." + m.arg())
                : Component.translatable(m.arg());
        companion.tellOwner(Component.translatable(
                "soulfellow.talk.recall." + m.kind().name().toLowerCase(java.util.Locale.ROOT), today - m.day(), arg));
        lastAnyLine = companion.level().getGameTime();
        return true;
    }

    // ---------- Lưu / đọc ----------

    public void save(ValueOutput output) {
        output.putString("TalkBiomes", String.join(";", seenBiomes));
    }

    public void load(ValueInput input) {
        seenBiomes.clear();
        for (String id : input.getStringOr("TalkBiomes", "").split(";")) {
            if (!id.isBlank()) {
                seenBiomes.add(id);
            }
        }
    }

    public Set<String> seenBiomes() {
        return Set.copyOf(seenBiomes);
    }
}
