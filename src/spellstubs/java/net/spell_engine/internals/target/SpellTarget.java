package net.spell_engine.internals.target;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;

public class SpellTarget {
    public enum Intent { HELPFUL, HARMFUL }
    public enum FocusMode { DIRECT, AREA }
    public record SearchResult(List<Entity> entities, Vec3 location) {
        public static SearchResult empty() { throw new AssertionError(); }
    }
    public static SearchResult findTargets(LivingEntity caster, Holder<Spell> spellEntry, SearchResult previous, boolean filterInvalidTargets) {
        throw new AssertionError();
    }
}
