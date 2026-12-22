package net.spell_engine.api.spell.registry;

import net.minecraft.core.Registry;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;

public class SpellRegistry {
    public static final net.minecraft.resources.ResourceKey<Registry<Spell>> KEY = null;
    public static Registry<Spell> from(Level world) { throw new AssertionError(); }
}
