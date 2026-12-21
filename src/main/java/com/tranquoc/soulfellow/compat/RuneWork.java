package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.HashMap;
import java.util.HashSet;
import java.util.List;
import java.util.Map;
import java.util.Set;
import java.util.WeakHashMap;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.resources.Identifier;
import net.minecraft.tags.TagKey;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.level.block.Block;
import org.jspecify.annotations.Nullable;

// Beta 2: Rune (mod Runes của RPG Series): đạn cho phép thuật, cả của chủ lẫn của com.
// Công thức chép theo mod Runes: 1 đá (thẻ stone_tool_materials: Đá cuội...) + 1 nguyên liệu
//   - nguyên liệu nhỏ (Mảnh thạch anh tím, Than / Than củi / Thuốc súng, Quả cầu tuyết, Hạt vàng): tay 2, Bàn chế rune 8;
//   - nguyên liệu lớn (Ngọc Ender / khối Thạch anh tím, Bột Blaze, Băng, Sáp ong / Thỏi vàng): tay 4, Bàn chế rune 16.
// Bàn chế rune (Rune Crafting Altar): 2 Thỏi vàng + 5 Đá / Đá nhẵn / Điorit, Andesit mài ("G#G", " # ", "###").
// Com: giữ 32 Rune mỗi loại mình dùng; ở nhà thì chế thêm cho đủ 64 mỗi loại chủ dùng rồi cất vào rương;
// chủ còn dưới 16 thì đưa cho chủ (tới 32).
public final class RuneWork {
    public static final int COMPANION_KEEP = 32;
    public static final int OWNER_LOW = 16;
    public static final int OWNER_GIVE = 32;
    public static final int HOME_STOCK = 64;

    public record Rune(Item rune, String school) {
        public TagKey<Item> small() {
            return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("runes", "rune_crafting/reagent/" + school + "_small"));
        }

