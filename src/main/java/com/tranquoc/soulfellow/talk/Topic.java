package com.tranquoc.soulfellow.talk;

// Chuyện com tự nói ra. Khóa ngôn ngữ: soulfellow.talk.<topic>.<voice>.<1..variants>.
// cooldown: giây tối thiểu giữa hai lần nói cùng chuyện; important: bỏ qua khoảng nghỉ chung và không bị Ít nói bỏ qua;
// shared: chuyện chung của chủ (thời tiết, ngày đêm...), nhiều com cùng chủ thì chỉ một com nói.
public enum Topic {
    FIRST_MEET(2, 0, true, false),
    OWNER_LOW(2, 60, true, false),
    OWNER_HURT(2, 30, true, false),
    SELF_LOW(2, 60, true, false),
    RAIN(2, 300, false, true),
    THUNDER(2, 300, false, true),
    NIGHT(2, 600, false, true),
    MORNING(2, 600, false, true),
    BIOME(2, 60, false, true),
    DIAMOND(2, 30, true, true),
    SEASON(2, 600, false, true),
    IDLE(3, 0, false, false),
    IDLE_NIGHT(2, 0, false, false),
    IDLE_NETHER(2, 0, false, false),
    // Trả lời chủ (lệnh chat xã giao).
    GREET(2, 0, true, false),
    THANKS(2, 0, true, false),
    PRAISE(2, 0, true, false),
    SCOLD(2, 0, true, false),
    GOODNIGHT(2, 0, true, false),
    COMFORT(2, 0, true, false),
    JOKE(3, 0, true, false),
    LIKE(1, 0, true, false);

    private final int variants;
    private final int cooldownSeconds;
    private final boolean important;
    private final boolean shared;

    Topic(int variants, int cooldownSeconds, boolean important, boolean shared) {
        this.variants = variants;
        this.cooldownSeconds = cooldownSeconds;
        this.important = important;
        this.shared = shared;
    }

    public int variants() { return variants; }

    public int cooldownTicks() { return cooldownSeconds * 20; }

    public boolean important() { return important; }

    public boolean shared() { return shared; }

    public String key() {
        return name().toLowerCase(java.util.Locale.ROOT);
    }

    public String langKey(Voice voice, int variant) {
        return "soulfellow.talk." + key() + "." + voice.key() + "." + variant;
    }

    // Các câu nhắc quái vật, canh gác: ở độ khó Yên bình thì nói câu khác (khóa thêm đuôi ".peaceful").
    public static final java.util.Set<String> ABOUT_MONSTERS = java.util.Set.of(
            "rain.serious.2", "thunder.serious.1", "thunder.talkative.1", "thunder.default.1",
            "night.grumpy.1", "night.grumpy.2", "night.playful.1", "night.playful.2",
            "night.serious.1", "night.serious.2", "night.talkative.1", "night.talkative.2",
            "night.default.1", "night.default.2", "morning.playful.1", "idle_night.grumpy.1",
            "idle_night.playful.2", "idle_night.serious.1", "idle_night.serious.2", "idle_night.quiet.2",
            "idle_night.default.2", "goodnight.grumpy.1", "goodnight.playful.2", "goodnight.serious.1",
            "goodnight.talkative.1", "comfort.playful.2", "owner_hurt.talkative.2");

    public String langKey(Voice voice, int variant, boolean peaceful) {
        String key = langKey(voice, variant);
        return peaceful && ABOUT_MONSTERS.contains(key() + "." + voice.key() + "." + variant) ? key + ".peaceful" : key;
    }
}
