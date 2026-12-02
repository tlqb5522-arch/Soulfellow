package com.tranquoc.soulfellow.knowledge;

import com.tranquoc.soulfellow.Soulfellow;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.Registries;
import net.minecraft.tags.ItemTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.effect.MobEffectCategory;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.ProjectileWeaponItem;
import net.minecraft.world.item.component.Consumable;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.consume_effects.ApplyStatusEffectsConsumeEffect;
import net.minecraft.world.item.consume_effects.ConsumeEffect;
import net.minecraft.world.item.equipment.Equippable;

// A6a: hiểu biết vật phẩm. Dịch vụ chỉ đọc mà mọi phần của Companion cùng tra: món này là gì, có được dùng không.
// Companion biết công dụng mọi món, nhưng chỉ dùng đúng lúc. Nguồn hiểu biết theo thứ tự:
//   1. Data component của món (thức ăn, consumable, equippable, tool, weapon...), nên đồ của mod khác cũng được nhận ra.
//   2. Item tag của mod (data/soulfellow/tags/item/*.json), modpack thêm món được mà không sửa code:
//      soulfellow:filler_blocks (khối dùng để xây hộp, bắc cầu), soulfellow:reserved (không bao giờ tự dùng),
//      soulfellow:dangerous (không bao giờ dùng, từ chối khi được bảo).
public final class ItemKnowledge {

    public static final TagKey<Item> FILLER_BLOCKS = TagKey.create(Registries.ITEM, Soulfellow.id("filler_blocks"));
    public static final TagKey<Item> RESERVED = TagKey.create(Registries.ITEM, Soulfellow.id("reserved"));
    public static final TagKey<Item> DANGEROUS = TagKey.create(Registries.ITEM, Soulfellow.id("dangerous"));

    // Vai trò chính của một món với Companion. Mỗi món chỉ có một vai trò, xét theo thứ tự khai báo trong role().
    public enum Role {
        REVIVAL_ITEM,   // Táo vàng phù phép: dành để cứu Companion gục (A4)
        EMERGENCY_FOOD, // Táo vàng, Quả chorus: chỉ ăn lúc cấp cứu
        HARMFUL_FOOD,   // ăn vào bị hiệu ứng xấu: không bao giờ ăn
        FOOD,           // đồ ăn hằng ngày
        DANGEROUS,      // nổ, cháy: không bao giờ dùng
        RESERVED,       // elytra, ngọc Ender, Vật tổ bất tử...: không tự mặc, không tự dùng
        WEAPON,
        ARMOR,
        TOOL,
        FILLER_BLOCK,
        OTHER           // còn lại: để cho chủ
    }

    private ItemKnowledge() {
    }

    public static Role role(ItemStack stack) {
        if (stack.isEmpty()) {
            return Role.OTHER;
        }
        if (stack.is(Items.ENCHANTED_GOLDEN_APPLE)) {
            return Role.REVIVAL_ITEM;
        }
        if (stack.is(Items.GOLDEN_APPLE) || stack.is(Items.CHORUS_FRUIT)) {
            return Role.EMERGENCY_FOOD;
        }
        if (stack.has(DataComponents.FOOD)) {
            return hasHarmfulEffect(stack) ? Role.HARMFUL_FOOD : Role.FOOD;
        }
        if (stack.is(DANGEROUS)) {
            return Role.DANGEROUS;
        }
        if (stack.is(RESERVED) || stack.has(DataComponents.GLIDER)) {
            return Role.RESERVED;
        }
        // Cuốc chim, xẻng, cuốc đất có cả component WEAPON (đánh được) nhưng là công cụ.
        if (stack.is(ItemTags.PICKAXES) || stack.is(ItemTags.SHOVELS) || stack.is(ItemTags.HOES)) {
            return Role.TOOL;
        }
        if (isWeapon(stack)) {
            return Role.WEAPON;
        }
        if (isWearableArmor(stack)) {
            return Role.ARMOR;
        }
        if (stack.has(DataComponents.TOOL) || stack.is(Items.FISHING_ROD) || stack.is(Items.FLINT_AND_STEEL)) {
            return Role.TOOL;
        }
        if (stack.is(FILLER_BLOCKS)) {
            return Role.FILLER_BLOCK;
        }
        return Role.OTHER;
    }

