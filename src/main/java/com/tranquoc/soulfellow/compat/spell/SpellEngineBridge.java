package com.tranquoc.soulfellow.compat.spell;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.WeakHashMap;
import net.minecraft.core.Holder;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.util.Mth;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.SimpleContainer;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.phys.Vec3;
import net.spell_engine.api.spell.Spell;
import net.spell_engine.api.spell.container.SpellContainer;
import net.spell_engine.api.spell.container.SpellContainerHelper;
import net.spell_engine.api.spell.registry.SpellRegistry;
import net.spell_engine.fx.ReleaseFx;
import net.spell_engine.internals.SpellExecution;
import net.spell_engine.internals.SpellParameters;
import net.spell_engine.internals.container.SpellContainerSource;
import net.spell_engine.internals.delivery.SpellDelivery;
import net.spell_engine.internals.target.EntityRelations;
import net.spell_engine.internals.target.SpellIntents;
import net.spell_engine.internals.target.SpellTarget;
import net.spell_power.api.SpellPower;
import org.jspecify.annotations.Nullable;

// Phần dùng trực tiếp Spell Engine (chỉ nạp khi có mod; gọi qua compat/SpellCompat).
// Com niệm phép theo cách của "triệu hồi" trong Spell Engine (MobCastController): chọn phép, đứng trong tầm, đếm thời
// gian niệm khi thấy mục tiêu, quay mặt về mục tiêu rồi phóng (không tốn đồ, hồi chiêu tự tính).
// Phép dùng được: chủ động, không phải loại giữ nạp (CHARGE) hay niệm liên tục (CHANNEL), đánh / chữa trực tiếp, bắn
// đạn, thiên thạch, đám mây (không dùng phép bắn tên hay phép cận chiến).
public final class SpellEngineBridge {
    private static final Map<SoulfellowEntity, Map<Identifier, Long>> COOLDOWNS = new WeakHashMap<>();

    private SpellEngineBridge() {}

    public static void init() {
        // Com, chủ và thú / com khác của cùng chủ là đồng đội (không tính sát thương đồng đội): phép đánh lan không
        // trúng nhau, phép hồi máu có tác dụng cho nhau.
        EntityRelations.registerTeamMatcher("soulfellow", (a, b) -> sameParty(a, b)
                ? new EntityRelations.TeamRelation(true, false) : null);
    }

    private static java.util.@Nullable UUID partyOf(Entity e) {
        if (e instanceof SoulfellowEntity c) {
            return c.getOwnerUuid();
        }
        if (e instanceof Player p) {
            return p.getUUID();
        }
        return null;
    }

    private static boolean sameParty(Entity a, Entity b) {
        if (!(a instanceof SoulfellowEntity) && !(b instanceof SoulfellowEntity)) {
            return false;
        }
        java.util.UUID pa = partyOf(a);
        return pa != null && pa.equals(partyOf(b));
    }

    // ---------- Phép của một món ----------

    public static boolean isSpellWeapon(ItemStack stack) {
        SpellContainer c = SpellContainerHelper.containerFromItemStack(stack);
        return c != null && c.isValid();
    }

