package com.tranquoc.soulfellow.task;

import java.util.List;

// Mọi loại Task của com. Thêm loại mới vào ALL để được lưu / nạp.
public final class TaskTypes {
    public static final TaskType<RecoverTask> RECOVER =
            new TaskType<>("recover", 1, RecoverTask.CODEC, RecoverTask::new);
    public static final TaskType<AirPocketTask> AIR_POCKET =
            new TaskType<>("air_pocket", 1, AirPocketTask.CODEC, AirPocketTask::new);

    public static final List<TaskType<?>> ALL = List.of(RECOVER, AIR_POCKET);

    private TaskTypes() {
    }
}
