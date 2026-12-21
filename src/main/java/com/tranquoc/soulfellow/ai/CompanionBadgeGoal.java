package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CombatClass;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.ClassBadgeItem;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.Locale;
import net.minecraft.core.BlockPos;
import net.minecraft.network.chat.Component;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.Container;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.level.pathfinder.Path;
import net.minecraft.world.phys.Vec3;
import org.jspecify.annotations.Nullable;

// Beta 2: trò nhập vai với Huy hiệu nhân vật.
//  - Chủ rủ "chơi trò nhập vai": com nào thích nghề nhất thì chọn trước; tới rương có Huy hiệu (quanh chủ 8 khối hoặc
//    rương ở nhà), lấy Huy hiệu mình thích nhất (đang giữ cái khác thì bỏ lại cái cũ vào rương).
//  - Đổi cho nhau: hai com cùng chủ mà ai cũng thích Huy hiệu của người kia hơn của mình thì rủ nhau đổi.
//  - Đội thiếu vai (không ai chữa trị / không ai đánh xa / không ai đánh gần) mà rương còn Huy hiệu vai đó: com có vai
//    trùng với người khác, hợp vai thiếu nhất thì đổi sang.
public class CompanionBadgeGoal extends Goal {
    private static final int CHECK_INTERVAL = 1200;
    private static final int GIVE_UP = 600;
    private static final float TRADE_GAIN = 0.5F;
    private static final float SWITCH_GAIN = 0.3F;

    private enum Mode { PICK, TRADE }

    private final SoulfellowEntity companion;
    private int checkTimer = 200;
    private @Nullable Mode mode;
    private @Nullable BlockPos chest;
    private @Nullable CombatClass want;
    private @Nullable SoulfellowEntity partner;
    private boolean missingRole;
    private int ticks;
    private long noChestToldAt = -100000L;

