package com.tranquoc.soulfellow.item;

import java.util.function.Consumer;
import net.minecraft.ChatFormatting;
import net.minecraft.network.chat.Component;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.TooltipFlag;
import net.minecraft.world.item.component.TooltipDisplay;

// Khuôn gắn kết: đặt ở ô khuôn của Bàn rèn để nâng bậc Vòng liên kết (mất khuôn sau mỗi lần nâng, như khuôn của game).
// Chế được: 2 Mảnh thạch anh tím, 2 Tơ, 1 Lưu ly. Sau này mỗi bậc có thể có khuôn riêng tìm ở các công trình.
public class BondTemplateItem extends Item {
    public BondTemplateItem(Properties properties) {
        super(properties);
    }

    @Override
    public void appendHoverText(final ItemStack itemStack, final Item.TooltipContext context, final TooltipDisplay display,
                                final Consumer<Component> builder, final TooltipFlag tooltipFlag) {
        builder.accept(Component.translatable("item.soulfellow.bond_template.desc").withStyle(ChatFormatting.GRAY));
        builder.accept(Component.empty());
        builder.accept(Component.translatable("item.soulfellow.bond_template.applies_to").withStyle(ChatFormatting.GRAY));
        builder.accept(Component.literal(" ").append(Component.translatable("item.soulfellow.bond_bracelet")).withStyle(ChatFormatting.BLUE));
        builder.accept(Component.translatable("item.soulfellow.bond_template.ingredients").withStyle(ChatFormatting.GRAY));
        builder.accept(Component.literal(" ").append(Component.translatable("item.soulfellow.bond_template.ingredients_list")).withStyle(ChatFormatting.BLUE));
    }
}
