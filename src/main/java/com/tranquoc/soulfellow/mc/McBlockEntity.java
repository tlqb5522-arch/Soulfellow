package com.tranquoc.soulfellow.mc;

import com.mojang.logging.LogUtils;
import net.minecraft.core.BlockPos;
import net.minecraft.core.HolderLookup;
import net.minecraft.nbt.CompoundTag;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.level.block.entity.BlockEntity;
import net.minecraft.world.level.block.entity.BlockEntityType;
import net.minecraft.world.level.block.state.BlockState;
import net.minecraft.world.level.storage.TagValueOutput;
import net.minecraft.world.level.storage.ValueOutput;
import org.slf4j.Logger;

// [Tương thích - bản 26.3] Lớp cha cho thực thể khối của mod. 26.3: getUpdateTag(HolderLookup.Provider);
// 26.4: getUpdateTag(HolderGetter.Provider). Lớp con ghi dữ liệu đồng bộ xuống client qua writeUpdateTag.
public abstract class McBlockEntity extends BlockEntity {
    private static final Logger LOGGER = LogUtils.getLogger();

    protected McBlockEntity(BlockEntityType<?> type, BlockPos pos, BlockState state) {
        super(type, pos, state);
    }

    @Override
    public CompoundTag getUpdateTag(final HolderLookup.Provider registries) {
        CompoundTag tag = super.getUpdateTag(registries);
        try (ProblemReporter.ScopedCollector reporter = new ProblemReporter.ScopedCollector(this.problemPath(), LOGGER)) {
            TagValueOutput output = TagValueOutput.createWithContext(reporter, registries);
            writeUpdateTag(output);
            tag.merge(output.buildResult());
        }
        return tag;
    }

    // Dữ liệu gửi xuống client (getUpdateTag).
    protected void writeUpdateTag(ValueOutput output) {
    }
}
