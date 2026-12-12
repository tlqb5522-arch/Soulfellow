package com.tranquoc.soulfellow.mixin;

import com.tranquoc.soulfellow.ai.DragonFight;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.boss.enderdragon.EnderDragon;
import net.minecraft.world.entity.boss.enderdragon.EnderDragonPart;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Rồng chỉ nhận sát thương từ người chơi và vụ nổ: đòn và tên của Companion trước đây không trừ máu rồng.
// Companion đánh / bắn rồng thì đổi nguồn sát thương sang loại soulfellow:companion_attack (nằm trong tag
// always_hurts_ender_dragons), giữ nguyên người đánh và mũi tên: đầu vẫn nhận đủ, thân 1/4 + 1, rồng đang đậu
// vẫn miễn tên như với người chơi.
@Mixin(EnderDragon.class)
public abstract class EnderDragonCompanionDamageMixin {
    @Inject(method = "hurt(Lnet/minecraft/server/level/ServerLevel;Lnet/minecraft/world/entity/boss/enderdragon/EnderDragonPart;Lnet/minecraft/world/damagesource/DamageSource;F)Z",
            at = @At("HEAD"), cancellable = true)
    private void soulfellow$companionHurtsDragon(ServerLevel level, EnderDragonPart part, DamageSource source, float damage,
                                                 CallbackInfoReturnable<Boolean> cir) {
        if (source.getEntity() instanceof SoulfellowEntity && !source.is(DamageTypeTags.ALWAYS_HURTS_ENDER_DRAGONS)) {
            EnderDragon dragon = (EnderDragon) (Object) this;
            cir.setReturnValue(dragon.hurt(level, part, DragonFight.companionSource(level, source), damage));
        }
    }
}
