package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.SoundType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.gameevent.GameEvent;
import net.minecraft.world.phys.AABB;
import net.minecraft.world.phys.Vec3;

// A5b3: máu thấp thì rút lui hồi sức như người chơi.
// 1. RETREAT: chạy xa khỏi đám địch (ưu tiên hướng về phía chủ).
// 2. Cách địch từ 6 block mà địch còn đuổi, túi có khối "đồ bỏ" (đất, đá cuội, đá sâu cuội, đá địa ngục, ván gỗ...):
//    CENTER đứng vào giữa ô -> SHELTER xây hộp kín quanh mình (4 phía x 2 tầng + mái).
//    Không có khối: HEAL ngay ngoài trời, địch lại gần 4 block thì chạy tiếp.
// 3. HEAL: ăn hồi máu (dùng CompanionEatGoal) tới khi máu từ 70%, hoặc hết cách hồi.
// 4. BREAK: phá các khối mình đã đặt, cất lại vào túi.
// 5. Chủ còn đang đánh nhau thì đánh tiếp; không thì bỏ mục tiêu, quay về gần chủ (CompanionFollowGoal lo).
public class CompanionRecoverGoal extends Goal {
    private enum Phase { RETREAT, CENTER, SHELTER, HEAL, BREAK }

    private static final double THREAT_SCAN = 10.0;
    private static final double SAFE_DIST = 6.0;
    private static final double CHASE_DIST = 16.0;
    private static final double REENGAGE_DIST = 4.0;
    private static final float RECOVERED = 0.7F;
    private static final double RUN_SPEED = 1.4;
    private static final int RETREAT_TIMEOUT = 100;
    private static final int CENTER_TIMEOUT = 20;
    private static final int PLACE_INTERVAL = 3;
    private static final int BREAK_INTERVAL = 4;
    private static final int GIVE_UP_TICKS = 1200;
    private static final int COOLDOWN = 100;

    private static final List<Item> FILLER = List.of(
            Items.DIRT, Items.COARSE_DIRT, Items.COBBLESTONE, Items.COBBLED_DEEPSLATE, Items.NETHERRACK,
            Items.STONE, Items.ANDESITE, Items.DIORITE, Items.GRANITE, Items.TUFF, Items.DEEPSLATE,
            Items.BLACKSTONE, Items.END_STONE);

    private final SoulfellowEntity companion;
    private final CompanionEatGoal eatGoal;
    private Phase phase = Phase.RETREAT;
    private int phaseTicks;
    private int totalTicks;
    private int actionTimer;
    private int cooldown;
    private boolean eatingNow;
    private Mob closestThreat;
    private BlockPos shelterCenter;
    private final List<BlockPos> placed = new ArrayList<>();

    public CompanionRecoverGoal(SoulfellowEntity companion, CompanionEatGoal eatGoal) {
        this.companion = companion;
        this.eatGoal = eatGoal;
        this.setFlags(EnumSet.of(Flag.MOVE, Flag.LOOK));
    }

    @Override
    public boolean canUse() {
        if (cooldown > 0) {
            cooldown--;
            return false;
        }
        if (companion.isQuarantined() || companion.isPassenger() || !(companion.level() instanceof ServerLevel)) {
            return false;
        }
        return isLowHealth() && nearestThreat(THREAT_SCAN) <= THREAT_SCAN;
    }

