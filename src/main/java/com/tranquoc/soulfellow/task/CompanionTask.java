package com.tranquoc.soulfellow.task;

// Khung Task chung (Beta 1): một việc dài hơi của com, có trạng thái riêng, tạm dừng / chạy tiếp được và được lưu
// cùng com (thoát game, chunk dỡ ra rồi nạp lại vẫn làm tiếp). Hành vi vẫn do Goal lo; Task giữ phần phải nhớ.
//   - Mỗi loại Task có TaskType: mã (id), phiên bản dữ liệu (version), Codec để lưu, cách tạo mới.
//   - TaskManager (mỗi com một cái) giữ các Task đang có, lưu / nạp, tạm dừng khi com gục, chạy tiếp khi đứng dậy.
//   - Task nạp từ bản lưu bắt đầu ở trạng thái tạm dừng (UNLOADED) và được chạy tiếp ở tick đầu tiên của com.
//   - Xong việc (isDone) thì TaskManager bỏ đi, không lưu nữa.
public abstract class CompanionTask {
    public enum State { ACTIVE, PAUSED }

    // Vì sao đang tạm dừng.
    public enum PauseReason { NONE, DOWNED, UNLOADED, BUSY }

    private State state = State.ACTIVE;
    private PauseReason pauseReason = PauseReason.NONE;

    public abstract TaskType<?> type();

    // Không còn gì phải nhớ / phải làm: bỏ Task.
    public abstract boolean isDone();

    public final State state() {
        return state;
    }

    public final PauseReason pauseReason() {
        return pauseReason;
    }

    public final boolean isActive() {
        return state == State.ACTIVE;
    }

    public final void pause(PauseReason reason) {
        if (state == State.PAUSED && pauseReason == reason) {
            return;
        }
        state = State.PAUSED;
        pauseReason = reason;
        onPause(reason);
    }

    public final void resume() {
        if (state == State.ACTIVE) {
            return;
        }
        state = State.ACTIVE;
        pauseReason = PauseReason.NONE;
        onResume();
    }

    protected void onPause(PauseReason reason) {
    }

    protected void onResume() {
    }

    // Một dòng cho /companion debug.
    public String debug() {
        return type().id() + (isActive() ? "" : "(" + pauseReason.name().toLowerCase(java.util.Locale.ROOT) + ")");
    }
}
