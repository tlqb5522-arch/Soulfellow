package com.tranquoc.soulfellow.task;

import com.tranquoc.soulfellow.Soulfellow;
import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Các Task của một com: lấy / tạo, lưu / nạp, tạm dừng / chạy tiếp.
// Lưu: mỗi Task một khóa "Task_<id>" (dữ liệu theo Codec) và "Task_<id>_v" (phiên bản dữ liệu).
public final class TaskManager {
    private static final String PREFIX = "Task_";

    private final Map<String, CompanionTask> tasks = new LinkedHashMap<>();

    @SuppressWarnings("unchecked")
    public <T extends CompanionTask> T get(TaskType<T> type) {
        return (T) tasks.get(type.id());
    }

    // Lấy Task đang có, chưa có thì tạo mới (đang chạy).
    public <T extends CompanionTask> T getOrCreate(TaskType<T> type) {
        T task = get(type);
        if (task == null) {
            task = type.factory().get();
            tasks.put(type.id(), task);
        }
        return task;
    }

    // Đặt Task mới (thay Task cùng loại đang có, ví dụ dựng chòi mới thay chòi cũ).
    public void put(CompanionTask task) {
        tasks.put(task.type().id(), task);
    }

    public void remove(TaskType<?> type) {
        tasks.remove(type.id());
    }

    public boolean has(TaskType<?> type) {
        CompanionTask task = tasks.get(type.id());
        return task != null && !task.isDone();
    }

    public List<CompanionTask> all() {
        return new ArrayList<>(tasks.values());
    }

    // Mỗi tick của com (phía server): bỏ Task đã xong; gục thì tạm dừng hết, đứng dậy (hoặc vừa nạp) thì chạy tiếp.
    public void tick(boolean downed) {
        tasks.values().removeIf(CompanionTask::isDone);
        for (CompanionTask task : tasks.values()) {
            if (downed) {
                task.pause(CompanionTask.PauseReason.DOWNED);
            } else if (!task.isActive() && task.pauseReason() != CompanionTask.PauseReason.BUSY) {
                task.resume();
            }
        }
    }

    public void pauseAll(CompanionTask.PauseReason reason) {
        for (CompanionTask task : tasks.values()) {
            task.pause(reason);
        }
    }

    public void save(ValueOutput output) {
        for (CompanionTask task : tasks.values()) {
            if (!task.isDone()) {
                write(output, task.type(), task);
            }
        }
    }

    @SuppressWarnings("unchecked")
    private static <T extends CompanionTask> void write(ValueOutput output, TaskType<T> type, CompanionTask task) {
        output.putInt(PREFIX + type.id() + "_v", type.version());
        output.store(PREFIX + type.id(), type.codec(), (T) task);
    }

    public void load(ValueInput input) {
        tasks.clear();
        for (TaskType<?> type : TaskTypes.ALL) {
            read(input, type);
        }
    }

    private <T extends CompanionTask> void read(ValueInput input, TaskType<T> type) {
        int version = input.getIntOr(PREFIX + type.id() + "_v", -1);
        if (version < 0) {
            return;
        }
        if (version > type.version()) {
            Soulfellow.LOGGER.warn("Task {} data version {} is newer than {}; skipped", type.id(), version, type.version());
            return;
        }
        input.read(PREFIX + type.id(), type.codec()).ifPresent(task -> {
            task.pause(CompanionTask.PauseReason.UNLOADED); // chạy tiếp ở tick đầu tiên
            tasks.put(type.id(), task);
        });
    }

    public String debug() {
        StringBuilder line = new StringBuilder();
        for (CompanionTask task : tasks.values()) {
            if (!task.isDone()) {
                line.append(line.isEmpty() ? "" : ",").append(task.debug());
            }
        }
        return line.toString();
    }
}
