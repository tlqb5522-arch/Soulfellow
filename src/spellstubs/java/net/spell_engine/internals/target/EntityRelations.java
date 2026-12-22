package net.spell_engine.internals.target;

import net.minecraft.world.entity.Entity;

public class EntityRelations {
    public record TeamRelation(boolean areTeammates, boolean friendlyFireAllowed) {}
    public interface TeamMatcher { TeamRelation getRelation(Entity attacker, Entity target); }
    public static void registerTeamMatcher(String name, TeamMatcher matcher) { throw new AssertionError(); }
}
