package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionCrafting;
import com.tranquoc.soulfellow.entity.CompanionProgression;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.function.Predicate;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.phys.Vec3;

// Chia đồ trong nhóm (khi một chủ có từ 2 com), như người chơi ném đồ cho bạn đang thiếu:
//   1. Đá cuội (khối xây chòi): com không phải Thợ xây đưa phần trên BLOCK_KEEP cho Thợ xây tới khi đủ roles.builderBlockStock;
//   2. công cụ thừa: Cuốc chim, Rìu, Xẻng không phải cái tốt nhất của người đưa, cho com chưa có loại đó hoặc có cái kém hơn
//      (thường là com có trước đưa cho com mới gọi ra);
//   3. Đồng: phần dư so với đồ của chính mình, cho com còn thiếu Đồng làm đồ;
//   4. Sắt: 1 thỏi cho com chưa có Khiên (người đưa giữ 1 nếu chính mình chưa có Khiên).
// Ban ngày, yên (không đánh, quanh không có quái), người nhận trong 24 khối. Tới gần, nhìn, ném từng phần như bấm Q.
// Đồ ném ra được các com khác trong nhóm ghi nhớ là "không phải của mình" để chỉ người nhận nhặt.
public class CompanionShareGoal extends Goal {
    private static final int CHECK_INTERVAL = 40;
    private static final double RECEIVER_RANGE = 24.0;
    private static final double GIVE_RANGE = 2.5;
    private static final double ENEMY_SCAN = 8.0;
    private static final int TOSS_INTERVAL = 8;
    private static final int PICKUP_DELAY = 20;
    private static final int TIMEOUT = 300;
    private static final int COOLDOWN = 1200;          // sau một lần chia, 1 phút sau mới xét tiếp
    public static final int BLOCK_KEEP = 16;           // người đưa giữ lại chừng này Đá cuội

    private static final BlockState STONE = Blocks.STONE.defaultBlockState();
    private static final BlockState LOG = Blocks.OAK_LOG.defaultBlockState();
    private static final BlockState DIRT = Blocks.DIRT.defaultBlockState();

    // Một lần đưa: ô trong túi người đưa, số lượng (công cụ: 1), người nhận.
    public record Offer(SoulfellowEntity to, int slot, int amount, boolean ingot) {
    }

    private final SoulfellowEntity companion;
    private SoulfellowEntity receiver;
    private int checkTimer;
    private int cooldown;
    private int ticks;
    private int tossTimer;
    private boolean gaveAny;

    public CompanionShareGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    // ---------- Chia gì cho ai ----------

    // Lần đưa tiếp theo của giver cho một com trong nhóm, null nếu không có gì để đưa.
    public static Offer nextOffer(SoulfellowEntity giver, List<SoulfellowEntity> team) {
        for (SoulfellowEntity to : team) {
            if (to == giver || to.isDowned()) {
                continue;
            }
            Offer offer = offerTo(giver, to);
            if (offer != null) {
                return offer;
            }
        }
        return null;
    }

