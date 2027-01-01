package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.api.CropSeasons;
import com.tranquoc.soulfellow.api.SoulfellowAddons;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.talk.CompanionAddress;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;
import java.util.Set;
import net.fabricmc.loader.api.FabricLoader;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.core.registries.Registries;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.resources.Identifier;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.TagKey;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.BlockItem;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CocoaBlock;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.NetherWartBlock;
import net.minecraft.world.level.block.SaplingBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.SugarCaneBlock;
import net.minecraft.world.level.block.SweetBerryBushBlock;

// "Ký ức nhà nông": lần đầu có Nông dân, bạn đồng hành đưa chủ thêm quyển sổ ghi mọi loại cây trồng đang có trong
// thế giới (vanilla + mọi mod), mỗi cây một trang: hạt giống, nơi tìm, cách trồng, mùa hợp (theo lịch mùa của
// Soulfellow Extras nếu có). Viết như ký ức mơ hồ từ kiếp trước — bước đầu cho phần Ký ức tiền kiếp.
// Danh sách cây lấy từ registry lúc đưa sách, nên cài thêm mod rồi "<tên> sổ tay" sẽ nhận bản mới.
public final class CropAlmanac {
    public static final String ADVANCEMENT = "handbook/almanac";
    private static final String NAME_KEY = "soulfellow.almanac.name";
    private static final int MAX_PAGES = 100;
    private static final TagKey<Item> C_SEEDS = TagKey.create(Registries.ITEM, Identifier.fromNamespaceAndPath("c", "seeds"));
    private static final String[] SEASONS = {"spring", "summer", "autumn", "winter", "year_round"};

    // Cây có lời ghi riêng (soulfellow.almanac.<ns>.<path>.source / .plant); cây khác dùng lời chung.
    public static final Set<String> NOTED = Set.of(
            "minecraft:wheat", "minecraft:carrots", "minecraft:potatoes", "minecraft:beetroots", "minecraft:pumpkin_stem",
            "minecraft:melon_stem", "minecraft:sweet_berry_bush", "minecraft:cocoa", "minecraft:nether_wart",
            "minecraft:sugar_cane", "minecraft:torchflower_crop", "minecraft:pitcher_crop", "farmersdelight:cabbages",
            "farmersdelight:budding_tomatoes", "farmersdelight:onions", "farmersdelight:rice", "vegandelight:soybean_crop",
            "gardendelight:cassava_crop", "gardendelight:kale_crop", "gardendelight:strawberry_crop",
            "gardendelight:water_spinach_crop", "gardendelight:taro_crop", "gardendelight:mung_bean_crop",
            "gardendelight:banana_stalk", "gardendelight:coriander_crop", "gardendelight:green_onion_crop",
            "gardendelight:water_celery_crop", "gardendelight:mustard_greens_crop", "gardendelight:perilla_crop",
            "gardendelight:vietnamese_coriander_crop", "gardendelight:mint_crop", "gardendelight:culantro_crop",
            "gardendelight:tea_crop", "gardendelight:luffa_crop", "gardendelight:bitter_melon_crop",
            "gardendelight:bottle_gourd_crop", "gardendelight:yardlong_bean_crop", "gardendelight:dragon_fruit_crop",
            "gardendelight:purple_sugarcane_crop", "gardendelight:sesame_crop", "gardendelight:lotus",
            "culturaldelights:cucumbers", "culturaldelights:eggplants", "culturaldelights:corn",
            "culturaldelights:budding_beans", "culturaldelights:avocado_pit", "rusticdelight:cotton",
            "rusticdelight:bell_peppers", "rusticdelight:pale_bell_peppers", "rusticdelight:dark_bell_peppers",
            "rusticdelight:coffee", "ubesdelight:ube_crop", "ubesdelight:garlic_crop", "ubesdelight:ginger_crop",
            "ubesdelight:lemongrass_stalk_crop", "mynethersdelight:powdery_cannon", "mynethersdelight:bullet_pepper",
            "fruitsdelight:blueberry_bush", "fruitsdelight:cranberry_bush", "fruitsdelight:pineapple",
            "fruitsdelight:hamimelon_stem", "muffins_thaidelight:basil", "muffins_thaidelight:budding_pepper_crop",
            "muffins_thaidelight:pepper_crop", "muffins_thaidelight:lime_plant",
            "muffins_thaidelight:budding_butterfly_pea", "muffins_thaidelight:butterfly_pea_vine",
            "muffins_thaidelight:papaya_crop", "fruitsdelight:apple_sapling", "fruitsdelight:fig_sapling",
            "fruitsdelight:kiwi_sapling", "fruitsdelight:orange_sapling", "fruitsdelight:pear_sapling",
            "fruitsdelight:peach_sapling", "fruitsdelight:lychee_sapling", "fruitsdelight:mangosteen_sapling",
            "fruitsdelight:bayberry_sapling", "fruitsdelight:hawberry_sapling", "fruitsdelight:persimmon_sapling",
            "muffins_thaidelight:mango_sapling", "muffins_thaidelight:durian_sapling", "gardendelight:jackfruit_sapling",
            "gardendelight:longan_sapling", "gardendelight:pomelo_sapling", "gardendelight:tangerine_sapling",
            "culturaldelights:agave", "culturaldelights:mint",
            "gardendelight:turmeric_crop", "gardendelight:lolot_crop", "gardendelight:pepper_vine",
            "gardendelight:guava_sapling", "gardendelight:pomegranate_sapling", "gardendelight:lingzhi",
            "gardendelight:sichuan_pepper_bush", "gardendelight:starfruit_sapling", "gardendelight:epiphyllum",
            "gardendelight:tremella", "gardendelight:white_radish_crop");

