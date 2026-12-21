package net.spell_power.api;

import net.minecraft.world.entity.LivingEntity;

public class SpellPower {
    public record Result(SpellSchool school, double baseValue, double criticalChance, double criticalDamage) {}
    public static Result getSpellPower(SpellSchool school, LivingEntity entity) { throw new AssertionError(); }
}
