package net.spell_engine.internals.container;

import java.util.List;
import net.minecraft.core.Holder;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.level.Level;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.container.SpellContainer;

public class SpellContainerSource {
    public static List<Holder<Spell>> activeSpellsOf(net.minecraft.world.entity.player.Player player) { throw new AssertionError(); }
    public record SourcedContainer(String name, ItemStack itemStack, SpellContainer container) {}
    public static List<Holder<Spell>> mergedContainerSources(List<SourcedContainer> sources, SpellContainer.ContentType contentType,
                                                             String accessParams, Spell.Type type, Level world) {
        throw new AssertionError();
    }
}
