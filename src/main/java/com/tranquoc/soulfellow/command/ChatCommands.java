package com.tranquoc.soulfellow.command;

import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.RecordState;
import java.text.Normalizer;
import java.util.Locale;
import net.fabricmc.fabric.api.message.v1.ServerMessageEvents;
import net.minecraft.network.chat.Component;
import net.minecraft.server.MinecraftServer;
import net.minecraft.server.level.ServerPlayer;

// Lệnh chat bản nhỏ: chủ gõ "<tên com> <câu>" trong khung chat, com làm theo và trả lời trong chat.
// Câu nào cũng ánh xạ vào lệnh có sẵn (Đi theo / Ở yên / Thế trận) hoặc câu hỏi đói.
// Gọi chung mọi com của mình bằng "com" hoặc "companion". Gõ có dấu hay không dấu đều được.
// Bơi, leo thang đã tự làm khi đi theo, nên "com bơi nào", "com leo lên đây đi" là lệnh Đi theo.
public final class ChatCommands {

    public enum Intent { FOLLOW, STAY, AGGRESSIVE, DEFENSIVE, HUNGER, CAMP, SHELTER, WORK, WORK_STOP,
        ROLE_MINER, ROLE_BUILDER, ROLE_GUARD, ROLE_AUTO, HOME_SET, HOME_CANCEL,
        JOB_COOK, JOB_FARMER, JOB_ARMORER, JOB_FLETCHER, JOB_NONE, UNKNOWN }

    // Tên gọi chung cho mọi com của chủ.
    private static final String[] GENERIC_NAMES = {"com", "companion"};

    // Viết không dấu, thường; so theo nguyên từ. Thứ tự kiểm tra: đói, phòng thủ, tấn công, ở yên, đi theo
    // ("đừng đánh" phải bắt trước "đánh", "đừng đi" phải bắt trước "đi theo").
    private static final String[] CAMP = {"cam trai", "dung trai", "nhom lua", "dot lua", "camp", "campfire"};
    private static final String[] SHELTER = {"tru dem", "dung choi", "lam choi", "xay choi", "choi tru", "cho tru",
            "shelter"};
    private static final String[] WORK_STOP = {"thoi lam", "nghi di", "nghi ngoi", "dung lam", "khong can lam",
            "chi di theo", "stop work", "stop working", "rest"};
    private static final String[] WORK = {"lam viec", "di lam", "lam di", "chat cay", "dao da", "kiem go", "tu lam",
            "tu lo", "work", "gather"};
    // Vai trò (có tác dụng khi có từ 2 com): "<tên> làm thợ mỏ", "com tự chia việc".
    private static final String[] ROLE_MINER = {"tho mo", "miner"};
    private static final String[] ROLE_BUILDER = {"tho xay", "builder"};
    // Không còn "không vai trò": bỏ vai trò = làm Hộ vệ.
    private static final String[] ROLE_GUARD = {"ho ve", "guard role", "be a guard", "bo vai tro", "khong vai tro", "no role"};
    private static final String[] ROLE_AUTO = {"tu chia", "chia viec", "chia vai tro", "auto role"};
    // Beta 1: căn cứ. "com không phải nhà" bắt trước "đây là nhà".
    private static final String[] HOME_CANCEL = {"khong phai nha", "bo nha", "khong phai can cu", "not home", "not our home"};
    private static final String[] HOME_SET = {"day la nha", "nha minh day", "nha cua minh", "lam nha o day", "can cu o day",
            "this is home", "set home", "home here"};
    // Beta 1: nghề ở nhà. "thợ làm tên" bắt trước vai trò "thợ...".
    private static final String[] JOB_NONE = {"bo nghe", "thoi nghe", "khong lam nghe", "quit job", "no job"};
    private static final String[] JOB_COOK = {"dau bep", "nau an", "cook", "chef"};
    private static final String[] JOB_FARMER = {"nong dan", "lam ruong", "farmer"};
    private static final String[] JOB_ARMORER = {"tho ren", "ren giap", "armorer", "smith"};
    private static final String[] JOB_FLETCHER = {"tho lam ten", "lam ten", "lam mui ten", "fletcher"};
    private static final String[] HUNGER = {"doi khong", "doi chua", "co doi", "an gi chua", "hungry"};
    private static final String[] DEFENSIVE = {"phong thu", "dung danh", "defend", "defensive", "dont attack", "don t attack"};
    private static final String[] AGGRESSIVE = {"tan cong", "danh di", "danh het", "attack", "aggressive", "fight"};
    private static final String[] STAY = {"dung do", "dung yen", "dung day", "dung di", "o yen", "o lai", "o day",
            "cho do", "cho day", "doi do", "doi day", "stay", "wait"};
    private static final String[] FOLLOW = {"di theo", "theo minh", "theo to", "theo tao", "lai day", "den day", "qua day",
            "xuong day", "len day", "di nao", "di thoi", "theo nao", "boi nao", "boi theo", "leo len", "leo xuong", "follow", "come"};

