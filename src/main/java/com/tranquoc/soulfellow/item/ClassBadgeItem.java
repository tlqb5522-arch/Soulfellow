package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.entity.CombatClass;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Beta 2: Huy hiệu nhân vật. Com giữ Huy hiệu nào trong túi thì theo nghề đó (entity/CombatClass).
public class ClassBadgeItem extends Item {
    private final CombatClass combatClass;

    public ClassBadgeItem(CombatClass combatClass, Properties properties) {
        super(properties);
        this.combatClass = combatClass;
    }

    public CombatClass combatClass() {
        return combatClass;
    }

    public static @Nullable CombatClass of(ItemStack stack) {
        return stack.getItem() instanceof ClassBadgeItem badge ? badge.combatClass : null;
    }
}
