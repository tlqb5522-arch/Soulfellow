package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.EmberKitchens;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.Component;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.decoration.Cushion;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.tags.TagKey;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Bếp Lửa (Ember Delight): chủ đang ăn lẩu (có đồ của chủ trong nồi đang sôi, chủ đứng gần nồi) thì com tới ngồi cùng.
// Có Đệm trống quanh nồi thì ngồi, không thì đứng quanh nồi. Đói thì tự nhúng đồ trong túi rồi gắp; miếng của chủ
// chỉ gắp giúp khi đã để lâu (sắp nhũn). Không đói vẫn ngồi cùng cho chủ được hiệu ứng ăn chung.
// Chủ đi khỏi, có quái, hoặc một lúc không ai nhúng gì thì đứng dậy.
public class CompanionHotPotGoal extends Goal {
    private static final int LOOK_EVERY = 40;
    private static final int OWNER_NEAR = 4;
    private static final double OWNER_LEFT = 7.0;
    private static final double COME_FROM = 16.0;
    private static final double SEAT_RANGE = 2.5;
    private static final double REACH = 2.6;
    private static final int QUIET_TICKS = 300;      // không ai nhúng gì chừng này thì thôi
    private static final int BITE_TICKS = 40;
    private static final int OWN_PIECES = 2;
    private static final int TALK_EVERY = 6000;
    private static final int LINES = 4;

