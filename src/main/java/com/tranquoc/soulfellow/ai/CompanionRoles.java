package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.config.SoulfellowConfig;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.UUID;
import net.minecraft.core.BlockPos;
import net.minecraft.world.entity.player.Player;

// Chia việc khi một chủ có từ 2 com trở lên cùng đi theo (nhóm = các com Đi theo của cùng chủ trong roles.teamRange).
//   - Chỉ có 1 com: com đó làm hết (dựng chòi, đào bậc thang, làm việc ban ngày).
//   - Từ 2 com: com chủ chưa giao vai trò thì tự chia theo tính cách: một Thợ xây, một Thợ mỏ, còn lại là Hộ vệ.
//     Chủ giao bằng /companion role hoặc chat ("<tên> làm thợ mỏ") thì giữ theo chủ.
//   - Việc ban đêm: dựng chòi là của Thợ xây (người đầu tiên nếu có nhiều), đào bậc thang là của Thợ mỏ.
//     Thiếu vai trò thì com khác làm thay: com đang làm thay giữ việc, chưa ai làm thì com gần chủ nhất.
// Mỗi com tự tính lại mỗi giây (SoulfellowEntity.tick), kết quả lưu trong com (teamSize, buildDuty, mineDuty).
public final class CompanionRoles {
    private static final float STICKY = 1.0F; // com đang giữ vai trò được cộng thêm, để com mới tới không giành ngay

    private CompanionRoles() {
    }

    private static SoulfellowConfig.Roles cfg() {
        return SoulfellowConfig.get().roles;
    }

    // ---------- Nhóm ----------

    // Các com Đi theo của cùng chủ quanh com này (kể cả nó), xếp theo mã com để mọi com tính ra cùng một thứ tự.
    public static List<SoulfellowEntity> team(SoulfellowEntity companion) {
        UUID owner = companion.getOwnerUuid();
        List<SoulfellowEntity> list = new ArrayList<>();
        if (owner == null || !cfg().enabled || companion.getCommand() != Command.FOLLOW || companion.isQuarantined()) {
            list.add(companion);
            return list;
        }
        list.addAll(companion.level().getEntitiesOfClass(SoulfellowEntity.class,
                companion.getBoundingBox().inflate(cfg().teamRange),
                m -> m.isAlive() && !m.isQuarantined() && owner.equals(m.getOwnerUuid()) && m.getCommand() == Command.FOLLOW));
        if (!list.contains(companion)) {
            list.add(companion);
        }
        list.sort(Comparator.comparing(SoulfellowEntity::getCompanionId));
        return list;
    }

    // Gọi mỗi giây: tự chia vai trò (nếu cần) rồi tính việc ban đêm của com này.
    public static void update(SoulfellowEntity companion) {
        List<SoulfellowEntity> team = team(companion);
        if (team.size() < 2) {
            companion.setTeamInfo(team.size(), true, true);
            return;
        }
        if (cfg().autoAssign) {
            assign(team);
        }
        Player owner = companion.getOwnerPlayer();
        SoulfellowEntity builder = explicitHolder(team, CompanionRole.BUILDER);
        SoulfellowEntity miner = explicitHolder(team, CompanionRole.MINER);
        if (builder == null) {
            builder = fallback(team, true, miner, owner);
        }
        if (miner == null) {
            miner = fallback(team, false, builder, owner);
        }
        companion.setTeamInfo(team.size(), builder == companion, miner == companion);
    }

    private static SoulfellowEntity explicitHolder(List<SoulfellowEntity> team, CompanionRole role) {
        for (SoulfellowEntity member : team) {
            if (member.getRole() == role) {
                return member;
            }
        }
        return null;
    }

    // Com làm thay khi không ai có vai trò đó: ưu tiên com không vai trò, trừ com đang giữ việc kia.
    private static SoulfellowEntity fallback(List<SoulfellowEntity> team, boolean build, SoulfellowEntity exclude, Player owner) {
        List<SoulfellowEntity> candidates = new ArrayList<>();
        for (SoulfellowEntity member : team) {
            if (member != exclude && member.getRole() != CompanionRole.BUILDER && member.getRole() != CompanionRole.MINER) {
                candidates.add(member);
            }
        }
        if (candidates.isEmpty()) {
            for (SoulfellowEntity member : team) {
                if (member != exclude) {
                    candidates.add(member);
                }
            }
        }
        if (candidates.isEmpty()) {
            candidates.addAll(team);
        }
        for (SoulfellowEntity member : candidates) {
            if (build ? member.hasBuildDuty() : member.hasMineDuty()) {
                return member; // đang làm thay thì làm tiếp
            }
        }
        SoulfellowEntity best = candidates.get(0);
        if (owner != null) {
            double bestDist = Double.MAX_VALUE;
            for (SoulfellowEntity member : candidates) {
                double d = member.distanceToSqr(owner);
                if (d < bestDist) {
                    bestDist = d;
                    best = member;
                }
            }
        }
        return best;
    }

    // ---------- Tự chia ----------

