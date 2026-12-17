package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.DelightCooking;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.resources.ResourceKey;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.level.Level;
import org.jspecify.annotations.Nullable;

// Tiệc của bạn đồng hành. Có Đầu bếp và từ 3 bạn đồng hành ở nhà, chủ ở gần, lúc chạng vạng thì mở tiệc vào các dịp:
//   - mỗi 7 ngày (say nhẹ);
//   - cuối vụ: Nông dân thu hoạch nhiều trong ngày (say nhẹ);
//   - thắng trận lớn: hạ Rồng Ender / Wither, hoặc chủ thắng Đột kích (Anh hùng của làng) (say thật).
// Đầu bếp bày món tiệc (khối) cạnh Lửa trại và chia đồ uống (Bia... của Brewin' And Chewin'; không có thì Rượu táo,
// Ca cao nóng của Farmer's Delight, Chai mật ong). Mọi người tụ lại, ăn, uống, nâng cốc, nhảy; mời chủ một cốc.
// Say nhẹ: Ngà ngà say tối đa cấp II. Say thật: uống nhiều thì lăn ra ngủ một lúc.
// Việc từng bạn đồng hành làm trong tiệc ở CompanionPartyGoal.
public final class CompanionParty {
    public static final int NONE = 0;
    public static final int VICTORY = 1;
    public static final int HARVEST = 2;
    public static final int WEEKLY = 3;
    // Thắng Rồng Ender: như VICTORY, nhưng Đầu bếp ưu tiên bày món tiệc của End's Delight.
    public static final int DRAGON = 4;

    public static final int MIN_GUESTS = 3;           // tính cả Đầu bếp
    public static final int HARVEST_GOAL = 64;        // thu hoạch chừng này lần trong ngày là "cuối vụ"
    public static final int DURATION = 3600;          // 3 phút
    private static final long DUSK_FROM = 11000L;     // giờ trong ngày (tick) bắt đầu xét mở tiệc
    private static final long DUSK_TO = 13500L;
    private static final double TEAM_RANGE = 32.0;

    private static final Identifier TIPSY = Identifier.fromNamespaceAndPath("brewinandchewin", "tipsy");
    private static final Set<Identifier> SOFT_DRINKS = Set.of(
            Identifier.fromNamespaceAndPath("farmersdelight", "apple_cider"),
            Identifier.fromNamespaceAndPath("farmersdelight", "hot_cocoa"),
            Identifier.fromNamespaceAndPath("farmersdelight", "melon_juice"),
            Identifier.fromNamespaceAndPath("minecraft", "honey_bottle"));

    // Tiệc đang diễn ra, theo chủ.
    public static final class Party {
        public final UUID owner;
        public final UUID cook;
        public final int reason;
        public final ResourceKey<Level> dimension;
        public final BlockPos center;
        public final long end;
        public BlockPos feast;
        public boolean drinksShared;
        public boolean ownerServed;
        public boolean closed;          // Đầu bếp đã chào kết thúc
        public final Set<UUID> guests = new HashSet<>();

        Party(UUID owner, UUID cook, int reason, ResourceKey<Level> dimension, BlockPos center, long end) {
            this.owner = owner;
            this.cook = cook;
            this.reason = reason;
            this.dimension = dimension;
            this.center = center;
            this.end = end;
        }

        public boolean realDrunk() {
            return reason == VICTORY || reason == DRAGON;
        }

        // Tên dịp trong khóa câu thoại: weekly / harvest / victory.
        public String occasion() {
            return switch (reason) {
                case VICTORY, DRAGON -> "victory";
                case HARVEST -> "harvest";
                default -> "weekly";
            };
        }
    }

    private static final Map<UUID, Party> ACTIVE = new HashMap<>();
    private static final Map<UUID, Party> UNCLEANED = new HashMap<>();
    private static final long CLEANUP_WINDOW = 24000L; // một ngày
    private static final double CLEANUP_RANGE = 48.0;
    private static final Map<UUID, long[]> HARVESTS = new HashMap<>(); // chủ → {ngày, số lần thu hoạch}

    private CompanionParty() {}

    public static @Nullable Party of(SoulfellowEntity companion) {
        UUID owner = companion.getOwnerUuid();
        Party party = owner == null ? null : ACTIVE.get(owner);
        if (party != null && companion.level() instanceof ServerLevel level && level.getGameTime() > party.end) {
            ACTIVE.remove(owner);
            if (!party.closed) {
                UNCLEANED.put(owner, party); // Đầu bếp chưa dọn (bỏ tiệc giữa chừng): để người khác dọn
            }
            return null;
        }
        return party;
    }