    // Đồ cần thiết, Companion tự nhặt (A5c): khối để đặt, vũ khí, công cụ, giáp, thức ăn không hại.
    public static boolean isUseful(ItemStack stack) {
        return switch (role(stack)) {
            case FILLER_BLOCK, WEAPON, TOOL, ARMOR, FOOD, EMERGENCY_FOOD, REVIVAL_ITEM -> true;
            default -> false;
        };
    }

    // Được tự mặc vào người. Elytra (RESERVED) không tính: Companion không tự bay.
    public static boolean mayAutoEquip(ItemStack stack) {
        return role(stack) == Role.ARMOR;
    }

    // Đồ Companion không bao giờ tự dùng; chủ bảo dùng đồ nguy hiểm thì từ chối và giải thích (describe).
    public static boolean isForbiddenToUse(ItemStack stack) {
        Role role = role(stack);
        return role == Role.DANGEROUS || role == Role.RESERVED || role == Role.HARMFUL_FOOD;
    }

    // Câu giải thích công dụng, dùng khi từ chối và sau này cho thoại / LLM (để không tự bịa công dụng).
    public static String describe(ItemStack stack) {
        String name = stack.getHoverName().getString();
        return switch (role(stack)) {
            case REVIVAL_ITEM -> name + " cứu được bạn đồng hành đang gục ngay lập tức, nên mình để dành.";
            case EMERGENCY_FOOD -> name + " chỉ dùng lúc nguy cấp, nên mình để dành.";
            case HARMFUL_FOOD -> name + " ăn vào sẽ bị hiệu ứng xấu, mình không ăn đâu.";
            case FOOD -> name + " là đồ ăn, ăn vào no và hồi máu.";
            case DANGEROUS -> name + " gây nổ hoặc cháy, có thể phá công trình và làm bị thương người gần đó. Mình không dùng.";
            case RESERVED -> name + " là đồ quý của bạn, mình không tự dùng.";
            case WEAPON -> name + " là vũ khí.";
            case ARMOR -> name + " là giáp, mặc vào chịu đòn tốt hơn.";
            case TOOL -> name + " là công cụ.";
            case FILLER_BLOCK -> name + " là khối thường, mình dùng để xây chỗ trốn hay bắc cầu.";
            case OTHER -> name + " mình không cần, để lại cho bạn.";
        };
    }

    // ---------- Phân loại chi tiết ----------

    // Vũ khí và đồ chiến đấu: kiếm/rìu/chùy/đinh ba/giáo, cung/nỏ và tên, khiên, đồ ném dùng trong trận (A2e).
    public static boolean isWeapon(ItemStack stack) {
        return stack.has(DataComponents.WEAPON)
                || stack.has(DataComponents.KINETIC_WEAPON)
                || stack.has(DataComponents.BLOCKS_ATTACKS)
                || stack.getItem() instanceof ProjectileWeaponItem
                || stack.is(ItemTags.ARROWS)
                || stack.is(Items.TRIDENT) || stack.is(Items.MACE)
                || stack.is(Items.SNOWBALL) || stack.is(Items.WIND_CHARGE);
    }

    // Giáp mặc người thật sự cộng điểm giáp / độ cứng ở ô đó; không tính bí ngô khắc, đầu mob, elytra.
    // Mọi vật phẩm đều có thành phần ATTRIBUTE_MODIFIERS (rỗng) nên phải tính ra số, như Mob.compareArmor.
    public static boolean isWearableArmor(ItemStack stack) {
        Equippable equippable = stack.get(DataComponents.EQUIPPABLE);
        if (equippable == null || equippable.slot().getType() != EquipmentSlot.Type.HUMANOID_ARMOR
                || stack.has(DataComponents.GLIDER)) {
            return false;
        }
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        EquipmentSlot slot = equippable.slot();
        return modifiers.compute(Attributes.ARMOR, 0.0, slot) > 0.0
                || modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot) > 0.0;
    }

    // Ăn vào có hiệu ứng xấu (Thịt thối, Mắt nhện, Cá nóc, Khoai tây độc, Thịt gà sống...).
    public static boolean hasHarmfulEffect(ItemStack stack) {
        Consumable consumable = stack.get(DataComponents.CONSUMABLE);
        if (consumable == null) {
            return false;
        }
        for (ConsumeEffect effect : consumable.onConsumeEffects()) {
            if (effect instanceof ApplyStatusEffectsConsumeEffect apply) {
                for (MobEffectInstance instance : apply.effects()) {
                    if (instance.getEffect().value().getCategory() == MobEffectCategory.HARMFUL) {
                        return true;
                    }
                }
            }
        }
        return false;
    }
}
