package com.tranquoc.soulfellow.task;

import com.mojang.serialization.Codec;
import com.mojang.serialization.codecs.RecordCodecBuilder;
import java.util.Optional;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;

// Chòi trú đêm (CompanionShelterGoal) của com đêm nay: tâm chòi, hướng cửa, đã bịt cửa chưa, bậc thang đào tới đâu,
// ở chung chòi com khác (khách) hay không. Lưu cùng com: thoát game giữa đêm vào lại com vẫn biết chòi của mình,
// dựng tiếp / đào bậc thang tiếp / sáng ra mở cửa.
public class ShelterTask extends CompanionTask {
    public static final Codec<ShelterTask> CODEC = RecordCodecBuilder.create(i -> i.group(
            BlockPos.CODEC.optionalFieldOf("center").forGetter(t -> Optional.ofNullable(t.center)),
            Codec.STRING.optionalFieldOf("door", "north").forGetter(t -> t.door.getSerializedName()),
            Codec.BOOL.optionalFieldOf("closed", false).forGetter(t -> t.closed),
            Codec.INT.optionalFieldOf("stair_step", 0).forGetter(t -> t.stairStep),
            Codec.BOOL.optionalFieldOf("stairs_done", false).forGetter(t -> t.stairsDone),
            Codec.BOOL.optionalFieldOf("guest", false).forGetter(t -> t.guest)
    ).apply(i, ShelterTask::new));

    public BlockPos center;
    public Direction door = Direction.NORTH;
    public boolean closed;
    public int stairStep;
    public boolean stairsDone;
    public boolean guest;

    public ShelterTask() {
    }

    private ShelterTask(Optional<BlockPos> center, String door, boolean closed, int stairStep, boolean stairsDone,
                        boolean guest) {
        this.center = center.orElse(null);
        Direction dir = Direction.byName(door);
        this.door = dir != null && dir.getAxis().isHorizontal() ? dir : Direction.NORTH;
        this.closed = closed;
        this.stairStep = stairStep;
        this.stairsDone = stairsDone;
        this.guest = guest;
    }

    @Override
    public TaskType<?> type() {
        return TaskTypes.SHELTER;
    }

    @Override
    public boolean isDone() {
        return center == null;
    }

    @Override
    public String debug() {
        return super.debug() + "[" + (guest ? "guest," : "") + (closed ? "closed" : "open") + "]";
    }
}
