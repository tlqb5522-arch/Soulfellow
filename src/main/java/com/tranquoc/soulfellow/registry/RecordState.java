package com.tranquoc.soulfellow.registry;

// Trạng thái của Companion trong sổ. IN_TRANSIT, DEPOSIT_TRIP, OWNER_OFFLINE sẽ thêm ở Beta.
public enum RecordState {
    LOADED,
    UNLOADED,
    DEAD,
    QUARANTINED,
    SOUL;

    public static RecordState fromName(String name) {
        for (RecordState s : values()) {
            if (s.name().equals(name)) {
                return s;
            }
        }
        return UNLOADED;
    }
}