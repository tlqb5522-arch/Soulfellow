package com.tranquoc.soulfellow.talk;

import com.tranquoc.soulfellow.entity.PronounPair;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;

// Xưng hô tiếng Việt của bạn đồng hành.
// - Câu nói trong vi_vn.json dùng chỗ trống %11$s (tự xưng), %12$s (Tự xưng viết hoa), %13$s (gọi chủ), %14$s (Gọi chủ viết hoa).
//   personalize() điền các chỗ đó cho mọi câu soulfellow.* đi qua tellOwner; tiếng Anh không dùng tới nên vẫn là I / you.
// - Chủ đặt thẳng: "gọi mình là chị", "xưng tớ đi".
// - Chủ nói kiểu nào thì đáp kiểu đó: "em đi theo anh" → em – anh, "cậu ơi" → tớ – cậu, "mày" → tao – mày.
public final class CompanionAddress {
    public static final int FIRST_ARG = 10; // %11$s..%14$s
    private static final int PRONOUN_ARGS = 4;

    // "gọi mình là chị", "goi minh la anh", "gọi tớ là cậu"
    private static final Pattern CALL_ME = Pattern.compile(
            "(?:gọi|goi)\\s+(?:mình|minh|tớ|tôi|toi|tao|em|anh|chị)\\s+(?:là|la)\\s+(anh|chị|chi|em|cậu|cau|bạn|ban|mày)(?![\\p{L}])");
    // "xưng tớ đi", "xưng là em", "xung em"
    private static final Pattern CALL_YOURSELF = Pattern.compile(
            "(?:xưng|xung)\\s+(?:là\\s+|la\\s+)?(em|anh|chị|chi|tớ|mình|minh|tôi|toi|tao)(?![\\p{L}])");
    private static final Pattern WORD = Pattern.compile("[\\p{L}]+");

    private CompanionAddress() {
    }

    // ---------- Điền đại từ ----------

    public static Component personalize(SoulfellowEntity companion, Component text) {
        if (!(text.getContents() instanceof TranslatableContents contents) || !contents.getKey().startsWith("soulfellow.")
                || contents.getArgs().length > FIRST_ARG) {
            return text;
        }
        Object[] args = new Object[FIRST_ARG + PRONOUN_ARGS];
        Object[] old = contents.getArgs();
        for (int i = 0; i < FIRST_ARG; i++) {
            args[i] = i < old.length ? old[i] : "";
        }
        String self = companion.getPronouns().self(companion.getGender());
        String other = companion.getPronouns().other(companion.getOwnerTitle());
        args[FIRST_ARG] = self;
        args[FIRST_ARG + 1] = capitalize(self);
        args[FIRST_ARG + 2] = other;
        args[FIRST_ARG + 3] = capitalize(other);
        MutableComponent out = Component.translatable(contents.getKey(), args).setStyle(text.getStyle());
        for (Component sibling : text.getSiblings()) {
            out.append(sibling);
        }
        return out;
    }

    public static String capitalize(String word) {
        return word.isEmpty() ? word : word.substring(0, 1).toUpperCase(Locale.of("vi")) + word.substring(1);
    }

    // ---------- Đặt thẳng ----------

    // Câu chủ đặt cách xưng hô; null nếu không phải. Trả về [cặp, cách gọi chủ ("anh"/"chị"/"")].
    public static Choice explicit(String raw) {
        String text = lower(raw);
        Matcher m = CALL_ME.matcher(text);
        if (m.find()) {
            return switch (m.group(1)) {
                case "anh" -> new Choice(PronounPair.EM_ANH_CHI, "anh");
                case "chị", "chi" -> new Choice(PronounPair.EM_ANH_CHI, "chị");
                case "em" -> new Choice(PronounPair.ANH_CHI_EM, "");
                case "cậu", "cau" -> new Choice(PronounPair.TO_CAU, "");
                case "mày" -> new Choice(PronounPair.TAO_MAY, "");
                default -> new Choice(PronounPair.MINH_BAN, "");
            };
        }
        m = CALL_YOURSELF.matcher(text);
        if (m.find()) {
            return switch (m.group(1)) {
                case "em" -> new Choice(PronounPair.EM_ANH_CHI, null);
                case "anh", "chị", "chi" -> new Choice(PronounPair.ANH_CHI_EM, "");
                case "tớ" -> new Choice(PronounPair.TO_CAU, "");
                case "tôi", "toi" -> new Choice(PronounPair.TOI_BAN, "");
                case "tao" -> new Choice(PronounPair.TAO_MAY, "");
                default -> new Choice(PronounPair.MINH_BAN, "");
            };
        }
        return null;
    }

    // ownerTitle null: giữ cách gọi chủ đã biết.
    public record Choice(PronounPair pair, String ownerTitle) {
    }

    public static void apply(SoulfellowEntity companion, Choice choice) {
        companion.setAddress(choice.pair(), choice.ownerTitle() != null ? choice.ownerTitle() : companion.getOwnerTitle());
    }

    // ---------- Học theo cách chủ nói ----------

    // Đoán cặp xưng hô từ câu chủ nói với bạn đồng hành (tên của bạn đồng hành đã bỏ ra); null nếu không rõ.
    public static Choice detect(String raw, String companionName) {
        String text = lower(raw);
        if (companionName != null && !companionName.isBlank()) {
            text = text.replace(lower(companionName), " ");
        }
        List<String> words = new ArrayList<>();
        Matcher m = WORD.matcher(text);
        while (m.find()) {
            words.add(m.group());
        }
        if (words.contains("tao") || words.contains("mày")) {
            return new Choice(PronounPair.TAO_MAY, "");
        }
        if (words.contains("tớ") || words.contains("cậu")) {
            return new Choice(PronounPair.TO_CAU, "");
        }
        int em = words.indexOf("em");
        int anh = words.indexOf("anh");
        int chi = words.indexOf("chị");
        int elder = anh < 0 ? chi : chi < 0 ? anh : Math.min(anh, chi);
        if (em >= 0 && elder >= 0) {
            String title = words.get(elder);
            // Từ đứng trước là cách chủ gọi bạn đồng hành: "em đi theo anh" → bạn đồng hành là em.
            return em < elder ? new Choice(PronounPair.EM_ANH_CHI, title) : new Choice(PronounPair.ANH_CHI_EM, "");
        }
        if (words.contains("bạn") && words.contains("tôi")) {
            return new Choice(PronounPair.TOI_BAN, "");
        }
        if (words.contains("bạn") && words.contains("mình")) {
            return new Choice(PronounPair.MINH_BAN, "");
        }
        return null;
    }

    // Đổi lặng lẽ khi chủ đổi cách nói; trả về true nếu có đổi.
    public static boolean learn(SoulfellowEntity companion, String raw) {
        Choice choice = detect(raw, companion.getDisplayName().getString());
        if (choice == null) {
            return false;
        }
        String title = choice.pair() == PronounPair.EM_ANH_CHI ? choice.ownerTitle() : companion.getOwnerTitle();
        if (choice.pair() == companion.getPronouns() && title.equals(companion.getOwnerTitle())) {
            return false;
        }
        companion.setAddress(choice.pair(), title);
        return true;
    }

    private static String lower(String s) {
        return Normalizer.normalize(s, Normalizer.Form.NFC).toLowerCase(Locale.of("vi"));
    }
}
