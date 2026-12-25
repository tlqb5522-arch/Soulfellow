package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.BagKeeper;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.UUID;
import java.util.function.Predicate;
import net.minecraft.core.BlockPos;
import net.minecraft.core.registries.Registries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.TagKey;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.animal.Animal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Đồ tể (nghề nhận ở Lò xông khói): chăm đàn thú quanh lò, tính riêng từng loài (thẻ soulfellow:livestock).
//   - Cho hai con trưởng thành ăn để sinh con khi cả đàn (kể cả con non) còn ít hơn work.herdMax; đồ ăn lấy trong túi, rương nhà.
//   - Con trưởng thành nhiều hơn work.herdKeep thì mổ bớt từng con, nhặt thịt, da, lông; thịt đem hun ở Lò (CompanionJobGoal).
//   - Không bao giờ đụng: thú có tên, đang buộc dây, đang cưỡi / bị cưỡi, con non, con đang yêu.
public class CompanionHerdGoal extends Goal {
    public static final TagKey<EntityType<?>> LIVESTOCK = TagKey.create(Registries.ENTITY_TYPE, Soulfellow.id("livestock"));
    private static final int CHECK_INTERVAL = 60;
    private static final int RANGE = 24;
    private static final int GIVE_UP_TICKS = 300;
    private static final int COLLECT_TICKS = 40;
    private static final int ATTACK_COOLDOWN = 14;
    private static final long SKIP_TICKS = 6000L;

    public enum Task { FEED, SLAUGHTER }

    public record Plan(Task task, Animal animal) {}

    private final SoulfellowEntity companion;
    private final Map<UUID, Long> unreachable = new HashMap<>();
    private int checkTimer;
    private @Nullable Plan plan;
    private @Nullable Vec3 collectAt;
    private int ticks;
    private int cooldown;
    private boolean finished;

    public CompanionHerdGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---------- Xét đàn ----------

    public static boolean untouchable(Animal animal) {
        return animal.hasCustomName() || animal.isLeashed() || animal.isPassenger() || animal.isVehicle();
    }

    private static boolean isFeed(Animal animal, ItemStack stack) {
        return animal.isFood(stack) && !stack.is(Items.GOLDEN_CARROT) && !stack.is(Items.GOLDEN_APPLE);
    }

    private static boolean ready(Animal animal) {
        return !animal.isBaby() && animal.getAge() == 0 && animal.canFallInLove();
    }

    public static @Nullable Plan plan(SoulfellowEntity companion, ServerLevel level, BlockPos site, Predicate<Animal> skip) {
        SoulfellowConfig.Work config = SoulfellowConfig.get().work;
        Map<EntityType<?>, List<Animal>> herds = new HashMap<>();
        for (Animal animal : level.getEntitiesOfClass(Animal.class, new AABB(site).inflate(RANGE, 8.0, RANGE), a -> a.isAlive() && a.is(LIVESTOCK))) {
            herds.computeIfAbsent(animal.getType(), t -> new ArrayList<>()).add(animal);
        }
        Plan feed = null;
        for (List<Animal> herd : herds.values()) {
            herd.sort(Comparator.comparingDouble(companion::distanceToSqr));
            int adults = (int) herd.stream().filter(a -> !a.isBaby()).count();
            if (adults > Math.max(2, config.herdKeep)) {
                for (Animal animal : herd) {
                    if (!animal.isBaby() && !animal.isInLove() && !untouchable(animal) && !skip.test(animal)) {
                        return new Plan(Task.SLAUGHTER, animal);
                    }
                }
            }
            if (feed != null || herd.size() >= config.herdMax) {
                continue;
            }
            List<Animal> hungry = herd.stream().filter(a -> ready(a) && !skip.test(a)).toList();
            boolean partner = herd.stream().anyMatch(Animal::isInLove);
            if (!hungry.isEmpty() && (partner || hungry.size() >= 2)
                    && TannerWork.total(companion, level, s -> isFeed(hungry.getFirst(), s)) >= (partner ? 1 : 2)) {
                feed = new Plan(Task.FEED, hungry.getFirst());
            }
        }
        return feed;
    }

    private boolean skipped(Animal animal) {
        Long until = unreachable.get(animal.getUUID());
        return until != null && animal.level().getGameTime() < until;
    }

