package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CompanionPickup;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.task.RecoverTask;
import com.tranquoc.soulfellow.task.TaskTypes;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.sounds.SoundSource;
import net.minecraft.tags.EntityTypeTags;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.ai.util.DefaultRandomPos;
import net.minecraft.world.entity.monster.Creeper;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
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
// 4. BREAK: phá khối như người chơi — lấy công cụ hợp nhất trong túi lên tay (cuốc / xẻng / rìu),
//    thời gian phá theo độ cứng của khối và công cụ (tay không phá Đá cuội rất lâu và không được khối),
//    có vết nứt, tiếng gõ, công cụ mòn.
//    - Còn quái quanh đây: chỉ mở một lối (ô chân + ô đầu ở phía con quái gần nhất) để ra đánh tiếp.
//    - Hết quái: dỡ hết phần còn lại (mái trước, rồi tường). Dở dang thì nhớ lại, lúc yên mới quay về dọn.
// 5. Chủ còn đang đánh nhau thì đánh tiếp; không thì bỏ mục tiêu, quay về gần chủ (CompanionFollowGoal lo).
// A5b4: hồi xong mà quái còn quanh hộp thì đánh từ trong hộp như người chơi (thế "cố thủ", CompanionFortGoal giữ):
//    - Có creeper gần: giữ hộp kín, chờ nó đi (creeper tới sát lúc đang mở cửa sổ thì lấp lại).
//    - Có xương (skeleton...): mở ô dưới phía nó và đào ô dưới chân để thụt xuống — chỉ lộ cái đầu sát đất,
//      tên khó trúng, quái phải lại gần; quái tới gần thì nhảy lên lấp hố rồi đánh qua ô đó.
//    - Chỉ có quái cận chiến: mở ô trên (ngang đầu) phía con gần nhất, đứng trong hộp đánh qua đó.
//    Cố thủ thì cận chiến / bắn cung không rời chỗ (như lệnh Đứng yên). Hết quái thì lấp hố, dỡ hộp, đi tiếp.
public class CompanionRecoverGoal extends Goal {
    private enum Phase { RETREAT, CENTER, SHELTER, HEAL, WAIT, OPEN, BREAK }

    private static final double THREAT_SCAN = 10.0;
    private static final double SAFE_DIST = 6.0;
    private static final double CHASE_DIST = 16.0;
    private static final double REENGAGE_DIST = 4.0;
    private static final float RECOVERED = 0.7F;
    private static final double RUN_SPEED = 1.4;
    private static final int RETREAT_TIMEOUT = 100;
    private static final int CENTER_TIMEOUT = 20;
    private static final int PLACE_INTERVAL = 3;
    private static final int BREAK_PAUSE = 4;          // nghỉ giữa hai khối (tick)
    private static final double REACH = 4.5;           // tầm với như người chơi
    private static final double CLEANUP_RANGE = 24.0;  // xa hộp hơn thế thì bỏ, không quay về dọn
    private static final int CLEANUP_TIMEOUT = 600;
    private static final double CREEPER_WAIT = 10.0;   // creeper trong tầm này: giữ hộp kín
    private static final double CREEPER_SEAL = 6.0;    // đang cố thủ mà creeper tới gần thế: lấp cửa sổ
    private static final double LURE_DIST = 3.5;       // quái tới gần thế thì nhảy lên lấp hố
    private static final int GIVE_UP_TICKS = 1200;
    private static final int COOLDOWN = 100;

    private final SoulfellowEntity companion;
    private final CompanionEatGoal eatGoal;
    private Phase phase = Phase.RETREAT;
    private int phaseTicks;
    private int totalTicks;
    private int actionTimer;
    private int cooldown;
    private boolean eatingNow;
    private Mob closestThreat;
    // Khối mình đã đặt và chưa dỡ. Giữ lại sau khi goal dừng để lúc yên quay về dọn.
    private boolean cleanup;           // đang quay lại dọn hộp cũ (không phải rút lui)
    private BlockPos breaking;         // khối đang phá
    private int breakProgress;
    private int breakNeeded;
    private int toolSlot = -1;         // ô túi đã đổi công cụ lên tay (-1: không đổi)
    private ItemStack storedMainHand = ItemStack.EMPTY;
    // A5b4: cố thủ.
    private BlockPos digPos;           // ô dưới chân định đào (đang trong bước OPEN)

