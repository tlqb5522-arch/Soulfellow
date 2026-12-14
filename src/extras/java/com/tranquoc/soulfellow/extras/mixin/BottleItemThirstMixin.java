package com.tranquoc.soulfellow.extras.mixin;

import com.tranquoc.soulfellow.survival.Thirst;
import net.minecraft.core.Holder;
import net.minecraft.world.item.BottleItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.alchemy.Potion;
import net.minecraft.world.item.alchemy.PotionContents;
import org.spongepowered.asm.mixin.Mixin;
import org.spongepowered.asm.mixin.injection.At;
import org.spongepowered.asm.mixin.injection.Redirect;

// Khát nước: Chai thủy tinh múc ở sông hồ ra Chai nước bẩn (múc ở Vạc vẫn là Chai nước sạch, vì đi đường khác).
@Mixin(BottleItem.class)
public abstract class BottleItemThirstMixin {
    @Redirect(method = "use", at = @At(value = "INVOKE",
            target = "Lnet/minecraft/world/item/alchemy/PotionContents;createItemStack(Lnet/minecraft/world/item/Item;Lnet/minecraft/core/Holder;)Lnet/minecraft/world/item/ItemStack;"))
    private ItemStack soulfellow$dirtyWater(Item item, Holder<Potion> potion) {
        return Thirst.dirtyWaterEnabled() ? Thirst.dirtyBottle() : PotionContents.createItemStack(item, potion);
    }
}
