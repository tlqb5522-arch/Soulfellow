package com.tranquoc.soulfellow.extras.client.mixin;

import com.tranquoc.soulfellow.client.ExtremeWeatherClient;
import net.minecraft.client.Camera;
import net.minecraft.client.DeltaTracker;
import net.minecraft.client.multiplayer.ClientLevel;
import net.minecraft.client.renderer.fog.FogData;
import net.minecraft.client.renderer.fog.environment.AtmosphericFogEnvironment;
import org.joml.Vector3fc;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfo;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Thời tiết thường và cực đoan: sương ngoài trời dày lại (tầm nhìn ngắn) và ngả màu (sương mù, cát, tuyết, xám).
@Mixin(AtmosphericFogEnvironment.class)
public abstract class AtmosphericFogMixin {
    @Inject(method = "setupFog", at = @At("TAIL"))
    private void soulfellow$stormFog(FogData fog, Camera camera, ClientLevel level, float renderDistance,
            DeltaTracker deltaTracker, CallbackInfo ci) {
        com.tranquoc.soulfellow.client.AmbientWeatherClient.applyFog(fog);
        ExtremeWeatherClient.applyFog(fog);
    }

    @Inject(method = "getBaseColor", at = @At("RETURN"), cancellable = true)
    private void soulfellow$stormColor(ClientLevel level, Camera camera, int renderDistance, float partialTicks,
            CallbackInfoReturnable<Vector3fc> cir) {
        cir.setReturnValue(ExtremeWeatherClient.fogColor(
                com.tranquoc.soulfellow.client.AmbientWeatherClient.fogColor(cir.getReturnValue())));
    }
}
