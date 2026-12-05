package com.tranquoc.soulfellow.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;

// Việc làm của com (CompanionWorkGoal) còn để lại ngoài thế giới: Lò nung đã đặt xuống (đang nung, chưa mang theo),
// các cây Đuốc đã cắm trong hang nông (sẽ nhổ lại). Lưu cùng com: thoát game vào lại com vẫn quay về lấy lò, nhổ đuốc.
public class WorkTask extends CompanionTask {
    public static final Codec<WorkTask> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.optionalFieldOf("furnace").forGetter(t -> Optional.ofNullable(t.furnace)),
            BlockPos.CODEC.listOf().optionalFieldOf("torches", List.of()).forGetter(t -> t.torches)
    ).apply(i, WorkTask::new));

    public BlockPos furnace;
    public final List<BlockPos> torches = new ArrayList<>();

    public WorkTask() {
    }

    private WorkTask(Optional<BlockPos> furnace, List<BlockPos> torches) {
        this.furnace = furnace.orElse(null);
        this.torches.addAll(torches);
    }

    @Override
    public TaskType<?> type() {
        return TaskTypes.WORK;
    }

    @Override
    public boolean isDone() {
        return furnace == null && torches.isEmpty();
    }

    @Override
    public String debug() {
        return super.debug() + "[" + (furnace != null ? "furnace," : "") + torches.size() + "t]";
    }
}
