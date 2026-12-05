package com.tranquoc.soulfellow.entity;

import java.util.Locale;

// Vai trò của com, chỉ có tác dụng khi một chủ có từ 2 com trở lên đi theo (ai/CompanionRoles).
// Chỉ có 1 com thì com đó làm hết mọi việc, vai trò lưu lại để dùng khi có thêm com.
//   - MINER (Thợ mỏ): ban ngày đào đá, quặng, nung, làm Đuốc; ban đêm đào bậc thang trong chòi;
//   - BUILDER (Thợ xây): ban ngày chặt gỗ, làm đồ đá, gom Đá cuội để dựng chòi; ban đêm dựng chòi, com khác vào chung;
//   - GUARD (Hộ vệ): đi theo, ưu tiên đánh quái nhắm vào chủ, ban đêm đứng canh cửa chòi; nhặt đồ. Một nhóm có thể
//     có nhiều Hộ vệ (com thứ 3 trở đi mặc định là Hộ vệ);
//   - NONE: chưa có vai trò (chỉ có 1 com: làm hết mọi việc). Khi có từ 2 com thì không com nào ở NONE.
// Thêm vai trò mới thì thêm vào CUỐI (ordinal dùng để đồng bộ tên ghi cạnh tên).
public enum CompanionRole {
    NONE, MINER, BUILDER, GUARD;

    public String key() {
        return "soulfellow.role." + name().toLowerCase(Locale.ROOT);
    }

    public static CompanionRole byName(String name) {
        for (CompanionRole role : values()) {
            if (role.name().equalsIgnoreCase(name)) {
                return role;
            }
        }
        return NONE;
    }

    public static CompanionRole byId(int id) {
        return id >= 0 && id < values().length ? values()[id] : NONE;
    }
}