    private static void assign(List<SoulfellowEntity> team) {
        boolean builderTaken = false;
        boolean minerTaken = false;
        List<SoulfellowEntity> autos = new ArrayList<>();
        for (SoulfellowEntity member : team) {
            if (member.isRoleManual()) {
                builderTaken |= member.getRole() == CompanionRole.BUILDER;
                minerTaken |= member.getRole() == CompanionRole.MINER;
            } else {
                autos.add(member);
            }
        }
        if (autos.isEmpty()) {
            return;
        }
        List<TraitView> traits = new ArrayList<>();
        List<CompanionRole> current = new ArrayList<>();
        for (SoulfellowEntity member : autos) {
            traits.add(member);
            current.add(member.getRole());
        }
        List<CompanionRole> want = autoSplit(traits, current, builderTaken, minerTaken);
        for (int i = 0; i < autos.size(); i++) {
            if (autos.get(i).getRole() != want.get(i)) {
                autos.get(i).setAutoRole(want.get(i));
            }
        }
    }

    // Chia cho các com tự chia (theo thứ tự danh sách): Thợ xây là com hợp xây nhất so với đào, rồi Thợ mỏ là com
    // hợp đào nhất trong số còn lại; còn lại là Hộ vệ. Bằng điểm thì com đứng trước.
    public static List<CompanionRole> autoSplit(List<TraitView> traits, List<CompanionRole> current,
                                                boolean builderTaken, boolean minerTaken) {
        List<CompanionRole> result = new ArrayList<>();
        List<Integer> remaining = new ArrayList<>();
        for (int i = 0; i < traits.size(); i++) {
            result.add(CompanionRole.GUARD); // không ai không có vai trò: com thừa làm Hộ vệ
            remaining.add(i);
        }
        if (!builderTaken && !remaining.isEmpty()) {
            int best = -1;
            float bestScore = -Float.MAX_VALUE;
            for (int i : remaining) {
                float score = builderScore(traits.get(i)) - minerScore(traits.get(i))
                        + (current.get(i) == CompanionRole.BUILDER ? STICKY : 0.0F);
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            result.set(best, CompanionRole.BUILDER);
            remaining.remove(Integer.valueOf(best));
        }
        if (!minerTaken && !remaining.isEmpty()) {
            int best = -1;
            float bestScore = -Float.MAX_VALUE;
            for (int i : remaining) {
                float score = minerScore(traits.get(i)) + (current.get(i) == CompanionRole.MINER ? STICKY : 0.0F);
                if (score > bestScore) {
                    bestScore = score;
                    best = i;
                }
            }
            result.set(best, CompanionRole.MINER);
        }
        return result;
    }

    // Khéo tay, Gọn gàng hợp xây; Thận trọng, Tập trung thêm chút; Vụng về, Bừa bộn thì không.
    public static float builderScore(TraitView t) {
        return t.strength(Trait.HANDY) + t.strength(Trait.TIDY)
                + 0.5F * (t.strength(Trait.CAUTIOUS) + t.strength(Trait.FOCUSED))
                - t.strength(Trait.CLUMSY) - t.strength(Trait.MESSY);
    }

    // Chăm chỉ, Tinh mắt hợp đào; Dũng cảm, Khỏe mạnh, Tò mò thêm chút; Lười, Kém mắt, Nhát gan thì không.
    public static float minerScore(TraitView t) {
        return t.strength(Trait.DILIGENT) + t.strength(Trait.SHARP_EYED)
                + 0.5F * (t.strength(Trait.BRAVE) + t.strength(Trait.HARDY) + t.strength(Trait.CURIOUS))
                - t.strength(Trait.LAZY) - 0.5F * (t.strength(Trait.NEAR_SIGHTED) + t.strength(Trait.COWARDLY));
    }

    // Trong nhóm có com mang vai trò này không.
    public static boolean teamHasRole(SoulfellowEntity companion, CompanionRole role) {
        for (SoulfellowEntity member : team(companion)) {
            if (member != companion && member.getRole() == role) {
                return true;
            }
        }
        return false;
    }

    // ---------- Chòi chung ----------

    // Com dựng chòi đêm nay trong nhóm (cờ buildDuty), null nếu không thấy.
    public static SoulfellowEntity buildDutyHolder(SoulfellowEntity companion) {
        for (SoulfellowEntity member : team(companion)) {
            if (member.hasBuildDuty()) {
                return member;
            }
        }
        return null;
    }

    // Chủ chòi mà com khách đang ở chung.
    public static SoulfellowEntity shelterHost(SoulfellowEntity guest) {
        BlockPos center = guest.getShelterCenter();
        if (center == null) {
            return null;
        }
        for (SoulfellowEntity member : team(guest)) {
            if (member != guest && !member.isShelterGuest() && center.equals(member.getShelterCenter())) {
                return member;
            }
        }
        return null;
    }

    // Các com khách đang ở chung chòi của com này.
    public static List<SoulfellowEntity> guests(SoulfellowEntity host) {
        List<SoulfellowEntity> list = new ArrayList<>();
        BlockPos center = host.getShelterCenter();
        if (center == null) {
            return list;
        }
        for (SoulfellowEntity member : team(host)) {
            if (member != host && member.isShelterGuest() && center.equals(member.getShelterCenter())) {
                list.add(member);
            }
        }
        return list;
    }

    // Chủ chòi mời cả nhóm vào chung.
    public static void inviteGuests(SoulfellowEntity host) {
        BlockPos center = host.getShelterCenter();
        if (center == null) {
            return;
        }
        for (SoulfellowEntity member : team(host)) {
            if (member != host && !member.isDowned()) {
                member.joinShelter(center, host.getShelterDoor());
            }
        }
    }
}