    // Khối đã đặt, tâm hộp, cửa sổ, hố: giữ trong Task (task/RecoverTask) để lưu cùng com, thoát game vào lại vẫn dọn.
    private RecoverTask t() {
        return companion.tasks().getOrCreate(TaskTypes.RECOVER);
    }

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
        boolean threatened = nearestThreat(THREAT_SCAN) <= THREAT_SCAN;
        if (companion.isFortified()) {
            // Đang cố thủ: CompanionFortGoal lo. Chỉ chen vào khi máu thấp lại (lấp cửa sổ, hồi tiếp).
            if (isLowHealth() && threatened) {
                cleanup = false;
                return true;
            }
            return false;
        }
        if ((isLowHealth() || insideShelter()) && threatened) {
            cleanup = false;
            return true;
        }
        // Hộp cũ còn khối: hết quái, không đang đánh ai thì quay về dọn.
        if (!t().placed.isEmpty() && !threatened && companion.getTarget() == null) {
            if (companion.distanceToSqr(Vec3.atCenterOf(t().placed.get(t().placed.size() - 1))) > CLEANUP_RANGE * CLEANUP_RANGE) {
                t().placed.clear(); // đi xa rồi: để lại, như người chơi bỏ hộp đất
                t().shelterCenter = null;
                return false;
            }
            cleanup = true;
            return true;
        }
        return false;
    }

    // Ngưỡng rút theo tính cách; bị từ 3 con trở lên nhắm thì rút sớm hơn 10%.
    private boolean isLowHealth() {
        float threshold = CombatStyle.retreatHealth(companion);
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
        totalTicks = 0;
        companion.getShieldControl().lowerForAttack();
        if (cleanup) {
            t().dugPos = null;
            setPhase(Phase.BREAK);
            return;
        }
        // Đang ở trong hộp (cố thủ hoặc vừa lấp cửa sổ vì creeper): lấp chỗ hở, hồi máu, rồi tính tiếp.
        if (companion.isFortified() || insideShelter()) {
            companion.setFortified(false);
            setPhase(Phase.SHELTER);
            return;
        }
        // Hộp cũ chưa dọn mà lại phải rút: dựng hộp mới, khối hộp cũ vẫn nhớ để lúc yên dọn luôn.
        t().shelterCenter = null;
        setPhase(Phase.RETREAT);
    }

    @Override
    public boolean canContinueToUse() {
        if (phase == null || !companion.isAlive()) {
            return false;
        }
        if (cleanup) {
            // Đang dọn mà quái tới: dừng, để đánh nhau trước.
            return totalTicks < CLEANUP_TIMEOUT && nearestThreat(THREAT_SCAN) > THREAT_SCAN;
        }
        return totalTicks < GIVE_UP_TICKS;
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
            case WAIT -> tickWait();
            case OPEN -> tickOpen();
            case BREAK -> tickBreak();
        }
    }

    @Override
    public void stop() {
        stopEating();
        cancelBreaking();
        restoreHand();
        companion.setSheltered(false);
        companion.getNavigation().stop();
        // Khối còn lại không dỡ tức thì (người chơi không làm được thế): giữ trong danh sách, lúc yên quay về dọn.
        closestThreat = null;
        cleanup = false;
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
        if (t().shelterCenter == null) {
            t().shelterCenter = companion.blockPosition();
            companion.getNavigation().stop();
        }
        double cx = t().shelterCenter.getX() + 0.5;
        double cz = t().shelterCenter.getZ() + 0.5;
        double off = Math.abs(companion.getX() - cx) + Math.abs(companion.getZ() - cz);
        if (off < 0.15 || phaseTicks >= CENTER_TIMEOUT) {
            companion.getNavigation().stop();
            setPhase(Phase.SHELTER);
            return;
        }
        companion.getMoveControl().setWantedPosition(cx, t().shelterCenter.getY(), cz, 0.6);
    }

    // Đặt từng khối như người chơi: tường 4 phía (chân rồi đầu), xong mới tới mái.
    private void tickShelter() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        // Bị đẩy / bị kéo ra khỏi chỗ đứng: không xây từ xa nữa, chạy tiếp (khối đã đặt để lúc yên dọn).
        if (!atCenter()) {
            companion.setSheltered(false);
            t().shelterCenter = null;
            setPhase(Phase.RETREAT);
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
        BlockPos feet = t().shelterCenter;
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
        // Ra khỏi hộp (bị đẩy, tránh creeper...): thôi coi là đang trốn.
        if (companion.isSheltered() && !atCenter()) {
            companion.setSheltered(false);
        }
        boolean sheltered = companion.isSheltered();
        // Hồi ngoài trời mà địch lại gần: chạy tiếp.
        if (!sheltered && nearestThreat(REENGAGE_DIST) <= REENGAGE_DIST) {
            stopEating();
            setPhase(Phase.RETREAT);
            return;
        }
        if (companion.getHealth() >= companion.getMaxHealth() * RECOVERED || !canStillHeal()) {
            stopEating();
            decideAfterHeal();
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
        // Bỏ khỏi danh sách những ô không còn là khối mình đặt (người chơi đã phá / đổi).
        t().placed.removeIf(p -> !CompanionPickup.isFillerBlock(new ItemStack(level.getBlockState(p).getBlock().asItem())));

        if (breaking == null) {
            if (actionTimer > 0) {
                actionTimer--;
                return;
            }
            BlockPos next = nextToBreak(level);
            if (next == null) {
                finishBreaking();
                return;
            }
            if (companion.distanceToSqr(Vec3.atCenterOf(next)) > REACH * REACH) {
                // Lúc dọn hộp cũ: đi lại gần khối đó.
                if (companion.getNavigation().isDone()) {
                    var path = companion.getNavigation().createPath(next, 2);
                    if (path == null) {
                        t().placed.remove(next); // không tới được: để lại
                        return;
                    }
                    companion.getNavigation().moveTo(path, 1.0);
                }
                return;
            }
            companion.getNavigation().stop();
            startBreaking(level, next);
        }
        tickBreaking(level);
    }

    // Còn quái quanh đây: chỉ mở lối phía con gần nhất. Hết quái: mái trước, rồi tường (đặt sau phá trước).
    private BlockPos nextToBreak(Level level) {
        if (t().placed.isEmpty()) {
            return null;
        }
        if (!cleanup && nearestThreat(THREAT_SCAN) <= THREAT_SCAN && closestThreat != null) {
            if (t().shelterCenter == null) {
                return null; // hồi ngoài trời, không ở trong hộp: không có gì phải mở
            }
            for (BlockPos pos : doorway(level, closestThreat)) {
                if (t().placed.contains(pos)) {
                    return pos;
                }
            }
            return null; // lối đã mở
        }
        return t().placed.get(t().placed.size() - 1);
    }

    // Hai ô (chân + đầu) ở phía gần con quái nhất mà đi ra được: hoặc là khối mình đặt, hoặc đã trống.
    private List<BlockPos> doorway(Level level, Mob threat) {
        double dx = threat.getX() - (t().shelterCenter.getX() + 0.5);
        double dz = threat.getZ() - (t().shelterCenter.getZ() + 0.5);
        List<Direction> order = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        order.sort((a, b) -> Double.compare(b.getStepX() * dx + b.getStepZ() * dz, a.getStepX() * dx + a.getStepZ() * dz));
        for (Direction dir : order) {
            BlockPos feet = t().shelterCenter.relative(dir);
            BlockPos head = feet.above();
            if (passableOrMine(level, feet) && passableOrMine(level, head)) {
                return List.of(head, feet);
            }
        }
        return List.of();
    }

    private boolean passableOrMine(Level level, BlockPos pos) {
        return t().placed.contains(pos) || level.getBlockState(pos).getCollisionShape(level, pos).isEmpty();
    }

    private void finishBreaking() {
        restoreHand();
        companion.setSheltered(false);
        // Ra khỏi hộp: chủ còn đánh nhau thì đánh tiếp, không thì về với chủ.
        if (!cleanup && !ownerFighting() && nearestThreat(THREAT_SCAN) > THREAT_SCAN) {
            companion.setTarget(null);
        }
        phase = null;
    }

    // ---------- A5b4: cố thủ trong hộp ----------

    // Đứng đúng ô giữa hộp (kể cả đang thụt xuống hố).
    private boolean insideShelter() {
        return !t().placed.isEmpty() && atCenter();
    }

    private boolean atCenter() {
        if (t().shelterCenter == null) {
            return false;
        }
        double dx = companion.getX() - (t().shelterCenter.getX() + 0.5);
        double dz = companion.getZ() - (t().shelterCenter.getZ() + 0.5);
        double dy = companion.getY() - t().shelterCenter.getY();
        return dx * dx + dz * dz < 0.64 && dy > -1.5 && dy < 1.0;
    }

    private boolean creeperNear(double radius) {
        return !companion.level().getEntitiesOfClass(Creeper.class, companion.getBoundingBox().inflate(radius),
                c -> c.isAlive()).isEmpty();
    }

    // Con xương (skeleton, stray, bogged...) gần nhất đang nhắm mình / chủ; không có thì null.
    private Mob nearestSkeleton() {
        Player owner = companion.getOwnerPlayer();
        LivingEntity target = companion.getTarget();
        Mob best = null;
        double bestDist = Double.MAX_VALUE;
        for (Mob mob : companion.level().getEntitiesOfClass(Mob.class, companion.getBoundingBox().inflate(THREAT_SCAN),
                m -> BuiltInRegistries.ENTITY_TYPE.wrapAsHolder(m.getType()).is(EntityTypeTags.SKELETONS)
                        && isThreat(m, target, owner))) {
            double dist = companion.distanceToSqr(mob);
            if (dist < bestDist) {
                bestDist = dist;
                best = mob;
            }
        }
        return best;
    }

    private void decideAfterHeal() {
        if (!insideShelter() || nearestThreat(THREAT_SCAN) > THREAT_SCAN) {
            companion.setSheltered(false);
            setPhase(Phase.BREAK); // hết quái (hoặc không ở trong hộp): dỡ hộp, đi tiếp
            return;
        }
        if (creeperNear(CREEPER_WAIT)) {
            setPhase(Phase.WAIT);
            return;
        }
        setPhase(Phase.OPEN);
        planOpening(companion.level());
    }

    // Có creeper gần: ở yên trong hộp kín (creeper không thấy mình thì lảng đi), vẫn ăn nếu cần.
    private void tickWait() {
        if (!atCenter()) {
            companion.setSheltered(false);
            phase = null; // không còn trong hộp: đánh như thường, lúc yên quay về dọn
            return;
        }
        if (phaseTicks % 20 != 0) {
            return;
        }
        if (!creeperNear(CREEPER_WAIT)) {
            decideAfterHeal();
        }
    }

    // Chọn cửa sổ: có xương thì ô dưới phía nó + đào ô dưới chân; không thì ô trên phía con gần nhất.
    private void planOpening(Level level) {
        t().windowPos = null;
        digPos = null;
        Mob skeleton = nearestSkeleton();
        if (skeleton != null && canDigUnderFeet(level)) {
            t().windowPos = windowToward(level, skeleton, false);
            if (t().windowPos != null) {
                digPos = t().shelterCenter.below();
            }
        }
        if (t().windowPos == null && closestThreat != null) {
            t().windowPos = windowToward(level, closestThreat, true);
        }
    }

    // Ô tường (của mình đặt) ở phía gần con quái nhất; upper = ô ngang đầu, không thì ô ngang chân.
    private BlockPos windowToward(Level level, Mob threat, boolean upper) {
        double dx = threat.getX() - (t().shelterCenter.getX() + 0.5);
        double dz = threat.getZ() - (t().shelterCenter.getZ() + 0.5);
        List<Direction> order = new ArrayList<>(Direction.Plane.HORIZONTAL.stream().toList());
        order.sort((a, b) -> Double.compare(b.getStepX() * dx + b.getStepZ() * dz, a.getStepX() * dx + a.getStepZ() * dz));
        for (Direction dir : order) {
            BlockPos pos = t().shelterCenter.relative(dir);
            if (upper) {
                pos = pos.above();
            }
            if (t().placed.contains(pos)) {
                return pos;
            }
        }
        return null;
    }

    // Đào được ô dưới chân: khối thường, không quá cứng, không có khối chứa đồ, bên dưới là nền chắc (không rơi xuống hang / lava).
    private boolean canDigUnderFeet(Level level) {
        BlockPos dig = t().shelterCenter.below();
        BlockState state = level.getBlockState(dig);
        float hardness = state.getDestroySpeed(level, dig);
        if (state.isAir() || hardness < 0.0F || hardness > 3.0F || state.hasBlockEntity()
                || !state.getFluidState().isEmpty()) {
            return false;
        }
        BlockPos floor = dig.below();
        BlockState below = level.getBlockState(floor);
        return below.isFaceSturdy(level, floor, Direction.UP) && below.getFluidState().isEmpty();
    }

    // Mở cửa sổ (và đào hố nếu có xương) bằng cách phá như người chơi; xong thì chuyển sang cố thủ.
    private void tickOpen() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (breaking == null) {
            if (actionTimer > 0) {
                actionTimer--;
                return;
            }
            BlockPos next = null;
            if (t().windowPos != null && !level.getBlockState(t().windowPos).canBeReplaced()) {
                next = t().windowPos;
            } else if (digPos != null && !level.getBlockState(digPos).canBeReplaced()) {
                next = digPos;
            }
            if (next == null) {
                if (t().windowPos == null) {
                    setPhase(Phase.BREAK); // không mở được cửa sổ nào (tường không phải của mình): ra như cũ
                    return;
                }
                restoreHand();
                digPos = null;
                companion.setSheltered(false);
                companion.setFortified(true);
                phase = null;
                return;
            }
            startBreaking(level, next);
        }
        tickBreaking(level);
    }

    // Đào ô dưới chân: rơi đồ như người chơi đào (đúng công cụ), công cụ mòn. Nhớ chỗ để lấp lại.
    private void digOut(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        ItemStack tool = companion.getMainHandItem();
        if (level.destroyBlock(pos, canHarvest(tool, state), companion)) {
            if (!tool.isEmpty()) {
                tool.getItem().mineBlock(tool, level, state, pos, companion);
            }
            t().dugPos = pos.immutable();
        }
        digPos = null;
    }

    // Gọi mỗi tick từ CompanionFortGoal khi đang cố thủ.
    public void tickFortified() {
        if (!(companion.level() instanceof ServerLevel level)) {
            return;
        }
        if (t().shelterCenter == null || !insideShelter()) {
            companion.setFortified(false); // bị đẩy ra ngoài / hộp bị phá: thôi cố thủ
            t().dugPos = null;
            return;
        }
        boolean threatened = nearestThreat(THREAT_SCAN) <= THREAT_SCAN;
        // Creeper tới gần lúc đang mở cửa sổ: lấp lại ngay, chờ trong hộp kín.
        if (creeperNear(CREEPER_SEAL) && t().windowPos != null && level.getBlockState(t().windowPos).canBeReplaced()) {
            int slot = findFiller();
            if (slot >= 0 && canPlaceAt(level, t().windowPos)) {
                placeBlock(level, t().windowPos, slot);
                companion.setFortified(false); // RecoverGoal tiếp quản: hộp kín -> chờ creeper đi
                return;
            }
        }
        // Đang thụt dưới hố: quái tới gần (hoặc hết quái) thì nhảy lên lấp hố.
        if (t().dugPos != null && (!threatened || nearestThreat(LURE_DIST) <= LURE_DIST)) {
            tickRefill(level);
            return;
        }
        if (!threatened && t().dugPos == null) {
            companion.setFortified(false); // hết quái: RecoverGoal quay về dọn hộp
        }
    }

    // Nhảy lên, đang ở trên không thì đặt khối xuống hố dưới chân (như người chơi "pillar").
    private void tickRefill(ServerLevel level) {
        int slot = findFiller();
        if (slot < 0 || !level.getBlockState(t().dugPos).canBeReplaced()) {
            t().dugPos = null; // hết khối (hoặc ai đó đã lấp): đứng tạm dưới hố
            return;
        }
        if (companion.getY() >= t().dugPos.getY() + 1.0) {
            placeBlock(level, t().dugPos, slot, false);
            companion.getLookControl().setLookAt(Vec3.atCenterOf(t().dugPos));
            t().dugPos = null;
            return;
        }
        if (companion.onGround()) {
            companion.getJumpControl().jump();
        }
    }

    // ---------- Phá khối như người chơi ----------

    private void startBreaking(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        holdBestTool(state);
        ItemStack tool = companion.getMainHandItem();
        float hardness = state.getDestroySpeed(level, pos);
        if (hardness < 0.0F) {
            t().placed.remove(pos); // không phá được (không xảy ra với khối đồ bỏ)
            return;
        }
        // Như Player.getDestroyProgress: mỗi tick được speed / độ cứng / (30 nếu đúng công cụ, 100 nếu không).
        float speed = Math.max(1.0F, tool.getDestroySpeed(state));
        float perTick = hardness == 0.0F ? 1.0F : speed / hardness / (canHarvest(tool, state) ? 30.0F : 100.0F);
        breaking = pos;
        breakProgress = 0;
        breakNeeded = Math.max(1, (int) Math.ceil(1.0F / perTick));
    }

    private void tickBreaking(ServerLevel level) {
        if (breaking == null) {
            return;
        }
        companion.getLookControl().setLookAt(Vec3.atCenterOf(breaking));
        breakProgress++;
        if (breakProgress % 4 == 1) {
            companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            SoundType sound = level.getBlockState(breaking).getSoundType();
            level.playSound(null, breaking, sound.getHitSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 8.0F, sound.getPitch() * 0.5F);
        }
        int stage = Math.min(9, (int) (breakProgress * 10.0F / breakNeeded));
        level.destroyBlockProgress(companion.getId(), breaking, stage);
        if (breakProgress >= breakNeeded) {
            level.destroyBlockProgress(companion.getId(), breaking, -1);
            if (breaking.equals(digPos)) {
                digOut(level, breaking);
            } else {
                removeBlock(level, breaking);
                t().placed.remove(breaking);
            }
            breaking = null;
            actionTimer = BREAK_PAUSE;
        }
    }

    private void cancelBreaking() {
        if (breaking != null && companion.level() instanceof ServerLevel level) {
            level.destroyBlockProgress(companion.getId(), breaking, -1);
        }
        breaking = null;
    }

    private static boolean canHarvest(ItemStack tool, BlockState state) {
        return !state.requiresCorrectToolForDrops() || tool.isCorrectToolForDrops(state);
    }

    // Như người chơi đổi ô thanh công cụ: lấy món phá nhanh nhất trong túi lên tay, món đang cầm cất vào ô đó.
    private void holdBestTool(BlockState state) {
        SimpleContainer bag = companion.getBag();
        ItemStack inHand = companion.getMainHandItem();
        float best = inHand.getDestroySpeed(state);
        int bestSlot = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (stack.isEmpty()) {
                continue;
            }
            float speed = stack.getDestroySpeed(state);
            if (speed > best) {
                best = speed;
                bestSlot = i;
            }
        }
        if (bestSlot < 0) {
            return; // món đang cầm đã tốt nhất (hoặc không có công cụ nào hơn tay không)
        }
        restoreHand();
        ItemStack tool = bag.getItem(bestSlot);
        storedMainHand = companion.getMainHandItem();
        bag.setItem(bestSlot, storedMainHand);
        companion.setItemSlot(EquipmentSlot.MAINHAND, tool);
        toolSlot = bestSlot;
    }

    // Cầm lại vũ khí: công cụ về ô túi cũ (túi bị xếp lại thì cất vào chỗ trống, đầy thì rơi xuống).
    private void restoreHand() {
        if (toolSlot < 0) {
            return;
        }
        SimpleContainer bag = companion.getBag();
        ItemStack tool = companion.getMainHandItem();
        if (bag.getItem(toolSlot) == storedMainHand) {
            bag.setItem(toolSlot, tool);
            companion.setItemSlot(EquipmentSlot.MAINHAND, storedMainHand);
        } else if (!tool.isEmpty()) {
            companion.setItemSlot(EquipmentSlot.MAINHAND, ItemStack.EMPTY);
            ItemStack left = bag.addItem(tool);
            if (!left.isEmpty() && companion.level() instanceof ServerLevel level) {
                companion.spawnAtLocation(level, left);
            }
        }
        toolSlot = -1;
        storedMainHand = ItemStack.EMPTY;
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
        placeBlock(level, pos, slot, true);
    }

    // track = false: khối lấp hố dưới chân (lấp lại mặt đất cũ, không dỡ khi dọn hộp).
    private void placeBlock(ServerLevel level, BlockPos pos, int slot, boolean track) {
        ItemStack stack = companion.getBag().getItem(slot);
        if (!(stack.getItem() instanceof BlockItem blockItem)) {
            return;
        }
        BlockState state = blockItem.getBlock().defaultBlockState();
        if (!level.setBlock(pos, state, Block.UPDATE_ALL)) {
            return;
        }
        stack.shrink(1);
        if (track) {
            t().placed.add(pos.immutable());
        }
        SoundType sound = state.getSoundType();
        level.playSound(null, pos, sound.getPlaceSound(), SoundSource.BLOCKS, (sound.getVolume() + 1.0F) / 2.0F, sound.getPitch() * 0.8F);
        level.gameEvent(companion, GameEvent.BLOCK_PLACE, pos);
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.getLookControl().setLookAt(Vec3.atCenterOf(pos));
    }

    // Chỉ phá đúng khối mình đặt (người chơi có thể đã đổi). Đúng công cụ thì lấy lại khối vào túi (đầy thì rơi xuống);
    // sai công cụ (vd. Đá cuội bằng tay không) thì mất khối như người chơi. Công cụ mòn 1 như khi đào.
    private void removeBlock(ServerLevel level, BlockPos pos) {
        BlockState state = level.getBlockState(pos);
        Item item = state.getBlock().asItem();
        if (!CompanionPickup.isFillerBlock(new ItemStack(item))) {
            return;
        }
        ItemStack tool = companion.getMainHandItem();
        boolean harvest = canHarvest(tool, state);
        if (level.destroyBlock(pos, false, companion)) {
            if (!tool.isEmpty()) {
                tool.getItem().mineBlock(tool, level, state, pos, companion);
            }
            if (harvest) {
                ItemStack left = companion.getBag().addItem(new ItemStack(item));
                if (!left.isEmpty()) {
                    companion.spawnAtLocation(level, left);
                }
            }
        }
    }

    // Ô túi có khối đồ bỏ (ưu tiên đá/đất trước, ván gỗ sau).
    private int findFiller() {
        SimpleContainer bag = companion.getBag();
        int planks = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!CompanionPickup.isFillerBlock(stack)) {
                continue;
            }
            if (!stack.is(ItemTags.PLANKS)) {
                return i;
            }
            if (planks < 0) {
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
