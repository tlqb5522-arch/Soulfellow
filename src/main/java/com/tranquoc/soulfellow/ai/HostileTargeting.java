package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.mixin.MobAccessor;
import com.tranquoc.soulfellow.mixin.NearestAttackableTargetGoalAccessor;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityTypes;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.GoalSelector;
import net.minecraft.world.entity.ai.goal.WrappedGoal;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;

// A1c: mob thù địch coi Companion như người chơi.
// Với mỗi goal "nhắm người chơi gần nhất", thêm một goal "nhắm Companion gần nhất" cùng độ ưu tiên.
// Không áp dụng: mob trung lập (enderman, zombified piglin, nhện hang... khi chưa bị chọc),
// phantom (dùng goal riêng, không phải NearestAttackableTargetGoal nên tự bị bỏ qua),
// mob dùng "brain" (piglin, hoglin, warden) — để sau.
public final class HostileTargeting {

    private HostileTargeting() {
    }

    public static void onEntityLoad(Entity entity) {
        if (!(entity instanceof Mob mob)) {
            return;
        }
        if (!(mob instanceof Enemy) || mob instanceof NeutralMob) {
            return;
        }

        GoalSelector targets = ((MobAccessor) mob).soulfellow$getTargetSelector();
        List<Integer> priorities = new ArrayList<>();
        for (WrappedGoal wrapped : targets.getAvailableGoals()) {
            if (wrapped.getGoal() instanceof TargetCompanionGoal) {
                return; // đã gắn rồi, không gắn lần hai
            }
            if (wrapped.getGoal() instanceof NearestAttackableTargetGoal<?> nearest
                    && ((NearestAttackableTargetGoalAccessor) nearest).soulfellow$getTargetType() == Player.class) {
                priorities.add(wrapped.getPriority());
            }
        }

        boolean onlyInDark = mob.getType() == EntityTypes.SPIDER || mob.getType() == EntityTypes.CAVE_SPIDER;
        for (int priority : priorities) {
            targets.addGoal(priority, new TargetCompanionGoal(mob, onlyInDark));
        }
    }
}