    // Tiệc đã tàn mà Đầu bếp chưa dọn: khách nào còn ở gần chỗ tiệc thì nhận dọn (một lần).
    public static @Nullable Party takeUncleaned(SoulfellowEntity companion, ServerLevel level) {
        UUID owner = companion.getOwnerUuid();
        Party party = owner == null ? null : UNCLEANED.get(owner);
        if (party == null) {
            return null;
        }
        if (party.closed || level.getGameTime() > party.end + CLEANUP_WINDOW) {
            UNCLEANED.remove(owner); // đã dọn, hoặc để lâu quá thì thôi
            return null;
        }
        if (!party.guests.contains(companion.getUUID()) || level.dimension() != party.dimension || companion.isDowned()
                || companion.distanceToSqr(net.minecraft.world.phys.Vec3.atCenterOf(party.center)) > CLEANUP_RANGE * CLEANUP_RANGE) {
            return null;
        }
        UNCLEANED.remove(owner);
        party.closed = true;
        return party;
    }

    public static void end(Party party) {
        ACTIVE.remove(party.owner, party);
    }

    // Món tiệc đang bày cho tiệc: Đầu bếp không múc đi lúc làm việc bếp.
    public static boolean isPartyFeast(ServerLevel level, BlockPos pos) {
        for (Party party : ACTIVE.values()) {
            if (pos.equals(party.feast) && level.dimension() == party.dimension && level.getGameTime() <= party.end) {
                return true;
            }
        }
        return false;
    }

    // ---------- Dịp ----------

    // Hạ trùm (CompanionBond): mọi bạn đồng hành ở gần ghi nhớ "thắng trận", Đầu bếp sẽ mở tiệc tối đó.
    public static void onBossKilled(SoulfellowEntity companion, net.minecraft.world.entity.Entity boss) {
        boolean dragon = boss instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragon;
        if (dragon || companion.getPartyPending() != DRAGON) {
            companion.setPartyPending(dragon ? DRAGON : VICTORY);
        }
    }

    // Lý do mở tiệc quan trọng nhất trong đội: Rồng > thắng trận > được mùa.
    private static int rank(int reason) {
        return switch (reason) {
            case DRAGON -> 3;
            case VICTORY -> 2;
            case HARVEST -> 1;
            default -> 0;
        };
    }

    // Nông dân thu hoạch một cây.
    public static void onHarvest(SoulfellowEntity farmer) {
        UUID owner = farmer.getOwnerUuid();
        if (owner == null || !(farmer.level() instanceof ServerLevel level)) {
            return;
        }
        long day = farmer.currentDay();
        long[] tally = HARVESTS.computeIfAbsent(owner, k -> new long[] {day, 0});
        if (tally[0] != day) {
            tally[0] = day;
            tally[1] = 0;
        }
        if (++tally[1] == HARVEST_GOAL) {
            for (SoulfellowEntity c : team(farmer, level, TEAM_RANGE * 2)) {
                if (c.getPartyPending() == NONE) {
                    c.setPartyPending(HARVEST);
                }
            }
        }
    }

    // ---------- Mở tiệc ----------

