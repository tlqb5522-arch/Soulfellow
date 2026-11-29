package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.NeutralMob;
import net.minecraft.world.entity.ai.goal.target.NearestAttackableTargetGoal;
import net.minecraft.world.entity.ai.goal.target.TargetGoal;
import net.minecraft.world.entity.ai.targeting.TargetingConditions;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.player.Player;
import org.spongepowered.asm.mixin.Final;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Mob thù địch coi Companion như người chơi: goal "nhắm người chơi gần nhất" của game
// được mở rộng để xét cả Companion, rồi chọn ai GẦN HƠN (cách A).
// Luật "ai đánh mình thì đánh lại" của game vẫn giữ nguyên (HurtByTargetGoal ưu tiên cao hơn).
// Không áp dụng: mob trung lập (enderman, zombified piglin...). Luật riêng của từng mob (nhện chỉ
// tấn công trong bóng tối, drowned...) vẫn đúng vì chúng kiểm tra trước khi gọi tới đây.
@Mixin(NearestAttackableTargetGoal.class)
public abstract class NearestAttackableTargetGoalMixin extends TargetGoal {
    @Shadow
    @Final
    protected Class<?> targetType;

    @Shadow
    protected LivingEntity target;

    @Shadow
    @Final
    protected TargetingConditions targetConditions;

    private NearestAttackableTargetGoalMixin(Mob mob, boolean mustSee) {
        super(mob, mustSee);
    }

    @Inject(method = "findTarget", at = @At("TAIL"))
    private void soulfellow$considerCompanions(CallbackInfo ci) {
        if (this.targetType != Player.class || !(this.mob instanceof Enemy) || this.mob instanceof NeutralMob) {
            return;
        }
        double range = this.getFollowDistance();
        // Dùng chính điều kiện của goal (vd. slime chỉ nhắm ai chênh độ cao ≤ 4 block).
        TargetingConditions conditions = this.targetConditions.range(range);
        double best = this.target != null ? this.mob.distanceToSqr(this.target) : Double.MAX_VALUE;
        LivingEntity chosen = this.target;
        for (SoulfellowEntity companion : this.mob.level().getEntitiesOfClass(SoulfellowEntity.class,
                this.mob.getBoundingBox().inflate(range, range, range))) {
            double distance = this.mob.distanceToSqr(companion);
            if (distance < best && this.canAttack(companion, conditions)) {
                best = distance;
                chosen = companion;
            }
        }
        this.target = chosen;
    }
}
