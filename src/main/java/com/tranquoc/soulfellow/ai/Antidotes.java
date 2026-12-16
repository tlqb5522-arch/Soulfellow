package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.knowledge.ItemKnowledge;
import java.util.Map;
import java.util.Set;
import net.minecraft.core.Holder;
import net.minecraft.core.component.DataComponents;
import net.minecraft.resources.Identifier;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.effect.MobEffect;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;

// Thuốc giải của Fright's Delight: món cho Tâm trí vững vàng gỡ Hoảng loạn / Ớn lạnh,
// món cho Cơn đói xác sống gỡ Nhiễm bệnh / Đói. Không cần Fright's lúc build: so theo id hiệu ứng.
public final class Antidotes {
    private static final Identifier FORTIFIED_MIND = Identifier.fromNamespaceAndPath("frightsdelight", "fortified_mind");
    private static final Identifier UNDEAD_HUNGER = Identifier.fromNamespaceAndPath("frightsdelight", "undead_hunger");
    // hiệu ứng xấu → hiệu ứng giải
    private static final Map<Identifier, Identifier> CURES = Map.of(
            Identifier.fromNamespaceAndPath("frightsdelight", "hysteria"), FORTIFIED_MIND,
            Identifier.fromNamespaceAndPath("frightsdelight", "chills"), FORTIFIED_MIND,
            Identifier.fromNamespaceAndPath("frightsdelight", "infected"), UNDEAD_HUNGER,
            Identifier.fromNamespaceAndPath("minecraft", "hunger"), UNDEAD_HUNGER);

    private Antidotes() {}

    // Ô túi có món giải được một hiệu ứng xấu đang dính (món giải mà tự nó có hiệu ứng xấu thì bỏ qua); -1 nếu không có.
    public static int slot(SoulfellowEntity companion) {
        Set<Identifier> wanted = new java.util.HashSet<>();
        for (MobEffectInstance active : companion.getActiveEffects()) {
            Identifier bad = id(active.getEffect());
            Identifier cure = bad == null ? null : CURES.get(bad);
            // Đang có sẵn hiệu ứng giải thì thôi
            if (cure != null && !hasEffect(companion, cure)) {
                wanted.add(cure);
            }
        }
        if (wanted.isEmpty()) {
            return -1;
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (!stack.isEmpty() && !ItemKnowledge.hasHarmfulEffect(stack) && givesAny(stack, wanted)) {
                return i;
            }
        }
        return -1;
    }

    private static boolean givesAny(ItemStack stack, Set<Identifier> effects) {
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable == null) {
            return false;
        }
        for (ConsumeEffect effect : consumable.onConsumeEffects()) {
            if (effect instanceof ApplyStatusEffectsConsumeEffect apply) {
                for (MobEffectInstance instance : apply.effects()) {
                    Identifier given = id(instance.getEffect());
                    if (given != null && effects.contains(given)) {
                        return true;
                    }
                }
            }
        }
        return false;
    }

    private static boolean hasEffect(SoulfellowEntity companion, Identifier effect) {
        for (MobEffectInstance active : companion.getActiveEffects()) {
            if (effect.equals(id(active.getEffect()))) {
                return true;
            }
        }
        return false;
    }

    private static Identifier id(Holder<MobEffect> effect) {
        return effect.unwrapKey().map(key -> key.identifier()).orElse(null);
    }
}