    private ChatCommands() {
    }

    public static void register() {
        ServerMessageEvents.CHAT_MESSAGE.register((message, sender, boundChatType) ->
                onChat(sender, message.signedContent()));
    }

    // Chạy trên luồng server (chuỗi tin chat của game đẩy về server rồi mới phát), trước khi câu của chủ được phát.
    private static void onChat(ServerPlayer sender, String text) {
        MinecraftServer server = sender.level().getServer();
        CompanionRegistry registry = CompanionRegistry.get(server);
        String said = normalize(text);
        for (CompanionRecord record : registry.allRecords()) {
            if (!sender.getUUID().equals(record.owner()) || record.state() == RecordState.DEAD) {
                continue;
            }
            SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
            if (companion == null || companion.level() != sender.level() || companion.isQuarantined()) {
                continue;
            }
            String rest = addressedPart(said, companion.getDisplayName().getString());
            if (rest != null) {
                Intent intent = parse(rest);
                // Sự kiện chạy trước khi game phát câu của chủ: xếp câu trả lời vào lượt sau để nó hiện bên dưới.
                server.schedule(server.wrapRunnable(() -> {
                    if (!companion.isRemoved()) {
                        apply(companion, intent);
                        if (intent != Intent.UNKNOWN) {
                            ModAdvancements.award(sender, ModAdvancements.TALK);
                        }
                    }
                }));
            }
        }
    }

    // Phần câu sau tên com; null nếu câu không gọi com này.
    public static String addressedPart(String normalizedText, String companionName) {
        String rest = stripName(normalizedText, normalize(companionName));
        for (String generic : GENERIC_NAMES) {
            if (rest == null) {
                rest = stripName(normalizedText, generic);
            }
        }
        return rest;
    }

    private static String stripName(String text, String name) {
        if (name.isEmpty()) {
            return null;
        }
        if (text.equals(name)) {
            return "";
        }
        return text.startsWith(name + " ") ? text.substring(name.length() + 1) : null;
    }

    public static Intent parse(String normalizedRest) {
        String padded = " " + normalizedRest + " ";
        if (containsAny(padded, HOME_CANCEL)) return Intent.HOME_CANCEL;
        if (containsAny(padded, HOME_SET)) return Intent.HOME_SET;
        if (containsAny(padded, JOB_NONE)) return Intent.JOB_NONE;
        if (containsAny(padded, JOB_FLETCHER)) return Intent.JOB_FLETCHER;
        if (containsAny(padded, JOB_ARMORER)) return Intent.JOB_ARMORER;
        if (containsAny(padded, JOB_FARMER)) return Intent.JOB_FARMER;
        if (containsAny(padded, JOB_COOK)) return Intent.JOB_COOK;
        if (containsAny(padded, HUNGER)) return Intent.HUNGER;
        if (containsAny(padded, ROLE_AUTO)) return Intent.ROLE_AUTO;
        if (containsAny(padded, ROLE_GUARD)) return Intent.ROLE_GUARD;
        if (containsAny(padded, ROLE_MINER)) return Intent.ROLE_MINER;
        if (containsAny(padded, ROLE_BUILDER)) return Intent.ROLE_BUILDER;
        if (containsAny(padded, SHELTER)) return Intent.SHELTER;
        if (containsAny(padded, CAMP)) return Intent.CAMP;
        if (containsAny(padded, WORK_STOP)) return Intent.WORK_STOP;
        if (containsAny(padded, WORK)) return Intent.WORK;
        if (containsAny(padded, DEFENSIVE)) return Intent.DEFENSIVE;
        if (containsAny(padded, AGGRESSIVE)) return Intent.AGGRESSIVE;
        if (containsAny(padded, STAY)) return Intent.STAY;
        if (containsAny(padded, FOLLOW)) return Intent.FOLLOW;
        return Intent.UNKNOWN;
    }

    private static boolean containsAny(String padded, String[] phrases) {
        for (String phrase : phrases) {
            if (padded.contains(" " + phrase + " ")) {
                return true;
            }
        }
        return false;
    }

