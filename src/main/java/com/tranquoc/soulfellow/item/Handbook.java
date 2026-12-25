package com.tranquoc.soulfellow.item;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.ModAdvancements;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.ChatFormatting;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.ClickEvent;
import net.minecraft.network.chat.Component;
import net.minecraft.network.chat.MutableComponent;
import net.minecraft.network.chat.contents.TranslatableContents;
import net.minecraft.server.level.ServerPlayer;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

// Bộ sổ tay Soulfellow: 5 quyển, com đưa cho chủ khi hai bên cùng làm một việc lớn lần đầu
// (gọi com, đánh quái / com gục, làm việc / có nhà / nghề, làm ruộng, cắm trại / trú đêm / đánh dấu khu).
// Mỗi người chơi nhận mỗi quyển một lần, ghi bằng tiến trình ẩn soulfellow:handbook/<quyển>.
// "com sổ tay" đưa lại mọi quyển đã mở. Trang 1 là bìa có mục lục bấm được; các trang sau là khóa ngôn ngữ
// soulfellow.handbook.<quyển>.<mục>.<n> (mỗi trang tối đa 14 dòng), câu lệnh nằm cuối phần nói về việc đó.
public final class Handbook {
    public record Section(String key, int pages) {
    }

    public enum Book {
        COMPANION(new Section("intro", 2), new Section("bond", 2), new Section("traits", 1), new Section("chat", 2),
                new Section("move", 2)),
        COMBAT(new Section("fight", 2), new Section("water", 1), new Section("downed", 2), new Section("dragon", 1)),
        WORK(new Section("work", 1), new Section("roles", 1), new Section("build", 1), new Section("home", 1), new Section("jobs", 3), new Section("party", 2),
                new Section("mods", 1)),
        FARM(new Section("field", 2)),
        TRAVEL(new Section("camp", 1), new Section("areas", 1), new Section("tools", 2));

        private final List<Section> sections;

        Book(Section... sections) {
            this.sections = new ArrayList<>(List.of(sections));
        }

        // Mod cài thêm thêm mục (SoulfellowAddons.addHandbookSection), vd. "Mùa vụ" của Soulfellow Extras.
        public void addSection(Section section) {
            if (sections.stream().noneMatch(s -> s.key().equals(section.key()))) {
                sections.add(section);
            }
        }

        public List<Section> sections() {
            return sections;
        }

        public String key() {
            return name().toLowerCase(java.util.Locale.ROOT);
        }

        public String advancement() {
            return "handbook/" + key();
        }

        public int pageCount() {
            return 1 + sections.stream().mapToInt(Section::pages).sum();
        }

        // Trang đầu (đánh số từ 1) của một mục; trang 1 là bìa.
        public int firstPage(Section section) {
            int page = 2;
            for (Section s : sections) {
                if (s == section) {
                    return page;
                }
                page += s.pages();
            }
            throw new IllegalArgumentException(section.key());
        }
    }

    private Handbook() {
    }

    // ---------- Mở quyển mới ----------

    // Com vừa cùng chủ làm việc lớn: lần đầu thì đưa quyển sổ về việc đó. Trả về true nếu vừa đưa.
    public static boolean unlock(SoulfellowEntity companion, Book book) {
        if (!(companion.getOwnerPlayer() instanceof ServerPlayer owner) || !ModAdvancements.award(owner, book.advancement())) {
            return false;
        }
        give(owner, book);
        companion.tellOwner(Component.translatable("soulfellow.handbook." + book.key() + ".given"));
        return true;
    }

    // "sổ tay": đưa lại những quyển chủ đã mở nhưng không còn trong túi (ít nhất quyển Bạn đồng hành).
    public static void giveUnlocked(SoulfellowEntity companion) {
        if (!(companion.getOwnerPlayer() instanceof ServerPlayer owner)) {
            return;
        }
        ModAdvancements.award(owner, Book.COMPANION.advancement());
        int given = 0;
        for (Book book : Book.values()) {
            if (ModAdvancements.isDone(owner, book.advancement()) && !hasBook(owner, book)) {
                give(owner, book);
                given++;
            }
        }
        if (CropAlmanac.giveAgain(companion)) {
            given++;
        }
        companion.tellOwner(Component.translatable(given > 0 ? "soulfellow.handbook.given_all" : "soulfellow.handbook.have_all"));
    }

