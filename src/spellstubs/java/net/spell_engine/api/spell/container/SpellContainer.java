package net.spell_engine.api.spell.container;

import java.util.List;

public record SpellContainer(ContentType access, String access_param, String pool, String slot, int max_spell_count,
                             List<String> spell_ids, int extra_tier_binding) {
    public enum ContentType { ANY, NONE, MAGIC, ARCHERY, CONTAINED, TAG }
    public boolean isResolver() { throw new AssertionError(); }
    public boolean isValid() { throw new AssertionError(); }
}