    private CropAlmanac() {
    }

    // Một loại cây: khối cây và vật phẩm dùng để trồng; fruit = khối ra quả của cây ăn quả (null với cây trồng thường).
    public record Entry(Identifier id, Block block, Item seed, Block fruit) {
        public Entry(Identifier id, Block block, Item seed) {
            this(id, block, seed, null);
        }

        // Khối dùng để tra mùa: quả trên cây với cây ăn quả.
        public Block seasonBlock() {
            return fruit != null ? fruit : block;
        }
    }

    // ---------- Đưa sách ----------

    // Vào thế giới lần đầu: nhận quyển sổ trắng. Gặp hạt giống nào thì trang của cây đó hiện chữ.
    public static void giveOnJoin(ServerPlayer player) {
        if (ModAdvancements.award(player, ADVANCEMENT)) {
            give(player);
        }
    }

    // Bạn đồng hành nhận nghề Nông dân: nhận ra nét chữ trong sổ là của mình (kiếp trước).
    public static boolean unlock(SoulfellowEntity companion) {
        if (!(companion.getOwnerPlayer() instanceof ServerPlayer owner)) {
            return false;
        }
        boolean first = AlmanacMemory.of(owner).writer().isEmpty();
        AlmanacMemory.setWriter(owner, companion.getDisplayName().getString());
        ModAdvancements.award(owner, ADVANCEMENT);
        if (!hasBook(owner)) {
            give(owner);
        }
        if (first) {
            companion.tellOwner(Component.translatable("soulfellow.almanac.recognized"));
        }
        refresh(owner);
        return true;
    }

    // "sổ tay": đưa lại nếu chủ đã từng nhận mà giờ không còn trong túi. Trả về true nếu có đưa.
    public static boolean giveAgain(SoulfellowEntity companion) {
        if (companion.getOwnerPlayer() instanceof ServerPlayer owner && ModAdvancements.isDone(owner, ADVANCEMENT) && !hasBook(owner)) {
            give(owner);
            return true;
        }
        return false;
    }