    // ---------- Goal ----------

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL;
        BlockPos site = companion.getJobSite();
        if (companion.getProfession() != CompanionProfession.BUTCHER || site == null || !(companion.level() instanceof ServerLevel level)
                || companion.isDowned() || companion.isQuarantined() || companion.isPassenger() || companion.getTarget() != null
                || companion.isEating() || companion.getCommand() != Command.FOLLOW || !companion.isAtHome() || companion.isNightTime()) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || !CompanionHome.isInHome(companion, level, owner.position())) {
            return false;
        }
        unreachable.values().removeIf(until -> level.getGameTime() >= until);
        plan = plan(companion, level, site, this::skipped);
        return plan != null;
    }

    @Override
    public boolean canContinueToUse() {
        return !finished && plan != null && companion.getTarget() == null && !companion.isDowned();
    }

    @Override
    public void start() {
        ticks = 0;
        cooldown = 0;
        collectAt = null;
        finished = false;
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        plan = null;
        collectAt = null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (plan == null || !(companion.level() instanceof ServerLevel level)) {
            finished = true;
            return;
        }
        ticks++;
        if (collectAt != null) {
            collect(level);
            return;
        }
        Animal animal = plan.animal();
        if (!animal.isAlive() || untouchable(animal)) {
            finished = true;
            return;
        }
        if (ticks > GIVE_UP_TICKS) {
            unreachable.put(animal.getUUID(), level.getGameTime() + SKIP_TICKS);
            finished = true;
            return;
        }
        cooldown--;
        companion.getLookControl().setLookAt(animal);
        if (companion.distanceToSqr(animal) > 6.25 || !companion.hasLineOfSight(animal)) {
            if (ticks % 10 == 1) {
                companion.getNavigation().moveTo(animal, 1.1);
            }
            return;
        }
        companion.getNavigation().stop();
        if (cooldown > 0) {
            return;
        }
        cooldown = ATTACK_COOLDOWN;
        if (plan.task() == Task.FEED) {
            feed(level, animal);
        } else {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            Vec3 at = animal.position();
            companion.doHurtTarget(level, animal);
            if (!animal.isAlive()) {
                collectAt = at;
                ticks = 0;
            }
        }
    }

    // Cho ăn như người chơi bấm chuột phải; cho xong con này thì sang con thứ hai cùng loài.
    private void feed(ServerLevel level, Animal animal) {
        BeekeeperWork.fetch(companion, level, s -> isFeed(animal, s), 2);
        if (!ready(animal) || animal.isInLove() || !CompanionCrafting.take(companion.getBag(), s -> isFeed(animal, s), 1)) {
            finished = true;
            return;
        }
        animal.setInLove(companion.getOwnerPlayer());
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        Animal mate = level.getEntitiesOfClass(Animal.class, animal.getBoundingBox().inflate(16.0, 6.0, 16.0),
                a -> a != animal && a.getType() == animal.getType() && ready(a) && !skipped(a)).stream()
                .min(Comparator.comparingDouble(companion::distanceToSqr)).orElse(null);
        boolean waiting = !level.getEntitiesOfClass(Animal.class, animal.getBoundingBox().inflate(16.0, 6.0, 16.0),
                a -> a != animal && a.getType() == animal.getType() && a.isInLove()).isEmpty();
        if (mate == null || waiting) {
            finished = true;
        } else {
            plan = new Plan(Task.FEED, mate);
            ticks = 0;
        }
    }

    // Nhặt đồ vừa rơi ở chỗ mổ (đồ mới rơi, không phải của ai ném).
    private void collect(ServerLevel level) {
        boolean left = false;
        for (ItemEntity item : level.getEntitiesOfClass(ItemEntity.class, new AABB(collectAt, collectAt).inflate(3.0),
                i -> i.isAlive() && i.getOwner() == null && i.getAge() < 200 && BagKeeper.canTake(companion.getBag(), i.getItem()))) {
            if (companion.distanceToSqr(item) > 4.0) {
                left = true;
                if (ticks % 10 == 1) {
                    companion.getNavigation().moveTo(item, 1.0);
                }
                continue;
            }
            ItemStack stack = item.getItem().copy();
            companion.take(item, stack.getCount());
            item.discard();
            CompanionCrafting.give(companion, stack);
        }
        if (ticks > COLLECT_TICKS || !left && ticks > 5) {
            shareWithKitchen(level);
            finished = true;
        }
    }

    // Nhà có Đầu bếp quản cả gian bếp: để dành cho bếp một nửa số thịt sống (cất vào rương), nửa kia đem hun.
    private void shareWithKitchen(ServerLevel level) {
        if (!CompanionJobGoal.hasKitchenCook(companion, level)) {
            return;
        }
        for (int i = 0; i < companion.getBag().getContainerSize(); i++) {
            ItemStack stack = companion.getBag().getItem(i);
            if (CompanionJobGoal.isRawFood(stack) && stack.getCount() >= 2) {
                ItemStack rest = TannerWork.store(companion, level, stack.split(stack.getCount() / 2));
                stack.grow(rest.getCount());
            }
        }
        companion.getBag().setChanged();
    }
}
