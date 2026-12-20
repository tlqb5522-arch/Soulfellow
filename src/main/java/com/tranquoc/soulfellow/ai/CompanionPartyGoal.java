package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.compat.DelightCooking;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProfession;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.EnumSet;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Một bạn đồng hành trong tiệc (CompanionParty): tới chỗ quanh Lửa trại, ăn một phần món tiệc, uống, nâng cốc, nhảy.
// Đầu bếp thêm: mở tiệc, bày món tiệc, chia đồ uống (và Bát để múc), mời chủ một cốc, chào kết thúc.
public class CompanionPartyGoal extends Goal {
    private static final double PARTY_RANGE = 48.0;
    private static final int MILD_DRINKS = 2;
    private static final int REAL_DRINKS = 4;
    private static final int SLEEP_TICKS = 1200;

    private final SoulfellowEntity companion;
    private CompanionParty.Party party;
    private int checkCooldown;
    private Vec3 spot;
    private int moveTimer;
    private int actionTimer;
    private boolean ate;
    private int drinks;
    private boolean toasted;
    private boolean saidDrunk;
    private long sleepUntil;
    private boolean feastTried;
    // đang ăn / uống
    private boolean using;
    private boolean usingDrink;
    private int bagSlot = -1;
    private ItemStack storedMainHand = ItemStack.EMPTY;

