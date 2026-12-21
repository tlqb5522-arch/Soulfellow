package net.spell_engine.internals;

import net.minecraft.core.Holder;
import net.minecraft.world.entity.LivingEntity;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.internals.casting.SpellCast;

public class SpellParameters {
    public static float getRange(LivingEntity caster, Holder<Spell> spellEntry) { throw new AssertionError(); }
    public static SpellCast.Duration getCastTimeDetails(LivingEntity caster, Spell spell) { throw new AssertionError(); }
    public static boolean isInstant(Spell spell) { throw new AssertionError(); }
    public static boolean isChanneled(Spell spell) { throw new AssertionError(); }
    public static float getCooldownDuration(LivingEntity caster, Holder<Spell> spellEntry) { throw new AssertionError(); }
}
