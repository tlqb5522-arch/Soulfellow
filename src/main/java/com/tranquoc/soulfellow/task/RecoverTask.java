package com.tranquoc.soulfellow.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.ArrayList;
import java.util.List;
import java.util.Optional;
import net.minecraft.core.BlockPos;

// Hộp hồi sức / cố thủ (CompanionRecoverGoal): các khối com đã đặt mà chưa dỡ, tâm hộp, cửa sổ đang mở, hố đã đào.
// Lưu lại để thoát game giữa chừng thì vào lại com vẫn quay về lấp hố, dỡ hộp như người chơi.
public class RecoverTask extends CompanionTask {
    public static final Codec<RecoverTask> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.listOf().optionalFieldOf("placed", List.of()).forGetter(t -> t.placed),
            BlockPos.CODEC.optionalFieldOf("center").forGetter(t -> Optional.ofNullable(t.shelterCenter)),
            BlockPos.CODEC.optionalFieldOf("window").forGetter(t -> Optional.ofNullable(t.windowPos)),
            BlockPos.CODEC.optionalFieldOf("dug").forGetter(t -> Optional.ofNullable(t.dugPos))
    ).apply(i, RecoverTask::new));

    public final List<BlockPos> placed = new ArrayList<>();
    public BlockPos shelterCenter;
    public BlockPos windowPos;
    public BlockPos dugPos;

    public RecoverTask() {
    }

    private RecoverTask(List<BlockPos> placed, Optional<BlockPos> center, Optional<BlockPos> window, Optional<BlockPos> dug) {
        this.placed.addAll(placed);
        this.shelterCenter = center.orElse(null);
        this.windowPos = window.orElse(null);
        this.dugPos = dug.orElse(null);
    }

    @Override
    public TaskType<?> type() {
        return TaskTypes.RECOVER;
    }

    @Override
    public boolean isDone() {
        return placed.isEmpty() && windowPos == null && dugPos == null && shelterCenter == null;
    }

    @Override
    public String debug() {
        return super.debug() + "[" + placed.size() + "]";
    }
}