    public CompanionBadgeGoal(SoulfellowEntity companion) {
        this.companion = companion;
        this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK));
    }

    private boolean idle() {
        return companion.getTarget() == null && !companion.isDowned() && !companion.isQuarantined()
                && companion.getCommand() == Command.FOLLOW;
    }

    @Override
    public boolean canUse() {
        if (!companion.isRolePlaying() || !(companion.level() instanceof ServerLevel level) || !idle()) {
            return false;
        }
        boolean asked = companion.rolePlayPickAt() > 0 && level.getGameTime() >= companion.rolePlayPickAt();
        if (!asked && --checkTimer > 0) {
            return false;
        }
        checkTimer = CHECK_INTERVAL + companion.getRandom().nextInt(400);
        if (asked) {
            companion.clearRolePlayPick();
            if (planPick(level, false)) {
                return true;
            }
        }
        return planMissingRole(level) || planTrade();
    }

    // ---------- Chọn ở rương ----------

    private List<BlockPos> badgeChests(ServerLevel level) {
        List<BlockPos> out = new ArrayList<>();
        Player owner = companion.getOwnerPlayer();
        if (owner != null && owner.level() == level) {
            BlockPos o = owner.blockPosition();
            for (BlockPos p : BlockPos.betweenClosed(o.offset(-8, -3, -8), o.offset(8, 3, 8))) {
                if (level.getBlockEntity(p) instanceof Container c && hasBadge(c)) {
                    out.add(p.immutable());
                }
            }
        }
        for (BlockPos p : CompanionStoreGoal.homeContainers(companion, level)) {
            if (!out.contains(p) && level.getBlockEntity(p) instanceof Container c && hasBadge(c)) {
                out.add(p);
            }
        }
        return out;
    }

    private static boolean hasBadge(Container c) {
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (ClassBadgeItem.of(c.getItem(i)) != null) {
                return true;
            }
        }
        return false;
    }

    // Huy hiệu tốt nhất (theo sở thích) đang có trong các rương; `only`: chỉ xét những nghề này.
    private @Nullable BlockPos bestChest(ServerLevel level, @Nullable EnumSet<CombatClass> only) {
        float best = Float.NEGATIVE_INFINITY;
        BlockPos bestPos = null;
        CombatClass bestClass = null;
        for (BlockPos p : badgeChests(level)) {
            if (!(level.getBlockEntity(p) instanceof Container c)) {
                continue;
            }
            for (int i = 0; i < c.getContainerSize(); i++) {
                CombatClass cls = ClassBadgeItem.of(c.getItem(i));
                if (cls == null || only != null && !only.contains(cls)) {
                    continue;
                }
                float s = RolePlay.score(companion, cls);
                if (s > best) {
                    best = s;
                    bestPos = p;
                    bestClass = cls;
                }
            }
        }
        want = bestClass;
        return bestPos;
    }

    private boolean planPick(ServerLevel level, boolean forMissing) {
        CombatClass mine = RolePlay.badgeClass(companion);
        BlockPos at = bestChest(level, null);
        if (at == null) {
            if (mine == CombatClass.AUTO && level.getGameTime() - noChestToldAt > 6000L) {
                noChestToldAt = level.getGameTime();
                companion.tellOwner(Component.translatable("soulfellow.badge.no_chest"));
            }
            return false;
        }
        if (mine != CombatClass.AUTO && RolePlay.score(companion, want) < RolePlay.score(companion, mine) + SWITCH_GAIN) {
            companion.tellOwner(Component.translatable("soulfellow.badge.keep", Component.translatable(mine.key())));
            return false;
        }
        chest = at;
        missingRole = forMissing;
        mode = Mode.PICK;
        return true;
    }

    // ---------- Đội thiếu vai ----------

    private enum Group { HEAL, RANGED, MELEE }

    private static @Nullable Group group(CombatClass c) {
        return switch (c) {
            case PRIEST, PALADIN -> Group.HEAL;
            case MAGE, ARCHER -> Group.RANGED;
            case WARRIOR, ROGUE -> Group.MELEE;
            default -> null;
        };
    }

    private static EnumSet<CombatClass> classesOf(Group g) {
        return switch (g) {
            case HEAL -> EnumSet.of(CombatClass.PRIEST, CombatClass.PALADIN);
            case RANGED -> EnumSet.of(CombatClass.MAGE, CombatClass.ARCHER);
            case MELEE -> EnumSet.of(CombatClass.WARRIOR, CombatClass.ROGUE);
        };
    }

    private boolean planMissingRole(ServerLevel level) {
        List<SoulfellowEntity> team = rolePlayers();
        if (team.size() < 2) {
            return false;
        }
        EnumSet<Group> have = EnumSet.noneOf(Group.class);
        java.util.Map<Group, Integer> counts = new java.util.EnumMap<>(Group.class);
        for (SoulfellowEntity m : team) {
            Group g = group(RolePlay.badgeClass(m));
            if (g != null) {
                have.add(g);
                counts.merge(g, 1, Integer::sum);
            }
        }
        for (Group missing : Group.values()) {
            if (have.contains(missing)) {
                continue;
            }
            // Ai đổi: com không có Huy hiệu, hoặc có vai trùng với người khác; hợp vai thiếu nhất.
            SoulfellowEntity bestMember = null;
            float best = Float.NEGATIVE_INFINITY;
            for (SoulfellowEntity m : team) {
                Group g = group(RolePlay.badgeClass(m));
                if (g != null && counts.getOrDefault(g, 0) < 2) {
                    continue;
                }
                for (CombatClass c : classesOf(missing)) {
                    float s = RolePlay.score(m, c);
                    if (s > best) {
                        best = s;
                        bestMember = m;
                    }
                }
            }
            if (bestMember != companion) {
                continue;
            }
            BlockPos at = bestChest(level, classesOf(missing));
            if (at != null) {
                chest = at;
                missingRole = true;
                mode = Mode.PICK;
                return true;
            }
        }
        return false;
    }

    private List<SoulfellowEntity> rolePlayers() {
        List<SoulfellowEntity> out = new ArrayList<>();
        for (SoulfellowEntity m : CompanionRoles.team(companion)) {
            if (m.isRolePlaying()) {
                out.add(m);
            }
        }
        return out;
    }

    // ---------- Đổi cho nhau ----------

    private boolean planTrade() {
        CombatClass mine = RolePlay.badgeClass(companion);
        if (mine == CombatClass.AUTO) {
            return false;
        }
        for (SoulfellowEntity m : rolePlayers()) {
            if (m == companion || m.getId() < companion.getId()) {
                continue; // com có mã nhỏ hơn rủ trước, khỏi hai bên cùng rủ
            }
            CombatClass theirs = RolePlay.badgeClass(m);
            if (theirs == CombatClass.AUTO || theirs == mine) {
                continue;
            }
            boolean iGain = RolePlay.score(companion, theirs) >= RolePlay.score(companion, mine) + TRADE_GAIN;
            boolean theyGain = RolePlay.score(m, mine) >= RolePlay.score(m, theirs) + TRADE_GAIN;
            if (iGain && theyGain) {
                partner = m;
                mode = Mode.TRADE;
                companion.tellOwner(Component.translatable("soulfellow.badge.trade.ask", m.getName(),
                        Component.translatable(mine.key()), Component.translatable(theirs.key())));
                return true;
            }
        }
        return false;
    }

    // ---------- Chạy ----------

    @Override
    public boolean canContinueToUse() {
        return mode != null && ticks < GIVE_UP && idle();
    }

    @Override
    public void start() {
        ticks = 0;
    }

    @Override
    public void stop() {
        mode = null;
        chest = null;
        partner = null;
        want = null;
        companion.getNavigation().stop();
    }

    @Override
    public boolean requiresUpdateEveryTick() {
        return true;
    }

    @Override
    public void tick() {
        ticks++;
        if (!(companion.level() instanceof ServerLevel level) || mode == null) {
            return;
        }
        if (mode == Mode.PICK) {
            tickPick(level);
        } else {
            tickTrade();
        }
    }

    private boolean walkTo(Vec3 at, double range) {
        if (companion.distanceToSqr(at) <= range * range) {
            companion.getNavigation().stop();
            companion.getLookControl().setLookAt(at);
            return true;
        }
        if (ticks % 20 == 1 || companion.getNavigation().isDone()) {
            Path path = companion.getNavigation().createPath(BlockPos.containing(at), 1);
            if (path == null) {
                mode = null;
                return false;
            }
            companion.getNavigation().moveTo(path, 1.0);
        }
        return false;
    }

    private void tickPick(ServerLevel level) {
        if (chest == null || want == null || !walkTo(Vec3.atCenterOf(chest), 2.5)) {
            return;
        }
        if (!(level.getBlockEntity(chest) instanceof Container c)) {
            mode = null;
            return;
        }
        int slot = -1;
        for (int i = 0; i < c.getContainerSize(); i++) {
            if (ClassBadgeItem.of(c.getItem(i)) == want) {
                slot = i;
                break;
            }
        }
        if (slot < 0) {
            mode = null; // com khác vừa lấy mất: lần sau chọn lại
            companion.requestRolePlayPick(level.getGameTime() + 20);
            return;
        }
        SimpleContainer bag = companion.getBag();
        int old = RolePlay.badgeSlot(companion);
        ItemStack taken = c.getItem(slot);
        if (old >= 0) {
            c.setItem(slot, bag.getItem(old)); // bỏ Huy hiệu cũ lại vào rương
            bag.setItem(old, taken);
        } else {
            ItemStack left = bag.addItem(taken);
            c.setItem(slot, left);
        }
        c.setChanged();
        bag.setChanged();
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.refreshCombatClass();
        String key = "soulfellow.badge." + (missingRole ? "missing." : "pick.") + want.name().toLowerCase(Locale.ROOT);
        companion.tellOwner(Component.translatable(key));
        BlockBreaking.equipBestWeapon(companion);
        mode = null;
    }

    private void tickTrade() {
        SoulfellowEntity m = partner;
        if (m == null || !m.isAlive() || m.isDowned()) {
            mode = null;
            return;
        }
        if (!walkTo(m.position(), 2.5)) {
            return;
        }
        int a = RolePlay.badgeSlot(companion);
        int b = RolePlay.badgeSlot(m);
        if (a < 0 || b < 0) {
            mode = null;
            return;
        }
        ItemStack mine = companion.getBag().getItem(a);
        companion.getBag().setItem(a, m.getBag().getItem(b));
        m.getBag().setItem(b, mine);
        companion.getBag().setChanged();
        m.getBag().setChanged();
        companion.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        m.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        companion.refreshCombatClass();
        m.refreshCombatClass();
        m.tellOwner(Component.translatable("soulfellow.badge.trade.yes", companion.getName(),
                Component.translatable(RolePlay.badgeClass(m).key())));
        BlockBreaking.equipBestWeapon(companion);
        BlockBreaking.equipBestWeapon(m);
        mode = null;
    }
}