    private static final TagKey<Item> KNIVES = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "tools/knife"));

    private final SoulfellowEntity companion;
    private @Nullable BlockPos pot;
    private @Nullable Cushion cushion;
    private @Nullable Vec3 spot;
    private boolean seated;
    private int checkTimer;
    private int quiet;
    private int biteTimer;
    private int moveTimer;
    private long nextTalk;

    public CompanionHotPotGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
    }

    private boolean free() {
        return companion.getCommand() == Command.FOLLOW && companion.getTarget() == null && !companion.isDowned()
                && !companion.isQuarantined() && !companion.isInWater() && companion.getAreaJob() == null
                && !companion.getGapJump().isActive();
    }

    @Override
    public boolean canUse() {
        if (--checkTimer > 0) {
            return false;
        }
        checkTimer = LOOK_EVERY;
        if (!EmberKitchens.available() || !(companion.level() instanceof ServerLevel level) || !free()
                || companion.isPassenger() || companion.isEating()) {
            return false;
        }
        Player owner = companion.getOwnerPlayer();
        if (owner == null || owner.level() != level || companion.distanceTo(owner) > COME_FROM) {
            return false;
        }
        pot = findPot(level, owner);
        return pot != null;
    }

    private static @Nullable BlockPos findPot(ServerLevel level, Player owner) {
        BlockPos at = owner.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(at.offset(-OWNER_NEAR, -1, -OWNER_NEAR), at.offset(OWNER_NEAR, 2, OWNER_NEAR))) {
            if (EmberKitchens.isHotPotReady(level, pos) && EmberKitchens.hotPotPieces(level, pos, owner) > 0) {
                return pos.immutable();
            }
        }
        return null;
    }

    @Override
    public void start() {
        seated = false;
        quiet = 0;
        moveTimer = 0;
        biteTimer = BITE_TICKS;
        cushion = freeCushion();
        // Không có Đệm: mỗi com một góc quanh nồi.
        double angle = (companion.getUUID().getLeastSignificantBits() & 0xFFFF) / 65536.0 * Math.PI * 2.0;
        spot = Vec3.atBottomCenterOf(pot).add(Math.cos(angle) * 1.7, 0.0, Math.sin(angle) * 1.7);
        long now = companion.level().getGameTime();
        if (now >= nextTalk) {
            nextTalk = now + TALK_EVERY;
            companion.tellOwner(Component.translatable("soulfellow.hotpot." + companion.getRandom().nextInt(LINES)));
        }
    }

    private @Nullable Cushion freeCushion() {
        Cushion best = null;
        double bestDist = Double.MAX_VALUE;
        for (Cushion c : companion.level().getEntitiesOfClass(Cushion.class, new AABB(pot).inflate(SEAT_RANGE))) {
            double d = companion.distanceToSqr(c);
            if (c.isAlive() && !c.isVehicle() && d < bestDist) {
                bestDist = d;
                best = c;
            }
        }
        return best;
    }

    @Override
    public boolean canContinueToUse() {
        Player owner = companion.getOwnerPlayer();
        return pot != null && companion.level() instanceof ServerLevel level && free() && quiet < QUIET_TICKS
                && owner != null && owner.level() == level && owner.position().distanceTo(Vec3.atCenterOf(pot)) < OWNER_LEFT
                && EmberKitchens.isHotPotReady(level, pot);
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level) || pot == null) {
            return;
        }
        Player owner = companion.getOwnerPlayer();
        quiet = owner != null && EmberKitchens.hotPotPieces(level, pot, owner) + EmberKitchens.hotPotPieces(level, pot, companion) > 0
                ? 0 : quiet + 1;
        if (!settle()) {
            return;
        }
        Vec3 look = owner != null && companion.tickCount / 80 % 2 == 0 ? owner.getEyePosition() : Vec3.atCenterOf(pot);
        companion.getLookControl().setLookAt(look.x, look.y, look.z);
        if (--biteTimer <= 0) {
            biteTimer = BITE_TICKS + companion.getRandom().nextInt(30);
            eatOrDip(level);
        }
    }

    // Tới chỗ, ngồi xuống nếu có Đệm. Trả về true khi đã yên vị.
    private boolean settle() {
        if (seated) {
            if (companion.getVehicle() == cushion) {
                return true;
            }
            seated = false; // bị kéo đứng dậy: thôi ngồi, đứng ăn
            companion.setCampSeated(false);
            cushion = null;
        }
        if (cushion != null && (!cushion.isAlive() || cushion.isVehicle())) {
            cushion = freeCushion(); // có người ngồi mất
        }
        if (cushion != null) {
            if (companion.distanceToSqr(cushion) <= 2.25 && companion.startRiding(cushion)) {
                companion.getNavigation().stop();
                companion.playSound(SoundEvents.CUSHION_SIT, 1.0F, 1.0F);
                companion.setCampSeated(true);
                seated = true;
                return true;
            }
            walk(cushion.position());
            return false;
        }
        double toPot = companion.position().distanceTo(Vec3.atBottomCenterOf(pot));
        if (companion.distanceToSqr(spot) < 0.6 || toPot < REACH && companion.getNavigation().isDone()) {
            companion.getNavigation().stop();
            return true;
        }
        walk(spot);
        return false;
    }

    private void walk(Vec3 to) {
        if (--moveTimer <= 0) {
            moveTimer = 20;
            companion.getNavigation().moveTo(to.x, to.y, to.z, 1.0);
        }
    }

    private void eatOrDip(ServerLevel level) {
        if (!companion.getHunger().needsFood()) {
            return;
        }
        FoodProperties bite = EmberKitchens.eatFromHotPot(level, pot, companion);
        if (bite != null) {
            companion.getHunger().eat(bite);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            return;
        }
        if (EmberKitchens.hotPotPieces(level, pot, companion) >= OWN_PIECES) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (dippable(stack) && EmberKitchens.dipInHotPot(level, pot, companion, stack)) {
                bag.setChanged();
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                return;
            }
        }
        sliceSomething(level, bag);
    }

    // Đồ còn nguyên phải thái mới nhúng được: com có dao trong túi thì tự thái một món.
    private void sliceSomething(ServerLevel level, SimpleContainer bag) {
        ItemStack knife = CompanionCrafting.findStack(bag, s -> s.is(KNIVES));
        if (knife == null) {
            return;
        }
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty() || !dippable(stack)) {
                continue;
            }
            List<ItemStack> pieces = EmberKitchens.slice(level, stack);
            if (!pieces.isEmpty()) {
                pieces.forEach(piece -> CompanionCrafting.give(companion, piece));
                knife.hurtAndBreak(1, level, null, item -> { });
                bag.setChanged();
                companion.playSound(SoundEvents.PUMPKIN_CARVE, 0.5F, 1.4F);
                companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                return;
            }
        }
    }

    // Đồ ăn thường trong túi; không nhúng đồ quý hay đồ hại (Thịt thối, Mắt nhện...). Thịt gà sống thì nhúng chín là ăn được.
    private static boolean dippable(ItemStack stack) {
        return stack.has(DataComponents.FOOD) && !stack.is(Items.GOLDEN_APPLE) && !stack.is(Items.ENCHANTED_GOLDEN_APPLE)
                && !stack.is(Items.GOLDEN_CARROT) && !stack.is(Items.CHORUS_FRUIT)
                && (stack.is(Items.CHICKEN) || !CompanionEatGoal.isHarmful(stack));
    }

    @Override
    public void stop() {
        if (seated) {
            if (companion.getVehicle() instanceof Cushion) {
                companion.stopRiding();
            }
            companion.setCampSeated(false);
        }
        seated = false;
        cushion = null;
        pot = null;
        companion.getNavigation().stop();
    }
}
