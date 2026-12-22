package com.tranquoc.soulfellow.season;

import java.util.ArrayList;
import java.util.Collections;
import java.util.EnumSet;
import java.util.HashMap;
import java.util.List;
import java.util.Map;
import java.util.Optional;
import java.util.Set;
import java.util.concurrent.ConcurrentHashMap;
import net.minecraft.core.registries.BuiltInRegistries;
import net.minecraft.world.level.block.AttachedStemBlock;
import net.minecraft.world.level.block.BonemealableBlock;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.CropBlock;
import net.minecraft.world.level.block.LeavesBlock;
import net.minecraft.world.level.block.LilyPadBlock;
import net.minecraft.world.level.block.StemBlock;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.block.state.properties.IntegerProperty;
import net.minecraft.world.level.block.state.properties.Property;

/**
 * Lịch mùa cho cây của mod khác chưa có trong tag crops/*: đoán theo tên khối.
 * Tên khối tách theo dấu "_" (bỏ số nhiều: tomatoes → tomato, strawberries → strawberry),
 * khớp từ khóa dài trước (sweet_potato trước potato, green_onion trước onion).
 * Tag crops/* luôn được ưu tiên, nên muốn sửa mùa của một cây thì thêm nó vào tag bằng datapack.
 * Chỉ áp cho khối "giống cây trồng" của mod (không đụng cây vanilla).
 */
public final class CropCalendar {
    private CropCalendar() {}

    private static final Set<Season> ALL = Collections.unmodifiableSet(EnumSet.allOf(Season.class));

    /** Từ khóa (các từ nối bằng "_") → mùa. */
    private static final Map<String, Set<Season>> KEYWORDS = new HashMap<>();
    /** Từ khóa sắp theo số từ giảm dần để khớp cụm dài trước. */
    private static final List<String[]> ORDERED = new ArrayList<>();

    /** Kết quả đoán theo khối; Optional.empty() = không phải cây hoặc không đoán được. */
    private static final Map<Block, Optional<Set<Season>>> CACHE = new ConcurrentHashMap<>();

    private static final Season X = Season.SPRING, H = Season.SUMMER, T = Season.AUTUMN, D = Season.WINTER;

    static {
        // Rau ăn lá, rau ưa mát
        put(set(X, T, D), "kale", "cabbage", "mustard", "mustard_green", "cai_be", "collard");
        put(set(X, T), "lettuce", "spinach", "bok_choy", "pak_choi", "chinese_cabbage", "broccoli", "cauliflower",
                "celery", "radish", "pea", "snow_pea", "leek", "onion", "parsley", "dill", "artichoke", "brussels_sprout",
                "cilantro", "coriander", "rau_mui");
        put(set(X, T, D), "water_celery", "rau_can", "carrot", "beet", "beetroot");
        put(set(T, D), "garlic", "turnip", "rutabaga", "parsnip", "rye", "winter_wheat");
        put(set(X), "asparagus", "oat", "chamomile");
        put(set(X, T), "barley", "flax");
        put(set(X, H, T), "green_onion", "scallion", "spring_onion", "chive", "mint", "peppermint", "spearmint",
                "rau_ram", "vietnamese_coriander", "laksa_leaf");
        // Rau quả ưa nóng
        put(set(H), "tomato", "eggplant", "aubergine", "pepper", "bell_pepper", "chili", "chili_pepper", "chilli",
                "okra", "basil", "thai_basil", "sesame", "cotton", "lavender", "pineapple", "dragon_fruit", "pitaya",
                "lychee", "litchi", "longan", "jackfruit", "durian", "mango", "lotus", "blueberry", "raspberry",
                "blackberry", "agave", "sunflower", "mung_bean");
        put(set(X, H), "corn", "maize", "cucumber", "zucchini", "squash", "watermelon", "melon", "bean", "green_bean",
                "soybean", "soy", "peanut", "yardlong_bean", "long_bean", "bitter_melon", "bitter_gourd", "luffa",
                "loofah", "bottle_gourd", "gourd", "calabash", "water_spinach", "rau_muong", "taro", "khoai_mon", "rice",
                "tea", "tea_leaf", "perilla", "tia_to", "culantro", "ngo_gai", "sawtooth_coriander", "ginger",
                "turmeric", "galangal", "hop", "hops", "sugarcane", "sugar_cane", "purple_sugarcane", "butterfly_pea");
        put(set(X), "strawberry");
        put(set(H, T), "pumpkin", "sweet_potato", "yam", "ube", "purple_yam", "papaya", "grape", "coffee",
                "coffee_bean", "lemongrass", "sorghum", "millet", "quinoa", "cranberry", "berry", "elderberry",
                "passion_fruit");
        put(set(X, H, T), "cassava", "manioc", "tapioca", "banana", "plantain", "sweet_basil");
        put(set(T, D), "orange", "pomelo", "tangerine", "mandarin", "lemon", "lime", "citrus", "kumquat", "grapefruit",
                "persimmon");
        put(set(T, D), "potato");
        put(set(H, T), "avocado", "lantern_fruit");
        // Cây ăn quả của Fruits Delight
        put(set(H, T), "apple", "fig", "pear");
        put(set(X, H), "peach");
        put(set(H), "bayberry", "mangosteen", "hamimelon");
        put(set(T), "hawberry");
        put(set(T, D), "kiwi");
        put(set(T), "soul_berry", "wither_berry"); // Fright's Delight: quả ma quái chỉ mùa Thu
        put(ALL, "wheat", "coconut", "mushroom", "fungus", "wart", "chorus", "nether", "warped", "crimson");

        List<String> keys = new ArrayList<>(KEYWORDS.keySet());
        keys.sort(java.util.Comparator.<String>comparingInt(k -> -k.split("_").length)
                .thenComparingInt(k -> -k.length()).thenComparing(k -> k));
        for (String key : keys) {
            ORDERED.add(key.split("_"));
        }
    }

