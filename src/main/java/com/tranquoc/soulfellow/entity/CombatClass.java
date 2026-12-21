package com.tranquoc.soulfellow.entity;

import java.util.Locale;

// Beta 2: nghề chiến đấu, theo Huy hiệu nhân vật com đang giữ trong túi (item/ClassBadgeItem). Chủ rủ "chơi trò nhập
// vai", bỏ Huy hiệu vào rương; com tự chọn theo tính cách (ai/RolePlay) và đổi cho nhau (ai/CompanionBadgeGoal).
//   - AUTO (không có Huy hiệu): như cũ, xa thì bắn cung, gần thì cầm vũ khí mạnh nhất; cầm sẵn gậy phép thì vẫn niệm.
//   - MAGE (Pháp sư): gậy / đũa phép (RPG Series), đứng xa niệm phép; giáp tăng sức mạnh phép.
//   - PRIEST (Thầy tu): vũ khí có phép hồi máu, chữa chủ và đồng đội (dưới 60% máu); giáp tăng sức mạnh phép.
//   - ARCHER (Cung thủ): bắn cung / nỏ cả khi địch ở gần (tới 3 khối); giáp tăng sát thương tầm xa.
//   - WARRIOR (Chiến binh): luôn cận chiến, giáp nhiều điểm giáp nhất.
//   - ROGUE (Sát thủ): cận chiến, giáp tăng chí mạng (Critical Strike).
//   - PALADIN (Hiệp sĩ): cận chiến với khiên, có vũ khí hồi máu thì chữa đồng đội dưới 50%; giáp vừa dày vừa tăng phép.
// Không cài RPG Series thì Pháp sư, Thầy tu không có phép: đánh như Tự chọn.
// Thêm nghề mới thì thêm vào CUỐI.
public enum CombatClass {
    AUTO, MAGE, PRIEST, ARCHER, WARRIOR, ROGUE, PALADIN;

    public String key() {
        return "soulfellow.combat_class." + name().toLowerCase(Locale.ROOT);
    }

    public boolean caster() {
        return this == MAGE || this == PRIEST;
    }

    public boolean melee() {
        return this == WARRIOR || this == ROGUE || this == PALADIN;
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
