package com.tranquoc.soulfellow.client;

import com.tranquoc.soulfellow.registry.ExtrasItems;
import com.tranquoc.soulfellow.survival.Temperature;
import net.fabricmc.fabric.api.client.item.v1.ItemTooltipCallback;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;

// Một dòng trong chú thích: món này giúp gì khi nóng, lạnh. Thân nhiệt tắt thì không ghi.
public final class WarmthTooltip {
    private WarmthTooltip() {}

    public static void register() {
        ItemTooltipCallback.EVENT.register((stack, context, flag, lines) -> {
            String key = Temperature.on() ? key(stack) : null;
            if (key != null) {
                lines.add(Math.min(1, lines.size()), Component.translatable("soulfellow.warmth." + key).withStyle("warm".equals(key) ? ChatFormatting.GOLD : ChatFormatting.AQUA));
            }
        });
    }

    private static String key(ItemStack stack) {
        if (stack.is(ExtrasItems.CONICAL_HAT)) {
            return "hat";
        }
        if (stack.is(Temperature.CLOTH)) {
            return "cloth";
        }
        if (stack.is(Items.LEATHER_HELMET) || stack.is(Items.LEATHER_CHESTPLATE) || stack.is(Items.LEATHER_LEGGINGS) || stack.is(Items.LEATHER_BOOTS)) {
            return "warm";
        }
        return stack.is(Temperature.COOLING_STRONG) ? "cold_food" : stack.is(Temperature.COOLING_LIGHT) ? "cool_drink" : null;
    }
}
