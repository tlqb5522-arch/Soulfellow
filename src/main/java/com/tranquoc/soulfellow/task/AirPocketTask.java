package com.tranquoc.soulfellow.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;

// Túi khí bằng Cửa dưới nước (CompanionAirPocketGoal): ô dưới của cửa com đã đặt mà chưa lấy lại.
// Lưu lại để thoát game giữa chừng thì vào lại com vẫn quay về phá lấy cửa.
public class AirPocketTask extends CompanionTask {
    public static final Codec<AirPocketTask> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.optionalFieldOf("pocket").forGetter(t -> Optional.ofNullable(t.pocket))
    ).apply(i, AirPocketTask::new));

    public BlockPos pocket;

    public AirPocketTask() {
    }

    private AirPocketTask(Optional<BlockPos> pocket) {
        this.pocket = pocket.orElse(null);
    }

    @Override
    public TaskType<?> type() {
        return TaskTypes.AIR_POCKET;
    }

    @Override
    public boolean isDone() {
        return pocket == null;
    }
}
