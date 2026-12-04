package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.knowledge.FoodTaste;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;
import java.util.HashSet;
import java.util.Set;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.util.Mth;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.wither.WitherBoss;
import net.minecraft.world.entity.monster.ElderGuardian;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.warden.Warden;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Hảo cảm (0–1000) của Companion với chủ và bậc vòng tay theo hảo cảm.
// Bậc: 1 Gỗ, 2 Đồng, 3 Sắt, 4 Vàng, 5 Lục bảo, 6 Kim cương, 7 Netherite. Bậc chỉ lên, không xuống.
// Nhịp: chơi bình thường khoảng 10–15 giờ lên Kim cương (mỗi Companion Kim cương mở thêm một chỗ).
// Bản lõi: chỉ hảo cảm với chủ; hảo cảm với người khác, vòng nhạt dần, mở tính cách theo bậc để bản 1.0.
public final class CompanionBond {

    // Ngưỡng hảo cảm của từng bậc (chỉ số = bậc - 1).
    public static final int[] TIER_THRESHOLDS = {0, 50, 150, 300, 450, 650, 900};
    public static final int DIAMOND_TIER = 6;
    public static final int MAX_TIER = 7;

    // Quà chủ ném cho: nhỏ +2 (hoa, bánh quy...), vừa +5 (vàng, ngọc lục bảo...), lớn +12 (kim cương, táo vàng...).
    public static final TagKey<Item> GIFTS_SMALL = TagKey.create(Registries.ITEM, Soulfellow.id("gifts_small"));
    public static final TagKey<Item> GIFTS_MEDIUM = TagKey.create(Registries.ITEM, Soulfellow.id("gifts_medium"));
    public static final TagKey<Item> GIFTS_LARGE = TagKey.create(Registries.ITEM, Soulfellow.id("gifts_large"));

    // Lượng cộng gốc của từng việc (trước khi nhân theo tính cách).
    public static final float TIME_TOGETHER = 1.0F;       // mỗi 5 phút ở cạnh chủ
    public static final int TIME_TICKS = 6000;
    public static final float FIGHT_KILL = 1.0F;          // mỗi con quái hạ cùng nhau
    public static final float BOSS_KILL = 40.0F;          // trùm (Wither, Rồng Ender, Warden, Guardian lớn)
    public static final float FOOD_GIFT = 2.0F;           // đồ ăn chủ đưa
    public static final float RESCUE = 15.0F;             // được đỡ dậy khi gục
    public static final float INSTANT_REVIVE = 20.0F;     // được cứu ngay
    public static final float RITUAL_REVIVE = 25.0F;      // được hồi sinh ở Bàn tế
    public static final float FIRST_NETHER = 30.0F;
    public static final float FIRST_END = 40.0F;

    private static final double TOGETHER_RANGE = 16.0;
    private static final double FIGHT_RANGE = 16.0;
    private static final double BOSS_RANGE = 64.0;

    // Nguồn hảo cảm và trần mỗi ngày trong game (0 = không giới hạn).
    public enum Source {
        TIME(0), FIGHT(15), FOOD(15), GIFT(25), RESCUE(0), MILESTONE(0), STORY(6);

        final int dailyCap;

        Source(int dailyCap) {
            this.dailyCap = dailyCap;
        }
    }

    private long capDay = -1L;
    private final int[] gainedToday = new int[Source.values().length];
    private float pending;          // phần lẻ chưa đủ 1 điểm
    private int togetherTicks;      // thời gian ở cạnh chủ, đủ 5 phút thì cộng 1
    private final Set<String> visited = new HashSet<>(); // chiều không gian đã cùng chủ đặt chân tới

    // ---------- Bậc ----------

    public static int tierFor(int affinity) {
        int tier = 1;
        for (int i = 0; i < TIER_THRESHOLDS.length; i++) {
            if (affinity >= TIER_THRESHOLDS[i]) {
                tier = i + 1;
            }
        }
        return tier;
    }

    // Hệ số theo tính cách: Thân thiện nhanh hơn, Cáu kỉnh chậm hơn, Nhút nhát gắn với chủ nhanh hơn, Dạn dĩ chậm hơn.
    public static float multiplier(TraitView view) {
        float m = 1.0F
                + 0.5F * view.strength(Trait.FRIENDLY)
                - 0.3F * view.strength(Trait.GRUMPY)
                + 0.25F * view.strength(Trait.SHY)
                - 0.15F * view.strength(Trait.BOLD);
        return Math.max(0.25F, m);
    }

    // Giá trị gốc của một món chủ ném cho (0 = không phải quà).
    public static float giftValue(ItemStack stack, TraitView view) {
        if (stack.is(GIFTS_LARGE)) return 12.0F;
        if (stack.is(GIFTS_MEDIUM)) return 5.0F;
        if (stack.is(GIFTS_SMALL)) return 2.0F;
        if (CompanionPickup.isFood(stack)) {
            if (view.hasTrait(Trait.PICKY) && stack.is(FoodTaste.POOR_FOOD)) {
                return 0.0F; // Kén ăn không cảm kích đồ sống
            }
            float value = FOOD_GIFT;
            if (view.hasTrait(Trait.PICKY) && stack.is(FoodTaste.FINE_FOOD)) {
                value *= 1.0F + 0.5F * view.strength(Trait.PICKY);
            }
            if (view.hasTrait(Trait.GLUTTONOUS)) {
                value *= 1.0F + 0.5F * view.strength(Trait.GLUTTONOUS);
            }
            return value;
        }
        return 0.0F;
    }