    // Ngưỡng rút theo tính cách; bị từ 3 con trở lên nhắm thì rút sớm hơn 10%.
    private boolean isLowHealth() {
        float threshold = CombatStyle.retreatHealth(companion.getTraits());
        if (countThreats(THREAT_SCAN) >= 3) {
            threshold += 0.1F;
        }
        return companion.getHealth() <= companion.getMaxHealth() * threshold;
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void start() {
        setPhase(Phase.RETREAT);
        totalTicks = 0;
        placed.clear();
        companion.getShieldControl().lowerForAttack();
    }

    @Override
    public boolean canContinueToUse() {
        return phase != null && totalTicks < GIVE_UP_TICKS && companion.isAlive();
    }

    @Override
    public void tick() {
        if (phase == null) {
            return;
        }
        totalTicks++;
        phaseTicks++;
        switch (phase) {
            case RETREAT -> tickRetreat();
            case CENTER -> tickCenter();
            case SHELTER -> tickShelter();
            case HEAL -> tickHeal();
            case BREAK -> tickBreak();
        }
    }

    @Override
    public void stop() {
        stopEating();
        companion.setSheltered(false);
        companion.getNavigation().stop();
        // Bị chen ngang lúc đang xây dở (vd. creeper tới khi hộp chưa kín): dỡ ngay để không bỏ lại khối.
        if (companion.level() instanceof ServerLevel level) {
            for (BlockPos pos : List.copyOf(placed)) {
                removeBlock(level, pos);
            }
        }
        placed.clear();
        shelterCenter = null;
        closestThreat = null;
        cooldown = COOLDOWN;
    }

    // ---------- Các bước ----------

    private void tickRetreat() {
        double dist = nearestThreat(CHASE_DIST);
        if (dist > CHASE_DIST) {
            setPhase(Phase.HEAL); // cắt đuôi được rồi: hồi ngoài trời
            return;
        }
        if (dist >= SAFE_DIST || phaseTicks >= RETREAT_TIMEOUT) {
            if (findFiller() >= 0) {
                setPhase(Phase.CENTER);
            } else if (dist >= SAFE_DIST) {
                setPhase(Phase.HEAL);
            } else {
                phase = null; // không thoát được, không có khối: đánh tiếp và trông vào đồ cấp cứu (A5b2)
            }
            return;
        }
        if (phaseTicks % 10 == 1 || companion.getNavigation().isDone()) {
            Vec3 escape = findEscape(closestThreat);
            if (escape != null) {
                companion.getNavigation().moveTo(escape.x, escape.y, escape.z, RUN_SPEED);
            }
        }
    }

    // Chọn chỗ xa con địch nhất trong vài điểm ngẫu nhiên; gần chủ thì cộng điểm.
    private Vec3 findEscape(Mob threat) {
        Player owner = companion.getOwnerPlayer();
        Vec3 best = null;
        double bestScore = -Double.MAX_VALUE;
        for (int i = 0; i < 10; i++) {
            Vec3 pos = DefaultRandomPos.getPosAway(companion, 12, 7, threat.position());
            if (pos == null) {
                continue;
            }
            double score = pos.distanceTo(threat.position());
            if (owner != null) {
                score -= 0.3 * pos.distanceTo(owner.position());
            }
            if (score > bestScore) {
                bestScore = score;
                best = pos;
            }
        }
        return best;
    }

    private void tickCenter() {
        if (shelterCenter == null) {
            shelterCenter = companion.blockPosition();
            companion.getNavigation().stop();
        }
        double cx = shelterCenter.getX() + 0.5;
        double cz = shelterCenter.getZ() + 0.5;
        double off = Math.abs(companion.getX() - cx) + Math.abs(companion.getZ() - cz);
        if (off < 0.15 || phaseTicks >= CENTER_TIMEOUT) {
            companion.getNavigation().stop();
            setPhase(Phase.SHELTER);
            return;
        }
        companion.getMoveControl().setWantedPosition(cx, shelterCenter.getY(), cz, 0.6);
    }

    // Đặt từng khối như người chơi: tường 4 phía (chân rồi đầu), xong mới tới mái.
    private void tickShelter() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (++actionTimer < PLACE_INTERVAL) {
            return;
        }
        actionTimer = 0;
        for (BlockPos pos : shelterPositions()) {
            if (!canPlaceAt(level, pos)) {
                continue;
            }
            int slot = findFiller();
            if (slot < 0) {
                break; // hết khối: hộp chưa kín thì vẫn hồi tạm
            }
            placeBlock(level, pos, slot);
            return; // mỗi lần một khối
        }
        // Chỉ coi là "trong hộp" khi kín cả 9 ô: quái không nhìn thấy mình, mình cũng không thấy quái.
        // Hở (hết khối, có con đứng chắn) thì hồi như ngoài trời: quái lại gần vẫn chạy tiếp.
        companion.setSheltered(isClosed(level));
        setPhase(Phase.HEAL);
    }

    private boolean isClosed(Level level) {
        for (BlockPos pos : shelterPositions()) {
            if (level.getBlockState(pos).canBeReplaced()) {
                return false;
            }
        }
        return true;
    }