    public static boolean hasBook(Player player) {
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            Component name = stack.is(Items.WRITTEN_BOOK) ? stack.get(DataComponents.CUSTOM_NAME) : null;
            if (name != null && name.getContents() instanceof TranslatableContents contents && NAME_KEY.equals(contents.getKey())) {
                return true;
            }
        }
        return false;
    }

    private static void give(ServerPlayer player) {
        ItemStack stack = build(player);
        if (!player.getInventory().add(stack) && !stack.isEmpty()) {
            player.level().addFreshEntity(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack));
        }
    }

    // ---------- Danh sách cây ----------

    public static boolean isCrop(Block block) {
        if (block instanceof SaplingBlock) {
            return false;
        }
        return block instanceof CropBlock || block instanceof StemBlock || block instanceof SweetBerryBushBlock
                || block instanceof CocoaBlock || block instanceof NetherWartBlock || block instanceof SugarCaneBlock
                || block.defaultBlockState().is(BlockTags.CROPS);
    }

    private static volatile List<Entry> known;

    // Thẻ vừa nạp lại (vào thế giới, /reload) thì danh sách cây có thể khác.
    public static void forget() {
        known = null;
    }

    // Mọi cây trồng trong thế giới, nhóm theo mod (Minecraft trước, rồi Farmer's Delight, rồi theo tên mod).
    public static List<Entry> entries() {
        List<Entry> list = known;
        if (list == null) {
            list = List.copyOf(scan());
            known = list;
        }
        return list;
    }

    private static List<Entry> scan() {
        Map<Identifier, Entry> byBlock = new LinkedHashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof BlockItem blockItem)) {
                continue;
            }
            Block block = blockItem.getBlock();
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            // Cây có lời ghi riêng luôn vào sổ (Lúa, Đậu leo, Hạt bơ, Pháo bột... không phải CropBlock).
            boolean noted = NOTED.contains(id.toString());
            if (block instanceof SaplingBlock || id.getPath().endsWith("_sapling")) {
                Block fruit = fruitTreeTarget(id);
                if (fruit != null) {
                    byBlock.putIfAbsent(id, new Entry(id, block, item, fruit));
                }
                continue;
            }
            boolean seedTagged = new ItemStack(item).is(C_SEEDS) && !(block instanceof SaplingBlock);
            if (!noted && !isCrop(block) && !seedTagged) {
                continue;
            }
            byBlock.putIfAbsent(id, new Entry(id, block, item));
        }
        List<Entry> list = new ArrayList<>(byBlock.values());
        list.sort(Comparator.comparingInt((Entry e) -> modRank(e.id().getNamespace()))
                .thenComparing(e -> e.id().getNamespace()).thenComparing(e -> e.id().getPath()));
        return list;
    }

    // Cây non của mod có quả: tìm khối ra quả cùng tên (lá có tuổi / lá có hoa-quả, quả treo, khối quả).
    // "<ns>:mango_sapling" → mango_leaves / fruiting_mango_leaves / hanging_mango / mango_block. Cây non vanilla bỏ qua.
    public static Block fruitTreeTarget(Identifier sapling) {
        if (sapling.getNamespace().equals("minecraft") || !sapling.getPath().endsWith("_sapling")) {
            return null;
        }
        String name = sapling.getPath().substring(0, sapling.getPath().length() - "_sapling".length());
        for (String path : new String[]{"fruiting_" + name + "_leaves", "hanging_" + name, name + "_block", name + "_leaves"}) {
            Block block = BuiltInRegistries.BLOCK.getOptional(Identifier.fromNamespaceAndPath(sapling.getNamespace(), path)).orElse(null);
            if (block != null && bearsFruit(block)) {
                return block;
            }
        }
        return null;
    }

    private static boolean bearsFruit(Block block) {
        for (var property : block.defaultBlockState().getProperties()) {
            if (property.getName().equals("age") && property instanceof net.minecraft.world.level.block.state.properties.IntegerProperty) {
                return true;
            }
            if (property.getName().equals("type") && property.getPossibleValues().stream()
                    .anyMatch(v -> v.toString().toLowerCase(Locale.ROOT).contains("fruit"))) {
                return true;
            }
        }
        return false;
    }

    private static int modRank(String namespace) {
        return switch (namespace) {
            case "minecraft" -> 0;
            case "farmersdelight" -> 1;
            default -> 2;
        };
    }

    // Cây dại cùng loại trong cùng mod (vd. farmersdelight:cabbages ↔ wild_cabbages), null nếu không có.
    public static Block wildVariant(Identifier crop) {
        String base = stem(crop.getPath());
        for (Block block : BuiltInRegistries.BLOCK) {
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            if (id.getNamespace().equals(crop.getNamespace()) && id.getPath().startsWith("wild_")
                    && similar(base, stem(id.getPath().substring(5)))) {
                return block;
            }
        }
        return null;
    }

    private static String stem(String path) {
        String s = path.startsWith("budding_") ? path.substring(8) : path;
        for (String suffix : new String[]{"_crops", "_crop", "_stalk", "_bush", "_plant", "_stem"}) {
            if (s.endsWith(suffix)) {
                s = s.substring(0, s.length() - suffix.length());
                break;
            }
        }
        if (s.endsWith("es")) {
            return s.substring(0, s.length() - 2);
        }
        return s.endsWith("s") ? s.substring(0, s.length() - 1) : s;
    }

    private static boolean similar(String a, String b) {
        int common = 0;
        while (common < a.length() && common < b.length() && a.charAt(common) == b.charAt(common)) {
            common++;
        }
        int shorter = Math.min(a.length(), b.length());
        return common >= Math.min(5, shorter) && common >= 0.7 * shorter;
    }

    // ---------- Sách ----------
    // Bìa (mục lục) → lời mở đầu → Danh mục hạt giống (☑ đã gieo, ☐ chưa; bấm tên để tới trang) → các trang cây,
    // mỗi trang xếp 2–3 cây (sách tối đa 100 trang). Danh mục tự cập nhật khi người chơi gieo loại mới (refresh).
    private static final int LINE_CHARS = 19;     // số chữ mỗi dòng sách (ước lượng)
    private static final int PAGE_LINES = 13;     // số dòng mỗi trang (chừa 1 dòng an toàn)
    private static final int CHECKLIST_LINES = 12;
    private static final String DATA_KEY = "soulfellow_almanac";

    // Sổ cho gametest / không có người chơi: toàn trang trắng.
    public static ItemStack create(SoulfellowEntity companion) {
        return build(null);
    }

    public static ItemStack build(ServerPlayer owner) {
        List<Entry> entries = entries();
        CropSeasons seasons = SoulfellowAddons.cropSeasons();
        AlmanacMemory.Data memory = owner == null ? null : AlmanacMemory.of(owner);
        java.util.function.Predicate<Entry> known = e -> memory != null && memory.found().contains(e.id().toString());
        String author = memory != null && memory.writer().isPresent() ? memory.writer().get() : "???";

        // Xếp các cây vào trang theo số dòng khi đã có chữ, để vị trí trang không đổi khi nhớ thêm cây.
        // Cây chưa nhớ: chừa chỗ trắng đúng bằng ấy dòng.
        List<MutableComponent> cropPages = new ArrayList<>();
        List<Integer> pageOf = new ArrayList<>();
        MutableComponent current = null;
        int used = 0;
        for (Entry e : entries) {
            Component block = cropBlock(e, seasons);
            int lines = lines(block);
            if (current == null || used + 1 + lines > PAGE_LINES) {
                current = Component.empty().withStyle(ChatFormatting.BLACK);
                cropPages.add(current);
                used = 0;
            } else {
                current.append(Component.literal("\n\n"));
                used += 1;
            }
            current.append(known.test(e) ? block : Component.literal("\n".repeat(Math.max(0, lines - 1))));
            used += lines;
            pageOf.add(cropPages.size() - 1);
        }
        int checklistPages = Math.max(1, (entries.size() + CHECKLIST_LINES - 1) / CHECKLIST_LINES);
        int firstCropPage = 3 + checklistPages; // 1 bìa, 2 mở đầu, 3.. danh mục
        int room = MAX_PAGES - 2 - checklistPages;
        if (cropPages.size() > room) {
            cropPages = cropPages.subList(0, room);
        }
        Map<String, Integer> firstPage = new LinkedHashMap<>();
        for (int i = 0; i < entries.size(); i++) {
            if (pageOf.get(i) < cropPages.size() && known.test(entries.get(i))) {
                firstPage.putIfAbsent(entries.get(i).id().getNamespace(), firstCropPage + pageOf.get(i));
            }
        }
        int foundCount = (int) entries.stream().filter(known).count();

        List<Filterable<Component>> all = new ArrayList<>();
        all.add(Filterable.passThrough(cover(author, firstPage)));
        all.add(Filterable.passThrough(intro(memory, seasons)));
        for (Component page : checklist(entries, known, foundCount, pageOf, firstCropPage, cropPages.size())) {
            all.add(Filterable.passThrough(page));
        }
        for (Component page : cropPages) {
            all.add(Filterable.passThrough(page));
        }
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Soulfellow"), author, 0, all, true));
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable(NAME_KEY));
        net.minecraft.nbt.CompoundTag data = new net.minecraft.nbt.CompoundTag();
        data.putString("version", version(memory, entries.size()));
        net.minecraft.nbt.CompoundTag root = new net.minecraft.nbt.CompoundTag();
        root.put(DATA_KEY, data);
        stack.set(DataComponents.CUSTOM_DATA, net.minecraft.world.item.component.CustomData.of(root));
        return stack;
    }

    private static String version(AlmanacMemory.Data memory, int entries) {
        return memory == null ? "0" : memory.found().size() + "/" + entries + "/" + memory.pieces() + "/" + memory.writer().orElse("");
    }

    // Tên hiển thị của một cây (cây ăn quả: tên khối quả).
    public static MutableComponent displayName(Entry e) {
        if (e.fruit() != null) {
            return blockName(BuiltInRegistries.BLOCK.getKey(e.fruit()));
        }
        // Khối cây không có tên riêng (Ớt hiểm của Thai's: block.muffins_thaidelight.budding_pepper_crop): dùng tên Lịch
        // Mùa Vụ của Soulfellow Extras nếu có, không thì tên hạt giống.
        net.minecraft.locale.Language language = net.minecraft.locale.Language.getInstance();
        String block = "block." + e.id().getNamespace() + "." + e.id().getPath();
        if (language.has(block)) {
            return Component.translatable(block);
        }
        String crop = "soulfellow.crop_name." + e.id().getNamespace() + "." + e.id().getPath();
        if (language.has(crop)) {
            return Component.translatable(crop);
        }
        return Component.translatable(e.seed().getDescriptionId());
    }

    private static Component intro(AlmanacMemory.Data memory, CropSeasons seasons) {
        MutableComponent page = Component.empty().withStyle(ChatFormatting.BLACK);
        if (memory == null || memory.writer().isEmpty()) {
            page.append(Component.translatable("soulfellow.almanac.intro.blank"));
        } else {
            page.append(Component.translatable("soulfellow.almanac.intro.writer", memory.writer().get()));
            page.append(Component.literal("\n\n")).append(Component.translatable(seasons.hasCalendar()
                    ? "soulfellow.almanac.intro.seasons" : "soulfellow.almanac.intro.no_seasons").withStyle(ChatFormatting.DARK_GREEN));
        }
        int pieces = memory == null ? 0 : memory.pieces();
        page.append(Component.literal("\n\n")).append(Component.translatable("soulfellow.almanac.intro.pieces", pieces, AlmanacMemory.PIECES)
                .withStyle(ChatFormatting.DARK_PURPLE));
        return page;
    }

    // ---------- Danh mục hạt giống ----------

    private static List<Component> checklist(List<Entry> entries, java.util.function.Predicate<Entry> known, int foundCount,
                                             List<Integer> pageOf, int firstCropPage, int cropPageCount) {
        List<Component> pages = new ArrayList<>();
        MutableComponent page = null;
        for (int i = 0; i < entries.size(); i++) {
            if (i % CHECKLIST_LINES == 0) {
                page = Component.empty().withStyle(ChatFormatting.BLACK);
                if (pages.isEmpty()) {
                    page.append(Component.translatable("soulfellow.almanac.checklist", foundCount, entries.size())
                            .withStyle(ChatFormatting.BOLD));
                }
                pages.add(page);
            }
            Entry e = entries.get(i);
            boolean done = known.test(e);
            int target = pageOf.get(i) < cropPageCount ? firstCropPage + pageOf.get(i) : -1;
            MutableComponent line = done
                    ? Component.literal("☑ ").withStyle(ChatFormatting.DARK_GREEN).append(displayName(e).withStyle(style -> {
                        style = style.withColor(ChatFormatting.DARK_GREEN).withBold(false);
                        return target > 0 ? style.withClickEvent(new ClickEvent.ChangePage(target)) : style;
                    }))
                    : Component.literal("☐ ???").withStyle(style -> style.withColor(ChatFormatting.GRAY).withBold(false));
            if (!page.getSiblings().isEmpty()) {
                page.append(Component.literal("\n"));
            }
            page.append(line);
        }
        return pages;
    }

    // Sổ trong túi chưa khớp với ký ức (nhớ thêm cây, thêm mảnh ký ức, com nhận ra nét chữ) thì viết lại.
    public static void refresh(ServerPlayer player) {
        String want = version(AlmanacMemory.of(player), entries().size());
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            if (!isAlmanac(stack)) {
                continue;
            }
            var custom = stack.get(DataComponents.CUSTOM_DATA);
            String have = custom == null ? "" : custom.copyTag().getCompoundOrEmpty(DATA_KEY).getStringOr("version", "");
            if (!want.equals(have)) {
                player.getInventory().setItem(i, build(player));
            }
        }
    }

    private static boolean isAlmanac(ItemStack stack) {
        Component name = stack.is(Items.WRITTEN_BOOK) ? stack.get(DataComponents.CUSTOM_NAME) : null;
        return name != null && name.getContents() instanceof TranslatableContents contents && NAME_KEY.equals(contents.getKey());
    }

    // Ước lượng số dòng của một đoạn trong sách.
    private static int lines(Component text) {
        int lines = 0;
        for (String part : text.getString().split("\n", -1)) {
            lines += Math.max(1, (part.length() + LINE_CHARS - 1) / LINE_CHARS);
        }
        return lines;
    }

    private static Component cover(String author, Map<String, Integer> firstPage) {
        MutableComponent cover = Component.translatable(NAME_KEY).withStyle(ChatFormatting.BOLD, ChatFormatting.BLACK)
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)))
                .append(Component.translatable("soulfellow.almanac.subtitle", author).withStyle(style -> style.withBold(false)))
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)));
        cover.append(Component.literal("\n").withStyle(style -> style.withBold(false)))
                .append(Component.literal("3  ").append(Component.translatable("soulfellow.almanac.checklist.short"))
                        .withStyle(style -> style.withBold(false).withColor(ChatFormatting.DARK_GREEN)
                                .withClickEvent(new ClickEvent.ChangePage(3))));
        for (Map.Entry<String, Integer> group : firstPage.entrySet()) {
            int target = group.getValue();
            MutableComponent line = Component.literal(target + "  " + modName(group.getKey()))
                    .withStyle(style -> style.withBold(false).withColor(ChatFormatting.DARK_BLUE)
                            .withClickEvent(new ClickEvent.ChangePage(target)));
            cover.append(Component.literal("\n").withStyle(style -> style.withBold(false))).append(line);
        }
        return cover;
    }

    // Một cây trong trang (nhiều cây chung một trang): tên, vật phẩm trồng, nơi tìm, cách trồng, mùa.
    // Lời chung (tìm ở rương làng, trồng trên đất canh tác) đã ghi ở lời mở đầu nên bỏ bớt cho gọn.
    public static Component cropBlock(Entry e, CropSeasons seasons) {
        String base = "soulfellow.almanac." + e.id().getNamespace() + "." + e.id().getPath();
        boolean noted = NOTED.contains(e.id().toString());
        MutableComponent page = Component.empty().withStyle(ChatFormatting.BLACK);
        page.append(displayName(e).withStyle(ChatFormatting.BOLD));
        page.append(Component.literal("\n"));
        page.append(Component.translatable("soulfellow.almanac.seed", new ItemStack(e.seed()).getHoverName())
                .withStyle(ChatFormatting.DARK_GRAY));
        Component source = noted ? Component.translatable(base + ".source")
                : e.fruit() != null ? Component.translatable("soulfellow.almanac.source.tree") : sourceOrNull(e, base, false);
        if (source != null) {
            page.append(Component.literal("\n"));
            page.append(Component.translatable("soulfellow.almanac.label.source").withStyle(ChatFormatting.DARK_BLUE));
            page.append(source);
        }
        String plantKey = noted && !blank(base + ".plant") ? base + ".plant"
                : e.fruit() != null ? "soulfellow.almanac.plant.tree"
                : noted ? null : genericPlantKey(e.block());
        if (plantKey != null && !plantKey.equals("soulfellow.almanac.plant.farmland")) {
            page.append(Component.literal("\n"));
            page.append(Component.translatable("soulfellow.almanac.label.plant").withStyle(ChatFormatting.DARK_BLUE));
            page.append(Component.translatable(plantKey));
        }
        page.append(Component.literal("\n"));
        page.append(Component.translatable("soulfellow.almanac.label.season").withStyle(ChatFormatting.DARK_BLUE));
        page.append(seasonLine(e.seasonBlock(), seasons));
        return page;
    }

    // Giữ cho mã cũ / gametest: một cây một trang.
    public static Component cropPage(Entry e, CropSeasons seasons) {
        return cropBlock(e, seasons);
    }

    // Ghi chú để trống ("") nghĩa là trồng như thường: không in dòng đó.
    private static boolean blank(String key) {
        return net.minecraft.locale.Language.getInstance().getOrDefault(key, "x").isBlank();
    }

    private static Component sourceOrNull(Entry e, String base, boolean noted) {
        if (noted) {
            return Component.translatable(base + ".source");
        }
        Block wild = wildVariant(e.id());
        return wild != null ? Component.translatable("soulfellow.almanac.source.wild", blockName(BuiltInRegistries.BLOCK.getKey(wild))) : null;
    }

    private static Component source(Entry e, String base, boolean noted) {
        if (noted) {
            return Component.translatable(base + ".source");
        }
        Block wild = wildVariant(e.id());
        return wild != null
                ? Component.translatable("soulfellow.almanac.source.wild", blockName(BuiltInRegistries.BLOCK.getKey(wild)))
                : Component.translatable("soulfellow.almanac.source.generic");
    }

    public static String genericPlantKey(Block block) {
        if (block instanceof StemBlock) {
            return "soulfellow.almanac.plant.stem";
        }
        if (block instanceof CropBlock || block.defaultBlockState().is(BlockTags.CROPS)) {
            return "soulfellow.almanac.plant.farmland";
        }
        return "soulfellow.almanac.plant.other";
    }

    private static Component seasonLine(Block block, CropSeasons seasons) {
        if (!seasons.hasCalendar()) {
            return Component.translatable("soulfellow.almanac.season.none");
        }
        List<String> keys = seasons.seasonKeys(block);
        if (keys.isEmpty()) {
            return Component.translatable("soulfellow.almanac.season.unknown");
        }
        if (keys.contains("year_round")) {
            return Component.translatable("soulfellow.almanac.season.year_round");
        }
        MutableComponent line = Component.empty();
        boolean first = true;
        for (String season : SEASONS) {
            if (keys.contains(season)) {
                if (!first) {
                    line.append(Component.literal(", "));
                }
                line.append(Component.translatable("soulfellow.almanac.season." + season));
                first = false;
            }
        }
        return line;
    }

    // Tên khối theo khóa ngôn ngữ chuẩn block.<ns>.<path> (khối cây không có vật phẩm riêng).
    private static MutableComponent blockName(Identifier id) {
        return Component.translatable("block." + id.getNamespace() + "." + id.getPath());
    }

    private static String modName(String namespace) {
        if (namespace.equals("minecraft")) {
            return "Minecraft";
        }
        return FabricLoader.getInstance().getModContainer(namespace).map(c -> c.getMetadata().getName())
                .orElse(namespace.substring(0, 1).toUpperCase(Locale.ROOT) + namespace.substring(1));
    }

    // Khóa ngôn ngữ cố định của quyển (cho gametest).
    public static List<String> langKeys() {
        List<String> keys = new ArrayList<>(List.of(NAME_KEY, "soulfellow.almanac.subtitle", "soulfellow.almanac.given",
                "soulfellow.almanac.intro", "soulfellow.almanac.intro.seasons", "soulfellow.almanac.intro.no_seasons",
                "soulfellow.almanac.seed", "soulfellow.almanac.label.source", "soulfellow.almanac.label.plant",
                "soulfellow.almanac.label.season", "soulfellow.almanac.source.wild", "soulfellow.almanac.source.generic",
                "soulfellow.almanac.plant.stem", "soulfellow.almanac.plant.farmland", "soulfellow.almanac.plant.other",
                "soulfellow.almanac.season.none", "soulfellow.almanac.season.unknown", "soulfellow.almanac.intro.generic",
                "soulfellow.almanac.checklist", "soulfellow.almanac.checklist.short", "soulfellow.almanac.source.tree",
                "soulfellow.almanac.plant.tree", "soulfellow.almanac.intro.blank", "soulfellow.almanac.intro.writer",
                "soulfellow.almanac.intro.pieces", "soulfellow.almanac.remembered", "soulfellow.almanac.remembered.many", "soulfellow.almanac.recognized",
                "soulfellow.almanac.memory.no_farmer", "soulfellow.almanac.memory.unlocked", "soulfellow.almanac.memory.1",
                "soulfellow.almanac.memory.2", "soulfellow.almanac.memory.3", "soulfellow.almanac.memory.4"));
        for (String season : SEASONS) {
            keys.add("soulfellow.almanac.season." + season);
        }
        for (String id : NOTED) {
            String base = "soulfellow.almanac." + id.replace(':', '.');
            keys.add(base + ".source");
            keys.add(base + ".plant");
        }
        return keys;
    }
}
