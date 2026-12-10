package com.tranquoc.soulfellow.item;

import java.util.ArrayList;
import java.util.List;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.network.Filterable;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.player.Player;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.WrittenBookContent;

// Sổ tay lệnh chat (tạm thời): Sách đã viết liệt kê các câu com hiểu. Mỗi trang là một khóa ngôn ngữ
// (soulfellow.handbook.page.N), nên sổ hiện theo ngôn ngữ trong game của người đọc.
// Khi có bộ giao tiếp thông minh hơn: bỏ lời gọi Handbook.give trong SoulfellowEntity.bindTo, ý định HANDBOOK
// trong ChatCommands, rồi xóa lớp này và các khóa soulfellow.handbook.* trong file ngôn ngữ.
public final class Handbook {
    public static final int PAGES = 10;

    private Handbook() {
    }

    public static ItemStack create() {
        List<Filterable<Component>> pages = new ArrayList<>();
        for (int i = 1; i <= PAGES; i++) {
            pages.add(Filterable.passThrough(Component.translatable("soulfellow.handbook.page." + i)));
        }
        ItemStack book = new ItemStack(Items.WRITTEN_BOOK);
        // resolved = true: trang chỉ có chữ dịch, không có bộ chọn / điểm số cần game giải trước.
        book.set(DataComponents.WRITTEN_BOOK_CONTENT,
                new WrittenBookContent(Filterable.passThrough("Soulfellow"), "Soulfellow", 0, pages, true));
        book.set(DataComponents.CUSTOM_NAME, Component.translatable("soulfellow.handbook.name"));
        return book;
    }

    // Đưa sổ cho người chơi; túi đầy thì rơi xuống chân.
    public static void give(Player player) {
        ItemStack book = create();
        if (!player.getInventory().add(book) && !book.isEmpty()) {
            player.level().addFreshEntity(new ItemEntity(player.level(), player.getX(), player.getY(), player.getZ(), book));
        }
    }
}
