package net.spell_engine.internals.delivery;

import java.util.function.Consumer;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.SpellExecution.DeliveryCompletion;
import net.spell_engine.internals.SpellExecution.ImpactContext;
import net.spell_engine.internals.target.SpellTarget;

public class SpellDelivery {
    public static boolean resolveAndDeliver(Level world, LivingEntity caster, Holder<Spell> spellEntry,
                                            SpellTarget.SearchResult targetResult, ImpactContext context,
                                            Consumer<DeliveryCompletion> completion) {
        throw new AssertionError();
    }
}
