package com.tranquoc.soulfellow.ai;

import com.tranquoc.soulfellow.entity.CombatClass;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.ClassBadgeItem;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;
import java.util.EnumMap;
import java.util.Map;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.item.ItemStack;

// Beta 2: trò nhập vai. Com thích nghề nào bao nhiêu, theo tính cách (mỗi nét nhân theo mức) cộng một chút sở thích
// riêng (cố định theo từng com).
public final class RolePlay {
    private static final Map<CombatClass, Map<Trait, Float>> LIKES = new EnumMap<>(CombatClass.class);

    static {
        like(CombatClass.MAGE, Trait.CURIOUS, 2.0F, Trait.FOCUSED, 1.0F, Trait.SERIOUS, 1.0F, Trait.CAUTIOUS, 1.0F,
                Trait.QUIET, 0.5F, Trait.FRAIL, 1.0F, Trait.RECKLESS, -1.0F, Trait.HARDY, -0.5F);
        like(CombatClass.PRIEST, Trait.FORGIVING, 2.0F, Trait.PROTECTIVE, 1.5F, Trait.GENEROUS, 1.0F,
                Trait.FRIENDLY, 1.0F, Trait.LOYAL, 1.0F, Trait.VENGEFUL, -1.5F, Trait.GRUMPY, -1.0F);
        like(CombatClass.ARCHER, Trait.SHARP_EYED, 2.0F, Trait.CAUTIOUS, 1.0F, Trait.INDEPENDENT, 1.0F,
                Trait.COWARDLY, 1.0F, Trait.QUIET, 0.5F, Trait.NEAR_SIGHTED, -2.0F, Trait.CLUMSY, -0.5F);
        like(CombatClass.WARRIOR, Trait.BRAVE, 2.0F, Trait.HARDY, 1.5F, Trait.RECKLESS, 1.0F, Trait.BOLD, 1.0F,
                Trait.VENGEFUL, 0.5F, Trait.COWARDLY, -2.0F, Trait.FRAIL, -1.5F);
        like(CombatClass.ROGUE, Trait.INDEPENDENT, 1.5F, Trait.PLAYFUL, 1.0F, Trait.SHY, 1.0F, Trait.JEALOUS, 1.0F,
                Trait.STINGY, 0.5F, Trait.RECKLESS, 0.5F, Trait.CLUMSY, -2.0F, Trait.TALKATIVE, -0.5F);
        like(CombatClass.PALADIN, Trait.PROTECTIVE, 2.0F, Trait.LOYAL, 1.5F, Trait.BRAVE, 1.0F, Trait.SERIOUS, 1.0F,
                Trait.HARDY, 0.5F, Trait.FORGIVING, 0.5F, Trait.COWARDLY, -1.5F);
    }

    private static void like(CombatClass c, Object... pairs) {
        Map<Trait, Float> m = new EnumMap<>(Trait.class);
        for (int i = 0; i < pairs.length; i += 2) {
            m.put((Trait) pairs[i], (Float) pairs[i + 1]);
        }
        LIKES.put(c, m);
    }

    private RolePlay() {}

    // Điểm thích nghề theo tính cách (dùng cho GameTest).
    public static float traitScore(TraitView view, CombatClass c) {
        float score = 0.0F;
        for (Map.Entry<Trait, Float> e : LIKES.getOrDefault(c, Map.of()).entrySet()) {
            score += view.strength(e.getKey()) * e.getValue();
        }
        return score;
    }

    // Sở thích riêng: -0,75..0,75, cố định theo com và nghề.
    private static float taste(SoulfellowEntity companion, CombatClass c) {
        long h = companion.getUUID().getLeastSignificantBits() * 31L + c.ordinal() * 1_000_003L;
        h ^= (h >>> 17);
        return ((h & 0xFFFF) / 65535.0F - 0.5F) * 1.5F;
    }

    public static float score(SoulfellowEntity companion, CombatClass c) {
        return c == CombatClass.AUTO ? -10.0F : traitScore(companion, c) + taste(companion, c);
    }

    // Huy hiệu com đang giữ (ô trong túi), -1 nếu không có.
    public static int badgeSlot(SoulfellowEntity companion) {
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (ClassBadgeItem.of(bag.getItem(i)) != null) {
                return i;
            }
        }
        return -1;
    }

    public static CombatClass badgeClass(SoulfellowEntity companion) {
        int slot = badgeSlot(companion);
        if (slot < 0) {
            return CombatClass.AUTO;
        }
        CombatClass c = ClassBadgeItem.of(companion.getBag().getItem(slot));
        return c == null ? CombatClass.AUTO : c;
    }

    public static boolean isBadge(ItemStack stack) {
        return ClassBadgeItem.of(stack) != null;
    }
}
