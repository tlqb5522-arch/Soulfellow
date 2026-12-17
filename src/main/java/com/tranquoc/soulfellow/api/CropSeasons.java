package com.tranquoc.soulfellow.api;

import java.util.List;
import net.minecraft.core.BlockPos;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.state.BlockState;

// Mùa vụ cho Nông dân. Mặc định (không có mod mùa): mọi cây trồng được quanh năm như vanilla.
// Soulfellow Extras thay bằng lịch mùa của mình (SoulfellowAddons.setCropSeasons).
public interface CropSeasons {
    CropSeasons VANILLA = new CropSeasons() {
    };

    // Cây này trồng được ở đây lúc này không.
    default boolean canPlant(ServerLevel level, Block crop, BlockPos pos) {
        return true;
    }

    // Nhỏ hơn thì gieo trước.
    default int plantingPriority(ServerLevel level, Block crop) {
        return 0;
    }

    // Mấy ngày cuối mùa: chỉ giữ cây còn đúng mùa sang mùa sau; trả nguyên danh sách nếu không cần lọc.
    default List<Block> forSeasonEnd(ServerLevel level, List<Block> candidates) {
        return candidates;
    }

    // Cây non (có tuổi age / maxAge) trái mùa nên nhổ để trồng lại.
    default boolean shouldUproot(ServerLevel level, BlockPos pos, BlockState state, int age, int maxAge) {
        return false;
    }

    // Có lịch mùa vụ không (sổ Ký ức nhà nông ghi mùa hợp cho từng cây).
    default boolean hasCalendar() {
        return false;
    }

    // Mùa hợp của cây: "spring", "summer", "autumn", "winter", "year_round"; rỗng nếu lịch không ghi cây này.
    default List<String> seasonKeys(Block crop) {
        return List.of();
    }

    // Ghi log: "SPRING day 3".
    default String describe(ServerLevel level) {
        return "";
    }
}
