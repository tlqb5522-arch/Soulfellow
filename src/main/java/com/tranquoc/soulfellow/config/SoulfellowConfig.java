package com.tranquoc.soulfellow.config;

import com.google.gson.Gson;
import com.google.gson.GsonBuilder;
import com.google.gson.JsonParseException;
import com.tranquoc.soulfellow.Soulfellow;
import java.io.IOException;
import java.io.Reader;
import java.io.Writer;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;
import java.nio.file.Path;
import net.fabricmc.loader.api.FabricLoader;

// File cấu hình config/soulfellow.json (phía server; chơi đơn thì nằm ở thư mục config của máy chơi).
// Mở game lần đầu thì tự tạo với giá trị mặc định; thiếu khóa thì điền mặc định và ghi lại; số sai thì kẹp về khoảng hợp lệ.
// Đổi xong thì /companion admin reload (không cần khởi động lại).
public final class SoulfellowConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static SoulfellowConfig instance = new SoulfellowConfig();

    public String _readme = "Soulfellow config. Edit, then run /companion admin reload. Delete a key to restore its default.";
    public Bond bond = new Bond();
    public Camp camp = new Camp();
    public Work work = new Work();
    public Shelter shelter = new Shelter();
    public Roles roles = new Roles();
    public Movement movement = new Movement();
    public Base base = new Base();
    public Talk talk = new Talk();
    public Seasons seasons = new Seasons();
    public Survival survival = new Survival();
    public Storms storms = new Storms();
    public Ambient ambient = new Ambient();

    // Hảo cảm và bậc vòng.
    public static final class Bond {
        // Hảo cảm tối thiểu để mở từng bậc: Gỗ, Đồng, Sắt, Vàng, Ngọc lục bảo, Kim cương, Netherite (7 số tăng dần, 0..1000).
        public int[] tierThresholds = {0, 50, 150, 300, 450, 650, 900};
        // Số Companion tối đa mỗi người chơi (1 chỗ + mỗi Companion bậc Kim cương mở thêm 1).
        public int maxCompanions = 10;
        // Hệ số theo tính cách (Thân thiện, Cộc cằn, Nhút nhát, Dạn dĩ, Tham ăn, Kén ăn).
        public boolean traitMultipliers = true;
        // Lượng cộng gốc.
        public int minutesPerTogetherPoint = 5;
        public float together = 1.0F;
        public float fightKill = 1.0F;
        public float bossKill = 40.0F;
        public float food = 2.0F;
        public float giftSmall = 2.0F;
        public float giftMedium = 5.0F;
        public float giftLarge = 12.0F;
        public float rescue = 15.0F;
        public float instantRevive = 20.0F;
        public float ritualRevive = 25.0F;
        public float firstNether = 30.0F;
        public float firstEnd = 40.0F;
        public float story = 3.0F;
        // Beta 1: làm cùng chủ (che khiên cho chủ, dập lửa cho chủ, vượt vực / dựng cột / xuống vực tới chỗ chủ).
        public float teamwork = 1.0F;
        // Trần mỗi ngày game (0 = không giới hạn).
        public int dailyCapFight = 15;
        public int dailyCapFood = 15;
        public int dailyCapGift = 25;
        public int dailyCapStory = 6;
        public int dailyCapTeamwork = 10;
    }

    // Đêm cắm trại.
    public static final class Camp {
        public boolean enabled = true;
        public boolean craftCushions = true;
        public boolean shearSheep = true;
        public int maxCookPerNight = 6;
        public int cookedStock = 8;
        public int maxStoriesPerNight = 2;
        public int secondsBeforeFirstStory = 10;
        public int secondsBetweenStories = 60;
        // Quen nhau ít nhất chừng này ngày (trong game) thì com mới kể chuyện bên lửa.
        public int minDaysForStories = 3;
    }

    // Việc đầu game sau khi gọi ra: chặt cây, đào đá, chế đồ gỗ → đồ đá.
    public static final class Work {
        public boolean enabled = true;
        // Báo sự kiện "người chơi phá khối" của Fabric (dưới tên chủ) trước khi com phá khối, để mod bảo vệ vùng chặn được.
        // Tắt mặc định: mod gameplay (vd. Enhanced Falling Trees) sẽ tưởng chủ đang phá và trừ đói / đổ cây của chủ.
        // Com vẫn kiểm tra quyền xây của chủ và vùng bảo vệ của game (spawn) như cũ.
        public boolean playerBreakEvents = false;
        // Chủ trong khoảng này (block) thì com làm việc; xa hơn thì bỏ việc đi theo.
        public int ownerRange = 24;
        // Hỏi xong chờ chủ đưa rìu / cuốc bao nhiêu giây rồi tự làm từ tay không.
        public int askSeconds = 30;
        // Cắm tới chừng này Đuốc ở một chỗ làm (hang nông) thì xong việc com nhổ lại; cắm nhiều hơn (hang sâu, rộng) thì để lại.
        public int torchesToCollect = 4;
        // Chỗ dưới mái / trong hang có ánh đuốc, lửa từ mức này trở xuống thì com cắm Đuốc lên vách (0–15).
        public int torchLightLevel = 7;
        // Lò nung nhanh gấp chừng này so với vanilla, chỉ ở Lò nung, Lò luyện kim, Lò hun khói (1 = như vanilla).
        // Thời gian nung chia theo công thức nên đồ của mod khác cũng nhanh theo, Lò nung vẫn chậm bằng nửa hai lò kia.
        // Lò bạn đồng hành dùng (lò đặt lúc làm việc, mẻ bạn ấy bỏ vào khối nghề) theo companionSmeltSpeed, mọi lò khác
        // theo playerSmeltSpeed. Nhiên liệu mỗi món vẫn như vanilla (1 Than nung 8 món).
        public double companionSmeltSpeed = 100.0;
        public double playerSmeltSpeed = 50.0;
        // Thấy quặng quý (Vàng, Đá đỏ, Lưu ly, Kim cương, Ngọc lục bảo) là đào mang về, dù không cần cho đồ của mình.
        public boolean mineValuableOres = true;
    }

    // Chòi trú đêm (chưa có giường): chòi 3x3 bằng Đá cuội / Đất, Lửa trại, đào bậc thang tìm quặng.
    public static final class Shelter {
        public boolean enabled = true;
        // Chủ đứng yên gần com chừng này giây lúc trời tối thì com tự dựng chòi.
        public int ownerStillSeconds = 3;
        public boolean digStairs = true;
        // Đào bậc thang xuống tối đa chừng này bậc.
        public int maxStairSteps = 16;
    }

    // Vai trò khi một chủ có từ 2 com trở lên đi theo (Thợ xây dựng chòi, Thợ mỏ đào bậc thang / quặng).
    public static final class Roles {
        public boolean enabled = true;
        // Các com Đi theo của cùng chủ trong khoảng này (block) tính là một nhóm.
        public int teamRange = 32;
        // Com chủ chưa giao vai trò thì tự chia theo tính cách.
        public boolean autoAssign = true;
        // Thợ xây gom sẵn chừng này khối (Đá cuội...) để dựng chòi.
        public int builderBlockStock = 48;
        // Thợ xây chờ Thợ mỏ chia thỏi Đồng / Sắt chừng này phút (thời gian chơi); quá thì tự đi đào quặng.
        public int shareWaitMinutes = 10;
    }

    // Căn cứ (Beta 1): nhà là chỗ chủ đặt điểm hồi sinh ở Giường Len.
    public static final class Base {
        public boolean enabled = true;
        // Vùng nhà quanh giường (khối).
        public int radius = 32;
        // Ở nhà hết việc thì com chặt cây, phát cỏ trong chừng này khối quanh giường (0 = không dọn).
        public int clearRadius = 16;
        // Khu vực chủ đặt tên rộng chừng này khối quanh chỗ cắm biển (khu mới gần khu cũ hơn thế thì đổi tên khu cũ).
        public int areaRadius = 16;
    }

    // Di chuyển như người chơi (Beta 1).
    public static final class Movement {
        // Chống rơi lúc đang rơi (Xô nước, Xô tuyết bột, khối đệm, Cầu gió).
        public boolean clutch = true;
        // Bậc vòng tối thiểu được chống rơi (1 Gỗ ... 4 Vàng ... 7 Netherite).
        public int clutchTier = 4;
        // Chỉ chống rơi khi đoán sẽ mất từ chừng này máu trở lên (2 = 1 tim), hoặc khi cú rơi đủ chết.
        public int clutchMinDamage = 4;
    }

    // Sinh tồn: khát nước (sau này thêm thân nhiệt, thời tiết cực đoan).
    public static final class Survival {
        // Bật thanh nước cho người chơi.
        public boolean thirst = true;
        // Khát dần theo thời gian (mệt mỗi tick; 4 mệt = mất nửa giọt). 0,0033 ~ đứng yên cả ngày game mất 10 giọt.
        public float thirstPerTick = 0.0033F;
        // Việc làm đói (chạy, nhảy, đánh, đào...) làm khát bằng chừng này lần.
        public float thirstFromActivity = 1.0F;
        // Chai thủy tinh múc ở sông hồ ra Chai nước bẩn (tắt: ra Chai nước như vanilla).
        public boolean dirtyWater = true;
        // Tay không bấm chuột phải vào mặt nước để uống ngụm nước bẩn.
        public boolean handDrinking = true;
        // Khả năng bị Buồn nôn khi uống Chai nước bẩn / uống tay không.
        public float dirtyBottleNauseaChance = 0.5F;
        public float handNauseaChance = 0.2F;
        // Bật thân nhiệt (lạnh / nóng theo mùa, quần xã, thời tiết, nguồn nhiệt quanh người).
        public boolean temperature = true;
        // Mỗi món giáp da giữ ấm chừng này (nhiệt độ môi trường; đủ 4 món = 32: đêm Đông vùng tuyết chỉ còn lạnh, không cóng;
        // đứng gần Lửa trại thì ấm).
        public float leatherWarmthPerPiece = 8.0F;
        // Nóng (thân nhiệt từ 50) thì khát thêm mỗi tick (từ 70 gấp đôi).
        public float hotThirstPerTick = 0.01F;
    }

    // Mùa: cảnh vật và thời tiết đổi theo mùa (lịch mùa vụ vẫn chạy dù tắt các mục này).
    // Thời tiết thường ở Thế giới chính (bốc thăm mỗi ngày theo mùa, nhiều kiểu cùng lúc).
    public static final class Ambient {
        public boolean enabled = true;
        // Nhân khả năng xảy ra của mọi kiểu (2.0 = gấp đôi, 0.5 = bớt một nửa).
        public float frequency = 1.0F;
        public boolean fog = true;      // sương mù sáng sớm, sau mưa
        public boolean drizzle = true;  // mưa phùn
        // Mức mưa khi mưa phùn (mưa thường 1,0). Trên 0,2 thì game mới tính là đang mưa (ruộng, cây, uống nước mưa).
        public float drizzleLevel = 0.22F;
        public boolean humid = true;    // nồm ẩm
        public boolean windy = true;    // ngày gió lớn
        public boolean breeze = true;   // gió thoảng ngày thường (chỉ client)
        public boolean frost = true;    // sương giá
        public boolean rainbow = true;
        public boolean meteors = true;  // mưa sao băng
        public boolean aurora = true;   // cực quang
        // Vẽ cực quang, sao băng trên trời: "auto" = tự tắt khi bật gói tài nguyên bầu trời (Dramatic Skys...) để khỏi trùng;
        // "on" = luôn vẽ; "off" = không vẽ. Cầu vồng và thiên thạch rơi xuống đất vẫn có.
        public String skyExtras = "auto";
        // Bầu trời mới của mod (mây vẽ, hoàng hôn rực, Dải Ngân Hà, trời giông, mặt trăng giống thật): "auto" = tự tắt khi
        // bật gói tài nguyên bầu trời khác, "on" = luôn bật, "off" = trời vanilla.
        public String dramaticSky = "auto";
        // Khi bầu trời mới đang bật: ẩn mây khối vanilla (trời mới đã có mây vẽ).
        public boolean hideVanillaClouds = true;
        // Nồm ẩm: mệt thêm mỗi tick (đói nhanh hơn chút).
        public float humidExhaustion = 0.001F;
        // Gió lớn: đẩy tên đang bay mỗi tick (khối / tick).
        public double windOnArrows = 0.012;
        // Thiên thạch rơi xuống đất tạo hố (chỉ chỗ đất tự nhiên, gần nhà thì cháy hết trên không).
        public boolean meteorImpacts = true;
        public float meteorDiamondChance = 0.15F;
        public float meteorDebrisChance = 0.05F;
        // Thiên thạch rơi làm cháy cỏ cây quanh hố.
        public boolean meteorFire = false;
    }

    // Thời tiết cực đoan ở Thế giới chính (mỗi lúc một loại).
    public static final class Storms {
        public boolean enabled = true;
        // Mỗi phút (khi không có đợt nào và hết thời gian nghỉ) có chừng này khả năng nổi một đợt hợp mùa, thời tiết.
        public float chancePerMinute = 0.06F;
        // Nghỉ giữa hai đợt (tick; 24000 = 1 ngày game).
        public int cooldownTicks = 24000;
        public boolean sandstorm = true;
        public boolean blizzard = true;
        public boolean heatwave = true;
        public boolean hail = true;
        public boolean tornado = true;
        // Bão cát: khát thêm mỗi tick khi ở ngoài trời vùng cát.
        public float sandstormThirst = 0.01F;
        // Bão tuyết: lạnh thêm (nhiệt độ môi trường). Nắng nóng: nóng thêm (vùng lạnh chỉ 40%).
        public float blizzardCold = 15.0F;
        public float heatwaveHeat = 12.0F;
        // Mưa đá: mỗi giây ở ngoài trời có chừng này khả năng trúng đá; không đội mũ giáp thì mất chừng này máu.
        public float hailChance = 0.3F;
        public float hailDamage = 1.0F;
        // Gió lốc: tốc độ đi (khối / tick). Phá khối: cuốn khối mềm (độ cứng tới tornadoMaxHardness: lá, cỏ, cát, đất).
        public double tornadoSpeed = 0.08;
        public boolean tornadoBreaksBlocks = false;
        public float tornadoMaxHardness = 0.6F;
        // Bão lớn (ven biển, cuối Hạ - đầu Thu, lúc có giông), lũ lụt, rét đậm rét hại, hạn hán.
        public boolean typhoon = true;
        public boolean flood = true;
        public boolean coldSnap = true;
        public boolean drought = true;
        // Bão lớn: gió giật mạnh nhất (khối / tick cộng vào vận tốc; vào sâu đất liền còn một nửa); mỗi giây có chừng này
        // khả năng một tia sét (chỉ đánh vào chỗ đất tự nhiên); khả năng cây trồng ngoài trời bị đổ rạp (lùi tuổi).
        public double typhoonGust = 0.05;
        public float typhoonLightningChance = 0.35F;
        public float typhoonCropChance = 0.3F;
        // Lũ lụt: mưa liền chừng này tick mới có thể lũ; tối đa số khối nước lũ; nước sông thật phải trong chừng này khối;
        // tạnh rồi bao nhiêu ngày thì nước rút.
        public int floodAfterRainTicks = 12000;
        public int floodMaxBlocks = 3000;
        public int floodReach = 6;
        public int floodRecedeDays = 2;
        // Rét đậm rét hại: lạnh thêm (trong nhà một nửa). Vật nuôi ngoài trời mất máu; bật thì có thể chết rét.
        public float coldSnapCold = 14.0F;
        public boolean coldSnapKillsAnimals = false;
        // Hạn hán: nắng liền chừng này tick (mùa Hạ) mới có thể hạn; nóng thêm ban ngày ngoài trời; bán kính tưới ruộng.
        public int droughtAfterDryTicks = 72000;
        public float droughtHeat = 5.0F;
        public int droughtIrrigation = 1;
    }

    public static final class Seasons {
        // Màu cỏ, lá đổi theo mùa (Xuân xanh non, Thu vàng cam, Đông xỉn). Chỉ phía người chơi (client).
        public boolean colors = true;
        // Nhiệt độ đổi theo mùa: mùa Đông vùng ôn đới có tuyết, nước đóng băng; sang mùa ấm tuyết băng đó tan dần.
        public boolean winterSnow = true;
        // Mưa nắng theo mùa: Xuân mưa nhiều, Hạ nắng dài hay có giông, Đông ít giông.
        public boolean weather = true;
    }

    // Trò chuyện: com tự lên tiếng (tầng 1) và chat tự do qua OpenAI (tầng 2, tắt sẵn).
    public static final class Talk {
        public boolean enabled = true;
        // Com tự nói khi có chuyện (chủ sắp chết, trời mưa, trời tối, quần xã mới, kim cương, sang mùa).
        public boolean eventLines = true;
        // Khoảng trung bình giữa hai câu nói vu vơ (phút đời thực, 0 = tắt). Nói nhiều thì dày hơn, Ít nói thì thưa hơn.
        public int idleMinutes = 6;
        // Hai câu tự nói cách nhau ít nhất chừng này giây (chuyện gấp như chủ sắp chết thì không tính).
        public int minGapSeconds = 30;
        public Ai ai = new Ai();
    }

    // Tầng 2: câu chủ nói mà com không hiểu thì hỏi OpenAI. Cần khóa API của chính bạn (tính tiền theo lượt).
    public static final class Ai {
        public boolean enabled = false;
        public String apiKey = "";
        public String model = "gpt-5.6-luna";
        // Để trống nếu model không có chế độ suy luận; với model suy luận nên để "low" cho nhanh và rẻ.
        public String reasoningEffort = "low";
        public String endpoint = "https://api.openai.com/v1/chat/completions";
        public int timeoutSeconds = 20;
        public int maxReplyChars = 220;
        public int maxOutputTokens = 800;
        // Số lượt hỏi đáp gần nhất gửi kèm để com nhớ mạch chuyện.
        public int historyTurns = 6;
        // Mỗi chủ hỏi cách nhau ít nhất chừng này giây.
        public int cooldownSeconds = 3;
    }

    public static SoulfellowConfig get() {
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("soulfellow.json");
    }

    // Đọc file (tạo mới nếu chưa có). Trả về true nếu đọc được; lỗi cú pháp thì giữ cấu hình cũ và báo log.
    public static boolean load() {
        Path file = path();
        SoulfellowConfig loaded = new SoulfellowConfig();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                SoulfellowConfig read = GSON.fromJson(reader, SoulfellowConfig.class);
                if (read != null) {
                    loaded = read;
                }
            } catch (IOException | JsonParseException e) {
                Soulfellow.LOGGER.error("Could not read {}: {}. Keeping the previous settings.", file, e.getMessage());
                return false;
            }
        }
        loaded.sanitize();
        instance = loaded;
        save(file, loaded);
        return true;
    }

    private static void save(Path file, SoulfellowConfig config) {
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(config, writer);
            }
        } catch (IOException e) {
            Soulfellow.LOGGER.warn("Could not write {}: {}", file, e.getMessage());
        }
    }

    // Điền phần thiếu, kẹp số về khoảng hợp lệ.
    private void sanitize() {
        if (bond == null) {
            bond = new Bond();
        }
        if (camp == null) {
            camp = new Camp();
        }
        if (work == null) {
            work = new Work();
        }
        if (shelter == null) {
            shelter = new Shelter();
        }
        if (roles == null) {
            roles = new Roles();
        }
        if (movement == null) {
            movement = new Movement();
        }
        if (base == null) {
            base = new Base();
        }
        if (talk == null) {
            talk = new Talk();
        }
        if (talk.ai == null) {
            talk.ai = new Ai();
        }
        if (seasons == null) {
            seasons = new Seasons();
        }
        if (survival == null) {
            survival = new Survival();
        }
        if (work != null) {
            work.companionSmeltSpeed = Math.max(1.0, Math.min(200.0, work.companionSmeltSpeed));
            work.playerSmeltSpeed = Math.max(1.0, Math.min(200.0, work.playerSmeltSpeed));
        }
        talk.idleMinutes = clamp(talk.idleMinutes, 0, 120);
        talk.minGapSeconds = clamp(talk.minGapSeconds, 0, 3600);
        Ai ad = new Ai();
        if (talk.ai.apiKey == null) talk.ai.apiKey = "";
        if (talk.ai.model == null || talk.ai.model.isBlank()) talk.ai.model = ad.model;
        if (talk.ai.reasoningEffort == null) talk.ai.reasoningEffort = "";
        if (talk.ai.endpoint == null || talk.ai.endpoint.isBlank()) talk.ai.endpoint = ad.endpoint;
        talk.ai.timeoutSeconds = clamp(talk.ai.timeoutSeconds, 3, 120);
        talk.ai.maxReplyChars = clamp(talk.ai.maxReplyChars, 40, 1000);
        talk.ai.maxOutputTokens = clamp(talk.ai.maxOutputTokens, 50, 8000);
        talk.ai.historyTurns = clamp(talk.ai.historyTurns, 0, 30);
        talk.ai.cooldownSeconds = clamp(talk.ai.cooldownSeconds, 0, 600);
        base.radius = clamp(base.radius, 8, 128);
        base.clearRadius = clamp(base.clearRadius, 0, 64);
        movement.clutchTier = clamp(movement.clutchTier, 1, 7);
        movement.clutchMinDamage = clamp(movement.clutchMinDamage, 1, 100);
        roles.teamRange = clamp(roles.teamRange, 8, 128);
        roles.builderBlockStock = clamp(roles.builderBlockStock, 0, 640);
        roles.shareWaitMinutes = clamp(roles.shareWaitMinutes, 0, 600);
        shelter.ownerStillSeconds = clamp(shelter.ownerStillSeconds, 1, 60);
        shelter.maxStairSteps = clamp(shelter.maxStairSteps, 1, 64);
        camp.minDaysForStories = clamp(camp.minDaysForStories, 0, 1000);
        work.ownerRange = clamp(work.ownerRange, 8, 64);
        work.askSeconds = clamp(work.askSeconds, 5, 600);
        work.torchesToCollect = clamp(work.torchesToCollect, 0, 64);
        work.torchLightLevel = clamp(work.torchLightLevel, 0, 14);
        Bond d = new Bond();
        if (bond.tierThresholds == null || bond.tierThresholds.length != d.tierThresholds.length) {
            bond.tierThresholds = d.tierThresholds;
        }
        bond.tierThresholds[0] = 0;
        for (int i = 1; i < bond.tierThresholds.length; i++) {
            bond.tierThresholds[i] = Math.max(bond.tierThresholds[i - 1], Math.min(1000, bond.tierThresholds[i]));
        }
        bond.maxCompanions = clamp(bond.maxCompanions, 1, 50);
        bond.minutesPerTogetherPoint = clamp(bond.minutesPerTogetherPoint, 1, 600);
        bond.dailyCapFight = Math.max(0, bond.dailyCapFight);
        bond.dailyCapFood = Math.max(0, bond.dailyCapFood);
        bond.dailyCapGift = Math.max(0, bond.dailyCapGift);
        bond.dailyCapStory = Math.max(0, bond.dailyCapStory);
        bond.dailyCapTeamwork = Math.max(0, bond.dailyCapTeamwork);
        camp.maxCookPerNight = clamp(camp.maxCookPerNight, 0, 64);
        camp.cookedStock = clamp(camp.cookedStock, 0, 1000);
        camp.maxStoriesPerNight = clamp(camp.maxStoriesPerNight, 0, 20);
        camp.secondsBeforeFirstStory = clamp(camp.secondsBeforeFirstStory, 0, 600);
        camp.secondsBetweenStories = clamp(camp.secondsBetweenStories, 5, 3600);
    }

    private static int clamp(int value, int min, int max) {
        return Math.max(min, Math.min(max, value));
    }
}
