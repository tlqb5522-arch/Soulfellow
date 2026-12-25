package com.tranquoc.soulfellow.entity;

import java.util.Locale;
import net.minecraft.world.level.block.Block;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.state.BlockState;

// Beta 1: nghề ở nhà theo khối chức năng, như dân làng nhận khối nghề (chỉ khi có căn cứ).
// Thêm nghề mới ở cuối (tên lưu theo chữ).
public enum CompanionProfession {
    NONE(null),
    COOK(Blocks.SMOKER),          // Đầu bếp: Lò xông khói (hun đồ sống), hoặc Bếp của Farmer's Delight (cả gian bếp)
    FARMER(Blocks.COMPOSTER),     // Nông dân: Thùng ủ phân
    ARMORER(Blocks.BLAST_FURNACE),// Thợ rèn giáp: Lò luyện kim
    FLETCHER(Blocks.FLETCHING_TABLE), // Thợ làm tên: Bàn làm tên
    BEEKEEPER(Blocks.BEEHIVE),    // Thợ nuôi ong: Tổ ong nhân tạo (hoặc Tổ ong)
    BUTCHER(Blocks.SMOKER),       // Đồ tể: Lò xông khói (khi nhà đã có Đầu bếp, hoặc chủ giao)
    TANNER(Blocks.CAULDRON);      // Thợ thuộc da: Vạc (rỗng hoặc đang có nước, có thuốc)

    private final Block jobBlock;

    CompanionProfession(Block jobBlock) {
        this.jobBlock = jobBlock;
    }

    public Block jobBlock() {
        return jobBlock;
    }

    // Nghề cần nhiều người (ruộng rộng): ở nhà nhiều bạn đồng hành cùng nhận được. Nghề khác mỗi nhà chỉ một người.
    public boolean shared() {
        return this == FARMER;
    }

    public String key() {
        return name().toLowerCase(Locale.ROOT);
    }

    // Khối này nhận được nghề này không. Đầu bếp nhận cả Bếp (Stove) của Farmer's Delight / bản Delight khác.
    public boolean isJobBlock(BlockState state) {
        if (jobBlock == null) {
            return false;
        }
        return state.is(jobBlock) || this == COOK && isKitchenStove(state) || this == BEEKEEPER && state.is(Blocks.BEE_NEST)
                || this == TANNER && (state.is(Blocks.WATER_CAULDRON) || state.is(com.tranquoc.soulfellow.registry.ModBlocks.POTION_CAULDRON));
    }

    // Bếp của Farmer's Delight (farmersdelight:stove) và các bếp của bản Delight khác (tên kết thúc bằng "stove").
    public static boolean isKitchenStove(BlockState state) {
        return net.minecraft.core.registries.BuiltInRegistries.BLOCK.getKey(state.getBlock()).getPath().endsWith("stove");
    }

    public static CompanionProfession forBlock(BlockState state) {
        for (CompanionProfession p : values()) {
            if (p.isJobBlock(state)) {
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
