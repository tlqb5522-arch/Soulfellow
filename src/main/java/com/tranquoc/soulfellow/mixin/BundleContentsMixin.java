package com.tranquoc.soulfellow.mixin;

import com.mojang.serialization.DataResult;
import com.tranquoc.soulfellow.registry.ModComponents;
import net.minecraft.world.item.ItemInstance;
import net.minecraft.world.item.component.BundleContents;
import org.apache.commons.lang3.math.Fraction;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Inject;
import org.spongepowered.asm.mixin.injection.callback.CallbackInfoReturnable;

// Vòng tay gắn kết chỉ xếp được 1 nên mặc định chiếm trọn Túi (64/64).
// Cho vòng tay nhẹ như Túi lồng trong Túi (4/64): bỏ được nhiều vòng và đồ khác cùng một Túi.
@Mixin(BundleContents.class)
public abstract class BundleContentsMixin {
    private static final Fraction SOULFELLOW_BRACELET_WEIGHT = Fraction.getFraction(1, 16);

    @Inject(method = "getWeight", at = @At("HEAD"), cancellable = true)
    private static void soulfellow$lightBracelet(ItemInstance item, CallbackInfoReturnable<DataResult<Fraction>> cir) {
        // Chỉ vòng tay có thành phần BOND_TIER (gắn sẵn khi tạo vật phẩm).
        if (item.get(ModComponents.BOND_TIER) != null) {
            cir.setReturnValue(DataResult.success(SOULFELLOW_BRACELET_WEIGHT));
        }
    }
}
