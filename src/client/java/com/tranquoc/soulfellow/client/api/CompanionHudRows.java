package com.tranquoc.soulfellow.client.api;

import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.client.gui.GuiGraphicsExtractor;

// Hàng thêm dưới thanh đói trong HUD bạn đồng hành (vd. giọt nước, nhiệt kế của Soulfellow Extras).
// Đăng ký trong onInitializeClient của mod cài thêm.
public final class CompanionHudRows {
    public interface Row {
        // Có hàng này cho bạn đồng hành này không (một hàng cao 10 điểm ảnh).
        boolean shown(SoulfellowEntity companion);

        // Vẽ hàng, `right` là mép phải, `y` là đỉnh hàng. Biểu tượng 9×9, cách nhau 8 như thanh của người chơi.
        void extract(GuiGraphicsExtractor graphics, SoulfellowEntity companion, int right, int y);
    }

    private static final List<Row> ROWS = new ArrayList<>();

    private CompanionHudRows() {
    }

    public static void register(Row row) {
        ROWS.add(row);
    }

    public static List<Row> all() {
        return ROWS;
    }
}
