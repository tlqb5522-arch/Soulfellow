package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitView;
import java.util.ArrayList;
import java.util.List;
import net.minecraft.network.chat.Component;
import net.minecraft.util.RandomSource;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

// Kỷ niệm của Companion với chủ (gặp nhau, lần đầu vào Nether / The End, được cứu, hồi sinh, hạ trùm, lên bậc vòng)
// và chuyện kể bên Lửa trại: ưu tiên kỷ niệm chưa kể, hết thì kể truyền thuyết về linh hồn Soulfellow,
// thỉnh thoảng nhắc lại kỷ niệm cũ. Sau này nhật ký (1.0) dùng chung danh sách này.
public final class CompanionMemories {

    public enum Kind {
        MET(true), NETHER(true), END(true), RESCUED(false), REVIVED(false), BOSS(false), TIER(false);

        final boolean once; // chỉ ghi một lần

        Kind(boolean once) {
            this.once = once;
        }
    }

    // arg: tên trùm (khóa ngôn ngữ) hoặc bậc vòng; rỗng nếu không có.
    public record Memory(Kind kind, long day, String arg, boolean told) {
    }

    private static final int MAX_MEMORIES = 24;
    public static final int LEGENDS = 5;
    private static final int LINES_PER_STORY = 3; // truyền thuyết 3 câu, kỷ niệm 2 câu (mở đầu tính riêng)

    private final List<Memory> memories = new ArrayList<>();
    private int nextLegend = -1;   // -1: chưa bốc truyền thuyết đầu tiên
    private long storyDay = -1L;
    private int storiesToday;
    private long cookDay = -1L;     // số món đã nướng bên Lửa trại trong đêm (để chừa đồ sống cho lần sau)
    private int cookedToday;

    // ---------- Ghi kỷ niệm ----------

    public void record(Kind kind, long day, String arg) {
        if (kind.once && memories.stream().anyMatch(m -> m.kind() == kind)) {
            return;
        }
        if (memories.size() >= MAX_MEMORIES) {
            // Bỏ kỷ niệm cũ nhất đã kể (gặp nhau thì giữ lại mãi).
            for (int i = 0; i < memories.size(); i++) {
                if (memories.get(i).told() && memories.get(i).kind() != Kind.MET) {
                    memories.remove(i);
                    break;
                }
            }
            if (memories.size() >= MAX_MEMORIES) {
                return;
            }
        }
        memories.add(new Memory(kind, day, arg == null ? "" : arg, false));
    }

    // Ngày gặp nhau (gọi ra lần đầu); -1 nếu không có (Companion từ bản cũ: coi như quen lâu rồi).
    public long metDay() {
        return memories.stream().filter(m -> m.kind() == Kind.MET).mapToLong(Memory::day).findFirst().orElse(-1L);
    }

    public List<Memory> memories() {
        return List.copyOf(memories);
    }

    // ---------- Kể chuyện ----------

    public int storiesOn(long day) {
        return day == storyDay ? storiesToday : 0;
    }

    public int cookedOn(long day) {
        return day == cookDay ? cookedToday : 0;
    }

    public void addCooked(long day) {
        if (day != cookDay) {
            cookDay = day;
            cookedToday = 0;
        }
        cookedToday++;
    }

    // Soạn một chuyện (câu mở đầu theo tính cách + nội dung) và đánh dấu đã kể.
    public List<Component> nextStory(RandomSource random, TraitView view, long day) {
        if (day != storyDay) {
            storyDay = day;
            storiesToday = 0;
        }
        storiesToday++;
        List<Component> lines = new ArrayList<>();
        lines.add(Component.translatable("soulfellow.story.open." + style(view)));

        int untold = -1;
        for (int i = 0; i < memories.size(); i++) {
            if (!memories.get(i).told()) {
                untold = i;
                break;
            }
        }
        // Kỷ niệm chưa kể thì kể trước; không thì xen kẽ: phần lớn là truyền thuyết, đôi khi nhắc lại kỷ niệm cũ.
        if (untold < 0 && !memories.isEmpty() && random.nextInt(3) == 0) {
            untold = random.nextInt(memories.size());
        }
        if (untold >= 0) {
            Memory m = memories.get(untold);
            memories.set(untold, new Memory(m.kind(), m.day(), m.arg(), true));
            String key = "soulfellow.story.memory." + m.kind().name().toLowerCase(java.util.Locale.ROOT);
            Object argument = m.kind() == Kind.TIER
                    ? Component.translatable("soulfellow.tier." + m.arg())
                    : Component.translatable(m.arg());
            lines.add(Component.translatable(key + ".1", m.day() + 1, argument));
            lines.add(Component.translatable(key + ".2", m.day() + 1, argument));
            return lines;
        }
        if (nextLegend < 0) {
            nextLegend = random.nextInt(LEGENDS);
        }
        int legend = nextLegend;
        nextLegend = (nextLegend + 1) % LEGENDS;
        for (int line = 1; line <= LINES_PER_STORY; line++) {
            lines.add(Component.translatable("soulfellow.story.legend." + (legend + 1) + "." + line));
        }
        return lines;
    }

    // Giọng mở đầu theo tính cách.
    private static String style(TraitView view) {
        if (view.hasTrait(Trait.TALKATIVE)) return "talkative";
        if (view.hasTrait(Trait.QUIET)) return "quiet";
        if (view.hasTrait(Trait.PLAYFUL)) return "playful";
        if (view.hasTrait(Trait.SERIOUS)) return "serious";
        return "default";
    }

    // ---------- Lưu / đọc ----------

    public void save(ValueOutput output) {
        StringBuilder text = new StringBuilder();
        for (Memory m : memories) {
            if (!text.isEmpty()) {
                text.append(';');
            }
            text.append(m.kind().name()).append('|').append(m.day()).append('|')
                    .append(m.arg().replace("|", "").replace(";", "")).append('|').append(m.told() ? 1 : 0);
        }
        output.putString("Memories", text.toString());
        output.putInt("NextLegend", nextLegend);
        output.putLong("StoryDay", storyDay);
        output.putInt("StoriesToday", storiesToday);
        output.putLong("CookDay", cookDay);
        output.putInt("CookedToday", cookedToday);
    }

    public void load(ValueInput input) {
        memories.clear();
        for (String entry : input.getStringOr("Memories", "").split(";")) {
            String[] parts = entry.split("\\|", -1);
            if (parts.length != 4) {
                continue;
            }
            try {
                memories.add(new Memory(Kind.valueOf(parts[0]), Long.parseLong(parts[1]), parts[2], "1".equals(parts[3])));
            } catch (IllegalArgumentException ignored) {
                // kỷ niệm loại lạ (bản mới hơn) thì bỏ qua
            }
        }
        nextLegend = input.getIntOr("NextLegend", -1);
        storyDay = input.getLongOr("StoryDay", -1L);
        storiesToday = input.getIntOr("StoriesToday", 0);
        cookDay = input.getLongOr("CookDay", -1L);
        cookedToday = input.getIntOr("CookedToday", 0);
    }
}