    public static boolean isGift(ItemStack stack) {
        return stack.is(GIFTS_SMALL) || stack.is(GIFTS_MEDIUM) || stack.is(GIFTS_LARGE) || CompanionPickup.isFood(stack);
    }

    // ---------- Tính điểm ----------

    // Trả về số điểm nguyên được cộng (đã nhân tính cách, đã chặn trần ngày).
    public int apply(Source source, float base, TraitView view, long day) {
        if (day != capDay) {
            capDay = day;
            java.util.Arrays.fill(gainedToday, 0);
        }
        float amount = base * multiplier(view);
        if (source.dailyCap > 0) {
            int room = source.dailyCap - gainedToday[source.ordinal()];
            if (room <= 0) {
                return 0;
            }
            amount = Math.min(amount, room);
        }
        pending += amount;
        int whole = Mth.floor(pending);
        pending -= whole;
        gainedToday[source.ordinal()] += whole;
        return whole;
    }

    // Gọi mỗi giây: ở cạnh chủ đủ 5 phút thì cộng 1; lần đầu cùng chủ vào Nether / The End thì cộng mốc.
    public void tickSecond(SoulfellowEntity companion, Player owner) {
        if (owner == null || owner.level() != companion.level() || owner.isSpectator()) {
            return;
        }
        double dist = companion.distanceToSqr(owner);
        if (dist <= TOGETHER_RANGE * TOGETHER_RANGE) {
            togetherTicks += 20;
            if (togetherTicks >= TIME_TICKS) {
                togetherTicks -= TIME_TICKS;
                companion.gainAffinity(Source.TIME, TIME_TOGETHER);
            }
        }
        if (dist <= 32.0 * 32.0) {
            var dimension = companion.level().dimension();
            if (visited.add(dimension.identifier().toString())) {
                if (dimension.equals(Level.NETHER)) {
                    companion.gainAffinity(Source.MILESTONE, FIRST_NETHER);
                    companion.remember(CompanionMemories.Kind.NETHER, "");
                } else if (dimension.equals(Level.END)) {
                    companion.gainAffinity(Source.MILESTONE, FIRST_END);
                    companion.remember(CompanionMemories.Kind.END, "");
                }
            }
        }
    }

    // Quái chết (đăng ký ở Soulfellow): Companion của người hạ (hoặc chính Companion hạ) ở gần thì được cộng.
    public static void onDeath(LivingEntity victim, DamageSource source) {
        if (!(victim.level() instanceof ServerLevel level)) {
            return;
        }
        boolean boss = victim instanceof WitherBoss || victim instanceof EnderDragon
                || victim instanceof Warden || victim instanceof ElderGuardian;
        if (!boss && !(victim instanceof Enemy)) {
            return;
        }
        Entity killer = source.getEntity();
        java.util.UUID ownerId = null;
        if (killer instanceof SoulfellowEntity companion) {
            ownerId = companion.getOwnerUuid();
        } else if (killer instanceof Player player) {
            ownerId = player.getUUID();
        }
        if (ownerId == null) {
            return;
        }
        double range = boss ? BOSS_RANGE : FIGHT_RANGE;
        for (SoulfellowEntity companion : level.getEntitiesOfClass(SoulfellowEntity.class,
                victim.getBoundingBox().inflate(range))) {
            if (!ownerId.equals(companion.getOwnerUuid()) || companion.isDowned()) {
                continue;
            }
            if (boss) {
                companion.gainAffinity(Source.MILESTONE, BOSS_KILL);
                companion.remember(CompanionMemories.Kind.BOSS, victim.getType().getDescriptionId());
            } else {
                companion.gainAffinity(Source.FIGHT, FIGHT_KILL);
            }
        }
    }

    // ---------- Lưu / đọc ----------

    public void save(ValueOutput output) {
        output.putLong("BondDay", capDay);
        output.putIntArray("BondToday", gainedToday.clone());
        output.putFloat("BondPending", pending);
        output.putInt("BondTogether", togetherTicks);
        output.putString("BondVisited", String.join(",", visited));
    }

    public void load(ValueInput input) {
        capDay = input.getLongOr("BondDay", -1L);
        int[] today = input.getIntArray("BondToday").orElse(new int[0]);
        java.util.Arrays.fill(gainedToday, 0);
        System.arraycopy(today, 0, gainedToday, 0, Math.min(today.length, gainedToday.length));
        pending = input.getFloatOr("BondPending", 0.0F);
        togetherTicks = input.getIntOr("BondTogether", 0);
        visited.clear();
        for (String key : input.getStringOr("BondVisited", "").split(",")) {
            if (!key.isEmpty()) {
                visited.add(key);
            }
        }
    }
}
