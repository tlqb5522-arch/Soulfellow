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
            "minecraft:melon_stem", "minecraft:sweet_berry_bush", "minecraft:cocoa", "minecraft:nether_wart", "minecraft:sugar_cane",
            "minecraft:torchflower_crop", "minecraft:pitcher_crop",
            "farmersdelight:cabbages", "farmersdelight:budding_tomatoes", "farmersdelight:onions", "farmersdelight:rice",
            "vegandelight:soybean_crop",
            "gardendelight:pineapple_crop", "gardendelight:cassava_crop", "gardendelight:kale_crop", "gardendelight:strawberry_crop",
            "gardendelight:water_spinach_crop", "gardendelight:taro_crop", "gardendelight:mung_bean_crop", "gardendelight:banana_stalk",
            "culturaldelights:cucumbers", "culturaldelights:eggplants", "culturaldelights:corn", "culturaldelights:budding_beans",
            "culturaldelights:avocado_pit",
            "rusticdelight:cotton", "rusticdelight:bell_peppers", "rusticdelight:pale_bell_peppers", "rusticdelight:dark_bell_peppers",
            "rusticdelight:coffee",
            "ubesdelight:ube_crop", "ubesdelight:garlic_crop", "ubesdelight:ginger_crop", "ubesdelight:lemongrass_stalk_crop",
            "mynethersdelight:powdery_cannon", "mynethersdelight:bullet_pepper");

    private CropAlmanac() {
    }

    // Một loại cây: khối cây và vật phẩm dùng để trồng.
    public record Entry(Identifier id, Block block, Item seed) {
    }

    // ---------- Đưa sách ----------

    // Bạn đồng hành vừa nhận nghề Nông dân lần đầu (với chủ này): đưa quyển Ký ức nhà nông.
    public static boolean unlock(SoulfellowEntity companion) {
        if (!(companion.getOwnerPlayer() instanceof ServerPlayer owner) || !ModAdvancements.award(owner, ADVANCEMENT)) {
            return false;
        }
        give(owner, companion);
        companion.tellOwner(Component.translatable("soulfellow.almanac.given"));
        return true;
    }

    // "sổ tay": đưa lại nếu chủ đã từng nhận mà giờ không còn trong túi. Trả về true nếu có đưa.
    public static boolean giveAgain(SoulfellowEntity companion) {
        if (companion.getOwnerPlayer() instanceof ServerPlayer owner && ModAdvancements.isDone(owner, ADVANCEMENT) && !hasBook(owner)) {
            give(owner, companion);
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

    private static void give(Player player, SoulfellowEntity companion) {
        ItemStack stack = create(companion);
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

    // Mọi cây trồng trong thế giới, nhóm theo mod (Minecraft trước, rồi Farmer's Delight, rồi theo tên mod).
    public static List<Entry> entries() {
        Map<Identifier, Entry> byBlock = new LinkedHashMap<>();
        for (Item item : BuiltInRegistries.ITEM) {
            if (!(item instanceof BlockItem blockItem)) {
                continue;
            }
            Block block = blockItem.getBlock();
            Identifier id = BuiltInRegistries.BLOCK.getKey(block);
            // Cây có lời ghi riêng luôn vào sổ (Lúa, Đậu leo, Hạt bơ, Pháo bột... không phải CropBlock).
            boolean noted = NOTED.contains(id.toString());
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

    public static ItemStack create(SoulfellowEntity companion) {
        String author = companion == null ? "Soulfellow" : companion.getDisplayName().getString();
        List<Entry> entries = entries();
        CropSeasons seasons = SoulfellowAddons.cropSeasons();

        // Nhóm theo mod để làm mục lục trên bìa.
        Map<String, List<Entry>> groups = new LinkedHashMap<>();
        for (Entry e : entries) {
            groups.computeIfAbsent(e.id().getNamespace(), k -> new ArrayList<>()).add(e);
        }
        int room = MAX_PAGES - 2;
        List<Component> pages = new ArrayList<>();
        Map<String, Integer> firstPage = new LinkedHashMap<>();
        int page = 3; // 1 = bìa, 2 = lời mở đầu
        for (Map.Entry<String, List<Entry>> group : groups.entrySet()) {
            for (Entry e : group.getValue()) {
                if (pages.size() >= room) {
                    break;
                }
                firstPage.putIfAbsent(group.getKey(), page);
                pages.add(cropPage(e, seasons));
                page++;
            }
        }

        List<Filterable<Component>> all = new ArrayList<>();
        all.add(Filterable.passThrough(cover(author, firstPage)));
        all.add(Filterable.passThrough(intro(companion, author, seasons)));
        for (Component p : pages) {
            all.add(Filterable.passThrough(p));
        }
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Soulfellow"), author, 0, all, true));
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable(NAME_KEY));
        return stack;
    }

    private static Component cover(String author, Map<String, Integer> firstPage) {
        MutableComponent cover = Component.translatable(NAME_KEY).withStyle(ChatFormatting.BOLD, ChatFormatting.BLACK)
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)))
                .append(Component.translatable("soulfellow.almanac.subtitle", author).withStyle(style -> style.withBold(false)))
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)));
        for (Map.Entry<String, Integer> group : firstPage.entrySet()) {
            int target = group.getValue();
            MutableComponent line = Component.literal(target + "  " + modName(group.getKey()))
                    .withStyle(style -> style.withBold(false).withColor(ChatFormatting.DARK_BLUE)
                            .withClickEvent(new ClickEvent.ChangePage(target)));
            cover.append(Component.literal("\n").withStyle(style -> style.withBold(false))).append(line);
        }
        return cover;
    }

    private static Component intro(SoulfellowEntity companion, String author, CropSeasons seasons) {
        Component text = Component.translatable("soulfellow.almanac.intro", author);
        if (companion != null) {
            text = CompanionAddress.personalize(companion, text);
        }
        MutableComponent page = Component.empty().append(text).withStyle(ChatFormatting.BLACK);
        page.append(Component.literal("\n\n"))
                .append(Component.translatable(seasons.hasCalendar() ? "soulfellow.almanac.intro.seasons" : "soulfellow.almanac.intro.no_seasons")
                        .withStyle(ChatFormatting.DARK_GREEN));
        return page;
    }

    public static Component cropPage(Entry e, CropSeasons seasons) {
        String base = "soulfellow.almanac." + e.id().getNamespace() + "." + e.id().getPath();
        boolean noted = NOTED.contains(e.id().toString());
        MutableComponent page = Component.empty().withStyle(ChatFormatting.BLACK);
        page.append(blockName(e.id()).withStyle(ChatFormatting.BOLD));
        page.append(Component.literal("\n"));
        page.append(Component.translatable("soulfellow.almanac.seed", new ItemStack(e.seed()).getHoverName())
                .withStyle(ChatFormatting.DARK_GRAY));
        page.append(Component.literal("\n\n"));
        page.append(Component.translatable("soulfellow.almanac.label.source").withStyle(ChatFormatting.DARK_BLUE));
        page.append(source(e, base, noted));
        page.append(Component.literal("\n"));
        page.append(Component.translatable("soulfellow.almanac.label.plant").withStyle(ChatFormatting.DARK_BLUE));
        page.append(Component.translatable(noted ? base + ".plant" : genericPlantKey(e.block())));
        page.append(Component.literal("\n"));
        page.append(Component.translatable("soulfellow.almanac.label.season").withStyle(ChatFormatting.DARK_BLUE));
        page.append(seasonLine(e.block(), seasons));
        return page;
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
                "soulfellow.almanac.season.none", "soulfellow.almanac.season.unknown"));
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