    private List<BlockPos> shelterPositions() {
        List<BlockPos> list = new ArrayList<>();
        BlockPos feet = shelterCenter;
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            list.add(feet.relative(dir));
        }
        for (Direction dir : Direction.Plane.HORIZONTAL) {
            list.add(feet.above().relative(dir));
        }
        list.add(feet.above(2));
        return list;
    }

    private void tickHeal() {
        boolean sheltered = companion.isSheltered();
        // Hồi ngoài trời mà địch lại gần: chạy tiếp.
        if (!sheltered && nearestThreat(REENGAGE_DIST) <= REENGAGE_DIST) {
            stopEating();
            setPhase(Phase.RETREAT);
            return;
        }
        if (companion.getHealth() >= companion.getMaxHealth() * RECOVERED || !canStillHeal()) {
            stopEating();
            companion.setSheltered(false);
            setPhase(Phase.BREAK);
            return;
        }
        // Tự lái CompanionEatGoal (hai goal cùng giữ MOVE nên nó không tự chạy được lúc này).
        if (!eatingNow) {
            if (eatGoal.canUse()) {
                eatGoal.start();
                eatingNow = true;
            }
        } else if (eatGoal.canContinueToUse()) {
            eatGoal.tick();
        } else {
            stopEating();
        }
        Player owner = companion.getOwnerPlayer();
        if (owner != null && !eatingNow) {
            companion.getLookControl().setLookAt(owner, 10.0F, companion.getMaxHeadXRot());
        }
    }

    // Còn cách hồi máu: đang ăn, còn đồ ăn trong túi, đủ no để tự hồi (>= 18), hoặc đang có hiệu ứng hồi.
    private boolean canStillHeal() {
        if (eatingNow || companion.getHunger().getFoodLevel() >= 18) {
            return true;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (CompanionEatGoal.isEverydayFood(bag.getItem(i))) {
                return true;
            }
        }
        return companion.hasEffect(net.minecraft.world.effect.MobEffects.REGENERATION);
    }

    private void tickBreak() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (!placed.isEmpty()) {
            if (++actionTimer < BREAK_INTERVAL) {
                return;
            }
            actionTimer = 0;
            // Phá mái trước, rồi tường.
            BlockPos pos = placed.remove(placed.size() - 1);
            removeBlock(level, pos);
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            return;
        }
        // Ra khỏi hộp: chủ còn đánh nhau thì đánh tiếp, không thì về với chủ.
        if (!ownerFighting()) {
            companion.setTarget(null);
        }
        phase = null;
    }

    // ---------- Đặt / phá khối ----------

    private boolean canPlaceAt(Level level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        if (!state.canBeReplaced()) {
            return false; // đã có khối sẵn: coi như tường
        }
        return level.getEntitiesOfClass(LivingEntity.class, new AABB(pos)).isEmpty();
    }

    private void placeBlock(ServerLevel level, BlockPos pos, int slot) {
        ItemStack stack = companion.getBag().getItem(slot);
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return;
        }
        BlockState state = blockItem.getBlock().defaultBlockState();
        if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
            return;
        }
        stack.shrink(1);
        placed.add(pos.immutable());
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        level.gameEvent(companion, GameEvent.BLOCK_PLACE, pos);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
    }

    // Chỉ phá đúng khối mình đặt (người chơi có thể đã đổi); lấy lại vào túi, đầy túi thì rơi xuống.
    private void removeBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Item item = state.getBlock().asItem();
        if (!FILLER.contains(item) && !new ItemStack(item).is(ItemTags.PLANKS)) {
            return;
        }
        if (level.destroyBlock(pos, false, companion)) {
            ItemStack left = companion.getBag().addItem(new ItemStack(item));
            if (!left.isEmpty()) {
                companion.spawnAtLocation(level, left);
            }
        }
    }

    // Ô túi có khối đồ bỏ (ưu tiên đá/đất trước, ván gỗ sau).
    private int findFiller() {
        SimpleContainer bag = companion.getBag();
        int planks = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            if (FILLER.contains(stack.getItem())) {
                return i;
            }
            if (planks < 0 && stack.is(ItemTags.PLANKS)) {
                planks = i;
            }
        }
        return planks;
    }

    // ---------- Địch và chủ ----------

    private boolean isThreat(Mob mob, LivingEntity target, Player owner) {
        return mob != companion && mob.isAlive() && !RangedCombat.isFriendly(companion, mob)
                && (mob == target || mob.getTarget() == companion || (owner != null && mob.getTarget() == owner));
    }

    private double nearestThreat(double radius) {
        Player owner = companion.getOwnerPlayer();
        LivingEntity target = companion.getTarget();
        double best = Double.MAX_VALUE;
        closestThreat = null;
        for (Mob mob : companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(radius),
                m -> isThreat(m, target, owner))) {
            double dist = companion.distanceTo(mob);
            if (dist < best) {
                best = dist;
                closestThreat = mob;
            }
        }
        return best;
    }

    private int countThreats(double radius) {
        Player owner = companion.getOwnerPlayer();
        LivingEntity target = companion.getTarget();
        return companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(radius),
                m -> isThreat(m, target, owner)).size();
    }

    // Chủ còn đang đánh nhau: vừa đánh trúng con nào trong 5 giây, bị con nào đánh gần đây, hoặc có con đang nhắm chủ.
    private boolean ownerFighting() {
        Player owner = companion.getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        LivingEntity hit = owner.getLastHurtMob();
        if (hit != null && hit.isAlive() && owner.tickCount - owner.getLastHurtMobTimestamp() < 100) {
            return true;
        }
        LivingEntity by = owner.getLastHurtByMob();
        if (by != null && by.isAlive()) {
            return true;
        }
        return !owner.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(16.0),
                m -> m.isAlive() && m.getTarget() == owner).isEmpty();
    }

    // ---------- Tiện ích ----------

    private void setPhase(Phase next) {
        phase = next;
        phaseTicks = 0;
        actionTimer = 0;
    }

    private void stopEating() {
        if (eatingNow) {
            eatGoal.stop();
            eatingNow = false;
        }
    }
}
