package net.spell_engine.internals;

import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_power.api.SpellPower;

public class SpellExecution {
    public record DeliveryCompletion(boolean success) {}
    public static final class ImpactContext {
        public ImpactContext() { throw new AssertionError(); }
        public ImpactContext power(SpellPower.Result spellPower) { throw new AssertionError(); }
        public ImpactContext target(SpellTarget.FocusMode focusMode) { throw new AssertionError(); }
        public ImpactContext effectiveCaster(LivingEntity effectiveCaster) { throw new AssertionError(); }
    }
}