    public CompanionPartyGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK, Flag.JUMP));
    }

    @Override
    public boolean canUse() {
        if (--checkCooldown > 0) {
            return false;
        }
        checkCooldown = 20;
        if (!(companion.level() instanceof ServerLevel level)) {
            return false;
        }
        CompanionParty.Party current = CompanionParty.of(companion);
        if (current == null) {
            CompanionParty.Party left = CompanionParty.takeUncleaned(companion, level);
            if (left != null && CompanionParty.cleanUp(left, companion, level)) {
                companion.tellOwner(Component.translatable("soulfellow.party.cleanup"));
            }
        }
        if (current == null && companion.getProfession() == CompanionProfession.COOK) {
            current = CompanionParty.tryStart(companion, level);
        }
        if (current == null || !current.guests.contains(companion.getUUID()) || !fit(current, level)) {
            return false;
        }
        if (party != current) {
            // tiệc mới: làm lại từ đầu
            ate = false;
            drinks = 0;
            toasted = false;
            saidDrunk = false;
            feastTried = false;
            sleepUntil = 0L;
        }
        party = current;
        return true;
    }

    private boolean fit(CompanionParty.Party p, ServerLevel level) {
        return level.dimension() == p.dimension && level.getGameTime() <= p.end && !companion.isDowned()
                && !companion.isQuarantined() && companion.getTarget() == null && !companion.isInWater()
                && companion.distanceToSqr(Vec3.atCenterOf(p.center)) < PARTY_RANGE * PARTY_RANGE;
    }

    @Override
    public boolean canContinueToUse() {
        return party != null && companion.level() instanceof ServerLevel level && fit(party, level)
                && CompanionParty.of(companion) == party;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        // Chỗ đứng quanh Lửa trại: mỗi người một góc, cách lửa chừng 3 khối.
        double angle = (companion.getUUID().getLeastSignificantBits() & 0xFFFF) / 65536.0 * Math.PI * 2.0;
        spot = Vec3.atBottomCenterOf(party.center).add(Math.cos(angle) * 3.0, 0.0, Math.sin(angle) * 3.0);
        moveTimer = 0;
        actionTimer = 100 + companion.getRandom().nextInt(200);
    }

    @Override
    public void tick() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (using) {
            if (!companion.isUsingItem()) {
                finishUse(level);
            }
            return;
        }
        if (sleepUntil > 0L) {
            if (level.getGameTime() < sleepUntil) {
                companion.getNavigation().stop();
                return;
            }
            sleepUntil = 0L;
            companion.setResting(false);
        }
        boolean cook = party.cook.equals(companion.getUUID());
        if (cook) {
            hostDuties(level);
        }
        // Tới chỗ đứng
        if (companion.distanceToSqr(spot) > 2.0 * 2.0) {
            if (--moveTimer <= 0) {
                moveTimer = 40;
                companion.getNavigation().moveTo(spot.x, spot.y, spot.z, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        Player owner = companion.getOwnerPlayer();
        Vec3 look = owner != null && owner.distanceToSqr(companion) < 6.0 * 6.0 ? owner.getEyePosition()
                : Vec3.atCenterOf(party.center);
        companion.getLookControl().setLookAt(look.x, look.y, look.z);
        if (--actionTimer > 0) {
            return;
        }
        actionTimer = 300 + companion.getRandom().nextInt(300);
        nextAction(level);
    }

    // ---------- Việc trong tiệc ----------

    private void nextAction(ServerLevel level) {
        // 1. Ăn một phần món tiệc
        if (!ate && party.feast != null && DelightCooking.isFeastBlock(level.getBlockState(party.feast))) {
            BlockState feast = level.getBlockState(party.feast);
            ItemStack serving = DelightCooking.servingFor(feast);
            if (companion.distanceToSqr(Vec3.atCenterOf(party.feast)) > 3.0 * 3.0) {
                companion.getNavigation().moveTo(party.feast.getX() + 0.5, party.feast.getY(), party.feast.getZ() + 0.5, 1.0);
                actionTimer = 60; // tới nơi rồi thử lại
                return;
            }
            ate = true;
            if (!serving.isEmpty() && DelightCooking.serveOne(companion, level, party.feast)) {
                int slot = findSlot(s -> ItemStack.isSameItem(s, serving));
                if (slot >= 0) {
                    startUse(slot, false);
                    return;
                }
            }
        }
        // 2. Uống
        int maxDrinks = party.realDrunk() ? REAL_DRINKS : MILD_DRINKS;
        if (drinks < maxDrinks) {
            int slot = findSlot(CompanionParty::isPartyDrink);
            if (slot >= 0) {
                if (drinks == 0 && !toasted) {
                    toasted = true;
                    companion.tellOwner(toast());
                }
                startUse(slot, true);
                return;
            }
        }
        // 3. Nhảy
        companion.getJumpControl().jump();
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        if (!toasted) {
            toasted = true;
            companion.tellOwner(toast());
        }
    }

    // Nâng cốc: nửa câu chung, nửa câu riêng của dịp.
    private Component toast() {
        if (companion.getRandom().nextBoolean()) {
            return Component.translatable("soulfellow.party.toast." + party.occasion() + "." + companion.getRandom().nextInt(3));
        }
        return Component.translatable("soulfellow.party.toast." + companion.getRandom().nextInt(4));
    }

    private int findSlot(java.util.function.Predicate<ItemStack> match) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty() && match.test(bag.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    private void startUse(int slot, boolean drink) {
        SimpleContainer bag = companion.getBag();
        ItemStack item = bag.getItem(slot);
        storedMainHand = companion.getMainHandItem();
        bag.setItem(slot, storedMainHand);
        companion.setItemSlot(EquipmentSlot.MAINHAND, item);
        companion.startUsingItem(InteractionHand.MAIN_HAND);
        companion.setEating(true);
        bagSlot = slot;
        using = true;
        usingDrink = drink;
    }

    // Ăn / uống xong: trả vũ khí lên tay, cốc / bát vào túi; xét say.
    private void finishUse(ServerLevel level) {
        restoreHand(level);
        if (!usingDrink) {
            return;
        }
        drinks++;
        if (!party.realDrunk()) {
            CompanionParty.capTipsy(companion);
            return;
        }
        int tipsy = CompanionParty.tipsyLevel(companion);
        if (tipsy >= 3) {
            companion.tellOwner(Component.translatable("soulfellow.party.passed_out"));
            companion.setResting(true);
            sleepUntil = level.getGameTime() + SLEEP_TICKS;
        } else if (tipsy >= 1 && !saidDrunk) {
            saidDrunk = true;
            companion.tellOwner(Component.translatable("soulfellow.party.drunk." + companion.getRandom().nextInt(3)));
        }
    }

    private void restoreHand(ServerLevel level) {
        using = false;
        if (companion.isUsingItem() && companion.getUsedItemHand() == InteractionHand.MAIN_HAND) {
            companion.stopUsingItem();
        }
        companion.setEating(false);
        SimpleContainer bag = companion.getBag();
        ItemStack inHand = companion.getMainHandItem();
        if (bagSlot >= 0 && bag.getItem(bagSlot) == storedMainHand) {
            bag.setItem(bagSlot, inHand);
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        } else if (!inHand.isEmpty()) {
            companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ItemStack left = bag.addItem(inHand);
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
        bagSlot = -1;
        storedMainHand = ItemStack.EMPTY;
    }

    // ---------- Đầu bếp ----------

    private void hostDuties(ServerLevel level) {
        if (!feastTried) {
            feastTried = true;
            placeFeast(level);
        }
        if (!party.drinksShared) {
            party.drinksShared = true;
            shareDrinks(level);
        }
        Player owner = companion.getOwnerPlayer();
        if (!party.ownerServed && owner != null && owner.distanceToSqr(Vec3.atCenterOf(party.center)) < 5.0 * 5.0) {
            party.ownerServed = true;
            ItemStack drink = CompanionParty.takeDrink(companion, level);
            if (!drink.isEmpty()) {
                Component name = drink.getHoverName(); // lấy tên trước: add() làm stack rỗng
                if (!owner.getInventory().add(drink)) {
                    Block.popResource(level, owner.blockPosition(), drink);
                }
                companion.tellOwner(Component.translatable("soulfellow.party.offer_owner", name));
            }
        }
    }

    // Bày món tiệc (khối) cạnh Lửa trại, lấy trong túi hoặc rương nhà.
    private void placeFeast(ServerLevel level) {
        ItemStack item = CompanionParty.takeFeast(companion, level, party);
        if (item.isEmpty() || !(item.getItem() instanceof net.minecraft.world.item.BlockItem blockItem)) {
            companion.tellOwner(Component.translatable("soulfellow.party.no_feast"));
            return;
        }
        BlockState state = blockItem.getBlock().defaultBlockState();
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            for (int dist = 2; dist <= 3; dist++) {
                BlockPos pos = party.center.relative(dir, dist);
                for (int dy = -1; dy <= 1; dy++) {
                    BlockPos at = pos.above(dy);
                    if (level.getBlockState(at).isAir() && level.getBlockState(at.below()).isFaceSturdy(level, at.below(), Direction.UP)
                            && BlockBreaking.mayPlace(companion, level, at, state)) {
                        level.setBlock(at, state, 3);
                        com.tranquoc.soulfellow.mc.McSounds.woodPlace(level, at, SoundSource.BLOCKS, 1.0F, 1.0F);
                        party.feast = at.immutable();
                        companion.tellOwner(Component.translatable("soulfellow.party.feast", item.getHoverName()));
                        return;
                    }
                }
            }
        }
        CompanionCrafting.give(companion, item); // không có chỗ đặt: cất lại
    }

    // Mỗi khách một cốc (thắng trận: hai cốc), kèm cái Bát / vật chứa để múc món tiệc.
    private void shareDrinks(ServerLevel level) {
        ItemStack container = party.feast != null ? DelightCooking.containerFor(level.getBlockState(party.feast)) : ItemStack.EMPTY;
        int each = party.realDrunk() ? REAL_DRINKS : MILD_DRINKS;
        int given = 0;
        for (java.util.UUID id : party.guests) {
            Entity entity = level.getEntity(id);
            if (!(entity instanceof SoulfellowEntity guest)) {
                continue;
            }
            for (int i = 0; i < each; i++) {
                ItemStack drink = CompanionParty.takeDrink(companion, level);
                if (drink.isEmpty()) {
                    break;
                }
                CompanionCrafting.give(guest, drink);
                given++;
            }
            if (!container.isEmpty() && CompanionCrafting.count(guest.getBag(), s -> ItemStack.isSameItem(s, container)) == 0) {
                ItemStack bowl = CompanionParty.take(companion, level, s -> ItemStack.isSameItem(s, container));
                if (!bowl.isEmpty()) {
                    CompanionCrafting.give(guest, bowl);
                }
            }
        }
        if (given == 0) {
            companion.tellOwner(Component.translatable("soulfellow.party.no_drinks"));
        }
    }

    @Override
    public void stop() {
        if (companion.level() instanceof ServerLevel level) {
            if (using) {
                restoreHand(level);
            }
            if (party != null && party.cook.equals(companion.getUUID()) && level.getGameTime() > party.end && !party.closed) {
                party.closed = true;
                companion.tellOwner(Component.translatable("soulfellow.party.end." + party.occasion()));
                if (CompanionParty.cleanUp(party, companion, level)) {
                    companion.tellOwner(Component.translatable("soulfellow.party.cleanup"));
                }
                CompanionParty.end(party);
            }
        }
        if (sleepUntil > 0L) {
            sleepUntil = 0L;
            companion.setResting(false);
        }
        companion.getNavigation().stop();
    }
}