    // Gọi từ CompanionPartyGoal của Đầu bếp (mỗi giây): đủ điều kiện thì mở tiệc.
    public static @Nullable Party tryStart(SoulfellowEntity cook, ServerLevel level) {
        UUID owner = cook.getOwnerUuid();
        Player player = cook.getOwnerPlayer();
        if (owner == null || player == null || ACTIVE.containsKey(owner) || cook.getProfession() != CompanionProfession.COOK
                || cook.getHome() == null || !cook.isAtHome() || cook.isDowned() || cook.getTarget() != null
                || player.level() != level || player.distanceToSqr(cook) > TEAM_RANGE * TEAM_RANGE) {
            return null;
        }
        long day = cook.currentDay();
        long time = level.getOverworldClockTime() % 24000L;
        if (time < DUSK_FROM || time > DUSK_TO || cook.getPartyDay() == day) {
            return null;
        }
        // Đột kích: chủ vừa thắng (có hiệu ứng Anh hùng của làng).
        if (cook.getPartyPending() == NONE && player.hasEffect(MobEffects.HERO_OF_THE_VILLAGE)) {
            cook.setPartyPending(VICTORY);
        }
        List<SoulfellowEntity> team = team(cook, level, TEAM_RANGE);
        team.removeIf(c -> c.isDowned() || c.isQuarantined());
        if (team.size() < MIN_GUESTS) {
            return null;
        }
        // Đầu bếp ở nhà không đi đánh trận thì vẫn biết tin thắng trận từ người trong đội.
        int pending = cook.getPartyPending();
        for (SoulfellowEntity c : team) {
            if (rank(c.getPartyPending()) > rank(pending)) {
                pending = c.getPartyPending();
            }
        }
        int reason = pending != NONE ? pending : day % 7 == 6 ? WEEKLY : NONE;
        if (reason == NONE) {
            return null;
        }
        BlockPos center = CompanionCampGoal.findLitCampfire(level, cook.blockPosition(), 16);
        if (center == null && cook.getJobSite() != null) {
            center = cook.getJobSite();
        }
        if (center == null) {
            center = cook.blockPosition();
        }
        Party party = new Party(owner, cook.getUUID(), reason, level.dimension(), center.immutable(), level.getGameTime() + DURATION);
        for (SoulfellowEntity c : team) {
            party.guests.add(c.getUUID());
            c.setPartyDay(day);
            c.setPartyPending(NONE);
        }
        ACTIVE.put(owner, party);
        cook.tellOwner(Component.translatable("soulfellow.party.start." + (reason == DRAGON ? "dragon" : party.occasion())));
        return party;
    }

    static List<SoulfellowEntity> team(SoulfellowEntity companion, ServerLevel level, double range) {
        UUID owner = companion.getOwnerUuid();
        List<SoulfellowEntity> list = new ArrayList<>(level.getEntitiesOfClass(SoulfellowEntity.class,
                companion.getBoundingBox().inflate(range), c -> c.isAlive() && owner != null && owner.equals(c.getOwnerUuid())));
        if (!list.contains(companion)) {
            list.add(companion);
        }
        return list;
    }

    // ---------- Đồ uống ----------

    public static boolean isAlcohol(ItemStack stack) {
        return !stack.isEmpty() && gives(stack, TIPSY);
    }

    public static boolean isSoftDrink(ItemStack stack) {
        return !stack.isEmpty() && SOFT_DRINKS.contains(BuiltInRegistries.ITEM.getKey(stack.getItem()));
    }

    public static boolean isPartyDrink(ItemStack stack) {
        return isAlcohol(stack) || isSoftDrink(stack);
    }

