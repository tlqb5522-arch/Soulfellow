package com.tranquoc.soulfellow.command;

import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.entity.CompanionRole;
import com.tranquoc.soulfellow.entity.SoulfellowEntity;
import com.tranquoc.soulfellow.registry.CompanionRecord;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.registry.RecordState;
import com.tranquoc.soulfellow.ai.CompanionAreaGoal;
import com.tranquoc.soulfellow.registry.CompanionAreas;
import java.text.Normalizer;
import java.util.ArrayList;
import java.util.Comparator;
import java.util.List;
import java.util.Locale;
import java.util.regex.Matcher;
import java.util.regex.Pattern;
import net.minecraft.core.BlockPos;
import net.minecraft.core.GlobalPos;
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
        ROLEPLAY,
        JOB_COOK, JOB_FARMER, JOB_ARMORER, JOB_FLETCHER, JOB_BEEKEEPER, JOB_BUTCHER, JOB_TANNER, JOB_NONE, MONUMENT, FIND_STRONGHOLD, LIGHT_PORTAL, LADDER, GO_HOME, BUILD_CANCEL, BUILD_UNDO, TILL, TILL_RICH, TILL_ALL_SEEDS, HANDBOOK, ADDON_TOPIC, WEATHER_QUERY, WORK_QUERY, STATUS_QUERY,
        GREET, THANKS, PRAISE, SCOLD, GOODNIGHT, COMFORT, JOKE, STORY, LIKE, UNKNOWN }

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
    // Beta 2: "ta chơi trò nhập vai đi": com chọn Huy hiệu nhân vật trong rương theo tính cách.
    private static final String[] ROLEPLAY = {"nhap vai", "role play", "roleplay", "choi tro nhap vai"};
    // Vai trò (có tác dụng khi có từ 2 com): "<tên> làm thợ mỏ", "com tự chia việc".
    private static final String[] ROLE_MINER = {"tho mo", "miner"};
    private static final String[] ROLE_BUILDER = {"tho xay", "builder"};
    // Không còn "không vai trò": bỏ vai trò = làm Hộ vệ.
    private static final String[] ROLE_GUARD = {"ho ve", "guard role", "be a guard", "bo vai tro", "khong vai tro", "no role"};
    private static final String[] ROLE_AUTO = {"tu chia", "chia viec", "chia vai tro", "auto role"};
    // Beta 1: căn cứ. "com không phải nhà" bắt trước "đây là nhà".
    private static final String[] HOME_CANCEL = {"khong phai nha", "bo nha", "khong phai can cu", "not home", "not our home"};
    // Beta 2: "về nhà" — thôi hết việc, dẫn chủ về nhà.
    private static final String[] GO_HOME = {"ve nha", "quay ve nha", "di ve nha", "ve can cu", "ve lai nha", "go home",
            "lets go home", "head home", "back home", "return home"};
    private static final String[] HOME_SET = {"day la nha", "nha minh day", "nha cua minh", "lam nha o day", "can cu o day",
            "this is home", "set home", "home here"};
    // Beta 1: nghề ở nhà. "thợ làm tên" bắt trước vai trò "thợ...".
    private static final String[] JOB_NONE = {"bo nghe", "thoi nghe", "khong lam nghe", "quit job", "no job"};
    private static final String[] JOB_COOK = {"dau bep", "nau an", "cook", "chef"};
    private static final String[] JOB_FARMER = {"nong dan", "farmer"};
    // Beta 1: làm ruộng quanh chỗ chủ đứng ("làm đất màu mỡ" bắt trước "làm đất").
    // Tạm thời: xin lại Sổ tay lệnh.
    private static final String[] HANDBOOK = {"so tay", "cac lenh", "nhung lenh", "lenh gi", "handbook", "commands"};
    private static final String[] TILL_ALL_SEEDS = {"trong tat ca hat giong", "trong het hat giong", "gieo tat ca hat giong", "gieo het hat giong", "plant all seeds", "plant every seed"};
    private static final String[] TILL_RICH = {"dat mau mo", "phan u", "u phan", "rich soil", "compost"};
    private static final String[] TILL = {"lam ruong", "cuoc dat", "xoi dat", "lam dat", "cay ruong", "mo ruong",
            "dat canh tac", "till", "farmland"};
    private static final String[] JOB_ARMORER = {"tho ren", "ren giap", "armorer", "smith"};
    private static final String[] JOB_BEEKEEPER = {"nuoi ong", "tho nuoi ong", "lay mat ong", "beekeeper"};
    private static final String[] JOB_BUTCHER = {"do te", "mo thit", "giet mo", "chan nuoi", "nuoi thu", "butcher"};
    private static final String[] JOB_TANNER = {"thuoc da", "lam do da", "tam mui ten", "tam ten", "tanner", "leatherworker"};
    private static final String[] JOB_FLETCHER = {"tho lam ten", "lam ten", "lam mui ten", "fletcher"};
    // Beta 1: đi Đền đại dương → com đề nghị bắt Kỳ nhông trước.
    private static final String[] FIND_STRONGHOLD = {"tim ham nguc", "ham nguc o dau", "ham nguc dau", "tim duong toi ham nguc",
            "find the stronghold", "find stronghold", "where is the stronghold"};
    private static final String[] LIGHT_PORTAL = {"thap cong", "thap sang cong", "thap cong nether", "dot cong", "bat cong",
            "light the portal", "light portal"};
    // Beta 2: bỏ việc xây đang làm.
    private static final String[] BUILD_CANCEL = {"thoi xay", "dung xay", "huy xay", "khong xay nua", "bo xay",
            "stop building", "cancel build", "cancel the build", "thoi do", "thoi hoan tac", "stop undoing"};
    // Dỡ công trình vừa xây, lấp lại đất đá.
    private static final String[] BUILD_UNDO = {"hoan tac", "do cong trinh", "pha cong trinh", "thao cong trinh", "do nha vua xay",
            "do can nha vua xay", "do cai vua xay", "do may nhac", "thao may nhac", "undo", "tear it down", "take it down"};
    private static final String[] LADDER = {"bac thang", "dat thang", "gan thang", "lam thang", "place a ladder", "place ladder",
            "build a ladder"};
    private static final String[] MONUMENT = {"den dai duong", "den duoi bien", "ocean monument", "monument", "danh guardian"};
    private static final String[] WEATHER_QUERY = {"thoi tiet the nao", "troi the nao", "ngoai troi the nao", "co mua khong", "dang mua a", "troi co mua khong", "weather", "how is the weather", "is it raining"};
    private static final String[] WORK_QUERY = {"dang lam gi", "dang lam viec gi", "cong viec the nao", "tien do cong viec", "co dang lam viec khong", "are you working", "what are you doing", "how is work"};
    private static final String[] STATUS_QUERY = {"tinh trang cua ban", "ban the nao roi", "suc khoe cua ban", "ban co on khong", "ban con bao nhieu mau", "how are you", "your status", "how is your health"};
    private static final String[] HUNGER = {"doi khong", "doi chua", "co doi", "an gi chua", "hungry"};
    private static final String[] DEFENSIVE = {"phong thu", "dung danh", "defend", "defensive", "dont attack", "don t attack"};
    private static final String[] AGGRESSIVE = {"tan cong", "danh di", "danh het", "attack", "aggressive", "fight"};
    private static final String[] STAY = {"dung do", "dung yen", "dung day", "dung di", "o yen", "o lai", "o day",
            "cho do", "cho day", "doi do", "doi day", "stay", "wait"};
    private static final String[] FOLLOW = {"di theo", "theo minh", "theo to", "theo tao", "lai day", "den day", "qua day",
            "xuong day", "len day", "di nao", "di thoi", "theo nao", "boi nao", "boi theo", "leo len", "leo xuong", "follow", "come"};

    // Trò chuyện xã giao (kiểm tra sau mọi lệnh: "com giỏi lắm, đi theo nào" vẫn là Đi theo).
    private static final String[] JOKE = {"ke chuyen cuoi", "noi dua", "pha tro", "ke gi vui", "joke", "tell me a joke", "make me laugh"};
    private static final String[] STORY = {"ke chuyen", "ke cho minh nghe", "ke cho to nghe", "tell me a story", "story"};
    private static final String[] GOODNIGHT = {"ngu ngon", "chuc ngu ngon", "di ngu thoi", "good night", "goodnight", "nite"};
    private static final String[] SCOLD = {"do ngoc", "ngoc qua", "ngoc the", "do ngu", "ngu the", "ngu vay", "te qua", "kem qua",
            "vo dung", "bad", "stupid", "idiot", "useless"};
    private static final String[] PRAISE = {"gioi lam", "gioi qua", "gioi the", "tot lam", "tuyet voi", "dinh qua", "xin qua",
            "good job", "well done", "nice", "great job", "good boy", "good girl"};
    private static final String[] PRAISE_LAM = {"gioi lam", "tot lam", "ngoan lam", "hay lam", "dep lam", "tuyet lam", "vui lam", "xin lam"};
    private static final String[] THANKS = {"cam on", "thank", "thanks", "thank you", "thx", "tks"};
    private static final String[] COMFORT = {"buon qua", "chan qua", "met qua", "buon ghe", "toi buon", "minh buon", "sad",
            "bored", "tired", "i m sad", "i m tired"};
    private static final String[] LIKE = {"thich gi", "thich lam gi", "thich cai gi", "what do you like", "what s your favorite"};
    private static final String[] GREET = {"chao", "xin chao", "oi", "hello", "hi", "hey", "alo", "yo"};

    // Beta 1: khu vực ghi nhớ. Đọc trên câu gốc để giữ đúng tên chủ gõ (có dấu, hoa thường).
    private static final Pattern AREA_MARK = Pattern.compile("(?iu)(?:khu vực này là|khu vuc nay la|khu này là|khu nay la"
            + "|chỗ này là|cho nay la|đánh dấu khu|danh dau khu|this area is|this place is|mark this as|mark area)\\s+(.+)");
    private static final Pattern AREA_LEAD = Pattern.compile("(?iu)(?:dẫn đường (?:tới|đến|về)|dan duong (?:toi|den|ve)"
            + "|dẫn (?:mình |tớ |tao )?(?:tới|đến|về)|dan (?:minh |to |tao )?(?:toi|den|ve)"
            + "|đưa (?:mình |tớ |tao )?(?:tới|đến|về)|dua (?:minh |to |tao )?(?:toi|den|ve)"
            + "|lead (?:me |us )?to|take (?:me|us) to|guide (?:me|us) to)\\s+(?:khu (?:vực )?|khu vuc |area )?(.+)");
    private static final Pattern AREA_FORGET = Pattern.compile("(?iu)(?:bỏ khu|bo khu|quên khu|quen khu|xóa khu|xoá khu|xoa khu"
            + "|forget area)\\s+(?:vực |vuc )?(.+)");
    private static final String[] AREA_LIST = {"nhung khu nao", "cac khu", "danh sach khu", "may khu", "khu nao",
            "list areas", "what areas", "which areas"};
    private static final String[] HOME_NAMES = {"nha", "can cu", "home", "base"};
    private static final int MAX_AREA_NAME = 32;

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
        // Lệnh khu vực: chỉ com được gọi đứng gần chủ nhất làm (gọi chung "com" thì không cắm nhiều biển).
        List<SoulfellowEntity> addressed = new ArrayList<>();
        for (CompanionRecord record : registry.allRecords()) {
            if (!sender.getUUID().equals(record.owner()) || record.state() == RecordState.DEAD) {
                continue;
            }
            SoulfellowEntity companion = registry.findLoaded(server, record.companionId());
            if (companion != null && companion.level() == sender.level() && !companion.isQuarantined()
                    && addressedPart(said, companion.getDisplayName().getString()) != null) {
                addressed.add(companion);
            }
        }
        if (!addressed.isEmpty() && !isAreaCommand(text, said)) {
            SoulfellowEntity nearest = addressed.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(sender))).get();
            String rest = addressedPart(said, nearest.getDisplayName().getString());
            if (rest != null && isMusicCommand(rest)) {
                server.schedule(server.wrapRunnable(() -> {
                    if (!nearest.isRemoved()) {
                        applyMusic(nearest, rest);
                        ModAdvancements.award(sender, ModAdvancements.TALK);
                    }
                }));
                return;
            }
        }
        if (!addressed.isEmpty() && isAreaCommand(text, said)) {
            SoulfellowEntity nearest = addressed.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(sender))).get();
            server.schedule(server.wrapRunnable(() -> {
                if (!nearest.isRemoved()) {
                    applyArea(nearest, sender, text, said);
                    ModAdvancements.award(sender, ModAdvancements.TALK);
                }
            }));
            return;
        }
        boolean ai = com.tranquoc.soulfellow.talk.CompanionChatAI.available();
        List<SoulfellowEntity> confused = new ArrayList<>();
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
                // Xưng hô: chủ đặt thẳng ("gọi mình là chị", "xưng tớ đi") thì đổi và xác nhận;
                // không thì học theo cách chủ đang nói ("em đi theo anh") trước khi trả lời.
                com.tranquoc.soulfellow.talk.CompanionAddress.Choice choice = com.tranquoc.soulfellow.talk.CompanionAddress.explicit(text);
                if (choice != null) {
                    com.tranquoc.soulfellow.talk.CompanionAddress.apply(companion, choice);
                    server.schedule(server.wrapRunnable(() -> {
                        if (!companion.isRemoved()) {
                            companion.tellOwner(Component.translatable("soulfellow.address.set"));
                        }
                    }));
                    continue;
                }
                com.tranquoc.soulfellow.talk.CompanionAddress.learn(companion, text);
                Intent intent = parse(rest);
                com.tranquoc.soulfellow.api.SoulfellowAddons.ChatTopic topic = intent == Intent.ADDON_TOPIC ? addonTopic(rest) : null;
                if (intent == Intent.UNKNOWN && ai && !companion.isDowned()) {
                    confused.add(companion); // tầng 2: chỉ com gần nhất hỏi AI, com khác im
                    continue;
                }
                // Sự kiện chạy trước khi game phát câu của chủ: xếp câu trả lời vào lượt sau để nó hiện bên dưới.
                server.schedule(server.wrapRunnable(() -> {
                    if (!companion.isRemoved()) {
                        apply(companion, intent);
                        if (topic != null && !companion.isDowned()) {
                            topic.reply().accept(companion);
                        }
                        if (intent != Intent.UNKNOWN) {
                            ModAdvancements.award(sender, ModAdvancements.TALK);
                        }
                    }
                }));
            }
        }
        if (!confused.isEmpty()) {
            SoulfellowEntity nearest = confused.stream().min(Comparator.comparingDouble(c -> c.distanceToSqr(sender))).get();
            server.schedule(server.wrapRunnable(() -> {
                if (!nearest.isRemoved()) {
                    if (com.tranquoc.soulfellow.talk.CompanionChatAI.ask(nearest, sender, text)) {
                        ModAdvancements.award(sender, ModAdvancements.TALK);
                    } else {
                        apply(nearest, Intent.UNKNOWN);
                    }
                }
            }));
        }
    }

    // ---------- Beta 2: chơi nhạc ----------

    private static final String[] MUSIC_STOP = {"tat nhac", "dung nhac", "ngung nhac", "thoi choi nhac", "thoi nhac",
            "stop music", "stop playing", "stop the music"};
    private static final String[] MUSIC_LIST = {"biet bai gi", "biet bai nao", "co bai gi", "nhung bai nao", "danh sach bai",
            "bai hat nao", "list songs", "what songs", "which songs"};
    private static final String[] MUSIC_DISC = {"bat dia", "mo dia", "bat may hat", "mo may hat", "cho dia", "bat nhac dia",
            "play a disc", "play a record", "put on a record", "play the jukebox"};
    private static final Pattern MUSIC_PLAY = Pattern.compile(
            "(?:^| )(?:choi|danh|go|bat|hat)(?: mot)? (?:bai|nhac)(?: bai)?(?: (.*))?$|(?:^| )play(?: a| the)?(?: song| music| tune)?(?: (.*))?$");

    private static final Pattern MUSIC_BUILD = Pattern.compile(
            "(?:^| )(?:xay|lam|dung|dat) (?:cai |mot )?(?:may nhac|may hat|may phat nhac|may choi nhac)(?: bai)?(?: (.*))?$"
            + "|(?:^| )build (?:a |the )?(?:music|note block|song) (?:machine|player)(?: for| of)?(?: (.*))?$");

    public static boolean isMusicCommand(String normalized) {
        String p = " " + normalized + " ";
        return MUSIC_BUILD.matcher(normalized).find() || containsAny(p, MUSIC_STOP) || containsAny(p, MUSIC_LIST) || containsAny(p, MUSIC_DISC)
                || MUSIC_PLAY.matcher(normalized).find();
    }

    private static void applyMusic(SoulfellowEntity companion, String rest) {
        if (companion.isDowned()) {
            companion.tellOwner(Component.translatable("soulfellow.chat.reply.downed"));
            return;
        }
        String p = " " + rest + " ";
        if (containsAny(p, MUSIC_STOP)) {
            companion.stopMusic();
            companion.tellOwner(Component.translatable("soulfellow.music.stop"));
            return;
        }
        if (containsAny(p, MUSIC_LIST)) {
            companion.tellOwner(Component.translatable("soulfellow.music.list", com.tranquoc.soulfellow.music.Songs.titles()));
            return;
        }
        Matcher b = MUSIC_BUILD.matcher(rest);
        if (b.find()) {
            String want = b.group(1) != null ? b.group(1) : b.group(2) != null ? b.group(2) : "";
            want = (" " + want + " ").replaceAll(" (?:di|nhe|nha|nao|voi|please) ", " ").trim();
            com.tranquoc.soulfellow.music.Song song = com.tranquoc.soulfellow.music.Songs.find(want, companion.getRandom());
            net.minecraft.world.entity.player.Player owner = companion.getOwnerPlayer();
            if (song == null || owner == null) {
                companion.tellOwner(Component.translatable("soulfellow.music.unknown", want,
                        com.tranquoc.soulfellow.music.Songs.titles()));
                return;
            }
            var bp = com.tranquoc.soulfellow.music.MusicMachine.build(song);
            net.minecraft.core.Direction facing = owner.getDirection();
            // Nền máy là mặt đất ở chỗ trước mặt chủ, không phải chỗ chân chủ (chủ đang bay / đứng trên khối khác thì máy
            // khỏi bị dựng lơ lửng trên khối lót).
            BlockPos anchor = owner.blockPosition().relative(facing, 2);
            for (int i = 0; i < 24 && !companion.level().getBlockState(anchor.below())
                    .isFaceSturdy(companion.level(), anchor.below(), net.minecraft.core.Direction.UP); i++) {
                anchor = anchor.below();
            }
            while (!companion.level().getBlockState(anchor).canBeReplaced() && anchor.getY() < owner.getBlockY() + 3) {
                anchor = anchor.above(); // chỗ đó vướng khối: lên trên mặt khối
            }
            anchor = anchor.below();
            companion.setCommand(Command.FOLLOW);
            companion.assignBuild(bp.id(), anchor, com.tranquoc.soulfellow.item.BlueprintItem.rotationFor(facing));
            companion.tellOwner(Component.translatable("soulfellow.music.build", song.title(), bp.blockCount()));
            return;
        }
        if (containsAny(p, MUSIC_DISC)) {
            companion.setMusicRequest(new com.tranquoc.soulfellow.ai.CompanionMusicGoal.Request(
                    com.tranquoc.soulfellow.ai.CompanionMusicGoal.Kind.JUKEBOX, null));
            return;
        }
        Matcher m = MUSIC_PLAY.matcher(rest);
        String name = "";
        if (m.find()) {
            name = m.group(1) != null ? m.group(1) : m.group(2) != null ? m.group(2) : "";
        }
        // bỏ chữ đệm đầu / cuối câu ("chơi nhạc đi", "chơi bài ngôi sao nhỏ cho mình nghe nhé")
        name = (" " + name + " ").replaceAll(" (?:di|nhe|nha|nao|voi|cho minh nghe|cho tao nghe|cho to nghe|cho em nghe"
                + "|cho anh nghe|cho chi nghe|for me|please|now) ", " ").replaceAll(" (?:di|nhe|nha|nao|voi|please) ", " ").trim();
        com.tranquoc.soulfellow.music.Song song = com.tranquoc.soulfellow.music.Songs.find(name, companion.getRandom());
        if (song == null) {
            companion.tellOwner(Component.translatable("soulfellow.music.unknown", name, com.tranquoc.soulfellow.music.Songs.titles()));
            return;
        }
        companion.setMusicRequest(new com.tranquoc.soulfellow.ai.CompanionMusicGoal.Request(
                com.tranquoc.soulfellow.ai.CompanionMusicGoal.Kind.NOTE_BLOCKS, song));
    }

    // ---------- Hoàn tác công trình ----------

    private static boolean canUndo(SoulfellowEntity companion) {
        return companion.getBuildJournal().usable(companion.level().getGameTime(),
                com.tranquoc.soulfellow.config.SoulfellowConfig.get().work.undoDays);
    }

    public static void undoBuild(SoulfellowEntity companion) {
        net.minecraft.world.entity.player.Player owner = companion.getOwnerPlayer();
        if (owner == null || !(companion.level() instanceof net.minecraft.server.level.ServerLevel level)) {
            return;
        }
        var journal = companion.getBuildJournal();
        if (!canUndo(companion)) {
            // Gọi chung "com hoàn tác": người đã xây lo, người khác im.
            boolean other = !level.getEntitiesOfClass(SoulfellowEntity.class, companion.getBoundingBox().inflate(64.0),
                    c -> c != companion && c.isOwnedBy(owner) && canUndo(c)).isEmpty();
            if (!other) {
                companion.tellOwner(Component.translatable("soulfellow.build.undo.none"));
            }
            return;
        }
        if (com.tranquoc.soulfellow.blueprint.BuildJournal.isUndo(companion.getBuildId())) {
            return; // đang dỡ rồi
        }
        Component name = com.tranquoc.soulfellow.blueprint.Blueprints.displayName(journal.id());
        if (!journal.in(level) || journal.anchor().distSqr(owner.blockPosition()) > 48 * 48) {
            BlockPos at = journal.anchor();
            companion.tellOwner(Component.translatable("soulfellow.build.undo.far", name, at.getX(), at.getY(), at.getZ()));
            return;
        }
        companion.clearBuild();
        companion.setCommand(Command.FOLLOW);
        companion.assignBuild(com.tranquoc.soulfellow.blueprint.BuildJournal.UNDO + journal.id(), journal.anchor(), 0);
        companion.tellOwner(Component.translatable("soulfellow.build.undo.start", name, journal.changes().size()));
    }

    // ---------- Khu vực ghi nhớ ----------

    public static boolean isAreaCommand(String raw, String normalized) {
        String nfc = Normalizer.normalize(raw, Normalizer.Form.NFC);
        return AREA_MARK.matcher(nfc).find() || AREA_LEAD.matcher(nfc).find() || AREA_FORGET.matcher(nfc).find()
                || containsAny(" " + normalized + " ", AREA_LIST);
    }

    // Tên khu sau cụm lệnh, bỏ dấu câu cuối; null nếu câu không khớp.
    public static String areaName(Pattern pattern, String raw) {
        Matcher m = pattern.matcher(Normalizer.normalize(raw, Normalizer.Form.NFC));
        if (!m.find()) {
            return null;
        }
        String name = m.group(1).replaceAll("[\\s.!?,;:]+$", "").trim();
        if (name.length() > MAX_AREA_NAME) {
            name = name.substring(0, MAX_AREA_NAME).trim();
        }
        return name.isEmpty() ? null : name;
    }

    public static String markName(String raw) {
        return areaName(AREA_MARK, raw);
    }

    public static String leadName(String raw) {
        return areaName(AREA_LEAD, raw);
    }

    private static void applyArea(SoulfellowEntity companion, ServerPlayer owner, String raw, String said) {
        if (companion.isDowned()) {
            companion.tellOwner(Component.translatable("soulfellow.chat.reply.downed"));
            return;
        }
        CompanionAreas areas = CompanionAreas.get(owner.level().getServer());
        String name = areaName(AREA_FORGET, raw);
        if (name != null) {
            CompanionAreas.Area area = areas.find(owner.getUUID(), name);
            if (area == null) {
                companion.tellOwner(Component.translatable("soulfellow.area.unknown", name));
            } else {
                areas.remove(owner.getUUID(), area);
                companion.tellOwner(Component.translatable("soulfellow.area.forgot", area.name()));
            }
            return;
        }
        name = areaName(AREA_MARK, raw);
        if (name != null) {
            GlobalPos here = GlobalPos.of(owner.level().dimension(), owner.blockPosition());
            CompanionAreas.Area old = areas.near(owner.getUUID(), here, CompanionAreaGoal.radius());
            CompanionAreas.Area area = old != null ? old.withName(name) : new CompanionAreas.Area(name, here, java.util.Optional.empty());
            areas.put(owner.getUUID(), area);
            companion.setCommand(Command.FOLLOW);
            companion.setAreaJob(new CompanionAreaGoal.Job(CompanionAreaGoal.Mode.SIGN, name, area.center()));
            companion.tellOwner(old != null
                    ? Component.translatable("soulfellow.area.renamed", old.name(), name)
                    : Component.translatable("soulfellow.area.marked", name));
            com.tranquoc.soulfellow.item.Handbook.unlock(companion, com.tranquoc.soulfellow.item.Handbook.Book.TRAVEL);
            return;
        }
        name = areaName(AREA_LEAD, raw);
        if (name != null) {
            CompanionAreas.Area area = areas.find(owner.getUUID(), name);
            GlobalPos target = area != null ? area.center() : null;
            String shown = area != null ? area.name() : name;
            if (target == null && containsAny(" " + normalize(name) + " ", HOME_NAMES) && companion.getHome() != null) {
                target = companion.getHome();
            }
            if (target == null) {
                companion.tellOwner(Component.translatable("soulfellow.area.unknown", name));
            } else if (target.dimension() != companion.level().dimension()) {
                companion.tellOwner(Component.translatable("soulfellow.area.lead.other_dim", shown));
            } else {
                companion.setCommand(Command.FOLLOW);
                companion.setAreaJob(new CompanionAreaGoal.Job(CompanionAreaGoal.Mode.LEAD, shown, target));
                companion.tellOwner(Component.translatable("soulfellow.area.lead.start", shown));
            }
            return;
        }
        // Kể danh sách, khu gần trước.
        List<CompanionAreas.Area> list = new ArrayList<>(areas.list(owner.getUUID()));
        if (list.isEmpty()) {
            companion.tellOwner(Component.translatable("soulfellow.area.list.empty"));
            return;
        }
        list.sort(Comparator.comparingDouble(a -> a.center().dimension() == owner.level().dimension()
                ? a.center().pos().distToCenterSqr(owner.position()) : Double.MAX_VALUE));
        companion.tellOwner(Component.translatable("soulfellow.area.list.header", list.size()));
        for (CompanionAreas.Area a : list.subList(0, Math.min(10, list.size()))) {
            var p = a.center().pos();
            if (a.center().dimension() == owner.level().dimension()) {
                int dist = (int) Math.sqrt(p.distToCenterSqr(owner.position()));
                companion.tellOwner(Component.translatable("soulfellow.area.list.entry", a.name(), p.getX(), p.getY(), p.getZ(), dist));
            } else {
                companion.tellOwner(Component.translatable("soulfellow.area.list.other_dim", a.name(), p.getX(), p.getY(), p.getZ()));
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

    private static String padded(String normalizedRest) {
        String full = " " + normalizedRest + " ";
        // Bỏ dấu thì "giỏi lắm đi theo" chứa "lam di" (= "làm đi"): gạt các câu khen "... lắm" ra trước khi dò lệnh.
        String padded = full;
        for (String praise : PRAISE_LAM) {
            padded = padded.replace(" " + praise + " ", " ");
        }
        return padded;
    }

    // Câu hỏi của mod cài thêm (SoulfellowAddons.addChatTopic, vd. mùa nào, trồng cây gì của Soulfellow Extras).
    public static com.tranquoc.soulfellow.api.SoulfellowAddons.ChatTopic addonTopic(String normalizedRest) {
        String padded = padded(normalizedRest);
        for (com.tranquoc.soulfellow.api.SoulfellowAddons.ChatTopic topic : com.tranquoc.soulfellow.api.SoulfellowAddons.chatTopics()) {
            if (containsAny(padded, topic.phrases())) {
                return topic;
            }
        }
        return null;
    }

    public static Intent parse(String normalizedRest) {
        String full = " " + normalizedRest + " ";
        String padded = padded(normalizedRest);
        if (containsAny(padded, HOME_CANCEL)) return Intent.HOME_CANCEL;
        if (containsAny(padded, HOME_SET)) return Intent.HOME_SET;
        if (containsAny(padded, ROLEPLAY)) return Intent.ROLEPLAY;
        if (containsAny(padded, GO_HOME)) return Intent.GO_HOME;
        if (containsAny(padded, JOB_NONE)) return Intent.JOB_NONE;
        if (containsAny(padded, HANDBOOK)) return Intent.HANDBOOK;
        if (containsAny(padded, TILL_ALL_SEEDS)) return Intent.TILL_ALL_SEEDS;
        if (containsAny(padded, TILL_RICH)) return Intent.TILL_RICH;
        if (containsAny(padded, TILL)) return Intent.TILL;
        if (containsAny(padded, JOB_BEEKEEPER)) return Intent.JOB_BEEKEEPER;
        if (containsAny(padded, JOB_BUTCHER)) return Intent.JOB_BUTCHER;
        if (containsAny(padded, JOB_TANNER)) return Intent.JOB_TANNER;
        if (containsAny(padded, JOB_FLETCHER)) return Intent.JOB_FLETCHER;
        if (containsAny(padded, JOB_ARMORER)) return Intent.JOB_ARMORER;
        if (containsAny(padded, JOB_FARMER)) return Intent.JOB_FARMER;
        if (containsAny(padded, JOB_COOK)) return Intent.JOB_COOK;
        if (containsAny(padded, MONUMENT)) return Intent.MONUMENT;
        if (containsAny(padded, FIND_STRONGHOLD)) return Intent.FIND_STRONGHOLD;
        if (containsAny(padded, LIGHT_PORTAL)) return Intent.LIGHT_PORTAL;
        if (containsAny(padded, BUILD_CANCEL)) return Intent.BUILD_CANCEL;
        if (containsAny(padded, BUILD_UNDO)) return Intent.BUILD_UNDO;
        if (containsAny(padded, LADDER)) return Intent.LADDER;
        if (addonTopic(normalizedRest) != null) return Intent.ADDON_TOPIC;
        if (containsAny(padded, WEATHER_QUERY)) return Intent.WEATHER_QUERY;
        if (containsAny(padded, WORK_QUERY)) return Intent.WORK_QUERY;
        if (containsAny(padded, STATUS_QUERY)) return Intent.STATUS_QUERY;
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
        if (normalizedRest.isBlank()) return Intent.GREET; // chỉ gọi tên
        if (containsAny(full, JOKE)) return Intent.JOKE;
        if (containsAny(full, STORY)) return Intent.STORY;
        if (containsAny(full, GOODNIGHT)) return Intent.GOODNIGHT;
        if (containsAny(full, SCOLD)) return Intent.SCOLD;
        if (containsAny(full, PRAISE)) return Intent.PRAISE;
        if (containsAny(full, THANKS)) return Intent.THANKS;
        if (containsAny(full, COMFORT)) return Intent.COMFORT;
        if (containsAny(full, LIKE)) return Intent.LIKE;
        if (containsAny(full, GREET)) return Intent.GREET;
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

    // Sổ tay: chủ nói chuyện với com là có quyển Bạn đồng hành (thế giới cũ chưa có); lần đầu giao việc lớn
    // thì com đưa quyển về việc đó. Mỗi quyển chỉ đưa một lần.
    private static void unlockHandbook(SoulfellowEntity companion, Intent intent) {
        if (intent == Intent.HANDBOOK) {
            return; // giveUnlocked tự lo, khỏi đưa trùng
        }
        com.tranquoc.soulfellow.item.Handbook.unlock(companion, com.tranquoc.soulfellow.item.Handbook.Book.COMPANION);
        com.tranquoc.soulfellow.item.Handbook.Book book = switch (intent) {
            case WORK, ROLE_MINER, ROLE_BUILDER, ROLE_GUARD, ROLE_AUTO, JOB_COOK, JOB_ARMORER, JOB_FLETCHER, JOB_BEEKEEPER, JOB_BUTCHER, JOB_TANNER ->
                    com.tranquoc.soulfellow.item.Handbook.Book.WORK;
            case TILL, TILL_RICH, TILL_ALL_SEEDS, JOB_FARMER -> com.tranquoc.soulfellow.item.Handbook.Book.FARM;
            case SHELTER -> com.tranquoc.soulfellow.item.Handbook.Book.TRAVEL;
            default -> null;
        };
        if (book != null && !companion.isDowned()) {
            com.tranquoc.soulfellow.item.Handbook.unlock(companion, book);
        }
    }

    // Beta 2: "về nhà nào" — thôi hết việc đang làm (làm ruộng, đánh dấu khu, việc ở nhà...) rồi đi trước dẫn chủ
    // về giường nhà; chủ tụt lại quá 12 khối thì đứng chờ (như "dẫn đường tới khu").
    private static void goHome(SoulfellowEntity companion) {
        GlobalPos home = companion.getHome();
        boolean vietnamese = companion.getOwnerPlayer() instanceof net.minecraft.server.level.ServerPlayer sp
                && sp.clientInformation().language().startsWith("vi");
        String shown = vietnamese ? "nhà" : "home";
        if (home == null) {
            companion.tellOwner(Component.translatable("soulfellow.home.none"));
            return;
        }
        if (home.dimension() != companion.level().dimension()) {
            companion.tellOwner(Component.translatable("soulfellow.area.lead.other_dim", shown));
            return;
        }
        companion.setTillJob(null);
        companion.setTarget(null);
        companion.getNavigation().stop();
        companion.setCommand(Command.FOLLOW);
        companion.pauseWork(2400); // thôi việc 2 phút, đủ để về tới nhà
        companion.setAreaJob(new CompanionAreaGoal.Job(CompanionAreaGoal.Mode.LEAD, shown, home));
        companion.tellOwner(Component.translatable("soulfellow.home.go"));
    }

    // Tầng 2: AI chọn lệnh. muted: com đã nói bằng lời của AI nên không nói thêm câu xác nhận.
    public static void applyAction(SoulfellowEntity companion, Intent intent, boolean muted) {
        if (muted) {
            companion.runMuted(() -> apply(companion, intent));
        } else {
            apply(companion, intent);
        }
    }

    private static void apply(SoulfellowEntity companion, Intent intent) {
        unlockHandbook(companion, intent);
        if (companion.isDowned()) {
            companion.tellOwner(Component.translatable("soulfellow.chat.reply.downed"));
            return;
        }
        switch (intent) {
            case FOLLOW -> {
                companion.setAreaJob(null);
                companion.setTillJob(null);
                companion.setCommand(Command.FOLLOW);
                companion.pauseWork(1200); // gọi đi theo giữa lúc làm: nghỉ việc 1 phút
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.follow"));
            }
            case STAY -> {
                companion.setAreaJob(null);
                companion.setTillJob(null);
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
            case ROLEPLAY -> {
                companion.startRolePlay();
                companion.tellOwner(Component.translatable("soulfellow.badge.start"));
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
            case GO_HOME -> goHome(companion);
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
            case JOB_BUTCHER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.BUTCHER);
            case JOB_TANNER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.TANNER);
            case JOB_FLETCHER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.FLETCHER);
            case JOB_BEEKEEPER -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.BEEKEEPER);
            case JOB_NONE -> assignJob(companion, com.tranquoc.soulfellow.entity.CompanionProfession.NONE);
            case HUNGER -> companion.tellOwner(Component.translatable(hungerKey(companion.getHunger().getFoodLevel())));
            case ADDON_TOPIC -> {
                // trả lời sau apply (xem chỗ gọi), câu trả lời do mod cài thêm lo
            }
            case WEATHER_QUERY -> {
                String key = companion.level().isThundering() ? "soulfellow.chat.reply.weather.thunder"
                        : companion.level().isRaining() ? "soulfellow.chat.reply.weather.rain"
                        : "soulfellow.chat.reply.weather.clear";
                companion.tellOwner(Component.translatable(key));
            }
            case WORK_QUERY -> {
                String key = switch (companion.getWorkMode()) {
                    case WORK -> companion.isWorkPaused() ? "soulfellow.chat.reply.work.paused" : "soulfellow.chat.reply.work.active";
                    case ASKED -> "soulfellow.chat.reply.work.asked";
                    case OFF -> "soulfellow.chat.reply.work.off";
                    default -> "soulfellow.chat.reply.work.idle";
                };
                companion.tellOwner(Component.translatable(key));
            }
            case STATUS_QUERY -> {
                companion.tellOwner(Component.translatable("soulfellow.chat.reply.status",
                        Math.round(companion.getHealth()), Math.round(companion.getMaxHealth()), companion.getHunger().getFoodLevel()));
            }
            case HANDBOOK -> {
                com.tranquoc.soulfellow.item.Handbook.giveUnlocked(companion);
            }
            case TILL, TILL_RICH, TILL_ALL_SEEDS -> {
                net.minecraft.world.entity.player.Player owner = companion.getOwnerPlayer();
                if (owner != null) {
                    boolean rich = intent == Intent.TILL_RICH;
                    boolean allSeeds = intent == Intent.TILL_ALL_SEEDS;
                    BlockPos commandCenter = owner.blockPosition().below();
                    companion.setTillJob(new com.tranquoc.soulfellow.ai.CompanionTillGoal.Job(
                            commandCenter, rich, allSeeds));
                    com.tranquoc.soulfellow.Soulfellow.LOGGER.info(
                            "[FarmDebug] Command accepted: companion={}, owner={}, intent={}, requestedCenter={}, forceSowAll={}, profession={}, command={}",
                            companion.getUUID(), owner.getUUID(), intent, commandCenter.toShortString(),
                            allSeeds, companion.getProfession(), companion.getCommand());
                    companion.tellOwner(Component.translatable(allSeeds ? "soulfellow.till.all_seeds_start"
                            : rich ? "soulfellow.till.rich_start" : "soulfellow.till.start"));
                }
            }
            case FIND_STRONGHOLD -> {
                if (companion.level() instanceof net.minecraft.server.level.ServerLevel level) {
                    com.tranquoc.soulfellow.ai.TravelTools.findStronghold(companion, level);
                }
            }
            case BUILD_UNDO -> undoBuild(companion);
            case BUILD_CANCEL -> {
                if (companion.getBuildId() == null) {
                    companion.tellOwner(net.minecraft.network.chat.Component.translatable("soulfellow.build.none"));
                } else {
                    companion.tellOwner(net.minecraft.network.chat.Component.translatable(
                            com.tranquoc.soulfellow.blueprint.BuildJournal.isUndo(companion.getBuildId())
                                    ? "soulfellow.build.undo.cancel" : "soulfellow.build.cancel",
                            com.tranquoc.soulfellow.blueprint.Blueprints.displayName(companion.getBuildId())));
                    if (companion.getBuildId().startsWith("auto:")) {
                        companion.declineAutoBuild();
                    }
                    companion.clearBuild();
                }
            }
            case LADDER -> {
                net.minecraft.world.entity.player.Player ladderOwner = companion.getOwnerPlayer();
                if (ladderOwner != null) {
                    com.tranquoc.soulfellow.ai.CompanionLadderGoal.request(companion, ladderOwner);
                }
            }
            case LIGHT_PORTAL -> {
                if (companion.level() instanceof net.minecraft.server.level.ServerLevel level) {
                    com.tranquoc.soulfellow.ai.TravelTools.lightPortalCommand(companion, level);
                }
            }
            case MONUMENT -> {
                companion.getUnderwaterGear().setWantsAxolotls(true);
                boolean bucket = com.tranquoc.soulfellow.entity.CompanionCrafting.count(companion.getBag(),
                        s -> s.is(net.minecraft.world.item.Items.WATER_BUCKET) || s.is(net.minecraft.world.item.Items.AXOLOTL_BUCKET)) > 0;
                companion.tellOwner(Component.translatable(bucket ? "soulfellow.water.monument" : "soulfellow.water.monument_no_bucket"));
            }
            case GREET -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.GREET);
            case THANKS -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.THANKS);
            case PRAISE -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.PRAISE);
            case SCOLD -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.SCOLD);
            case GOODNIGHT -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.GOODNIGHT);
            case COMFORT -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.COMFORT);
            case JOKE -> companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.JOKE);
            case LIKE -> {
                List<com.tranquoc.soulfellow.personality.Trait> traits = companion.getTraits();
                Component trait = traits.isEmpty() ? Component.translatable("soulfellow.talk.like.none")
                        : Component.translatable(traits.get(companion.getRandom().nextInt(traits.size())).translationKey());
                companion.getTalk().reply(companion, com.tranquoc.soulfellow.talk.Topic.LIKE, trait);
            }
            case STORY -> {
                for (Component line : companion.getMemories().nextStory(companion.getRandom(), companion, companion.currentDay())) {
                    companion.tellOwner(line);
                }
            }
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
