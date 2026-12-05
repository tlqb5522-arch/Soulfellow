package com.tranquoc.soulfellow.entity;

import java.util.Locale;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// Beta 1: nghề ở nhà theo khối chức năng, như dân làng nhận khối nghề (chỉ khi có căn cứ).
// Thêm nghề mới ở cuối (tên lưu theo chữ).
public enum CompanionProfession {
    NONE(null),
    COOK(Blocks.SMOKER),          // Đầu bếp: Lò xông khói
    FARMER(Blocks.COMPOSTER),     // Nông dân: Thùng ủ phân
    ARMORER(Blocks.BLAST_FURNACE),// Thợ rèn giáp: Lò luyện kim
    FLETCHER(Blocks.FLETCHING_TABLE); // Thợ làm tên: Bàn làm tên

    private final Block jobBlock;

    CompanionProfession(Block jobBlock) {
        this.jobBlock = jobBlock;
    }

    public Block jobBlock() {
        return jobBlock;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    public static CompanionProfession forBlock(BlockState state) {
        for (CompanionProfession p : values()) {
            if (p.jobBlock != null && state.is(p.jobBlock)) {
                return p;
            }
        }
        return NONE;
    }

    public static CompanionProfession byName(String name) {
        for (CompanionProfession p : values()) {
            if (p.name().equalsIgnoreCase(name)) {
                return p;
            }
        }
        return NONE;
    }
}
