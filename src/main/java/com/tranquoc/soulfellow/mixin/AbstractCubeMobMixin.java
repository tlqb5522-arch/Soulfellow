package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.monster.Enemy;
import net.minecraft.world.entity.monster.cubemob.AbstractCubeMob;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.Shadow;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;

// Slime, magma cube... chỉ gây sát thương khi chạm vào người chơi (playerTouch) hoặc golem sắt (push).
// Thêm Companion vào trường hợp "chạm" để quái khối đánh Companion như đánh người chơi.
// Vẫn giữ mọi điều kiện của game: slime con không gây sát thương, phải trong tầm và nhìn thấy.
@Mixin(AbstractCubeMob.class)
public abstract class AbstractCubeMobMixin {
    @Shadow
    protected abstract boolean canDealDamage();

    @Shadow
    protected abstract void dealDamage(LivingEntity target);

    @Inject(method = "push", at = @At("TAIL"))
    private void soulfellow$hurtCompanionOnTouch(Entity entity, CallbackInfo ci) {
        if (entity instanceof SoulfellowEntity companion && (Object) this instanceof Enemy && this.canDealDamage()) {
            this.dealDamage(companion);
        }
    }
}