    public static Offer offerTo(SoulfellowEntity giver, SoulfellowEntity to) {
        SimpleContainer bag = giver.getBag();
        // 1. Đá cuội cho Thợ xây
        if (to.getRole() == CompanionRole.BUILDER && giver.getRole() != CompanionRole.BUILDER) {
            int need = SoulfellowConfig.get().roles.builderBlockStock
                    - CompanionCrafting.count(to.getBag(), CompanionShelterGoal.BUILD_BLOCK);
            int spare = CompanionCrafting.count(bag, CompanionShelterGoal.BUILD_BLOCK) - BLOCK_KEEP;
            int slot = findSlot(bag, CompanionShelterGoal.BUILD_BLOCK);
            if (need > 0 && spare > 0 && slot >= 0) {
                return new Offer(to, slot, Math.min(Math.min(need, spare), bag.getItem(slot).getCount()), false);
            }
        }
        // 2. Công cụ thừa
        for (int slot = 0; slot < bag.getContainerSize(); slot++) {
            ItemStack stack = bag.getItem(slot);
            BlockState test = toolTest(stack);
            if (test == null) {
                continue;
            }
            float speed = stack.getDestroySpeed(test);
            Predicate<ItemStack> sameKind = s -> toolTest(s) == test;
            if (isSpareTool(giver, slot, stack, test, sameKind) && bestSpeed(to, test, sameKind) < speed) {
                return new Offer(to, slot, 1, false);
            }
        }
        // 3. Đồng
        int copper = copperToGive(giver, to);
        int copperSlot = findSlot(bag, s -> s.is(Items.COPPER_INGOT));
        if (copper > 0 && copperSlot >= 0) {
            return new Offer(to, copperSlot, Math.min(copper, bag.getItem(copperSlot).getCount()), true);
        }
        // 4. Sắt cho Khiên
        int ironSlot = findSlot(bag, s -> s.is(Items.IRON_INGOT));
        if (ironToGive(giver, to) > 0 && ironSlot >= 0) {
            return new Offer(to, ironSlot, 1, true);
        }
        return null;
    }

    // Loại công cụ và khối dùng để so độ tốt: Cuốc chim (Đá), Rìu (Khúc gỗ), Xẻng (Đất). null nếu không phải công cụ.
    private static BlockState toolTest(ItemStack stack) {
        if (stack.is(ItemTags.PICKAXES)) {
            return STONE;
        }
        if (stack.is(ItemTags.AXES)) {
            return LOG;
        }
        if (stack.is(ItemTags.SHOVELS)) {
            return DIRT;
        }
        return null;
    }

    // Công cụ thừa: kém hơn cái tốt nhất cùng loại của người đưa, hoặc trùng cái tốt nhất mà không phải cái đầu tiên.
    private static boolean isSpareTool(SoulfellowEntity giver, int slot, ItemStack stack, BlockState test,
                                       Predicate<ItemStack> sameKind) {
        float speed = stack.getDestroySpeed(test);
        float best = bestSpeed(giver, test, sameKind);
        if (speed < best) {
            return true;
        }
        // Cùng tốt nhất: giữ cái trên tay; trong túi thì giữ cái đầu tiên.
        if (sameKind.test(giver.getMainHandItem()) && giver.getMainHandItem().getDestroySpeed(test) >= speed) {
            return true;
        }
        SimpleContainer bag = giver.getBag();
        for (int i = 0; i < slot; i++) {
            ItemStack other = bag.getItem(i);
            if (sameKind.test(other) && other.getDestroySpeed(test) >= speed) {
                return true;
            }
        }
        return false;
    }