    // Phép chủ động com dùng được khi cầm `weapon` (gộp sách phép trong túi, giáp, tay trái như người chơi).
    private static List<Holder<Spell>> actives(SoulfellowEntity companion, ItemStack weapon) {
        SpellContainer held = SpellContainerHelper.containerFromItemStack(weapon);
        if (held == null || !held.isResolver()) {
            return List.of();
        }
        var registry = SpellRegistry.from(companion.level());
        if (held.access() == SpellContainer.ContentType.CONTAINED) {
            List<Holder<Spell>> list = new ArrayList<>();
            for (String id : held.spell_ids()) {
                Identifier rl = Identifier.tryParse(id);
                if (rl != null) {
                    registry.get(rl).ifPresent(h -> {
                        if (h.value().type == Spell.Type.ACTIVE) {
                            list.add(h);
                        }
                    });
                }
            }
            return list;
        }
        List<SpellContainerSource.SourcedContainer> sources = new ArrayList<>();
        add(sources, "main_hand", weapon);
        add(sources, "off_hand", companion.getOffhandItem());
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD}) {
            add(sources, "armor", companion.getItemBySlot(slot));
        }
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack s = bag.getItem(i);
            SpellContainer c = s.isEmpty() ? null : SpellContainerHelper.containerFromItemStack(s);
            if (c != null && c.isValid() && !c.isResolver()) {
                sources.add(new SpellContainerSource.SourcedContainer("bag", s, withPool(registry, c))); // sách phép, cuộn phép
            }
        }
        return SpellContainerSource.mergedContainerSources(sources, held.access(), held.access_param(), Spell.Type.ACTIVE,
                companion.level());
    }

    // Sách phép: người chơi mở khóa phép trong sách bằng cây kỹ năng / bàn khắc phép (lưu trên người chơi). Com không có
    // cây kỹ năng, nên sách trong túi com cho com dùng mọi phép thuộc sách đó (thẻ "pool" của sách).
    private static SpellContainer withPool(net.minecraft.core.Registry<Spell> registry, SpellContainer c) {
        String pool = c.pool();
        if (pool == null || pool.isEmpty()) {
            return c;
        }
        Identifier tag = Identifier.tryParse(pool.startsWith("#") ? pool.substring(1) : pool);
        if (tag == null) {
            return c;
        }
        List<String> ids = new ArrayList<>(c.spell_ids());
        for (Holder<Spell> h : registry.getTagOrEmpty(net.minecraft.tags.TagKey.create(SpellRegistry.KEY, tag))) {
            h.unwrapKey().ifPresent(k -> {
                String id = k.identifier().toString();
                if (!ids.contains(id)) {
                    ids.add(id);
                }
            });
        }
        return new SpellContainer(c.access(), c.access_param(), c.pool(), c.slot(), c.max_spell_count(), ids,
                c.extra_tier_binding());
    }

    private static void add(List<SpellContainerSource.SourcedContainer> sources, String name, ItemStack stack) {
        SpellContainer c = stack.isEmpty() ? null : SpellContainerHelper.containerFromItemStack(stack);
        if (c != null && c.isValid()) {
            sources.add(new SpellContainerSource.SourcedContainer(name, stack, c));
        }
    }

    private static boolean usable(Holder<Spell> entry, boolean harmful) {
        Spell spell = entry.value();
        if (spell.active == null || spell.active.cast.type != Spell.Active.Cast.Type.STANDARD
                || SpellParameters.isChanneled(spell)) {
            return false;
        }
        switch (spell.deliver.type) {
            case DIRECT, PROJECTILE, METEOR, CLOUD -> { }
            default -> { return false; }
        }
        if (spell.target.type == Spell.Target.Type.NONE || spell.target.type == Spell.Target.Type.FROM_TRIGGER) {
            return false;
        }
        var intents = SpellIntents.impactIntents(spell);
        // Phép hai mặt (vd. Holy Shock: đánh địch, hồi máu đồng đội) dùng được cả hai việc: ai trúng do quan hệ quyết định.
        return intents.contains(harmful ? SpellTarget.Intent.HARMFUL : SpellTarget.Intent.HELPFUL);
    }

    public static boolean has(SoulfellowEntity companion, ItemStack weapon, boolean harmful) {
        for (Holder<Spell> h : actives(companion, weapon)) {
            if (usable(h, harmful) && costReady(companion, h.value())) {
                return true; // có phép dùng được và đủ Rune
            }
        }
        return false;
    }

    // ---------- Niệm ----------

    private static final class Cast {
        final SoulfellowEntity companion;
        final LivingEntity target;
        final Holder<Spell> entry;
        final int duration;
        final float range;
        int ticks;

        Cast(SoulfellowEntity companion, LivingEntity target, Holder<Spell> entry, int duration, float range) {
            this.companion = companion;
            this.target = target;
            this.entry = entry;
            this.duration = duration;
            this.range = range;
        }
    }

    private static Map<Identifier, Long> cooldowns(SoulfellowEntity companion) {
        return COOLDOWNS.computeIfAbsent(companion, k -> new HashMap<>());
    }

    public static @Nullable Object begin(SoulfellowEntity companion, LivingEntity target, boolean harmful) {
        long now = companion.level().getGameTime();
        Map<Identifier, Long> cd = cooldowns(companion);
        List<Holder<Spell>> ready = new ArrayList<>();
        for (Holder<Spell> h : actives(companion, companion.getMainHandItem())) {
            if (!usable(h, harmful)) {
                continue;
            }
            // Phép chỉ tác dụng lên người niệm: chỉ dùng khi chính com là mục tiêu.
            if (h.value().target.type == Spell.Target.Type.CASTER && target != companion) {
                continue;
            }
            Identifier id = h.unwrapKey().map(k -> k.identifier()).orElse(null);
            if (id != null && cd.getOrDefault(id, 0L) > now) {
                continue;
            }
            if (!costReady(companion, h.value())) {
                continue; // hết Rune cho phép này
            }
            ready.add(h);
        }
        if (ready.isEmpty()) {
            return null;
        }
        // Ưu tiên phép bậc cao; cùng bậc thì chọn ngẫu nhiên cho đa dạng.
        int best = ready.stream().mapToInt(h -> h.value().tier).max().orElse(1);
        List<Holder<Spell>> top = ready.stream().filter(h -> h.value().tier == best).toList();
        Holder<Spell> pick = top.get(companion.getRandom().nextInt(top.size()));
        Spell spell = pick.value();
        int duration = SpellParameters.isInstant(spell) ? 1
                : Math.max(1, SpellParameters.getCastTimeDetails(companion, spell).length());
        return new Cast(companion, target, pick, duration, SpellParameters.getRange(companion, pick));
    }

    public static float range(Object state) {
        return ((Cast) state).range;
    }

    public static boolean tick(Object state, boolean engaged) {
        Cast c = (Cast) state;
        if (!c.target.isAlive()) {
            return true;
        }
        orient(c.companion, c.target);
        if (engaged) {
            c.ticks++;
            if (c.ticks % 5 == 1 && c.companion.level() instanceof ServerLevel level) {
                level.sendParticles(net.minecraft.core.particles.ParticleTypes.ENCHANT, c.companion.getX(),
                        c.companion.getY() + 1.2, c.companion.getZ(), 6, 0.4, 0.5, 0.4, 0.2);
            }
        }
        if (c.ticks < c.duration) {
            return false;
        }
        release(c);
        return true;
    }

    private static void release(Cast c) {
        SoulfellowEntity companion = c.companion;
        var world = companion.level();
        Spell spell = c.entry.value();
        orient(companion, c.target);
        var context = new SpellExecution.ImpactContext()
                .power(SpellPower.getSpellPower(spell.school, companion))
                .target(SpellIntents.focusMode(spell));
        var targets = SpellTarget.findTargets(companion, c.entry, SpellTarget.SearchResult.empty(), true);
        if (spell.target.cap > 0 && targets.entities().size() > spell.target.cap) {
            List<Entity> capped = targets.entities().stream()
                    .sorted(java.util.Comparator.comparingDouble(t -> t.distanceToSqr(companion.position())))
                    .limit(spell.target.cap).toList();
            targets = new SpellTarget.SearchResult(capped, targets.location());
        }
        SpellDelivery.resolveAndDeliver(world, companion, c.entry, targets, context, done -> {
            if (done.success()) {
                ReleaseFx.send(world, companion, c.entry, 1.0F);
            }
        });
        companion.swing(InteractionHand.MAIN_HAND, net.minecraft.world.item.component.SwingAnimation.DEFAULT, false);
        payCost(companion, spell);
        float seconds = Math.max(1.0F, SpellParameters.getCooldownDuration(companion, c.entry));
        c.entry.unwrapKey().ifPresent(k -> cooldowns(companion).put(k.identifier(),
                world.getGameTime() + Math.round(seconds * 20.0F)));
    }

    // ---------- Rune (giá phép) ----------

    private static boolean costsItems() {
        return net.spell_engine.SpellEngineMod.config == null || net.spell_engine.SpellEngineMod.config.spell_cost_item_allowed;
    }

    private static int bagCount(SoulfellowEntity companion, net.spell_engine.internals.cost.Ammo.Searched searched) {
        int n = 0;
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (searched.matches(bag.getItem(i))) {
                n += bag.getItem(i).getCount();
            }
        }
        return n;
    }

    // Phép tốn đồ (Rune) như người chơi: com phải có đủ trong túi.
    private static boolean costReady(SoulfellowEntity companion, Spell spell) {
        var item = spell.cost == null ? null : spell.cost.item;
        if (item == null || item.id == null || item.id.isEmpty() || !costsItems()) {
            return true;
        }
        return bagCount(companion, net.spell_engine.internals.cost.Ammo.Searched.from(item.id)) >= item.amount;
    }

    private static void payCost(SoulfellowEntity companion, Spell spell) {
        var item = spell.cost == null ? null : spell.cost.item;
        if (item == null || item.id == null || item.id.isEmpty() || !item.consume || !costsItems()) {
            return;
        }
        var searched = net.spell_engine.internals.cost.Ammo.Searched.from(item.id);
        int left = item.amount;
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize() && left > 0; i++) {
            ItemStack s = bag.getItem(i);
            if (searched.matches(s)) {
                int take = Math.min(left, s.getCount());
                s.shrink(take);
                left -= take;
            }
        }
        bag.setChanged();
    }

    private static void addCostItem(java.util.Set<net.minecraft.world.item.Item> out, Holder<Spell> h) {
        Spell spell = h.value();
        var item = spell.cost == null ? null : spell.cost.item;
        if (item == null || item.id == null || item.id.isEmpty() || item.id.startsWith("#")) {
            return;
        }
        Identifier id = Identifier.tryParse(item.id);
        if (id != null) {
            net.minecraft.core.registries.BuiltInRegistries.ITEM.getOptional(id).ifPresent(out::add);
        }
    }

    // Rune com cần (cho phép của mọi vũ khí phép com đang có).
    public static java.util.Set<net.minecraft.world.item.Item> companionRunes(SoulfellowEntity companion) {
        java.util.Set<net.minecraft.world.item.Item> out = new java.util.HashSet<>();
        List<ItemStack> weapons = new ArrayList<>();
        weapons.add(companion.getMainHandItem());
        SimpleContainer bag = companion.getBag();
        for (int i = 0; i < bag.getContainerSize(); i++) {
            weapons.add(bag.getItem(i));
        }
        for (ItemStack w : weapons) {
            if (w.isEmpty()) {
                continue;
            }
            for (Holder<Spell> h : actives(companion, w)) {
                addCostItem(out, h);
            }
        }
        return out;
    }

    // Rune chủ cần (phép chủ đang dùng được với đồ đang cầm / đeo).
    public static java.util.Set<net.minecraft.world.item.Item> ownerRunes(Player owner) {
        java.util.Set<net.minecraft.world.item.Item> out = new java.util.HashSet<>();
        for (Holder<Spell> h : SpellContainerSource.activeSpellsOf(owner)) {
            addCostItem(out, h);
        }
        return out;
    }

    // Số Rune chủ có (cả trong Túi rune).
    public static int ownerCount(Player owner, net.minecraft.world.item.Item item) {
        var searched = new net.spell_engine.internals.cost.Ammo.Searched(null, item);
        int n = 0;
        for (var source : net.spell_engine.internals.cost.Ammo.findSources(owner, searched, 4096)) {
            n += source.found();
        }
        return n;
    }

    // Quay người và đầu thẳng về mục tiêu (Spell Engine nhắm theo hướng nhìn).
    private static void orient(LivingEntity self, LivingEntity target) {
        if (target == self) {
            self.setXRot(90.0F);
            return;
        }
        Vec3 from = self.getEyePosition();
        Vec3 to = target.getBoundingBox().getCenter();
        double dx = to.x - from.x;
        double dy = to.y - from.y;
        double dz = to.z - from.z;
        float yaw = (float) (Mth.atan2(dz, dx) * Mth.RAD_TO_DEG) - 90.0F;
        float pitch = (float) -(Mth.atan2(dy, Math.sqrt(dx * dx + dz * dz)) * Mth.RAD_TO_DEG);
        self.setYRot(yaw);
        self.setXRot(pitch);
        self.setYHeadRot(yaw);
        self.setYBodyRot(yaw);
        self.yRotO = yaw;
        self.xRotO = pitch;
    }
}