    private static Set<Season> set(Season... seasons) {
        return Collections.unmodifiableSet(EnumSet.of(seasons[0], seasons));
    }

    private static void put(Set<Season> seasons, String... keys) {
        for (String key : keys) {
            KEYWORDS.put(key, seasons);
        }
    }

    /**
     * Khối có giống cây trồng không: lúa, thân leo, bụi quả có tuổi lớn dần,
     * lá cây ăn quả có tuổi (lá vải, lá cam... ra hoa rồi kết quả), sen trên mặt nước có tuổi.
     */
    public static boolean isCropLike(BlockState state) {
        Block block = state.getBlock();
        if (block instanceof CropBlock || block instanceof StemBlock || block instanceof AttachedStemBlock) {
            return true;
        }
        if (!(block instanceof BonemealableBlock || block instanceof LeavesBlock || block instanceof LilyPadBlock)) {
            return false;
        }
        for (Property<?> property : state.getProperties()) {
            if (property instanceof IntegerProperty && property.getName().equals("age")) {
                return true;
            }
            // Lá cây ăn quả của Fruits Delight: type = leaves → flowers → fruits (không có age).
            if (block instanceof LeavesBlock && property.getName().equals("type") && hasValue(property, "fruits")) {
                return true;
            }
        }
        return false;
    }

    private static <T extends Comparable<T>> boolean hasValue(Property<T> property, String name) {
        for (T value : property.getPossibleValues()) {
            if (property.getName(value).equals(name)) {
                return true;
            }
        }
        return false;
    }

    /** Cây của mod (không phải minecraft:) có giống cây trồng không. */
    public static boolean isModdedCrop(BlockState state) {
        return !namespace(state.getBlock()).equals("minecraft") && isCropLike(state);
    }

    /** Mùa đoán theo tên cho cây của mod; null nếu không phải cây của mod hoặc tên không khớp từ khóa nào. */
    public static Set<Season> guess(BlockState state) {
        Block block = state.getBlock();
        Optional<Set<Season>> cached = CACHE.get(block);
        if (cached == null) {
            cached = Optional.ofNullable(isModdedCrop(state) ? guessFromId(block) : null);
            CACHE.put(block, cached);
        }
        return cached.orElse(null);
    }

    private static Set<Season> guessFromId(Block block) {
        return guessFromName(BuiltInRegistries.BLOCK.getKey(block).toString());
    }

    /** Đoán mùa từ id khối "namespace:ten_khoi" (dùng cả trong gametest). */
    public static Set<Season> guessFromName(String id) {
        int colon = id.indexOf(':');
        String namespace = id.substring(0, colon);
        String[] tokens = id.substring(colon + 1).split("_");
        for (int i = 0; i < tokens.length; i++) {
            tokens[i] = singular(tokens[i]);
        }
        for (String[] key : ORDERED) {
            if (contains(tokens, key)) {
                return KEYWORDS.get(String.join("_", key));
            }
        }
        // Cây của mod Nether / End: không có mùa.
        if (namespace.contains("nether") || namespace.startsWith("end")) {
            return ALL;
        }
        return null;
    }

    private static boolean contains(String[] tokens, String[] key) {
        outer:
        for (int start = 0; start + key.length <= tokens.length; start++) {
            for (int j = 0; j < key.length; j++) {
                if (!tokens[start + j].equals(key[j])) {
                    continue outer;
                }
            }
            return true;
        }
        return false;
    }

    private static String singular(String token) {
        if (token.length() > 4 && token.endsWith("ies")) {
            return token.substring(0, token.length() - 3) + "y";
        }
        if (token.length() > 4 && token.endsWith("oes")) {
            return token.substring(0, token.length() - 2);
        }
        // Bỏ "s" số nhiều, trừ từ vốn tận cùng bằng -us/-ss (asparagus, lotus, citrus, grass).
        if (token.length() > 3 && token.endsWith("s") && !token.endsWith("ss") && !token.endsWith("us")
                && !token.equals("hops")) {
            return token.substring(0, token.length() - 1);
        }
        return token;
    }

    private static String namespace(Block block) {
        String id = BuiltInRegistries.BLOCK.getKey(block).toString();
        return id.substring(0, id.indexOf(':'));
    }

    /** Liệt kê mọi cây của mod và mùa đoán được (cho lệnh /companion admin crops). */
    public static List<String> describeModdedCrops() {
        List<String> lines = new ArrayList<>();
        for (Block block : BuiltInRegistries.BLOCK) {
            BlockState state = block.defaultBlockState();
            if (!isModdedCrop(state)) {
                continue;
            }
            String id = BuiltInRegistries.BLOCK.getKey(block).toString();
            String source;
            List<Season> seasons;
            if (CropSeasonRegistry.isTagged(state)) {
                source = "tag";
                seasons = CropSeasonRegistry.seasonsFor(state);
            } else {
                Set<Season> guessed = guess(state);
                source = guessed == null ? "?" : "tên";
                seasons = guessed == null ? List.of() : List.copyOf(EnumSet.copyOf(guessed));
            }
            String names = seasons.isEmpty() ? "chưa có lịch (lớn quanh năm)" : CropSeasonRegistry.seasonNames(seasons);
            lines.add(id + " [" + source + "] " + names);
        }
        Collections.sort(lines);
        return lines;
    }
}