    private static float bestSpeed(SoulfellowEntity companion, BlockState test, Predicate<ItemStack> sameKind) {
        float best = 0.0F;
        List<ItemStack> items = new ArrayList<>();
        items.add(companion.getMainHandItem());
        items.add(companion.getOffhandItem());
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            items.add(bag.getItem(i));
        }
        for (ItemStack stack : items) {
            if (sameKind.test(stack)) {
                best = Math.max(best, stack.getDestroySpeed(test));
            }
        }
        return best;
    }

    private static int findSlot(SimpleContainer bag, Predicate<ItemStack> match) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty() && match.test(bag.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    // Đồng đưa được: phần dư của người đưa, không quá phần người nhận còn thiếu.
    public static int copperToGive(SoulfellowEntity giver, SoulfellowEntity to) {
        int spare = CompanionCrafting.count(giver.getBag(), s -> s.is(Items.COPPER_INGOT))
                - CompanionProgression.copperNeeded(giver);
        return Math.max(0, Math.min(spare, CompanionProgression.copperShort(to)));
    }

    // Sắt cho Khiên của người nhận (0 hoặc 1).
    public static int ironToGive(SoulfellowEntity giver, SoulfellowEntity to) {
        if (CompanionProgression.hasShield(to)
                || CompanionCrafting.count(to.getBag(), s -> s.is(Items.IRON_INGOT)) > 0) {
            return 0;
        }
        int keep = CompanionProgression.hasShield(giver) ? 0 : 1;
        return CompanionCrafting.count(giver.getBag(), s -> s.is(Items.IRON_INGOT)) > keep ? 1 : 0;
    }

    // ---------- Goal ----------

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
        }
        if (++checkTimer < CHECK_INTERVAL || cooldown > 0) {
            return false;
        }
        checkTimer = 0;
        if (companion.getTeamSize() < 2 || companion.isNightTime() || !isCalm()) {
            return false;
        }
        Offer offer = nextOffer(companion, nearTeam());
        if (offer == null) {
            return false;
        }
        receiver = offer.to();
        return true;
    }

    private List<SoulfellowEntity> nearTeam() {
        List<SoulfellowEntity> list = new ArrayList<>();
        for (SoulfellowEntity member : CompanionRoles.team(companion)) {
            if (member.distanceToSqr(companion) <= RECEIVER_RANGE * RECEIVER_RANGE) {
                list.add(member);
            }
        }
        return list;
    }

    private boolean isCalm() {
        if (companion.getCommand() != Command.FOLLOW || companion.getTarget() != null || companion.isImmobilized()
                || companion.isFortified() || companion.isSheltered() || companion.isQuarantined()
                || companion.isDowned() || companion.isSleeping()) {
            return false;
        }
        return companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(ENEMY_SCAN),
                m -> m instanceof Enemy && m.isAlive()).isEmpty();
    }

    @Override
    public void start() {
        ticks = 0;
        tossTimer = 0;
        gaveAny = false;
        companion.getNavigation().moveTo(receiver, 1.0);
    }

    @Override
    public boolean canContinueToUse() {
        return receiver != null && receiver.isAlive() && !receiver.isDowned() && receiver.level() == companion.level()
                && ticks < TIMEOUT && companion.getTarget() == null && !companion.isImmobilized()
                && offerTo(companion, receiver) != null;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        companion.getLookControl().setLookAt(receiver, 30.0F, 30.0F);
        if (companion.distanceToSqr(receiver) > GIVE_RANGE * GIVE_RANGE || !companion.hasLineOfSight(receiver)) {
            if (ticks % 10 == 0) {
                companion.getNavigation().moveTo(receiver, 1.0);
            }
            return;
        }
        companion.getNavigation().stop();
        if (++tossTimer < TOSS_INTERVAL || !(companion.level() instanceof ServerLevel level)) {
            return;
        }
        tossTimer = 0;
        Offer offer = offerTo(companion, receiver);
        if (offer == null) {
            return;
        }
        ItemStack given = companion.getBag().removeItem(offer.slot(), offer.amount());
        if (given.isEmpty()) {
            return;
        }
        companion.tellOwner(Component.translatable("soulfellow.share.give", given.getHoverName(), receiver.getDisplayName()));
        toss(level, given);
        if (offer.ingot()) {
            receiver.resetShareWait(); // Thợ xây vừa được chia thỏi: chờ tiếp, chưa tự đi đào
        }
        gaveAny = true;
    }

    private void toss(ServerLevel level, ItemStack stack) {
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        double y = companion.getEyeY() - 0.3;
        ItemEntity item = new ItemEntity(level, companion.getX(), y, companion.getZ(), stack);
        Vec3 dir = receiver.position().subtract(companion.getX(), y, companion.getZ()).multiply(1.0, 0.0, 1.0).normalize();
        item.setDeltaMovement(dir.x * 0.3, 0.2, dir.z * 0.3);
        item.setThrower(companion);
        item.setPickUpDelay(PICKUP_DELAY);
        level.addFreshEntity(item);
        for (SoulfellowEntity member : CompanionRoles.team(companion)) {
            if (member != receiver) {
                member.rememberDropped(item.getUUID()); // chỉ người nhận nhặt
            }
        }
    }

    @Override
    public void stop() {
        companion.getNavigation().stop();
        if (gaveAny) {
            cooldown = COOLDOWN;
        }
        receiver = null;
    }
}
