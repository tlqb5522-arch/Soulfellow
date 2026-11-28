package com.tranquoc.soulfellow.control;

// Lệnh do người chơi đặt. Các lệnh khác (GUARD_AREA, WORK, GO_HOME) thêm ở bước sau.
public enum Command {
    FOLLOW,
    STAY;

    public static Command fromName(String name) {
        for (Command c : values()) {
            if (c.name().equals(name)) {
                return c;
            }
        }
        return STAY; // dữ liệu lạ thì đứng yên cho an toàn
    }
}