    private static boolean gives(ItemStack stack, Identifier effect) {
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable == null) {
            return false;
        }
        for (ConsumeEffect e : consumable.onConsumeEffects()) {
            if (e instanceof ApplyStatusEffectsConsumeEffect apply) {
                for (MobEffectInstance instance : apply.effects()) {
                    if (instance.getEffect().unwrapKey().map(k -> k.identifier().equals(effect)).orElse(false)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    public static @Nullable Holder<MobEffect> tipsy() {
        return BuiltInRegistries.MOB_EFFECT.get(TIPSY).map(h -> (Holder<MobEffect>) h).orElse(null);
    }

    public static int tipsyLevel(LivingEntity entity) {
        Holder<MobEffect> tipsy = tipsy();
        MobEffectInstance active = tipsy == null ? null : entity.getEffect(tipsy);
        return active == null ? -1 : active.getAmplifier();
    }

    // Say nhẹ: Ngà ngà say không quá cấp II.
    public static void capTipsy(LivingEntity entity) {
        Holder<MobEffect> tipsy = tipsy();
        MobEffectInstance active = tipsy == null ? null : entity.getEffect(tipsy);
        if (active != null && active.getAmplifier() > 1) {
            entity.removeEffect(tipsy);
            entity.addEffect(new MobEffectInstance(tipsy, active.getDuration(), 1));
        }
    }

    // Lấy một món trong túi Đầu bếp hoặc rương nhà (có cồn trước, không có thì đồ uống thường).
    public static ItemStack takeDrink(SoulfellowEntity cook, ServerLevel level) {
        ItemStack drink = take(cook, level, CompanionParty::isAlcohol);
        return drink.isEmpty() ? take(cook, level, CompanionParty::isSoftDrink) : drink;
    }

    public static ItemStack take(SoulfellowEntity cook, ServerLevel level, Predicate<ItemStack> match) {
        Container bag = cook.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (match.test(bag.getItem(i))) {
                return bag.getItem(i).split(1);
            }
        }
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                for (int i = 0; i < container.getContainerSize(); i++) {
                    if (match.test(container.getItem(i))) {
                        ItemStack one = container.getItem(i).split(1);
                        container.setChanged();
                        return one;
                    }
                }
            }
        }
        return ItemStack.EMPTY;
    }

    public static ItemStack takeFeast(SoulfellowEntity cook, ServerLevel level, Party party) {
        if (party.reason == DRAGON) {
            // Tiệc mừng hạ Rồng Ender: có món tiệc End's Delight (Trứng Rồng hấp, Thịt rồng hầm, Shulker nướng) thì bày món đó
            ItemStack end = take(cook, level, s -> DelightCooking.isFeastItem(s)
                    && BuiltInRegistries.ITEM.getKey(s.getItem()).getNamespace().equals("ends_delight"));
            if (!end.isEmpty()) {
                return end;
            }
        }
        return take(cook, level, DelightCooking::isFeastItem);
    }

    // ---------- Dọn tiệc ----------

    private static final Identifier TANKARD = Identifier.fromNamespaceAndPath("brewinandchewin", "tankard");

    // Cốc vại, Bát, Chai thủy tinh rỗng và đồ uống tiệc còn thừa.
    public static boolean isPartyMess(ItemStack stack) {
        return !stack.isEmpty() && (stack.is(Items.BOWL) || stack.is(Items.GLASS_BOTTLE)
                || BuiltInRegistries.ITEM.getKey(stack.getItem()).equals(TANKARD) || isPartyDrink(stack));
    }

    // Tiệc tàn: Đầu bếp múc nốt món tiệc (dọn cả phần xương thừa), gom cốc bát và đồ uống thừa trong túi
    // mọi người về rương nhà; rương đầy thì giữ trong túi mình. Trả về true nếu có dọn được gì.
    public static boolean cleanUp(Party party, SoulfellowEntity cook, ServerLevel level) {
        boolean done = false;
        if (party.feast != null && DelightCooking.isFeastBlock(level.getBlockState(party.feast))) {
            ItemStack bowl = DelightCooking.containerFor(level.getBlockState(party.feast));
            for (int n = 0; n < 16 && DelightCooking.isFeastBlock(level.getBlockState(party.feast)); n++) {
                if (!bowl.isEmpty() && CompanionCrafting.count(cook.getBag(), s -> ItemStack.isSameItem(s, bowl)) == 0) {
                    ItemStack more = take(cook, level, s -> ItemStack.isSameItem(s, bowl));
                    if (more.isEmpty()) {
                        break; // hết Bát: để phần còn lại trên bàn
                    }
                    CompanionCrafting.give(cook, more);
                }
                if (!DelightCooking.serveOne(cook, level, party.feast)) {
                    break; // hết phần: khối thừa đã được dọn đi
                }
                done = true;
            }
            if (!DelightCooking.isFeastBlock(level.getBlockState(party.feast))) {
                done = true;
            }
        }
        List<Container> chests = new ArrayList<>();
        for (BlockPos pos : CompanionStoreGoal.homeContainers(cook, level)) {
            if (level.getBlockEntity(pos) instanceof Container container) {
                chests.add(container);
            }
        }
        for (UUID id : party.guests) {
            if (!(level.getEntity(id) instanceof SoulfellowEntity guest)) {
                continue;
            }
            Container bag = guest.getBag();
            for (int i = 0; i < bag.getContainerSize(); i++) {
                ItemStack stack = bag.getItem(i);
                if (!isPartyMess(stack)) {
                    continue;
                }
                ItemStack left = stack.copy();
                for (Container chest : chests) {
                    left = CompanionStoreGoal.insertInto(chest, left);
                    if (left.isEmpty()) {
                        break;
                    }
                }
                bag.setItem(i, ItemStack.EMPTY);
                if (!left.isEmpty()) {
                    if (guest == cook) {
                        bag.setItem(i, left);
                    } else {
                        CompanionCrafting.give(cook, left);
                    }
                }
                if (left.getCount() != stack.getCount() || guest != cook) {
                    done = true;
                }
            }
        }
        return done;
    }
}
