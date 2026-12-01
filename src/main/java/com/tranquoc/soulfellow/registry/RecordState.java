package com.tranquoc.soulfellow.registry;

// Trạng thái của Companion trong sổ. IN_TRANSIT, DEPOSIT_TRIP, OWNER_OFFLINE sẽ thêm ở Beta.
// A4c2: RESTING — nghi lễ xong, linh hồn nghỉ trong vòng tới hết thời gian nghỉ.
public enum RecordState {
    LOADED,
    UNLOADED,
    DEAD,
    QUARANTINED,
    SOUL,
    RESTING;

    public static RecordState fromName(String name) {
        for (RecordState s : values()) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return UNLOADED;
    }
}
