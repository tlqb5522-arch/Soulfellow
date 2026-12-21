package com.tranquoc.soulfellow.entity;

import java.util.Locale;

// Beta 2: nghề chiến đấu chủ giao ("<tên> làm pháp sư"). Quyết định com cầm gì đánh, mặc giáp nào:
//   - AUTO (Tự chọn): như cũ, xa thì bắn cung, gần thì cầm vũ khí mạnh nhất; cầm sẵn gậy phép thì vẫn niệm phép.
//   - MAGE (Pháp sư): cầm gậy / đũa phép (RPG Series), đứng xa niệm phép tấn công; giáp ưu tiên món tăng sức mạnh phép.
//   - PRIEST (Thầy tu): cầm vũ khí có phép hồi máu, chữa cho chủ và đồng đội; giáp ưu tiên món tăng sức mạnh phép.
//   - ARCHER (Cung thủ): bắn cung / nỏ cả khi địch ở gần (tới 3 khối); giáp ưu tiên món tăng sát thương tầm xa.
//   - WARRIOR (Chiến binh): luôn cận chiến (không đổi sang cung), giáp ưu tiên điểm giáp.
// Không cài RPG Series thì Pháp sư, Thầy tu đánh như Tự chọn (không có phép).
// Thêm nghề mới thì thêm vào CUỐI.
public enum CombatClass {
    AUTO, MAGE, PRIEST, ARCHER, WARRIOR;

    public String key() {
        return "soulfellow.combat_class." + name().toLowerCase(Locale.ROOT);
    }

    public boolean caster() {
        return this == MAGE || this == PRIEST;
    }

    public static CombatClass byName(String name) {
        for (CombatClass c : values()) {
            if (c.name().equalsIgnoreCase(name)) {
                return c;
            }
        }
        return AUTO;
    }
}