    // Trong túi người chơi đã có quyển này chưa (nhận theo tên sách; đổi tên ở Đe thì coi như sách khác).
    public static boolean hasBook(Player player, Book book) {
        String key = "soulfellow.handbook." + book.key() + ".name";
        for (int i = 0; i < player.getInventory().getContainerSize(); i++) {
            ItemStack stack = player.getInventory().getItem(i);
            Component name = stack.is(Items.WRITTEN_BOOK) ? stack.get(DataComponents.CUSTOM_NAME) : null;
            if (name != null && name.getContents() instanceof TranslatableContents contents && key.equals(contents.getKey())) {
                return true;
            }
        }
        return false;
    }

    // ---------- Sách ----------

    public static ItemStack create(Book book) {
        List<Filterable<Component>> pages = new ArrayList<>();
        pages.add(Filterable.passThrough(cover(book)));
        for (Section s : book.sections()) {
            for (int i = 1; i <= s.pages(); i++) {
                pages.add(Filterable.passThrough(Component.translatable(pageKey(book, s, i)).withStyle(ChatFormatting.BLACK)));
            }
        }
        ItemStack stack = new ItemStack(Items.WRITTEN_BOOK);
        // resolved = true: trang chỉ có chữ dịch và sự kiện lật trang, không có bộ chọn / điểm số cần game giải trước.
        stack.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Soulfellow"), "Soulfellow", 0, pages, true));
        stack.set(DataComponents.CUSTOM_NAME, Component.translatable("soulfellow.handbook." + book.key() + ".name"));
        return stack;
    }

    // Bìa: tên quyển, phụ đề, rồi mỗi mục một dòng "<trang>  <tên mục>", bấm vào thì lật tới.
    private static Component cover(Book book) {
        MutableComponent cover = Component.translatable("soulfellow.handbook." + book.key() + ".name").withStyle(ChatFormatting.BOLD, ChatFormatting.BLACK)
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)))
                .append(Component.translatable("soulfellow.handbook." + book.key() + ".subtitle").withStyle(style -> style.withBold(false)))
                .append(Component.literal("\n").withStyle(style -> style.withBold(false)));
        for (Section s : book.sections()) {
            int page = book.firstPage(s);
            MutableComponent line = Component.literal(page + "  ")
                    .append(Component.translatable("soulfellow.handbook." + book.key() + "." + s.key() + ".title"))
                    .withStyle(style -> style.withBold(false).withColor(ChatFormatting.DARK_BLUE)
                            .withClickEvent(new ClickEvent.ChangePage(page)));
            cover.append(Component.literal("\n").withStyle(style -> style.withBold(false))).append(line);
        }
        return cover;
    }

    private static String pageKey(Book book, Section section, int page) {
        return "soulfellow.handbook." + book.key() + "." + section.key() + "." + page;
    }

    // Tất cả khóa ngôn ngữ của bộ sổ (để gametest kiểm tra đủ).
    public static List<String> langKeys() {
        List<String> keys = new ArrayList<>(List.of("soulfellow.handbook.given_all", "soulfellow.handbook.have_all"));
        for (Book book : Book.values()) {
            keys.add("soulfellow.handbook." + book.key() + ".name");
            keys.add("soulfellow.handbook." + book.key() + ".subtitle");
            keys.add("soulfellow.handbook." + book.key() + ".given");
            for (Section s : book.sections()) {
                keys.add("soulfellow.handbook." + book.key() + "." + s.key() + ".title");
                for (int i = 1; i <= s.pages(); i++) {
                    keys.add(pageKey(book, s, i));
                }
            }
        }
        return keys;
    }

    // Đưa sách cho người chơi; túi đầy thì rơi xuống chân.
    public static void give(Player player, Book book) {
        ItemStack stack = create(book);
        if (!player.getInventory().add(stack) && !stack.isEmpty()) {
            player.level().addFreshEntity(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), stack));
        }
    }
}
