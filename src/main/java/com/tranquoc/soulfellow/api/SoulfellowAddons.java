package com.tranquoc.soulfellow.api;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.item.Handbook;
import java.util.ArrayList;
import java.util.List;
import java.util.function.Consumer;

// Nơi mod cài thêm (Soulfellow Extras...) móc vào Soulfellow. Gọi trong onInitialize của mod đó.
public final class SoulfellowAddons {
    private static final List<CompanionAddon> ADDONS = new ArrayList<>();
    private static final List<ChatTopic> CHAT_TOPICS = new ArrayList<>();
    private static CropSeasons cropSeasons = CropSeasons.VANILLA;

    private SoulfellowAddons() {
    }

    public static void register(CompanionAddon addon) {
        ADDONS.add(addon);
    }

    public static List<CompanionAddon> all() {
        return ADDONS;
    }

    public static CropSeasons cropSeasons() {
        return cropSeasons;
    }

    public static void setCropSeasons(CropSeasons seasons) {
        cropSeasons = seasons == null ? CropSeasons.VANILLA : seasons;
    }

    // Câu chủ nói (đã bỏ dấu, chữ thường) chứa một trong các cụm `phrases` thì bạn đồng hành trả lời bằng `reply`.
    // Xét sau các lệnh nghề / làm ruộng, trước các câu hỏi khác của Soulfellow.
    public record ChatTopic(String[] phrases, Consumer<SoulfellowEntity> reply) {
    }

    public static void addChatTopic(String[] phrases, Consumer<SoulfellowEntity> reply) {
        CHAT_TOPICS.add(new ChatTopic(phrases, reply));
    }

    public static List<ChatTopic> chatTopics() {
        return CHAT_TOPICS;
    }

    // Thêm một mục vào sổ tay (vd. mục "Mùa vụ" ở quyển Làm ruộng). Gọi trước khi có người chơi vào thế giới.
    public static void addHandbookSection(Handbook.Book book, Handbook.Section section) {
        book.addSection(section);
    }
}
