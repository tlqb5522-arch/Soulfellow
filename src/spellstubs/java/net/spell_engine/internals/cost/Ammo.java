package net.spell_engine.internals.cost;

import java.util.List;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;

public class Ammo {
    public record Searched(net.minecraft.tags.TagKey<net.minecraft.world.item.Item> tag, net.minecraft.world.item.Item item) {
        public static Searched from(String stringId) { throw new AssertionError(); }
        public boolean matches(ItemStack stack) { throw new AssertionError(); }
    }
    public record Source(ItemStack itemStack, int found, boolean isContainer) {}
    public static List<Source> findSources(Player player, Searched searched, int totalAmount) { throw new AssertionError(); }
}