        public TagKey<Item> medium() {
            return TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("runes", "rune_crafting/reagent/" + school + "_medium"));
        }
    }

    public static final TagKey<Item> BASE = net.minecraft.tags.ItemTags.STONE_TOOL_MATERIALS;
    public static final TagKey<Item> FANCY_STONE = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("runes", "fancy_stone_materials"));

    private static boolean checked;
    private static boolean available;
    private static List<Rune> runes = List.of();
    private static @Nullable Block altar;
    private static @Nullable Item altarItem;

    private record Need(long time, Set<Item> mine, Set<Item> owner) {}

    private static final Map<SoulfellowEntity, Need> NEEDS = new WeakHashMap<>();

    private RuneWork() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            available = SpellCompat.available() && FabricLoader.getInstance().isModLoaded("runes");
            if (available) {
                java.util.ArrayList<Rune> list = new java.util.ArrayList<>();
                for (String school : new String[] {"arcane", "fire", "frost", "healing"}) {
                    BuiltInRegistries.ITEM.getOptional(Identifier.fromNamespaceAndPath("runes", school + "_stone"))
                            .ifPresent(item -> list.add(new Rune(item, school)));
                }
                runes = List.copyOf(list);
                altar = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath("runes", "crafting_altar")).orElse(null);
                altarItem = altar == null ? null : altar.asItem();
                available = !runes.isEmpty();
            }
        }
        return available;
    }

    public static List<Rune> runes() {
        return available() ? runes : List.of();
    }

    public static @Nullable Block altar() {
        return available() ? altar : null;
    }

    public static @Nullable Item altarItem() {
        return available() ? altarItem : null;
    }

    public static @Nullable Rune runeOf(ItemStack stack) {
        for (Rune r : runes()) {
            if (stack.is(r.rune())) {
                return r;
            }
        }
        return null;
    }

    // Rune com dùng / chủ dùng (tính lại 10 giây một lần).
    private static Need need(SoulfellowEntity companion) {
        long now = companion.level().getGameTime();
        Need n = NEEDS.get(companion);
        if (n == null || now - n.time() > 200) {
            Player owner = companion.getOwnerPlayer();
            n = new Need(now, SpellCompat.companionRunes(companion), owner == null ? Set.of() : SpellCompat.ownerRunes(owner));
            if (owner != null && !n.owner().isEmpty()) {
                rememberOwner(companion, n.owner());
            }
            NEEDS.put(companion, n);
        }
        return n;
    }

    // Chủ có lúc không cầm gậy (đi đào...): nhớ loại Rune chủ từng dùng để vẫn chế sẵn.
    private static final Map<java.util.UUID, Set<Item>> OWNER_SEEN = new HashMap<>();

    private static void rememberOwner(SoulfellowEntity companion, Set<Item> items) {
        java.util.UUID id = companion.getOwnerUuid();
        if (id != null) {
            OWNER_SEEN.computeIfAbsent(id, k -> new HashSet<>()).addAll(items);
        }
    }

    public static Set<Item> mine(SoulfellowEntity companion) {
        return available() ? need(companion).mine() : Set.of();
    }

    public static Set<Item> owners(SoulfellowEntity companion) {
        if (!available()) {
            return Set.of();
        }
        need(companion);
        java.util.UUID id = companion.getOwnerUuid();
        return id == null ? Set.of() : OWNER_SEEN.getOrDefault(id, Set.of());
    }

    public static Set<Item> wanted(SoulfellowEntity companion) {
        Set<Item> all = new HashSet<>(mine(companion));
        all.addAll(owners(companion));
        return all;
    }

    public static int count(SimpleContainer bag, java.util.function.Predicate<ItemStack> p) {
        int n = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (p.test(bag.getItem(i))) {
                n += bag.getItem(i).getCount();
            }
        }
        return n;
    }

    // Còn thiếu loại Rune nào (com giữ 32 loại mình dùng; ở nhà thêm 64 loại chủ dùng tính cả rương).
    public static boolean short_(SoulfellowEntity companion, Rune r, int homeStock) {
        int inBag = count(companion.getBag(), s -> s.is(r.rune()));
        if (mine(companion).contains(r.rune()) && inBag < COMPANION_KEEP) {
            return true;
        }
        return owners(companion).contains(r.rune()) && inBag + homeStock < HOME_STOCK + (mine(companion).contains(r.rune()) ? COMPANION_KEEP : 0);
    }

    // Nguyên liệu Rune đang cần (nhặt, giữ, không cất).
    public static boolean isReagentFor(Rune r, ItemStack stack) {
        return stack.is(r.small()) || stack.is(r.medium());
    }

    public static boolean wantsReagent(SoulfellowEntity companion, ItemStack stack) {
        if (!available() || stack.isEmpty()) {
            return false;
        }
        Set<Item> want = wanted(companion);
        for (Rune r : runes) {
            if (want.contains(r.rune()) && isReagentFor(r, stack)) {
                return true;
            }
        }
        return false;
    }

    // Về nhà cất đồ: Rune com dùng giữ 32 (dư cất cho chủ), nguyên liệu Rune giữ hết; -2 = không liên quan.
    public static int storeKeep(SoulfellowEntity companion, ItemStack stack) {
        if (!available() || stack.isEmpty()) {
            return -2;
        }
        Rune r = runeOf(stack);
        if (r != null) {
            return mine(companion).contains(r.rune()) ? COMPANION_KEEP : 0;
        }
        if (wantsReagent(companion, stack)) {
            return -1;
        }
        if (altarItem != null && stack.is(altarItem)) {
            return 1;
        }
        return -2;
    }

    // Chế một mẻ Rune (một đá + một nguyên liệu). `atAltar`: đứng ở Bàn chế rune (gấp 4 lần chế tay).
    // Ưu tiên nguyên liệu nhỏ (Than, Hạt vàng, Quả cầu tuyết...) vì cùng một khối thì nhỏ rẻ hơn.
    public static int craftOnce(SoulfellowEntity companion, Rune r, boolean atAltar) {
        SimpleContainer bag = companion.getBag();
        int baseSlot = slotOf(bag, s -> s.is(BASE));
        if (baseSlot < 0) {
            return 0;
        }
        int reagentSlot = slotOf(bag, s -> s.is(r.small()));
        boolean medium = false;
        if (reagentSlot < 0) {
            reagentSlot = slotOf(bag, s -> s.is(r.medium()) && !s.is(Items.GOLD_INGOT));
            medium = reagentSlot >= 0;
        }
        if (reagentSlot < 0) {
            return 0;
        }
        int made = (medium ? 4 : 2) * (atAltar ? 4 : 1);
        bag.getItem(baseSlot).shrink(1);
        bag.getItem(reagentSlot).shrink(1);
        ItemStack out = new ItemStack(r.rune(), made);
        ItemStack left = bag.addItem(out);
        if (!left.isEmpty()) {
            companion.spawnAtLocation((net.minecraft.server.level.ServerLevel) companion.level(), left);
        }
        bag.setChanged();
        return made;
    }

    // Rune Hồi máu: Thỏi vàng đổi ra 9 Hạt vàng (Hạt vàng là nguyên liệu nhỏ: 9 × 8 = 72 Rune thay vì 16).
    public static boolean nuggetsFromGold(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        int slot = slotOf(bag, s -> s.is(Items.GOLD_INGOT));
        if (slot < 0) {
            return false;
        }
        bag.getItem(slot).shrink(1);
        ItemStack left = bag.addItem(new ItemStack(Items.GOLD_NUGGET, 9));
        if (!left.isEmpty()) {
            companion.spawnAtLocation((net.minecraft.server.level.ServerLevel) companion.level(), left);
        }
        bag.setChanged();
        return true;
    }

    public static int slotOf(SimpleContainer bag, java.util.function.Predicate<ItemStack> p) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (!bag.getItem(i).isEmpty() && p.test(bag.getItem(i))) {
                return i;
            }
        }
        return -1;
    }

    // Lò nung: còn thiếu Rune Lửa mà không có Than thì nung Khúc gỗ ra Than củi.
    public static boolean wantsCharcoal(SoulfellowEntity companion) {
        if (!available()) {
            return false;
        }
        for (Rune r : runes) {
            if (r.school().equals("fire") && wanted(companion).contains(r.rune())
                    && count(companion.getBag(), s -> s.is(r.rune())) < COMPANION_KEEP
                    && count(companion.getBag(), s -> s.is(r.small()) || s.is(r.medium())) < 4) {
                return true;
            }
        }
        return false;
    }
}
