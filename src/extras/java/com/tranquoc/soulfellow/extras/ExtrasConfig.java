package com.tranquoc.soulfellow.extras;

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

// Cấu hình Soulfellow Extras: config/soulfellow-extras.json (mùa, khát nước / thân nhiệt, thời tiết, lò nung nhanh).
// Mở game lần đầu thì tự tạo; thiếu khóa thì điền mặc định. Đổi xong thì /companion admin reload.
public final class ExtrasConfig {
    private static final Gson GSON = new GsonBuilder().setPrettyPrinting().disableHtmlEscaping().create();
    private static ExtrasConfig instance = new ExtrasConfig();

    public String _readme = "Soulfellow Extras config. Edit, then run /companion admin reload. Delete a key to restore its default.";
    public Seasons seasons = new Seasons();
    public Survival survival = new Survival();
    public Storms storms = new Storms();
    public Ambient ambient = new Ambient();
    public Furnace furnace = new Furnace();
    // Phiên bản cấu hình: đổi mặc định thì nâng số này để file cũ nhận giá trị mới.
    public int configVersion = 0;


    public static final class Seasons {
        // Màu cỏ, lá đổi theo mùa (Xuân xanh non, Thu vàng cam, Đông xỉn). Chỉ phía người chơi (client).
        public boolean colors = true;
        // Nhiệt độ đổi theo mùa: mùa Đông vùng ôn đới có tuyết, nước đóng băng; sang mùa ấm tuyết băng đó tan dần.
        public boolean winterSnow = true;
        // Mưa nắng theo mùa: Xuân mưa nhiều, Hạ nắng dài hay có giông, Đông ít giông.
        public boolean weather = true;
    }


    // Sinh tồn: khát nước (sau này thêm thân nhiệt, thời tiết cực đoan).
    public static final class Survival {
        // Bật thanh nước cho người chơi.
        public boolean thirst = true;
        // Khát dần theo thời gian (mệt mỗi tick; 4 mệt = mất nửa giọt). 0,0017 ~ đứng yên hai ngày game mới cạn 10 giọt.
        public float thirstPerTick = 0.0017F;
        // Việc làm đói (chạy, nhảy, đánh, đào...) làm khát bằng chừng này lần.
        public float thirstFromActivity = 0.6F;
        // Trời mưa, mưa phùn hay nồm ẩm thì khát chậm lại (nhân với mức khát theo thời gian).
        public float humidThirstFactor = 0.5F;
        // Độ khó Yên bình: đói không tụt, nên mọi kiểu khát cũng chỉ còn chừng này (0 = không khát, 1 = như độ khó khác).
        public float peacefulThirstFactor = 0.1F;
        // Thế giới Siêu khó khi luật gentle_hardcore bật: khát còn chừng này lần, nóng lạnh còn chừng này lần, và khát,
        // cóng, say nắng chỉ rút máu xuống tới mức này (10 = 5 tim) chứ không giết.
        public float hardcoreThirstFactor = 0.5F;
        public float hardcoreTemperatureFactor = 0.75F;
        public float hardcoreSafeHealth = 10.0F;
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
        // Cầm đuốc, đèn lồng trên tay: ấm thêm chừng này khi trời lạnh (hơn một món giáp da), và lạnh đi chậm hơn 3 lần.
        public float heldTorchWarmth = 10.0F;
        // Chống nóng (chỉ có tác dụng khi trời nóng): mỗi món đồ vải, Nón lá lúc đứng dưới nắng, ăn món lạnh và mát được mấy giây.
        public float clothCoolingPerPiece = 3.0F;
        public float hatShade = 8.0F;
        public float coldFoodCooling = 12.0F;
        public int coldFoodSeconds = 60;
        // Bảo hộ người mới: chừng này ngày game đầu nóng lạnh chưa làm hại (ngày cuối thấm dần). 0 = tắt.
        public float newcomerDays = 3.0F;
        // Nóng (thân nhiệt từ 50) thì khát thêm mỗi tick (từ 70 gấp đôi).
        public float hotThirstPerTick = 0.01F;
        // Đập cây dại chỉ rơi thứ để trồng (hạt giống; củ ăn được chỉ 1), không rơi rau quả: phải trồng mới có ăn.
        public boolean wildCropsSeedOnly = true;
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

    // Lò nung nhanh gấp chừng này so với vanilla, chỉ ở Lò nung, Lò luyện kim, Lò hun khói (1 = như vanilla).
    // Thời gian nung chia theo công thức nên đồ của mod khác cũng nhanh theo, Lò nung vẫn chậm bằng nửa hai lò kia.
    // Lò bạn đồng hành dùng (lò đặt lúc làm việc, mẻ bạn ấy bỏ vào khối nghề) theo companionSmeltSpeed, mọi lò khác
    // theo playerSmeltSpeed. Nhiên liệu mỗi món vẫn như vanilla (1 Than nung 8 món).
    public static final class Furnace {
        public double companionSmeltSpeed = 100.0;
        public double playerSmeltSpeed = 50.0;
    }

    public static ExtrasConfig get() {
        return instance;
    }

    public static Path path() {
        return FabricLoader.getInstance().getConfigDir().resolve("soulfellow-extras.json");
    }

    // Đọc file (tạo mới nếu chưa có). Lỗi cú pháp thì giữ cấu hình cũ và báo log.
    public static boolean load() {
        Path file = path();
        ExtrasConfig loaded = new ExtrasConfig();
        if (Files.exists(file)) {
            try (Reader reader = Files.newBufferedReader(file, StandardCharsets.UTF_8)) {
                ExtrasConfig read = GSON.fromJson(reader, ExtrasConfig.class);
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
        try {
            Files.createDirectories(file.getParent());
            try (Writer writer = Files.newBufferedWriter(file, StandardCharsets.UTF_8)) {
                GSON.toJson(loaded, writer);
            }
        } catch (IOException e) {
            Soulfellow.LOGGER.warn("Could not write {}: {}", file, e.getMessage());
        }
        return true;
    }

    private void sanitize() {
        if (configVersion < 2 && survival != null) {
            // 22/12: khát chậm lại (cũ 0,0033 và 1,0 — chỉ đổi nếu người chơi chưa tự chỉnh).
            if (Math.abs(survival.thirstPerTick - 0.0033F) < 1e-6F) survival.thirstPerTick = 0.0017F;
            if (Math.abs(survival.thirstFromActivity - 1.0F) < 1e-6F) survival.thirstFromActivity = 0.6F;
        }
        configVersion = 2;
        if (seasons == null) {
            seasons = new Seasons();
        }
        if (survival == null) {
            survival = new Survival();
        }
        if (storms == null) {
            storms = new Storms();
        }
        if (ambient == null) {
            ambient = new Ambient();
        }
        if (furnace == null) {
            furnace = new Furnace();
        }
        furnace.companionSmeltSpeed = Math.max(1.0, Math.min(200.0, furnace.companionSmeltSpeed));
        furnace.playerSmeltSpeed = Math.max(1.0, Math.min(200.0, furnace.playerSmeltSpeed));
    }
}