    // Chữ thường, bỏ dấu tiếng Việt (đ → d), mọi ký tự khác chữ/số thành khoảng trắng.
    public static String normalize(String text) {
        String s = text.toLowerCase(Locale.ROOT).replace('đ', 'd');
        s = Normalizer.normalize(s, Normalizer.Form.NFD).replaceAll("\\p{M}+", "");
        return s.replaceAll("[^a-z0-9]+", " ").trim();
    }

    private static void apply(SoulfellowEntity companion, Intent intent) {
        if (companion.isDowned()) {
            companion.tellOwner(Component.translatable("soulfellow.chat.reply.downed"));
            return;
        }
        switch (intent) {
            case FOLLOW -> {
                companion.setCommand(Command.FOLLOW);
                companion.pauseWork(1200); // gọi đi theo giữa lúc làm: nghỉ việc 1 phút
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.follow"));
            }
            case STAY -> {
                companion.setCommand(Command.STAY);
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.stay"));
            }
            case AGGRESSIVE -> {
                companion.setStance(Stance.AGGRESSIVE);
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.aggressive"));
            }
            case DEFENSIVE -> {
                companion.setStance(Stance.DEFENSIVE);
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.defensive"));
            }
            case CAMP -> companion.startCamp();
            case SHELTER -> {
                companion.setCommand(Command.FOLLOW);
                companion.requestShelter();
            }
            case WORK -> {
                companion.setCommand(Command.FOLLOW);
                companion.setWorkMode(SoulfellowEntity.WorkMode.WORK);
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.work"));
            }
            case WORK_STOP -> {
                companion.setWorkMode(SoulfellowEntity.WorkMode.OFF);
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.work_stop"));
            }
            case ROLE_MINER -> assignRole(companion, CompanionRole.MINER, true);
            case ROLE_BUILDER -> assignRole(companion, CompanionRole.BUILDER, true);
            case ROLE_GUARD -> assignRole(companion, CompanionRole.GUARD, true);
            case ROLE_AUTO -> assignRole(companion, companion.getRole(), false);
            case HOME_SET -> {
                net.minecraft.world.entity.player.Player owner = companion.getOwnerPlayer();
                if (owner != null) {
                    com.tranquoc.soulfellow.ai.CompanionHome.setHome(companion,
                            net.minecraft.core.GlobalPos.of(owner.level().dimension(), owner.blockPosition()));
                }
            }
            case HOME_CANCEL -> {
                if (companion.getHome() != null) {
                    com.tranquoc.soulfellow.ai.CompanionHome.rejectHome(companion);
                } else {
                    companion.tellOwner(Component.translatable("soulfellow.home.none"));
                }
            }
            case JOB_COOK -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.COOK);
            case JOB_FARMER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.FARMER);
            case JOB_ARMORER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.ARMORER);
            case JOB_FLETCHER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.FLETCHER);
            case JOB_NONE -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.NONE);
            case HUNGER -> companion.tellOwner(Component.translatable(hungerKey(companion.getHunger().getFoodLevel())));
            case UNKNOWN -> companion.tellOwner(Component.translatable("soulfellow.chat.reply.unknown"));
        }
    }

    // Beta 1: chủ giao nghề ở nhà; com tìm khối nghề đó gần nhất (CompanionJobGoal.tickClaim). NONE: thôi nghề.
    public static void assignJob(SoulfellowEntity companion, com.tranquoc.soulfellow.entity.CompanionProfession job) {
        companion.setProfession(job, job != com.tranquoc.soulfellow.entity.CompanionProfession.NONE);
        companion.setJobSite(null);
        companion.tellOwner(Component.translatable("soulfellow.job.assign." + job.key()));
    }

    // Chủ giao vai trò (manual) hoặc trả về tự chia; com trả lời trong chat.
    public static void assignRole(SoulfellowEntity companion, CompanionRole role, boolean manual) {
        companion.setRole(role, manual);
        companion.tellOwner(roleReply(companion, role, manual));
    }

    public static Component roleReply(SoulfellowEntity companion, CompanionRole role, boolean manual) {
        if (!manual) {
            return Component.translatable("soulfellow.role.reply.auto");
        }
        if (role == CompanionRole.NONE) {
            return Component.translatable("soulfellow.role.reply.none");
        }
        return Component.translatable(companion.getTeamSize() >= 2 ? "soulfellow.role.reply.set" : "soulfellow.role.reply.alone",
                Component.translatable(role.key()));
    }

    // Thanh đói 0–20 như người chơi.
    private static String hungerKey(int food) {
        if (food >= 18) return "soulfellow.chat.reply.hunger.full";
        if (food >= 10) return "soulfellow.chat.reply.hunger.ok";
        if (food >= 6) return "soulfellow.chat.reply.hunger.hungry";
        return "soulfellow.chat.reply.hunger.starving";
    }
}
