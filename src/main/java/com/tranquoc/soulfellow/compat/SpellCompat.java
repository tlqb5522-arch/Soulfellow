package com.tranquoc.soulfellow.compat;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.compat.spell.SpellEngineBridge;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.item.ItemStack;
import org.jspecify.annotations.Nullable;

// Beta 2: RPG Series (Spell Engine, không bắt buộc). Lớp này không đụng tới lớp nào của Spell Engine, nên an toàn khi
// không cài mod; mọi việc thật nằm ở compat/spell/SpellEngineBridge (chỉ được nạp khi có mod).
//  - Com niệm phép bằng vũ khí phép (gậy, đũa, sách phép trong túi), sức mạnh phép tính theo giáp / phù phép com mặc.
//  - Phép của chủ (đánh lan, hồi máu lan) coi com của chủ là đồng đội: không trúng com, hồi máu cho com.
public final class SpellCompat {
    private static boolean checked;
    private static boolean available;

    private SpellCompat() {}

    public static boolean available() {
        if (!checked) {
            checked = true;
            available = FabricLoader.getInstance().isModLoaded("spell_engine");
        }
        return available;
    }

    public static void init() {
        if (!available()) {
            return;
        }
        try {
            SpellEngineBridge.init();
            Soulfellow.LOGGER.info("Spell Engine found: companions can cast spells; owners' spells treat their companions as allies");
        } catch (LinkageError | RuntimeException e) {
            available = false;
            Soulfellow.LOGGER.warn("Spell Engine found but its API changed; companions won't cast spells", e);
        }
    }

    // Món này có phép tấn công / hồi máu com niệm được.
    public static boolean hasHarmful(SoulfellowEntity companion, ItemStack weapon) {
        return available() && safe(() -> SpellEngineBridge.has(companion, weapon, true));
    }

    public static boolean hasHelpful(SoulfellowEntity companion, ItemStack weapon) {
        return available() && safe(() -> SpellEngineBridge.has(companion, weapon, false));
    }

    // Món có phép bất kỳ (để giữ trong túi, không đem cất / làm nhiên liệu).
    public static boolean isSpellWeapon(ItemStack stack) {
        return available() && !stack.isEmpty() && safe(() -> SpellEngineBridge.isSpellWeapon(stack));
    }

    // Số thuộc tính tăng sức mạnh phép trên món đồ (giáp pháp sư, thầy tu: mod Spell Power).
    public static int spellPowerBonuses(ItemStack stack) {
        return attributeCount(stack, "spell_power");
    }

    // Số thuộc tính tăng sát thương tầm xa (giáp cung thủ: mod Ranged Weapon API).
    public static int rangedBonuses(ItemStack stack) {
        return attributeCount(stack, "ranged_weapon");
    }

    // Số thuộc tính tăng chí mạng (giáp sát thủ: mod Critical Strike).
    public static int critBonuses(ItemStack stack) {
        return attributeCount(stack, "critical_strike");
    }

    private static int attributeCount(ItemStack stack, String namespace) {
        if (stack.isEmpty()) {
            return 0;
        }
        int n = 0;
        var modifiers = stack.getOrDefault(net.minecraft.core.component.DataComponents.ATTRIBUTE_MODIFIERS,
                net.minecraft.world.item.component.ItemAttributeModifiers.EMPTY);
        for (var entry : modifiers.modifiers()) {
            if (entry.attribute().unwrapKey().map(k -> k.identifier().getNamespace().equals(namespace)).orElse(false)
                    && entry.modifier().amount() > 0.0) {
                n++;
            }
        }
        return n;
    }

    // ---------- Rune ----------

    public static java.util.Set<net.minecraft.world.item.Item> companionRunes(SoulfellowEntity companion) {
        if (!available()) {
            return java.util.Set.of();
        }
        try {
            return SpellEngineBridge.companionRunes(companion);
        } catch (LinkageError | RuntimeException e) {
            return java.util.Set.of();
        }
    }

    public static java.util.Set<net.minecraft.world.item.Item> ownerRunes(net.minecraft.world.entity.player.Player owner) {
        if (!available() || owner == null) {
            return java.util.Set.of();
        }
        try {
            return SpellEngineBridge.ownerRunes(owner);
        } catch (LinkageError | RuntimeException e) {
            return java.util.Set.of();
        }
    }

    public static int ownerCount(net.minecraft.world.entity.player.Player owner, net.minecraft.world.item.Item item) {
        try {
            return SpellEngineBridge.ownerCount(owner, item);
        } catch (LinkageError | RuntimeException e) {
            return 0;
        }
    }

    public static Caster caster(SoulfellowEntity companion) {
        return new Caster(companion);
    }

    private interface Check {
        boolean get();
    }

    private static boolean safe(Check check) {
        try {
            return check.get();
        } catch (LinkageError | RuntimeException e) {
            return false;
        }
    }

    // Một lần niệm (giữ trạng thái giữa các tick).
    public static final class Caster {
        private final SoulfellowEntity companion;
        private @Nullable Object state;

        Caster(SoulfellowEntity companion) {
            this.companion = companion;
        }

        // Chọn phép hợp với mục tiêu; trả tầm phép (khối), hoặc -1 nếu không có phép nào sẵn sàng.
        public float begin(LivingEntity target, boolean harmful) {
            try {
                state = SpellEngineBridge.begin(companion, target, harmful);
                return state == null ? -1.0F : SpellEngineBridge.range(state);
            } catch (LinkageError | RuntimeException e) {
                state = null;
                return -1.0F;
            }
        }

        public boolean active() {
            return state != null;
        }

        // Một tick niệm (chỉ tiến khi thấy mục tiêu và trong tầm). Trả true khi đã phóng phép xong.
        public boolean tick(boolean engaged) {
            if (state == null) {
                return false;
            }
            try {
                boolean done = SpellEngineBridge.tick(state, engaged);
                if (done) {
                    state = null;
                }
                return done;
            } catch (LinkageError | RuntimeException e) {
                state = null;
                return false;
            }
        }

        public void cancel() {
            state = null;
        }
    }
}
