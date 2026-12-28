package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.mc.McPathfinderMob;
import com.tranquoc.soulfellow.registry.ModAdvancements;
import com.tranquoc.soulfellow.registry.ModComponents;
import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.personality.SurvivalStyle;
import net.minecraft.world.phys.Vec3;
import net.minecraft.world.entity.MoverType;
import com.tranquoc.soulfellow.ai.CompanionCreeperPriorityGoal;
import com.tranquoc.soulfellow.ai.CompanionCollectLootGoal;
import com.tranquoc.soulfellow.ai.CompanionGiveLootGoal;
import com.tranquoc.soulfellow.ai.CompanionBreathGoal;
import com.tranquoc.soulfellow.ai.CompanionDoorGoal;
import com.tranquoc.soulfellow.ai.CompanionFloatGoal;
import com.tranquoc.soulfellow.ai.CompanionEatGoal;
import com.tranquoc.soulfellow.ai.CompanionFortGoal;
import com.tranquoc.soulfellow.ai.CompanionRecoverGoal;
import com.tranquoc.soulfellow.ai.CompanionExtinguishGoal;
import com.tranquoc.soulfellow.ai.CompanionFollowGoal;
import com.tranquoc.soulfellow.ai.CompanionHuntGoal;
import com.tranquoc.soulfellow.ai.CompanionHurtByTargetGoal;
import com.tranquoc.soulfellow.ai.CompanionMeleeGoal;
import com.tranquoc.soulfellow.ai.CompanionOwnerHurtByTargetGoal;
import com.tranquoc.soulfellow.ai.CompanionOwnerHurtTargetGoal;
import com.tranquoc.soulfellow.ai.ShieldControl;
import com.tranquoc.soulfellow.ai.ThrowableControl;
import com.tranquoc.soulfellow.ai.CompanionRangedGoal;
import com.tranquoc.soulfellow.ai.CompanionSpearChargeGoal;
import com.tranquoc.soulfellow.ai.CompanionAvoidCreeperGoal;
import com.tranquoc.soulfellow.ai.CompanionAvoidWardenGoal;
import com.tranquoc.soulfellow.ai.RangedCombat;
import com.tranquoc.soulfellow.ai.CompanionTargetRules;
import com.tranquoc.soulfellow.ai.WeaponSwitcher;
import com.tranquoc.soulfellow.ai.StayGoal;
import com.tranquoc.soulfellow.ai.CompanionClimbGoal;
import com.tranquoc.soulfellow.command.CompanionCommands;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.CompanionController;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import com.tranquoc.soulfellow.mixin.ExperienceOrbAccessor;
import com.tranquoc.soulfellow.knowledge.FoodTaste;
import com.tranquoc.soulfellow.personality.CoreTrait;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitLevel;
import com.tranquoc.soulfellow.personality.TraitRoller;
import com.tranquoc.soulfellow.ai.CompanionAirPocketGoal;
import com.tranquoc.soulfellow.personality.TraitView;
import java.util.EnumMap;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import com.tranquoc.soulfellow.ai.CompanionPathNavigation;
import net.minecraft.world.entity.ai.navigation.AmphibiousPathNavigation;
import net.minecraft.world.entity.ai.navigation.PathNavigation;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.BlockPos;
import net.minecraft.core.Direction;
import net.minecraft.world.level.block.Blocks;
import net.minecraft.world.level.block.CampfireBlock;
import net.minecraft.tags.ItemTags;
import net.minecraft.world.phys.AABB;
import com.tranquoc.soulfellow.ai.CompanionCampGoal;
import com.tranquoc.soulfellow.ai.CompanionWorkGoal;
import com.tranquoc.soulfellow.ai.CompanionRoles;
import com.tranquoc.soulfellow.ai.CompanionGuardPostGoal;
import com.tranquoc.soulfellow.ai.CompanionShareGoal;
import com.tranquoc.soulfellow.ai.CompanionShelterGoal;
import com.tranquoc.soulfellow.ai.CompanionSleepGoal;
import com.tranquoc.soulfellow.config.SoulfellowConfig;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.particles.ParticleOptions;
import net.minecraft.core.particles.ParticleTypes;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.item.component.SwingAnimation;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityDimensions;
import net.minecraft.world.entity.EntityType;
import net.minecraft.world.entity.Pose;
import net.minecraft.world.entity.TraceableEntity;
import net.minecraft.world.entity.ai.goal.Goal;
import net.minecraft.world.effect.MobEffectInstance;
import net.minecraft.world.effect.MobEffects;
import net.minecraft.tags.DamageTypeTags;
import net.minecraft.world.entity.EquipmentSlot;
import net.minecraft.world.entity.ExperienceOrb;
import net.minecraft.world.entity.item.ItemEntity;
import net.minecraft.world.entity.LivingEntity;
import net.minecraft.world.entity.Mob;
import net.minecraft.world.entity.PathfinderMob;
import net.minecraft.world.entity.ai.attributes.AttributeSupplier;
import net.minecraft.world.entity.ai.attributes.AttributeInstance;
import net.minecraft.world.entity.ai.attributes.AttributeModifier;
import net.minecraft.world.entity.ai.attributes.Attributes;
import net.minecraft.resources.Identifier;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.sounds.SoundSource;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.tags.BlockTags;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;
import net.minecraft.util.ProblemReporter;
import net.minecraft.world.item.Item;
import net.minecraft.world.item.Items;
import net.minecraft.world.item.component.ItemAttributeModifiers;
import net.minecraft.world.item.equipment.trim.ArmorTrim;
import net.minecraft.world.item.equipment.trim.TrimMaterials;
import net.minecraft.world.level.storage.TagValueOutput;

public class SoulfellowEntity extends McPathfinderMob implements TraitView {

    public static final int DATA_VERSION = 1;
    public static final int BAG_SIZE = 27;
    public static final int MAX_AFFINITY = 1000;
    private static final int REGISTRY_TOUCH_INTERVAL = 200; // 10 giây

    // Skin được đồng bộ xuống client để renderer vẽ đúng nhân vật.
    private static final EntityDataAccessor<Integer> DATA_SKIN =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    // Bậc vòng tay (0 = chưa gắn kết) và tuỳ chọn hiện vòng, đồng bộ xuống client để vẽ.
    private static final EntityDataAccessor<Integer> DATA_BOND_TIER =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    // Kiểu vòng ở cổ tay ("<gỗ>/<đá>"), lấy theo vòng của chủ, đồng bộ xuống client để vẽ.
    private static final EntityDataAccessor<String> DATA_BRACELET_STYLE =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.STRING);
    // Áo choàng (thử nghiệm, bật bằng /companion cape), đồng bộ xuống client để vẽ.
    private static final EntityDataAccessor<String> DATA_CAPE =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.STRING);
    private static final EntityDataAccessor<Boolean> DATA_SHOW_BRACELET =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BOOLEAN);
    // A5d: dữ liệu cho HUD của chủ (thanh đói, hấp thụ, trạng thái, chủ là ai).
    private static final EntityDataAccessor<Integer> DATA_OWNER_HASH =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FOOD =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    // Ô số cho HUD của mod cài thêm (CompanionAddon.syncHud; Soulfellow Extras: khát nước, thân nhiệt).
    public static final int HUD_SLOTS = 4;
    @SuppressWarnings("unchecked")
    private static final EntityDataAccessor<Integer>[] DATA_ADDON_HUD = new EntityDataAccessor[HUD_SLOTS];

    static {
        for (int i = 0; i < HUD_SLOTS; i++) {
            DATA_ADDON_HUD[i] = SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
        }
    }
    private static final EntityDataAccessor<Float> DATA_ABSORPTION =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> DATA_STATUS =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BYTE);
    public static final int STATUS_EATING = 1;
    public static final int STATUS_SHELTERED = 2;
    public static final int STATUS_STAYING = 4;
    public static final int STATUS_DOWNED = 8;
    public static final int STATUS_SUMMONING = 16;
    // Đang đứng dậy chậm (gọi ra bằng vòng tay): client dùng SUMMON_RISE_TICKS thay cho RISE_TICKS.
    public static final int STATUS_SLOW_RISE = 32;
    // Ngồi nghỉ bên Lửa trại (CompanionCampGoal): client vẽ tư thế quỳ một gối, đầu ngẩng.
    public static final int STATUS_RESTING = 64;
    private static final int REST_POSE_TICKS = 20;
    private static final EntityDataAccessor<Integer> DATA_DOWNED_SECONDS =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    // A4: đang đứng dậy từ tư thế quỳ (lúc mới gọi ra bằng vòng tay, hoặc vừa được cứu): số tick còn lại.
    private static final EntityDataAccessor<Integer> DATA_RISE =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    // Vai trò ghi cạnh tên (chỉ khi có từ 2 com đi theo cùng chủ): CompanionRole.ordinal(), NONE thì không ghi.
    private static final EntityDataAccessor<Byte> DATA_ROLE =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BYTE);
    // Beta 2: nghề theo Huy hiệu nhân vật ghi cạnh tên (CombatClass.ordinal(), AUTO thì không ghi).
    private static final EntityDataAccessor<Byte> DATA_CLASS =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BYTE);
    public static final int RISE_TICKS = 20;
    // Gọi ra bằng vòng tay: quỳ 3 giây cho linh hồn tụ lại, rồi đứng dậy chậm trong 2 giây.
    private static final int SUMMON_KNEEL_TICKS = 60;
    public static final int SUMMON_RISE_TICKS = 40;

    private UUID companionId = UUID.randomUUID();
    private UUID ownerUuid;
    private int generation = 1;
    private Command command = Command.STAY;
    private Stance stance = Stance.AGGRESSIVE;
    // A1e: ô trang bị đã báo "sắp hỏng" (không lưu; vào lại thế giới sẽ báo lại một lần).
    private final EnumSet<EquipmentSlot> lowDurabilityWarned = EnumSet.noneOf(EquipmentSlot.class);
    // A1f: điều khiển khiên.
    private final ShieldControl shieldControl = new ShieldControl(this);
    // A2: tự đổi vũ khí giữa trận.
    private final WeaponSwitcher weaponSwitcher = new WeaponSwitcher(this);
    // A2e: ném cầu gió / cầu tuyết trong chiến đấu.
    private final ThrowableControl throwableControl = new ThrowableControl(this);
    // Beta 1: chống rơi bằng Xô nước, Xô tuyết bột, khối đệm, Cầu gió; dập lửa bằng xô; múc nước.
    private final com.tranquoc.soulfellow.ai.CompanionClutch clutch = new com.tranquoc.soulfellow.ai.CompanionClutch(this);
    // Beta 1: cầm Vật tổ bất tử lên tay phụ khi nguy.
    private final com.tranquoc.soulfellow.ai.TotemControl totemControl = new com.tranquoc.soulfellow.ai.TotemControl(this);
    // Beta 1: căn cứ (nhà) theo điểm hồi sinh của chủ ở Giường Len; nhà chủ đã bỏ; Giường Len của com ở nhà.
    private net.minecraft.core.GlobalPos home;
    private net.minecraft.core.GlobalPos homeRejected;
    private BlockPos homeBed;
    // Beta 1: nghề ở nhà theo khối chức năng (manual: chủ giao).
    private CompanionProfession profession = CompanionProfession.NONE;
    private boolean professionManual;
    private BlockPos jobSite;
    // Beta 1: chủ chết: chỗ chết, lúc chết (giờ game), đồ giữ hộ.
    private net.minecraft.core.GlobalPos ownerDeathPos;
    private long ownerDeathTime;
    // Tiệc (CompanionParty): ngày mở tiệc gần nhất, và dịp đang chờ mở (0 không, 1 thắng trận, 2 cuối vụ).
    private long partyDay = -1L;
    private int partyPending;
    private final java.util.List<ItemStack> ownerStash = new java.util.ArrayList<>();
    // Beta 1: theo chủ qua cổng, lên phương tiện, rương loot.
    private final com.tranquoc.soulfellow.ai.CompanionTravel travel = new com.tranquoc.soulfellow.ai.CompanionTravel(this);
    private static final EntityDataAccessor<Byte> DATA_PROFESSION =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BYTE);
    // A2c: đinh ba đang bay (Loyalty). Đinh ba về tới nơi thì game xóa nó; Companion cầm lại bản lưu này.
    private ItemStack thrownTrident = ItemStack.EMPTY;
    private ThrownTrident thrownTridentEntity;
    private int thrownTridentTicks;
    private static final int THROWN_TRIDENT_TIMEOUT = 1200;
    // Như người chơi: đang dùng đồ (giơ khiên, kéo cung, ăn...) thì đi chậm còn 20%.
    private static final Identifier USING_ITEM_SLOW_ID = Soulfellow.id("using_item_slow");
    private static final AttributeModifier USING_ITEM_SLOW =
            new AttributeModifier(USING_ITEM_SLOW_ID, -0.8, AttributeModifier.Operation.ADD_MULTIPLIED_TOTAL);
    private final SimpleContainer bag = new SimpleContainer(BAG_SIZE);
    // A5a: thanh đói như người chơi.
    private final CompanionHunger hunger = new CompanionHunger();
    // 26.4: lần cuối nhắc chủ về Băng giòn / Nhũ băng (gameTime).
    public long lastBrittleWarn = -100000L;
    public long lastIcicleWarn = -100000L;
    // Dữ liệu riêng của mod cài thêm (vd. khát nước, thân nhiệt của Soulfellow Extras), theo khóa.
    private final java.util.Map<String, Object> addonData = new java.util.HashMap<>();
    private CompanionMoveControl companionMoveControl;
    // A8b: bơi như người chơi. Hai cách tìm đường: trên cạn / mặt nước (CompanionPathNavigation)
    // và dưới nước (AmphibiousPathNavigation của game) — đổi qua lại theo chỗ đang ở.
    private PathNavigation groundNavigation;
    private PathNavigation waterNavigation;
    private boolean diving;          // đang lặn theo chủ / mục tiêu (không nổi lên)
    private boolean catchingBreath;  // hơi sắp hết: bơi lên, thở đầy mới thôi
    private int swimPoseTicks;       // giữ tư thế bơi thêm một lúc sau khi ngừng, tránh bật tắt liên tục
    // A5b: đang ăn (CompanionEatGoal bật/tắt) thì không tự đổi vũ khí.
    private boolean eating;
    private boolean resting;                // ngồi đất bên Lửa trại (tư thế quỳ)
    private boolean campSeated;             // đang ngồi trong đêm cắm trại (đất hoặc Đệm), không lưu
    private boolean wantsWool;              // đang cần Len làm Đệm: nhặt cả Len / Phiến len / Đệm, không lưu
    private final java.util.Set<UUID> campCushions = new java.util.LinkedHashSet<>(); // Đệm com tự đặt (thu lại khi trời sáng / chủ đi khỏi)
    private int restPose;                   // client: 0..REST_POSE_TICKS, chuyển dần sang tư thế ngồi
    private int restPoseO;
    private BlockPos campPos;               // Lửa trại com tự dựng (dập đi khi trời sáng / chủ đi khỏi)
    private final CompanionMemories memories = new CompanionMemories();
    private final com.tranquoc.soulfellow.talk.CompanionTalk talk = new com.tranquoc.soulfellow.talk.CompanionTalk();
    private boolean muteTell; // AI đã nói thay câu xác nhận của lệnh
    // A5b3: đang trốn trong hộp tự xây để hồi máu.
    private boolean sheltered;
    private boolean fortified; // A5b4: đang cố thủ trong hộp (không lưu: tải lại thì thôi)
    // A4: gục ngã thay vì chết.
    private final CompanionDowned downedState = new CompanionDowned(this);
    private boolean allowRealDeath;
    private int riseTicks;
    private RiseKind riseKind = RiseKind.REVIVE;
    private static final int SOUL_RETURN_TICKS = 15;
    private boolean inEffectTick;
    private boolean suppressSplashRevive;

    // Danh tính
    private boolean identityRolled = false;
    private Gender gender = Gender.MALE;
    private PronounPair pronouns = PronounPair.MINH_BAN;
    private String ownerTitle = ""; // chủ muốn được gọi là "anh" hay "chị" (cặp em – anh/chị)
    private final List<Trait> traits = new ArrayList<>();
    // A7a: mức của từng nét (thiếu = bình thường) và đặc tính cốt lõi bốc riêng.
    private final EnumMap<Trait, TraitLevel> traitLevels = new EnumMap<>(Trait.class);
    private CoreTrait coreTrait = CoreTrait.NONE;
    private int affinity = 0;
    private final CompanionBond bond = new CompanionBond(); // hảo cảm: trần ngày, thời gian bên chủ, mốc
    private int announcedUnlock;            // bậc cao nhất đã báo chủ "mang vòng ra Bàn rèn"

    private int loadedDataVersion = DATA_VERSION;
    private boolean quarantined = false;
    private boolean registryChecked = false;

    private final CompanionController controller;
    // A9: các món do chính Companion bỏ ra (nhường chỗ trong túi) — không nhặt lại.
    private final java.util.ArrayDeque<UUID> droppedByMe = new java.util.ArrayDeque<>();
    private CompanionClimbGoal climbGoal; // A8d: để /companion debug đọc lý do không leo
    private com.tranquoc.soulfellow.ai.CompanionDescendGoal descendGoal; // Beta 1: xuống vực theo chủ
    private com.tranquoc.soulfellow.ai.CompanionBridgeGoal bridgeGoal;   // Beta 1: bắc cầu, dựng cột
    private com.tranquoc.soulfellow.ai.CompanionBuildGoal buildGoal;   // Beta 2: xây theo Bản vẽ
    private com.tranquoc.soulfellow.ai.CompanionCoverGoal coverGoal;     // Beta 1: che khiên cho chủ
    private CompanionCampGoal campGoal;   // để /companion debug đọc bước cắm trại
    private CompanionWorkGoal workGoal;   // để /companion debug đọc việc đang làm

    // Chế độ làm việc đang thật sự làm một việc (không phải đứng chờ vì hết việc / không thấy quặng).
    public boolean isWorkJobActive() {
        return workGoal != null && workGoal.busy();
    }
    private CompanionShelterGoal shelterGoal;

    // Việc đầu game (CompanionWorkGoal): mới gọi ra thì hỏi chủ; chủ đưa rìu / cuốc thì làm bằng đồ đó,
    // không đưa gì thì hết giờ chờ tự làm từ tay không. Chủ bảo "nghỉ" thì chỉ đi theo.
    public enum WorkMode { UNASKED, ASKED, WORK, OFF }
    private WorkMode workMode = WorkMode.UNASKED;
    private int askSecondsLeft;
    private int toolsAtAsk;
    private int workPauseTicks;          // chủ vừa gọi "đi theo": tạm nghỉ việc
    private boolean workDoneAnnounced;
    // Đuốc com cắm lúc làm việc: hang nông thì nhổ lại; cắm quá torchesToCollect cây (hang sâu, rộng) thì để lại.
    private boolean torchesStay;
    private BlockPos torchAnchor;
    private int torchHandCheck;
    // Chòi trú đêm (CompanionShelterGoal) và bậc thang đào trong chòi (CompanionWorkGoal, việc STAIRS).
    private long shelterDay = -1L;       // ngày đã dựng (hoặc đã thử dựng) chòi, để mỗi đêm chỉ dựng một lần
    private boolean shelterRequested;
    // Khung Task (Beta 1): việc dài hơi có trạng thái lưu cùng com (hộp hồi sức, túi khí...).
    private final com.tranquoc.soulfellow.task.TaskManager tasks = new com.tranquoc.soulfellow.task.TaskManager();
    private BlockPos bedPos;             // đầu Giường rơm của com đêm nay (CompanionSleepGoal), không lưu
    private long shareWaitStart = -1L;   // Thợ xây bắt đầu chờ Thợ mỏ chia thỏi (game time), không lưu
    private long griefWarnDay = Long.MIN_VALUE;
    // Vai trò khi có từ 2 com cùng chủ (ai/CompanionRoles). teamSize, buildDuty, mineDuty tính lại mỗi giây, không lưu.
    private CompanionRole role = CompanionRole.NONE;
    private CombatClass combatClass = CombatClass.AUTO; // Beta 2: nghề chiến đấu theo Huy hiệu trong túi (tính lại mỗi giây)
    private int combatClassAt = -100;
    private boolean rolePlaying;     // Beta 2: chủ đã rủ chơi trò nhập vai
    private long rolePlayPickAt;     // lúc tới lượt chọn Huy hiệu (0: không chờ chọn)
    private boolean roleManual;          // chủ giao (không tự chia lại)
    private int teamSize = 1;
    private boolean buildDuty = true;
    private boolean mineDuty = true;

    public SoulfellowEntity(EntityType<? extends PathfinderMob> type, Level level) {
        super(type, level);
        this.controller = new CompanionController(this);
        this.setPersistenceRequired();
        // A5a: đói thì không chạy nhanh được (xem CompanionMoveControl).
        this.companionMoveControl = new CompanionMoveControl(this);
        this.moveControl = this.companionMoveControl;
        // A3i: tránh chỗ nguy hiểm như người chơi. Mặc định của game đã cấm lava, xương rồng/bụi dâu,
        // tuyết bột; còn lửa (16) và hoa hồng héo/nhũ đá (0) thì mob vẫn đi qua được.
        this.setPathfindingMalus(PathType.FIRE, -1.0F);
        this.setPathfindingMalus(PathType.DAMAGE_CAUTIOUS, 8.0F);
        // Beta 1: bò qua khe thấp chậm hơn đi bộ nên tính đắt hơn chút.
        this.setPathfindingMalus(com.tranquoc.soulfellow.ai.CompanionNodeEvaluator.CRAWL, 2.0F);
    }

    public static AttributeSupplier.Builder createAttributes() {
        return Mob.createMobAttributes()
                .add(Attributes.MAX_HEALTH, 20.0)
                .add(Attributes.MOVEMENT_SPEED, 0.3)
                .add(Attributes.ATTACK_DAMAGE, 1.0)
                .add(Attributes.SWEEPING_DAMAGE_RATIO)
                // Tốc độ đánh gốc như người chơi; vũ khí cầm tay sẽ cộng/trừ vào.
                .add(Attributes.ATTACK_SPEED, 4.0)
                .add(Attributes.FOLLOW_RANGE, 32.0);
    }

    // A6b: tìm đường biết tránh bẫy (Dây bẫy, Tấm áp lực lạ, đường bắn Máy phân phát).
    @Override
    protected PathNavigation createNavigation(Level level) {
        this.groundNavigation = new CompanionPathNavigation(this, level);
        this.groundNavigation.setCanFloat(true);
        return this.groundNavigation;
    }

    // ---------- A8b: bơi, lặn, lấy hơi ----------

    public boolean isDiving() { return diving; }
    // Beta 1: đang theo thác nước tự đổ xuống vực (CompanionDescendGoal): không bơi nổi lên.
    private boolean descending;
    public boolean isDescending() { return descending; }
    public void setDescending(boolean descending) { this.descending = descending; }
    public boolean isCatchingBreath() { return catchingBreath; }

    // Đang bơi dưới mặt nước có chủ đích (lặn hoặc bơi tới chỗ lấy hơi): MoveControl đẩy theo 3 chiều.
    public boolean isSwimmingUnderwater() {
        return (diving || catchingBreath) && this.isInWater() && this.isEyeInFluid(FluidTags.WATER);
    }

    // Có lý do để lặn: chủ đang lặn gần đây, hoặc mục tiêu ở dưới nước thấp hơn mình. Sợ nước chỉ lặn theo chủ.
    private boolean wantsToDive() {
        Player owner = getOwnerPlayer();
        if (owner != null && owner.isUnderWater() && owner.distanceToSqr(this) < 16.0 * 16.0) {
            return true;
        }
        if (this.hasTrait(Trait.HYDROPHOBIC)) {
            return false;
        }
        LivingEntity target = this.getTarget();
        return target != null && target.isAlive() && target.isInWater() && target.getY() < this.getY() - 0.5;
    }

    // Gọi mỗi tick phía server: lấy hơi, lặn, đổi cách tìm đường, giá tìm đường qua nước theo tính cách.
    private void tickSwimming() {
        int air = this.getAirSupply();
        int max = this.getMaxAirSupply();
        if (!catchingBreath && this.isEyeInFluid(FluidTags.WATER) && air <= max * SurvivalStyle.surfaceAirFraction(this)) {
            catchingBreath = true;
        } else if (catchingBreath && air >= max) {
            catchingBreath = false;
        }
        diving = this.isInWater() && !catchingBreath && !this.isDowned() && wantsToDive();

        boolean underwater = this.isInWater() && this.isEyeInFluid(FluidTags.WATER);
        PathNavigation wanted = underwater && (diving || catchingBreath) ? waterNavigation() : groundNavigation;
        if (this.navigation != wanted) {
            this.navigation.stop();
            this.navigation = wanted;
        }
        if (this.navigation == groundNavigation) {
            // Bộ tìm đường dưới nước đặt giá nước về 0 lúc dùng; trên cạn đặt lại theo tính cách.
            this.setPathfindingMalus(PathType.WATER, SurvivalStyle.waterPathMalus(this));
        }
    }

    private PathNavigation waterNavigation() {
        if (waterNavigation == null) {
            waterNavigation = new AmphibiousPathNavigation(this, this.level());
        }
        return waterNavigation;
    }

    // Như Drowned: đang lặn thì không chìm, không nổi, chỉ đi theo hướng bơi.
    @Override
    protected void travelInWater(final Vec3 input, final double baseGravity, final boolean isFalling, final double oldY) {
        if (isSwimmingUnderwater()) {
            this.moveRelative(0.01F, input);
            this.move(MoverType.SELF, this.getDeltaMovement());
            this.setDeltaMovement(this.getDeltaMovement().scale(0.9));
        } else {
            super.travelInWater(input, baseGravity, isFalling, oldY);
        }
    }

    // Tư thế bơi (nằm ngang) khi đang bơi đi dưới nước có chủ đích, như người chơi bơi nhanh.
    // Tới gần chủ hoặc hết đường thì đứng lại gần như ngay; chỉ giữ thêm vài tick để khỏi giật lúc tính lại đường.
    @Override
    public void updateSwimming() {
        if (!this.level().isClientSide()) {
            Player owner = getOwnerPlayer();
            boolean arrived = owner != null && owner.distanceToSqr(this) < 2.5 * 2.5;
            boolean moving = !arrived && (!this.getNavigation().isDone() || this.getDeltaMovement().horizontalDistanceSqr() > 0.0025);
            if (isSwimmingUnderwater() && moving) {
                swimPoseTicks = 4;
            } else if (swimPoseTicks > 0) {
                swimPoseTicks--;
            }
            this.setSwimming(this.isEffectiveAi() && isSwimmingUnderwater() && swimPoseTicks > 0);
        }
    }

    @Override
    public boolean isPushedByFluid() {
        return !this.isSwimming();
    }

    // Như Drowned: hình bơi theo cờ bơi (game chỉ xét tư thế SWIMMING, mob không tự đổi tư thế).
    @Override
    public boolean isVisuallySwimming() {
        return (this.isSwimming() || this.hasPose(Pose.SWIMMING)) && !this.isPassenger();
    }

    // Beta 1: trên không như người chơi: điều khiển 0,02, đang chạy nhanh 0,026 (Player.getFlyingSpeed).
    @Override
    protected float getFlyingSpeed() {
        return this.isSprinting() ? 0.026F : 0.02F;
    }

    private com.tranquoc.soulfellow.ai.GapJump gapJump;

    // Tạo khi cần: tìm đường được tạo trong hàm dựng của Mob, trước các trường của com.
    public com.tranquoc.soulfellow.ai.GapJump getGapJump() {
        if (gapJump == null) {
            gapJump = new com.tranquoc.soulfellow.ai.GapJump();
        }
        return gapJump;
    }

    // Beta 1: bò như người chơi (tư thế SWIMMING khi không ở dưới nước, thân 0,6 × 0,6).
    // Sắp tới ô phải bò trên đường đi, hoặc đứng không vừa chỗ, thì nằm xuống; ra chỗ thoáng thì đứng dậy.
    private void updateCrawlPose() {
        Pose pose = this.getPose();
        if (pose != Pose.STANDING && pose != Pose.SWIMMING) {
            return;
        }
        boolean standFits = fitsPose(Pose.STANDING);
        if (this.isPassenger() || this.isInWater()) {
            if (pose == Pose.SWIMMING && standFits) {
                this.setPose(Pose.STANDING);
            }
            return;
        }
        boolean want = !standFits || crawlAhead();
        if (want && pose == Pose.STANDING && fitsPose(Pose.SWIMMING)) {
            this.setPose(Pose.SWIMMING);
        } else if (!want && pose == Pose.SWIMMING) {
            this.setPose(Pose.STANDING);
        }
    }

    private boolean fitsPose(Pose pose) {
        return this.level().noCollision(this, this.getDimensions(pose).makeBoundingBox(this.position()).deflate(1.0E-7));
    }

    private boolean crawlAhead() {
        net.minecraft.world.level.pathfinder.Path path = this.getNavigation().getPath();
        if (path == null || path.isDone()) {
            return false;
        }
        int start = Math.max(0, path.getNextNodeIndex() - 1);
        int end = Math.min(path.getNodeCount(), path.getNextNodeIndex() + 2);
        for (int i = start; i < end; i++) {
            net.minecraft.world.level.pathfinder.Node node = path.getNode(i);
            if (node.type == com.tranquoc.soulfellow.ai.CompanionNodeEvaluator.CRAWL
                    && this.distanceToSqr(node.x + 0.5, node.y, node.z + 0.5) < 2.0 * 2.0) {
                return true;
            }
        }
        return false;
    }

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
        super.defineSynchedData(entityData);
        entityData.define(DATA_SKIN, DefaultSkin.STEVE.ordinal());
        entityData.define(DATA_BOND_TIER, 0);
        entityData.define(DATA_SHOW_BRACELET, true);
        entityData.define(DATA_CAPE, "");
        entityData.define(DATA_BRACELET_STYLE, com.tranquoc.soulfellow.item.BraceletStyle.DEFAULT);
        entityData.define(DATA_OWNER_HASH, 0);
        entityData.define(DATA_FOOD, 20);
        for (EntityDataAccessor<Integer> slot : DATA_ADDON_HUD) {
            entityData.define(slot, Integer.MIN_VALUE);
        }
        entityData.define(DATA_ABSORPTION, 0.0F);
        entityData.define(DATA_STATUS, (byte) 0);
        entityData.define(DATA_DOWNED_SECONDS, 0);
        entityData.define(DATA_RISE, 0);
        entityData.define(DATA_ROLE, (byte) 0);
        entityData.define(DATA_CLASS, (byte) 0);
        entityData.define(DATA_PROFESSION, (byte) 0);
    }

    @Override
    protected void registerGoals() {
        // A4: đang gục thì giữ hết MOVE/LOOK/JUMP, mọi goal khác đứng im.
        this.goalSelector.addGoal(-3, new DownedGoal(this));
        // A8c: bơi lên không kịp thì đặt Cửa dưới nước làm túi khí (ưu tiên hơn CompanionBreathGoal).
        this.goalSelector.addGoal(-2, new CompanionAirPocketGoal(this));
        this.goalSelector.addGoal(0, new CompanionFloatGoal(this)); // A8b: như FloatGoal, trừ lúc lặn
        // A8b: hơi sắp hết thì bơi tới chỗ lấy hơi gần nhất.
        this.goalSelector.addGoal(-1, new CompanionBreathGoal(this));
        this.goalSelector.addGoal(0, new CompanionDoorGoal(this)); // A8a: tự mở / đóng cửa
        // A3i: đang cháy thì tìm nước, rơi vào lava thì leo lên bờ.
        this.goalSelector.addGoal(0, new CompanionExtinguishGoal(this));
        // Beta 1: Hộ vệ chắn tên cho chủ; chủ ngồi núp sát com thì com giơ khiên che cả hai.
        this.coverGoal = new com.tranquoc.soulfellow.ai.CompanionCoverGoal(this);
        this.goalSelector.addGoal(0, coverGoal);
        // A3a: tránh creeper đang rít — ưu tiên trên mọi goal di chuyển khác.
        this.goalSelector.addGoal(-1, new CompanionAvoidCreeperGoal(this));
        this.goalSelector.addGoal(-1, new com.tranquoc.soulfellow.ai.CompanionLaserDodgeGoal(this)); // Beta 1: né tia Guardian
        // A6c: gặp Warden thì lùi xa, không đánh.
        this.goalSelector.addGoal(-1, new CompanionAvoidWardenGoal(this));
        // A2d: lao giáo ưu tiên hơn cận chiến (được chen ngang khi đủ đà).
        this.goalSelector.addGoal(0, new CompanionSpearChargeGoal(this, 1.4));
        // A5b: tự ăn — chen ngang cận chiến / bắn / đi theo như người chơi dừng tay để ăn.
        CompanionEatGoal eatGoal = new CompanionEatGoal(this);
        this.goalSelector.addGoal(0, eatGoal);
        // Việc của mod cài thêm (đăng ký ở đây để giữ thứ tự ưu tiên). Lúc này dữ liệu addonData chưa có, đừng dùng.
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            addon.registerGoals(this, this.goalSelector); // mod cài thêm (vd. đi uống nước của Soulfellow Extras)
        }
        // A5b3: máu thấp thì rút lui, xây hộp, ăn hồi máu, phá hộp rồi đánh tiếp hoặc về với chủ.
        CompanionRecoverGoal recoverGoal = new CompanionRecoverGoal(this, eatGoal);
        this.goalSelector.addGoal(0, recoverGoal);
        // A5b4: cố thủ trong hộp — trông chừng creeper, lấp hố, thôi cố thủ khi hết quái.
        this.goalSelector.addGoal(0, new CompanionFortGoal(this, recoverGoal));
        // Đánh rồng Ender: phá pha lê, bắn đầu khi rồng bay, chém đầu / nổ giường khi rồng đậu, né hơi thở.
        this.goalSelector.addGoal(0, new com.tranquoc.soulfellow.ai.CompanionDragonGoal(this));
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionSpellGoal(this)); // Beta 2: RPG Series
        this.goalSelector.addGoal(1, new CompanionMeleeGoal(this, 1.2));
        this.goalSelector.addGoal(1, new CompanionRangedGoal(this, 1.0));
        this.goalSelector.addGoal(2, new StayGoal(this));
        // A8d: chủ ở cao / thấp hơn mà đường bộ không tới được thì leo thang dây, dây leo, giàn giáo.
        this.climbGoal = new CompanionClimbGoal(this);
        this.goalSelector.addGoal(2, climbGoal);
        // Beta 1: chủ xuống vực / hang sâu mà không có đường: Thuốc rơi chậm, thác nước, xếp khối bậc, đào bậc thang.
        this.descendGoal = new com.tranquoc.soulfellow.ai.CompanionDescendGoal(this);
        this.goalSelector.addGoal(2, descendGoal);
        // Beta 1: chủ bên kia vực / trên cao mà không có đường, không có thang: bắc cầu, dựng cột bằng khối lót.
        this.bridgeGoal = new com.tranquoc.soulfellow.ai.CompanionBridgeGoal(this);
        this.goalSelector.addGoal(2, bridgeGoal);
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionAreaGoal(this)); // Beta 1: cắm biển khu vực, dẫn đường
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionAxolotlGoal(this)); // Beta 1: bắt Kỳ nhông đi đền
        // Đánh xong, quanh đây hết quái: đi nhặt đồ rơi (chiến lợi phẩm, đồ dùng được).
        this.goalSelector.addGoal(2, new CompanionCollectLootGoal(this));
        this.goalSelector.addGoal(2, new CompanionGiveLootGoal(this)); // trả đồ thừa cho chủ
        // Làm ruộng theo lệnh: ưu tiên hơn các goal MOVE nền cùng mức 2 để không bị nhặt đồ / ngồi / việc phụ chiếm quyền.
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionTillGoal(this));
        // Chia đồ trong nhóm (Đá cuội, công cụ thừa, thỏi dư): mức 1 để chen được lúc đang làm việc (chỉ khi yên, vài giây).
        this.goalSelector.addGoal(1, new CompanionShareGoal(this));
        // Đêm cắm trại: ngồi bên lửa / lên Đệm, nướng đồ, kể chuyện. Phải ưu tiên hơn goal đi theo
        // (goal đi theo chạy mãi khi có chủ, cùng mức thì không chen được).
        // Tiệc của bạn đồng hành (có Đầu bếp, từ 3 bạn đồng hành): mức 1 để chen được việc nhà, nghề, cắm trại.
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionPartyGoal(this));
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionHotPotGoal(this)); // Bếp Lửa: ngồi ăn lẩu cùng chủ
        // Chòi trú đêm (chưa có giường): xét trước cắm trại và làm việc.
        shelterGoal = new CompanionShelterGoal(this);
        this.goalSelector.addGoal(2, shelterGoal);
        // Ngủ Giường rơm trong chòi: xét trước cắm trại (cùng mức ưu tiên, goal thêm trước được xét trước).
        this.goalSelector.addGoal(2, new CompanionSleepGoal(this));
        // Hộ vệ đứng canh trong chòi ban đêm (không ngồi bên lửa).
        this.goalSelector.addGoal(2, new CompanionGuardPostGoal(this));
        campGoal = new CompanionCampGoal(this);
        this.goalSelector.addGoal(2, campGoal);
        // Làm việc khi chủ ở gần (chặt cây, đào đá, chế đồ). Sau cắm trại / nhặt đồ để các việc đó được xét trước.
        workGoal = new CompanionWorkGoal(this);
        // Beta 1: ở nhà, túi gần đầy / lâu chưa cất: đem đồ không dùng cất vào rương theo nhãn biển.
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionOwnerDeathGoal(this)); // Beta 1: giữ hộ đồ chủ
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionJobGoal(this)); // Beta 1: nghề ở nhà
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionHerdGoal(this)); // Đồ tể: chăm đàn thú
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionPassStringGoal(this)); // Beta 1: đưa Chỉ cho Thợ nuôi ong
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionForageGoal(this)); // Beta 1: Nông dân hái cây hoang (Farmer's Delight)
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionMusicGoal(this)); // Beta 2: chơi nhạc
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionStoreGoal(this)); // Beta 2: trước việc làm, để về nhà là cất được
        buildGoal = new com.tranquoc.soulfellow.ai.CompanionBuildGoal(this);
        this.goalSelector.addGoal(2, buildGoal); // Beta 2: xây theo Bản vẽ
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionGatherSandGoal(this,
                c -> c.getBuildSandNeed() - CompanionCrafting.count(c.getBag(),
                        s -> s.is(net.minecraft.world.item.Items.SAND) || s.is(net.minecraft.world.item.Items.RED_SAND)),
                null)); // Beta 2: xây thiếu kính thì đi đào Cát
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionBackfillGoal(this));
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionCobwebGoal(this)); // Beta 2: chém Mạng nhện lấy Sợi chỉ // Beta 2: lấp hố bằng đá kén chọn
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionBadgeGoal(this)); // Beta 2: trò nhập vai
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionRuneGoal(this)); // Beta 2: Rune (RPG Series)
        this.goalSelector.addGoal(2, workGoal);
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionSitGoal(this)); // Beta 1: ngồi Đệm lúc rảnh
        this.goalSelector.addGoal(2, new com.tranquoc.soulfellow.ai.CompanionFishGoal(this)); // Beta 2: câu cá lúc rảnh
        this.goalSelector.addGoal(1, new com.tranquoc.soulfellow.ai.CompanionLadderGoal(this)); // Beta 2: bắc Thang khi chủ nhờ
        this.goalSelector.addGoal(3, new CompanionFollowGoal(this, 1.0, 6.0F, 3.0F));
        this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));

        // Chọn mục tiêu theo thứ tự ưu tiên trong thiết kế (mục 6).
        // A3f: ưu tiên hạ creeper trước quái khác.
        this.targetSelector.addGoal(0, new CompanionCreeperPriorityGoal(this));
        this.targetSelector.addGoal(0, new com.tranquoc.soulfellow.ai.CompanionFrostbitePriorityGoal(this)); // 26.4
        this.targetSelector.addGoal(1, new CompanionOwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new CompanionHurtByTargetGoal(this));
        this.targetSelector.addGoal(3, new CompanionOwnerHurtTargetGoal(this));
        this.targetSelector.addGoal(4, new CompanionHuntGoal(this));
    }

    // Vết chân từ lúc rời nhà, để lần đường về (CompanionTrail).
    public final com.tranquoc.soulfellow.ai.CompanionTrail trail = new com.tranquoc.soulfellow.ai.CompanionTrail();
    private boolean followingTrail;

    public boolean isFollowingTrail() { return followingTrail; }
    public void setFollowingTrail(boolean value) { this.followingTrail = value; }

    @Override
    public void tick() {
        if (!this.level().isClientSide()) {
            if (followingTrail && getAreaJob() == null) {
                followingTrail = false;
            }
            if (this.tickCount % 10 == 0 && !followingTrail) {
                trail.record(this);
            }
            tickSwimming(); // A8b
            com.tranquoc.soulfellow.ai.FarmGuard.preventTrample(this); // không bao giờ giẫm nát Đất canh tác
        } else {
            restPoseO = restPose;
            restPose = Math.clamp(restPose + (hasStatus(STATUS_RESTING) ? 1 : -1), 0, REST_POSE_TICKS);
        }
        if (this.level() instanceof ServerLevel serverLevel) {
            CompanionRegistry registry = CompanionRegistry.get(serverLevel.getServer());

            // Trình diện với sổ đăng ký ở tick đầu tiên.
            if (!registryChecked) {
                registryChecked = true;
                if (!registry.onEntityLoaded(this)) {
                    this.discard(); // xóa mà không rơi đồ
                    return;
                }
                // Companion cũ hoặc tạo bằng /summon chưa có danh tính thì bốc ngẫu nhiên.
                if (!identityRolled && !quarantined) {
                    rollRandomIdentity();
                }
            } else if (this.tickCount % REGISTRY_TOUCH_INTERVAL == 0) {
                registry.touch(this);
            }
        }

        // A2: chọn vũ khí trước khi các goal chạy trong tick này.
        if (!this.level().isClientSide() && !quarantined && registryChecked) {
            if (!eating && !downedState.isDowned()) {
                weaponSwitcher.tick();
            }
            if (!downedState.isDowned()) {
                updateCrawlPose();
            }
            updateUseItemSlowdown();
            if (!downedState.isDowned() && this.level() instanceof ServerLevel clutchLevel) {
                clutch.tickFalling(clutchLevel); // trước khi di chuyển: kịp đổ nước / đặt khối trước khi chạm đất
                if (ownerUuid != null && !eating) {
                    totemControl.tick(clutchLevel); // trước khi bị đánh / chạm đất trong tick này
                }
            }
        }

        double lastX = this.getX();
        double lastY = this.getY();
        double lastZ = this.getZ();

        super.tick();
        double runX = this.getX() - lastX;
        double runZ = this.getZ() - lastZ;
        if (runX * runX + runZ * runZ > RUN_SPEED * RUN_SPEED && this.onGround() && !this.isPassenger()) {
            runningUntil = this.tickCount + RUN_GRACE;
        }

        if (!this.level().isClientSide() && riseTicks > 0) {
            tickRise();
        }
        if (!this.level().isClientSide() && !quarantined && downedState.isDowned()) {
            // A4: đang gục: chỉ đếm giờ chờ cứu, không đói, không hồi máu, không nhặt đồ, không đánh.
            if (this.level() instanceof ServerLevel serverLevel) {
                downedState.tick(serverLevel);
            }
            tasks.pauseAll(com.tranquoc.soulfellow.task.CompanionTask.PauseReason.DOWNED); // đứng dậy thì chạy tiếp
            syncHudData();
            return;
        }
        if (!this.level().isClientSide() && !quarantined) {
            // A5a: thanh đói như người chơi (kiệt sức vì di chuyển, rồi tính đói / hồi máu).
            if (this.isAlive() && this.level() instanceof ServerLevel serverLevel) {
                addMovementExhaustion(this.getX() - lastX, this.getY() - lastY, this.getZ() - lastZ);
                hunger.tickPeaceful(this, serverLevel);
                hunger.tick(this, serverLevel);
                for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
                    addon.tick(this, serverLevel);
                }
            }
            // A5c: nhặt đồ cần thiết, cục kinh nghiệm, tự mặc giáp tốt hơn.
            if (this.isAlive() && ownerUuid != null && this.level() instanceof ServerLevel serverLevel) {
                pickUpNearbyItems(serverLevel);
                collectExperience(serverLevel);
                if (!downedState.isDowned()) {
                    getUnderwaterGear().tick(serverLevel); // Beta 1: đồ lặn, thuốc thở, Drowned đinh ba, thả Kỳ nhông
                }
                if (this.tickCount % 20 == 0 && !eating && !this.isUsingItem()) {
                    autoEquip();
                }
                if (this.tickCount % 20 == 0) {
                    com.tranquoc.soulfellow.ai.DeepFreeze.warnOwner(this, serverLevel); // 26.4: Băng giòn, Nhũ băng
                }
            }
            if (this.isAlive() && this.level() instanceof ServerLevel) {
                tickTorchHand();
            }
            syncHudData();
            if (ownerUuid != null && this.isAlive() && this.level() instanceof ServerLevel talkLevel) {
                talk.tick(this, talkLevel); // trò chuyện tầng 1: tự lên tiếng khi có chuyện, nói vu vơ
                if (this.tickCount % 20 == 0) {
                    // Lò mình đang dùng nung nhanh hơn người chơi (config work.companionSmeltSpeed).
                    if (getWorkFurnace() != null) {
                        com.tranquoc.soulfellow.ai.CompanionSmelting.mark(talkLevel, getWorkFurnace());
                    }
                }
            }
            controller.tick();
            shieldControl.tick();
            tickThrownTrident();
            throwableControl.tick();
            if (this.level() instanceof ServerLevel clutchLevel) {
                clutch.tick(clutchLevel);
                travel.tick(clutchLevel); // Beta 1: theo chủ qua cổng, lên phương tiện
            }
            // /companion debug: mỗi giây gửi trạng thái lên thanh action bar của chủ.
            if (this.tickCount % 20 == 0 && ownerUuid != null && CompanionCommands.isDebugging(ownerUuid)) {
                Player owner = getOwnerPlayer();
                if (owner != null) {
                    owner.sendOverlayMessage(Component.literal(debugLine(owner)));
                }
            }
            if (this.tickCount % 20 == 0) {
                getCombatClass(); // Beta 2: cập nhật nghề theo Huy hiệu (ghi cạnh tên)
                checkLowDurability();
                if (ownerUuid != null) {
                    bond.tickSecond(this, getOwnerPlayer()); // hảo cảm: ở cạnh chủ, cùng tới chiều mới
                }
                CompanionRoles.update(this);
                tasks.tick(isDowned());
                tickGuardOwner();
                if (this.level() instanceof ServerLevel breadLevel && this.getTarget() == null && !downedState.isDowned()) {
                    if (!CompanionCrafting.craftStrawBeds(this, breadLevel)) {
                        CompanionCrafting.makeBread(this, breadLevel, SoulfellowConfig.get().camp.cookedStock);
                    }
                    // Beta 1: Khiên vỡ thì làm lại ngay khi còn Sắt (cả com Hộ vệ không làm việc ban ngày).
                    if (this.getOffhandItem().isEmpty() && this.tickCount % 100 == 0) {
                        ItemStack shield = CompanionProgression.craftShieldIfMissing(this, breadLevel);
                        if (!shield.isEmpty()) {
                            tellOwner(CompanionProgression.craftedMessage(shield));
                            autoEquip();
                        }
                    }
                }
                tickWorkAsk();
                tickTorchMemory();
                if (this.level() instanceof ServerLevel homeLevel && ownerUuid != null) {
                    com.tranquoc.soulfellow.ai.CompanionHome.tickSecond(this, homeLevel); // Beta 1: căn cứ
                    com.tranquoc.soulfellow.ai.TravelTools.tickSecond(this, homeLevel); // Beta 2: Bật lửa (thắp cổng, nướng thịt)
                    com.tranquoc.soulfellow.ai.BagBundles.tickSecond(this, homeLevel); // Beta 2: gom đồ lặt vặt vào Túi
                    com.tranquoc.soulfellow.ai.CompanionJobGoal.tickClaim(this, homeLevel); // Beta 1: nhận khối nghề
                    com.tranquoc.soulfellow.ai.CompanionOwnerDeathGoal.tickOwner(this, homeLevel); // chủ chết: giữ hộ đồ
                    travel.tickLoot(homeLevel); // rương loot
                    int shownJob = isAtHome() && profession != CompanionProfession.NONE ? profession.ordinal() : 0;
                    if (this.entityData.get(DATA_PROFESSION) != shownJob) {
                        this.entityData.set(DATA_PROFESSION, (byte) shownJob);
                    }
                }
                if (this.level() instanceof ServerLevel serverLevel) {
                    tickCamp(serverLevel);
                    syncCape(); // chủ đổi (admin setowner) thì áo "owner" theo chủ mới
                }
            }
        }
    }

    // Dòng debug rút gọn cho vừa thanh action bar:
    // [mã] F/S AGG/DEF đi|đứng | T: mục tiêu | khiên | máu | cách chủ | mưa/nước | rip: lý do
    // Dòng debug rút gọn để vừa màn hình: lệnh, thế trận, mục tiêu, khiên, máu, khoảng cách, nước/mưa, riptide.
    private String debugLine(Player owner) {
        StringBuilder line = new StringBuilder();
        line.append(command == Command.FOLLOW ? "FOLLOW" : "STAY");
        line.append(stance == Stance.AGGRESSIVE ? " AGG" : " DEF");
        line.append(" | ").append(this.getTarget() != null ? this.getTarget().getName().getString() : "-");
        if (!this.getOffhandItem().isEmpty()) {
            line.append(" | ").append(shieldControl.isDisabled() ? "shield OFF"
                    : this.isBlocking() ? "BLOCK" : this.isUsingItem() ? "raise" : "down");
        }
        line.append(String.format(" | %.0f/%.0f F%d S%.0f | %.1fm", this.getHealth(), this.getMaxHealth(),
                hunger.getFoodLevel(), hunger.getSaturationLevel(), this.distanceTo(owner)));
        if (eating) {
            line.append(" | eat");
        }
        if (sheltered) {
            line.append(" | box");
        }
        if (this.isInWater()) {
            line.append(" | water");
        } else if (this.isInWaterOrRain()) {
            line.append(" | rain");
        }
        if (campGoal != null && !campGoal.debugReason().isEmpty()) {
            line.append(" | camp:").append(campGoal.debugReason());
        }
        if (shelterGoal != null && !shelterGoal.debugReason().isEmpty()) {
            line.append(" | shelter:").append(shelterGoal.debugReason());
        }
        String taskLine = tasks.debug();
        if (!taskLine.isEmpty()) {
            line.append(" | tasks:").append(taskLine);
        }
        if (teamSize >= 2) {
            line.append(" | role:").append(role.name()).append(roleManual ? "!" : "")
                    .append(buildDuty ? "+B" : "").append(mineDuty ? "+M" : "");
        }
        if (getShelterCenter() != null && isShelterClosed()) {
            line.append(" | stairs:").append(isStairsDone() ? "done" : String.valueOf(getStairStep()));
        }
        if (workGoal != null && !workGoal.torchDebug().isEmpty()) {
            line.append(" | torch:").append(workGoal.torchDebug()).append(' ')
                    .append(CompanionProgression.torchCount(this));
        }
        if (workGoal != null && !workGoal.debugReason().isEmpty()) {
            line.append(" | work:").append(workGoal.debugReason());
        } else if (workMode != WorkMode.WORK) {
            line.append(" | work:").append(workMode.name());
        }
        if (profession != CompanionProfession.NONE) {
            line.append(" | job:").append(profession.key()).append(jobSite == null ? "?" : "");
        }
        if (descendGoal != null && !descendGoal.debugReason().isEmpty()) {
            line.append(" | down:").append(descendGoal.debugReason());
        }
        if (buildGoal != null && !buildGoal.debugReason().isEmpty()) {
            line.append(" | build:").append(buildGoal.debugReason());
        }
        if (bridgeGoal != null && !bridgeGoal.debugReason().isEmpty()) {
            line.append(" | bridge:").append(bridgeGoal.debugReason());
        }
        if (climbGoal != null && !climbGoal.debugReason().isEmpty() && !"gap<2".equals(climbGoal.debugReason())) {
            line.append(" | climb:").append(climbGoal.debugReason());
        }
        if (RangedCombat.isTrident(this.getMainHandItem())) {
            String reason = RangedCombat.riptideBlockReason(this, this.getTarget(), false);
            if (!"no riptide".equals(reason)) {
                line.append(" | rip:").append(reason == null ? "READY" : reason);
            }
        }
        return line.toString();
    }

    // ---------- A1e: độ bền như người chơi ----------

    // Mob thường không mòn vũ khí; Companion thì có, giống Player.attack.
    @Override
    public boolean doHurtTarget(ServerLevel level, Entity target) {
        ItemStack weapon = this.getMainHandItem();
        boolean hit = super.doHurtTarget(level, target);
        if (hit) {
            hunger.addExhaustion(FoodConstants.EXHAUSTION_ATTACK); // A5a: như Player.attack
            if (target instanceof net.minecraft.world.entity.monster.Enemy) {
                com.tranquoc.soulfellow.item.Handbook.unlock(this, com.tranquoc.soulfellow.item.Handbook.Book.COMBAT);
            }
        }
        // Đánh vào một phần của rồng (đầu, thân...): tính như đánh chính con rồng.
        LivingEntity victim = target instanceof net.minecraft.world.entity.boss.enderdragon.EnderDragonPart part
                ? part.parentMob : target instanceof LivingEntity living ? living : null;
        if (hit && !weapon.isEmpty() && victim != null) {
            // Mob.doHurtTarget đã gọi hurtEnemy; chỉ còn thiếu bước trừ độ bền như Player.
            if (weapon.has(DataComponents.WEAPON)) {
                weapon.postHurtEnemy(victim, this); // kiếm -1, rìu/công cụ -2, có tính Unbreaking
            }
        }
        return hit;
    }

    // ---------- A5a: kiệt sức như người chơi ----------

    public CompanionHunger getHunger() { return hunger; }

    // Dữ liệu của mod cài thêm gắn với bạn đồng hành này (tạo khi lấy lần đầu).
    @SuppressWarnings("unchecked")
    public <T> T addonData(String key, java.util.function.Supplier<T> create) {
        return (T) addonData.computeIfAbsent(key, k -> create.get());
    }

    // Đang thật sự chạy nhanh trên đất (nhanh hơn người chơi đi bộ 0,216 khối/tick); chậm lại vài tick vì rẽ, bước bậc vẫn tính.
    private static final double RUN_SPEED = 0.24;
    private static final int RUN_GRACE = 8;
    private static final float RUN_HUNGER = 0.25F;
    private int runningUntil = -1;

    public boolean isRunningOnFoot() {
        return this.tickCount <= runningUntil;
    }

    // Như ServerPlayer.checkMovementStatistics: bơi/lội 0.01 mỗi block, đi thường 0;
    // chạy nhanh trên đất chỉ tốn 25% người chơi (0.1 mỗi block) vì com chạy theo chủ gần như cả ngày.
    private void addMovementExhaustion(double dx, double dy, double dz) {
        if (this.isPassenger() || (dx == 0.0 && dy == 0.0 && dz == 0.0)) {
            return;
        }
        float trim = com.tranquoc.soulfellow.compat.TrimlightCompat.hungerFactor(this); // trang trí giáp Người dò đường
        if (this.isSwimming() || this.isEyeInFluid(FluidTags.WATER)) {
            int distance = Math.round((float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 100.0F);
            if (distance > 0) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SWIM * distance * 0.01F * trim);
            }
        } else if (this.isInWater()) {
            int horizontal = Math.round((float) Math.sqrt(dx * dx + dz * dz) * 100.0F);
            if (horizontal > 0) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SWIM * horizontal * 0.01F * trim);
            }
        } else if (this.onGround() && !this.onClimbable()) {
            int horizontal = Math.round((float) Math.sqrt(dx * dx + dz * dz) * 100.0F);
            if (horizontal > 0 && isRunningOnFoot()) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SPRINT * RUN_HUNGER * horizontal * 0.01F * trim);
            }
        }
    }

    public boolean isEating() { return eating; }
    public void setEating(boolean eating) { this.eating = eating; }
    public boolean isSheltered() { return sheltered; }
    public boolean isFortified() { return fortified; }
    public void setFortified(boolean fortified) { this.fortified = fortified; }
    public void setSheltered(boolean sheltered) { this.sheltered = sheltered; }

    // A5b: game chỉ cộng độ no cho người chơi (FoodProperties.onConsume); Companion tự cộng, kèm tiếng ợ như người chơi.
    // Hiệu ứng của món (Táo vàng, Quả chorus...) game đã áp cho mọi sinh vật nên không phải làm thêm.
    @Override
    protected void completeUsingItem() {
        ItemStack using = this.useItem;
        FoodProperties food = using.get(DataComponents.FOOD);
        int countBefore = using.getCount();
        boolean fineFood = using.is(FoodTaste.FINE_FOOD); // A7c: xét trước khi món bị trừ đi
        ItemStack drinkCopy = using.copy(); // khát nước: xét món trước khi bị trừ đi
        net.minecraft.world.item.ItemStackTemplate container = using.getCraftingRemainder();
        int containersBefore = container == null ? 0 : countContainers(container);
        super.completeUsingItem();
        // Món đựng Bát / Chai của Farmer's Delight: game chỉ trả Bát cho người chơi khi chồng món còn lại
        // (ăn hết thì Bát lên tay, CompanionEatGoal cất). Bát chưa về đâu cả thì com tự cất vào túi như người chơi.
        if (container != null && !this.level().isClientSide() && using.getCount() < countBefore && !using.isEmpty()
                && countContainers(container) == containersBefore) {
            ItemStack bowl = container.create();
            ItemStack left = this.bag.addItem(bowl);
            if (!left.isEmpty() && this.level() instanceof ServerLevel serverLevel) {
                this.spawnAtLocation(serverLevel, left);
            }
        }
        if (!this.level().isClientSide() && (using.getCount() < countBefore || using.isEmpty() || !ItemStack.isSameItem(using, drinkCopy))) {
            for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
                addon.onConsumed(this, drinkCopy);
            }
        }
        if (food != null && !this.level().isClientSide() && using.getCount() < countBefore) {
            hunger.eat(food);
            hunger.addSaturation(FoodTaste.saturationBonus(fineFood, this)); // A7c: Kén ăn ăn đồ ngon
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_BURP,
                    this.getSoundSource(), 0.5F, Mth.randomBetween(this.random, 0.9F, 1.0F));
        }
    }

    // Bát trong túi, trên tay và vừa rơi xuống chân (game có thể tự trả Bát theo cách đó).
    private int countContainers(net.minecraft.world.item.ItemStackTemplate container) {
        ItemStack sample = container.create();
        int n = CompanionCrafting.count(this.bag, s -> ItemStack.isSameItem(s, sample));
        for (ItemStack hand : new ItemStack[] {this.getMainHandItem(), this.getOffhandItem()}) {
            if (ItemStack.isSameItem(hand, sample)) {
                n += hand.getCount();
            }
        }
        for (net.minecraft.world.entity.item.ItemEntity drop : this.level().getEntitiesOfClass(
                net.minecraft.world.entity.item.ItemEntity.class, this.getBoundingBox().inflate(1.5), e -> e.tickCount == 0)) {
            if (ItemStack.isSameItem(drop.getItem(), sample)) {
                n += drop.getItem().getCount();
            }
        }
        return n;
    }

    // Như ServerPlayer.jumpFromGround: nhảy 0.05, vừa chạy vừa nhảy 0.2.
    @Override
    public void jumpFromGround() {
        if (farmSafeMode) {
            this.setDeltaMovement(this.getDeltaMovement().x, 0.0, this.getDeltaMovement().z);
            return;
        }
        super.jumpFromGround();
        if (!this.level().isClientSide()) {
            hunger.addExhaustion(FoodConstants.EXHAUSTION_JUMP); // 25% của nhảy lúc chạy nhanh cũng đúng bằng nhảy thường
        }
    }

    // Như Player.actuallyHurt: mất máu thật (sau giáp, hấp thụ) thì cộng kiệt sức theo loại sát thương.
    @Override
    protected void actuallyHurt(ServerLevel level, DamageSource source, float damage) {
        float before = this.getHealth();
        super.actuallyHurt(level, source, damage);
        if (this.getHealth() < before) {
            hunger.addExhaustion(source.getFoodExhaustion());
        }
    }

    // ---------- A4: gục ngã ----------

    public boolean isDowned() { return downedState.isDowned(); }

    // Đang quỳ hoặc đang đứng dậy: không đi, không đánh.
    public boolean isImmobilized() { return downedState.isDowned() || riseTicks > 0; }

    // ---------- Đứng dậy từ tư thế quỳ: lúc gọi ra bằng vòng tay, lúc được cứu ----------

    // Kiểu đứng dậy: gọi ra lần đầu (đầu ngẩng, linh hồn xoáy), được cứu ngay (đầu ngẩng, linh hồn trở về), đỡ dậy thường.
    public enum RiseKind { SUMMON, SOUL_RETURN, REVIVE }

    void startRise(int ticks, RiseKind kind) {
        riseTicks = ticks;
        riseKind = kind;
        this.entityData.set(DATA_RISE, riseTicks);
    }

    // Gọi ra bằng vòng tay (lần đầu, kết bạn, hết nghỉ sau nghi lễ): 5 giây.
    // 1. Quỳ, đầu ngẩng (3 giây): vòng hồn trên đất, lửa linh hồn xoắn ba vòng bốc lên, ánh phù phép bay vào ngực.
    // 2. Bùng sáng: lửa linh hồn, hồn, tia sáng tỏa ra; tiếng chuông thạch anh tím và chuông vọng; com phát sáng viền.
    // 3. Đứng dậy chậm (2 giây), hồn bay lên quanh người; xong thì lóe sáng nhẹ.
    public void playSummonAnimation() {
        startRise(SUMMON_KNEEL_TICKS + SUMMON_RISE_TICKS, RiseKind.SUMMON);
        if (this.level() instanceof ServerLevel level) {
            groundRing(level, ParticleTypes.SOUL, 1.4, 24);
            level.sendParticles(ParticleTypes.SOUL, this.getX(), this.getY() + 0.2, this.getZ(), 30, 0.5, 0.1, 0.5, 0.02);
            this.playSound(SoundEvents.BEACON_ACTIVATE, 0.8F, 1.2F);
            this.playSound(SoundEvents.RESPAWN_ANCHOR_CHARGE, 0.7F, 0.8F);
        }
    }

    // Vòng hạt đều quanh chân.
    private void groundRing(ServerLevel level, ParticleOptions particle, double radius, int points) {
        for (int i = 0; i < points; i++) {
            double a = i * Math.PI * 2.0 / points;
            level.sendParticles(particle, this.getX() + Math.cos(a) * radius, this.getY() + 0.1, this.getZ() + Math.sin(a) * radius,
                    1, 0.0, 0.02, 0.0, 0.0);
        }
    }

    // Được cứu ngay (Táo vàng phù phép, chủ ném thuốc) — màn riêng "linh hồn trở về":
    // 1. Cột sáng rọi xuống, vòng sáng thu dần vào người (0,75 giây), com vẫn quỳ nhưng ngẩng đầu.
    // 2. Bùng sáng + pháo hoa, tiếng Neo hồi sinh và Đèn hiệu, com phát sáng viền 3 giây.
    // 3. Đứng dậy (1 giây).
    public void playInstantRevive() {
        startRise(SOUL_RETURN_TICKS + RISE_TICKS, RiseKind.SOUL_RETURN);
        this.playSound(SoundEvents.BEACON_POWER_SELECT, 1.0F, 1.6F);
    }

    private void tickRise() {
        riseTicks--;
        this.entityData.set(DATA_RISE, riseTicks);
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        if (riseKind == RiseKind.SOUL_RETURN) {
            tickSoulReturn(level);
            return;
        }
        if (riseKind == RiseKind.SUMMON) {
            tickSummon(level);
        }
    }

    private void tickSummon(ServerLevel level) {
        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();
        int elapsed = SUMMON_KNEEL_TICKS + SUMMON_RISE_TICKS - riseTicks;
        if (riseTicks > SUMMON_RISE_TICKS) {
            // Pha 1: linh hồn tụ lại.
            double progress = elapsed / (double) SUMMON_KNEEL_TICKS;
            if (riseTicks % 2 == 0) {
                // Lửa linh hồn xoắn ba vòng bốc lên, vòng xoắn hẹp dần.
                double radius = 1.0 - 0.45 * progress;
                double height = progress * 2.0;
                for (int i = 0; i < 3; i++) {
                    double a = elapsed * 0.35 + i * Math.PI * 2.0 / 3.0;
                    level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x + Math.cos(a) * radius, y + height,
                            z + Math.sin(a) * radius, 1, 0.0, 0.0, 0.0, 0.0);
                }
            }
            // Ánh phù phép từ xung quanh bay vào ngực (hạt ENCHANT tự bay về điểm phát).
            for (int i = 0; i < 2; i++) {
                double a = this.random.nextDouble() * Math.PI * 2.0;
                level.sendParticles(ParticleTypes.ENCHANT, x, y + 1.0, z, 0,
                        Math.cos(a) * 1.6, this.random.nextDouble() * 1.2 - 0.2, Math.sin(a) * 1.6, 1.0);
            }
            if (elapsed % 10 == 0) {
                groundRing(level, ParticleTypes.SOUL, 1.4 - 0.6 * progress, 16);
            }
            if (elapsed == 20) {
                this.playSound(SoundEvents.SOUL_ESCAPE.value(), 1.0F, 0.8F);
            } else if (elapsed == 40) {
                this.playSound(SoundEvents.AMETHYST_BLOCK_RESONATE, 1.0F, 1.0F);
            }
            return;
        }
        if (riseTicks == SUMMON_RISE_TICKS) {
            // Pha 2: bùng sáng, bắt đầu đứng dậy.
            level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + 1.0, z, 40, 0.3, 0.5, 0.3, 0.08);
            level.sendParticles(ParticleTypes.SOUL, x, y + 1.0, z, 25, 0.4, 0.6, 0.4, 0.04);
            level.sendParticles(ParticleTypes.END_ROD, x, y + 1.2, z, 20, 0.2, 0.5, 0.2, 0.1);
            this.playSound(SoundEvents.AMETHYST_BLOCK_CHIME, 1.0F, 1.0F);
            this.playSound(SoundEvents.BELL_RESONATE, 0.6F, 1.2F);
            this.addEffect(new MobEffectInstance(MobEffects.GLOWING, 50, 0, false, false));
            return;
        }
        // Pha 3: đứng dậy chậm, hồn bay lên quanh người.
        if (riseTicks % 4 == 0) {
            level.sendParticles(ParticleTypes.SOUL, x, y + 0.6, z, 2, 0.4, 0.4, 0.4, 0.02);
        }
        if (riseTicks == 0) {
            level.sendParticles(ParticleTypes.END_ROD, x, y + 1.0, z, 10, 0.3, 0.5, 0.3, 0.05);
        }
    }

    private void tickSoulReturn(ServerLevel level) {
        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();
        if (riseTicks > RISE_TICKS) {
            // Cột sáng từ trên trời rọi xuống người.
            for (int i = 0; i < 3; i++) {
                level.sendParticles(ParticleTypes.END_ROD, x, y + 2.0 + this.random.nextDouble() * 4.0, z, 1, 0.05, 0.0, 0.05, 0.0);
            }
            // Vòng sáng thu dần vào ngực.
            double progress = (SOUL_RETURN_TICKS + RISE_TICKS - riseTicks) / (double) SOUL_RETURN_TICKS;
            double radius = 1.6 * (1.0 - progress) + 0.2;
            for (int i = 0; i < 8; i++) {
                double a = i * Math.PI / 4.0 + progress * Math.PI;
                level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x + Math.cos(a) * radius, y + 1.0, z + Math.sin(a) * radius,
                        1, 0.0, 0.0, 0.0, 0.0);
            }
            return;
        }
        if (riseTicks == RISE_TICKS) {
            // Linh hồn nhập lại: bùng sáng.
            level.sendParticles(ParticleTypes.TOTEM_OF_UNDYING, x, y + 1.0, z, 90, 0.3, 0.6, 0.3, 0.6);
            level.sendParticles(ParticleTypes.FIREWORK, x, y + 1.0, z, 30, 0.2, 0.4, 0.2, 0.15);
            level.sendParticles(ParticleTypes.END_ROD, x, y + 1.0, z, 25, 0.2, 0.4, 0.2, 0.12);
            this.playSound(SoundEvents.RESPAWN_ANCHOR_SET_SPAWN, 1.0F, 1.0F); // tiếng riêng, không trùng Vật tổ bất tử thật
            this.playSound(SoundEvents.BEACON_ACTIVATE, 1.0F, 1.8F);
            this.addEffect(new MobEffectInstance(MobEffects.GLOWING, 60, 0, false, false));
        }
    }

    // Dùng ở client cho mô hình: lúc mới gọi ra thì quỳ nhưng đầu ngẩng (khác lúc gục, đầu cúi).
    public boolean isKneelHeadUp() {
        return hasStatus(STATUS_SUMMONING) || restPose > 0;
    }

    // Dùng ở client cho mô hình: 1 = quỳ hẳn, 0 = đứng thẳng. Đứng dậy theo đường cong êm (chậm lúc đầu và lúc cuối).
    public float getKneelAmount(float partialTicks) {
        if (hasStatus(STATUS_DOWNED)) {
            return 1.0F;
        }
        float rest = Mth.lerp(partialTicks, restPoseO, restPose) / REST_POSE_TICKS;
        rest = rest * rest * (3.0F - 2.0F * rest);
        int rise = this.entityData.get(DATA_RISE);
        if (rise <= 0) {
            return rest;
        }
        int length = hasStatus(STATUS_SLOW_RISE) ? SUMMON_RISE_TICKS : RISE_TICKS;
        float t = Math.clamp((rise - partialTicks) / length, 0.0F, 1.0F);
        return Math.max(rest, t * t * (3.0F - 2.0F * t));
    }

    // ---------- Đêm cắm trại ----------

    public boolean isResting() { return resting; }

    public void setResting(boolean resting) {
        this.resting = resting;
    }

    public void setCampSeated(boolean seated) {
        this.campSeated = seated;
    }

    public void addCampCushion(UUID cushion) {
        this.campCushions.add(cushion);
    }

    public void setWantsWool(boolean wants) {
        this.wantsWool = wants;
    }

    // ---------- Việc đầu game ----------

    public WorkMode getWorkMode() { return workMode; }

    public void setWorkMode(WorkMode mode) {
        this.workMode = mode;
        this.workPauseTicks = 0;
        if (mode == WorkMode.WORK) {
            workDoneAnnounced = false;
        }
    }

    public boolean isWorkPaused() { return workPauseTicks > 0; }

    // Lò nung đang đặt, Đuốc cần nhổ lại: giữ trong Task (task/WorkTask), lưu cùng com.
    private com.tranquoc.soulfellow.task.WorkTask workTask() {
        return tasks.getOrCreate(com.tranquoc.soulfellow.task.TaskTypes.WORK);
    }

    public BlockPos getWorkFurnace() {
        com.tranquoc.soulfellow.task.WorkTask t = tasks.get(com.tranquoc.soulfellow.task.TaskTypes.WORK);
        return t == null ? null : t.furnace;
    }

    public void setWorkFurnace(BlockPos pos) { workTask().furnace = pos == null ? null : pos.immutable(); }

    public java.util.List<BlockPos> getWorkTorches() { return workTask().torches; }

    // ---------- Chòi trú đêm ----------
    // Chòi đêm nay giữ trong Task (task/ShelterTask), lưu cùng com. Không có Task = không có chòi.

    private com.tranquoc.soulfellow.task.ShelterTask shelter() {
        return tasks.get(com.tranquoc.soulfellow.task.TaskTypes.SHELTER);
    }

    public BlockPos getShelterCenter() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s == null ? null : s.center;
    }

    public net.minecraft.core.Direction getShelterDoor() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s == null ? net.minecraft.core.Direction.NORTH : s.door;
    }

    public boolean isShelterClosed() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s != null && s.center != null && s.closed;
    }

    public long getShelterDay() { return shelterDay; }

    public int getStairStep() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s == null ? 0 : s.stairStep;
    }

    public void setStairStep(int step) {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        if (s != null) {
            s.stairStep = step;
        }
    }

    public boolean isStairsDone() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s != null && s.stairsDone;
    }

    public void setStairsDone(boolean done) {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        if (s != null) {
            s.stairsDone = done;
        }
    }

    public void startShelter(BlockPos center, net.minecraft.core.Direction door) {
        com.tranquoc.soulfellow.task.ShelterTask s = new com.tranquoc.soulfellow.task.ShelterTask();
        s.center = center.immutable();
        s.door = door;
        tasks.put(s);
        this.shelterDay = currentDay();
    }

    // Vào ở chung chòi com khác đang dựng (com dựng chòi gọi, CompanionRoles.inviteGuests).
    public void joinShelter(BlockPos center, net.minecraft.core.Direction door) {
        if (center.equals(getShelterCenter()) && isShelterGuest()) {
            return;
        }
        startShelter(center, door);
        shelter().guest = true;
        this.shelterRequested = false;
    }

    public boolean isShelterGuest() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        return s != null && s.center != null && s.guest;
    }

    public com.tranquoc.soulfellow.task.TaskManager tasks() { return tasks; }

    // Bản lưu trước khung Task (0.2.x): Lò nung và chòi nằm ở khóa riêng; chuyển sang Task một lần khi nạp.
    private void loadLegacyTasks(ValueInput input) {
        if (tasks.get(com.tranquoc.soulfellow.task.TaskTypes.WORK) == null) {
            input.read("WorkFurnace", BlockPos.CODEC).ifPresent(pos -> workTask().furnace = pos);
        }
        if (tasks.get(com.tranquoc.soulfellow.task.TaskTypes.SHELTER) == null) {
            input.read("ShelterCenter", BlockPos.CODEC).ifPresent(center -> {
                net.minecraft.core.Direction door = net.minecraft.core.Direction.byName(input.getStringOr("ShelterDoor", "north"));
                startShelter(center, door != null && door.getAxis().isHorizontal() ? door : net.minecraft.core.Direction.NORTH);
                com.tranquoc.soulfellow.task.ShelterTask s = shelter();
                s.closed = input.getBooleanOr("ShelterClosed", false);
                s.stairStep = input.getIntOr("StairStep", 0);
                s.stairsDone = input.getBooleanOr("StairsDone", false);
                s.guest = input.getBooleanOr("ShelterGuest", false);
                shelterDay = input.getLongOr("ShelterDay", -1L);
            });
        }
    }

    // Thợ xây chờ Thợ mỏ chia thỏi: hết roles.shareWaitMinutes mà chưa được chia thì tự đi đào quặng.
    public boolean shareWaitExpired() {
        long now = this.level().getGameTime();
        if (shareWaitStart < 0L) {
            shareWaitStart = now;
        }
        return now - shareWaitStart >= SoulfellowConfig.get().roles.shareWaitMinutes * 1200L;
    }

    public void resetShareWait() {
        shareWaitStart = this.level().getGameTime();
    }

    // Gamerule mob_griefing tắt: com không phá khối được; báo chủ mỗi ngày một lần.
    public void warnNoGriefing() {
        long day = currentDay();
        if (day != griefWarnDay) {
            griefWarnDay = day;
            tellOwner(Component.translatable("soulfellow.work.no_griefing"));
        }
    }

    public BlockPos getBedPos() { return bedPos; }
    public void setBedPos(BlockPos pos) { this.bedPos = pos == null ? null : pos.immutable(); }

    public void closeShelter() {
        com.tranquoc.soulfellow.task.ShelterTask s = shelter();
        if (s != null) {
            s.closed = true;
        }
        this.shelterDay = currentDay();
    }

    public void clearShelter() {
        tasks.remove(com.tranquoc.soulfellow.task.TaskTypes.SHELTER);
    }

    // Đêm nay đã dựng / đã thử dựng (hỏng) thì thôi tự dựng nữa.
    public void markShelterTried() {
        this.shelterDay = currentDay();
    }

    public void requestShelter() {
        if (isShelterClosed()) {
            tellOwner(Component.translatable("soulfellow.shelter.already"));
            return;
        }
        if (teamSize >= 2 && !buildDuty) {
            // Nhiều com: việc dựng chòi là của com có phần (Thợ xây hoặc com làm thay), mình chuyển lời.
            SoulfellowEntity builder = CompanionRoles.buildDutyHolder(this);
            if (builder != null && builder != this) {
                builder.requestShelter();
                return;
            }
        }
        if (shelterRequested) {
            return; // cả nhóm cùng được gọi: chỉ trả lời một lần
        }
        shelterRequested = true;
        tellOwner(Component.translatable("soulfellow.shelter.ok"));
    }

    public boolean isShelterRequested() { return shelterRequested; }
    public void clearShelterRequest() { shelterRequested = false; }

    public boolean hasShelterTonight() {
        return isShelterClosed() && isNightTime();
    }

    // Đang ở chòi ban đêm và còn đào bậc thang (Lửa trại, kể chuyện chờ đào xong).
    public boolean isShelterDigging() {
        return hasShelterTonight() && !isStairsDone() && workMode == WorkMode.WORK && mineDuty
                && SoulfellowConfig.get().shelter.digStairs;
    }

    // ---------- Vai trò (nhiều com cùng chủ) ----------

    public CompanionRole getRole() { return role; }
    public CombatClass getCombatClass() {
        if (this.tickCount - combatClassAt >= 20 || this.tickCount < combatClassAt) {
            refreshCombatClass();
        }
        return combatClass;
    }

    public void refreshCombatClass() {
        combatClassAt = this.tickCount;
        combatClass = com.tranquoc.soulfellow.ai.RolePlay.badgeClass(this);
        if (!this.level().isClientSide()) {
            this.entityData.set(DATA_CLASS, (byte) combatClass.ordinal());
        }
    }

    public boolean isRolePlaying() { return rolePlaying; }
    public long rolePlayPickAt() { return rolePlayPickAt; }
    public void clearRolePlayPick() { rolePlayPickAt = 0L; }
    public void requestRolePlayPick(long at) { rolePlayPickAt = at; }

    // Chủ rủ chơi trò nhập vai: com thích nghề nào nhất (điểm cao) thì tới lượt chọn trước.
    public void startRolePlay() {
        rolePlaying = true;
        float best = 0.0F;
        for (CombatClass c : CombatClass.values()) {
            best = Math.max(best, com.tranquoc.soulfellow.ai.RolePlay.score(this, c));
        }
        int delay = 20 + Math.max(0, Math.round((6.0F - best) * 30.0F)) + this.random.nextInt(20);
        rolePlayPickAt = this.level().getGameTime() + delay;
    }
    public boolean isRoleManual() { return roleManual; }
    public int getTeamSize() { return teamSize; }
    public boolean hasBuildDuty() { return buildDuty; }
    public boolean hasMineDuty() { return mineDuty; }

    // Vai trò đang có tác dụng (có từ 2 com); 1 com thì NONE nhưng com đó làm hết mọi việc.
    public CompanionRole getActiveRole() {
        return teamSize >= 2 ? role : CompanionRole.NONE;
    }

    // Có làm việc ban ngày không: 1 com thì có; nhiều com thì com có vai trò mới làm, com không vai trò đi theo, canh, nhặt đồ.
    public boolean worksInTeam() {
        return teamSize < 2 || role == CompanionRole.MINER || role == CompanionRole.BUILDER;
    }

    // Vai trò ghi cạnh tên (client đọc).
    public CompanionRole getShownRole() {
        return CompanionRole.byId(this.entityData.get(DATA_ROLE));
    }

    public void setTeamInfo(int size, boolean build, boolean mine) {
        this.teamSize = size;
        this.buildDuty = build;
        this.mineDuty = mine;
        syncRole();
    }

    // Chủ giao vai trò (manual = true), hoặc trả về tự chia (manual = false, vai trò tính lại ở giây sau).
    public void setRole(CompanionRole role, boolean manual) {
        this.role = role;
        this.roleManual = manual;
        syncRole();
    }

    // Hộ vệ: chưa đánh ai thì nhắm quái đang nhắm vào chủ (trong 12 khối quanh chủ), như người chơi che cho bạn.
    private void tickGuardOwner() {
        if (getActiveRole() != CompanionRole.GUARD || this.getTarget() != null || isDowned() || isQuarantined()
                || command != Command.FOLLOW) {
            return;
        }
        Player owner = getOwnerPlayer();
        if (owner == null || owner.level() != this.level()) {
            return;
        }
        Mob threat = null;
        double best = Double.MAX_VALUE;
        for (Mob mob : this.level().getEntitiesOfClass(Mob.class, owner.getBoundingBox().inflate(12.0),
                m -> m instanceof net.minecraft.world.entity.monster.Enemy && m.isAlive() && m.getTarget() == owner)) {
            double d = mob.distanceToSqr(owner);
            if (d < best) {
                best = d;
                threat = mob;
            }
        }
        if (threat != null) {
            this.setTarget(threat);
        }
    }

    // Tự chia đổi vai trò: báo chủ khi đang có từ 2 com.
    public void setAutoRole(CompanionRole role) {
        this.role = role;
        this.roleManual = false;
        syncRole();
        tellOwner(Component.translatable("soulfellow.role.auto." + role.name().toLowerCase(java.util.Locale.ROOT)));
    }

    private void syncRole() {
        CompanionRole shown = teamSize >= 2 ? role : CompanionRole.NONE;
        this.entityData.set(DATA_ROLE, (byte) shown.ordinal());
    }

    public void addWorkTorch(BlockPos pos) {
        if (torchesStay) {
            return;
        }
        java.util.List<BlockPos> workTorches = getWorkTorches();
        workTorches.add(pos.immutable());
        if (workTorches.size() > SoulfellowConfig.get().work.torchesToCollect) {
            workTorches.clear(); // hang sâu, rộng: để đuốc lại cho chủ
            torchesStay = true;
            torchAnchor = pos.immutable();
        }
    }

    public void removeWorkTorch(BlockPos pos) {
        getWorkTorches().remove(pos);
    }

    // Đi xa chỗ đã để đuốc lại thì chỗ làm mới lại tính từ đầu; đi quá xa đuốc chưa nhổ thì thôi không quay về.
    private void tickTorchMemory() {
        if (torchesStay && torchAnchor != null && this.distanceToSqr(Vec3.atCenterOf(torchAnchor)) > 48.0 * 48.0) {
            torchesStay = false;
            torchAnchor = null;
        }
        com.tranquoc.soulfellow.task.WorkTask work = tasks.get(com.tranquoc.soulfellow.task.TaskTypes.WORK);
        if (work != null) {
            work.torches.removeIf(pos -> this.distanceToSqr(Vec3.atCenterOf(pos)) > 64.0 * 64.0);
        }
    }

    // Tay trái: Khiên; chỗ tối (và không đánh nhau, không dưới nước) thì đổi sang cầm Đuốc. Có mod ánh sáng động
    // (LambDynamicLights...) thì com sáng như người chơi cầm đuốc. Gặp địch là đổi lại Khiên ngay.
    private void tickTorchHand() {
        ItemStack off = this.getOffhandItem();
        if (off.is(Items.TOTEM_OF_UNDYING)) {
            return; // Beta 1: đang cầm Vật tổ lúc nguy (TotemControl), không đổi sang Đuốc
        }
        boolean holding = off.is(Items.TORCH);
        if (holding && (this.getTarget() != null || this.isInWater() || isDowned())) {
            offhandFromBag(s -> s.has(DataComponents.BLOCKS_ATTACKS));
            return;
        }
        if (--torchHandCheck > 0) {
            return;
        }
        torchHandCheck = 10;
        int light = this.level().getMaxLocalRawBrightness(this.blockPosition());
        if (!holding && light <= 6 && this.getTarget() == null && !this.isInWater() && !isDowned()
                && !this.isUsingItem() && ownerUuid != null) {
            offhandFromBag(s -> s.is(Items.TORCH));
        } else if (holding && light >= 10) {
            offhandFromBag(s -> s.has(DataComponents.BLOCKS_ATTACKS));
        }
    }

    // Đổi món tay trái với món đầu tiên trong túi khớp điều kiện; không có thì cất món tay trái vào ô trống.
    public void offhandFromBag(java.util.function.Predicate<ItemStack> match) {
        ItemStack off = this.getOffhandItem();
        int slot = -1;
        int empty = -1;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.getItem(i);
            if (slot < 0 && !stack.isEmpty() && match.test(stack)) {
                slot = i;
            }
            if (empty < 0 && stack.isEmpty()) {
                empty = i;
            }
        }
        if (slot < 0) {
            if (!off.is(Items.TORCH) || empty < 0) {
                return;
            }
            slot = empty; // không có khiên: cất đuốc, tay trái để trống
        }
        if (this.isUsingItem() && this.getUsedItemHand() == InteractionHand.OFF_HAND) {
            this.stopUsingItem();
        }
        this.setItemSlot(EquipmentSlot.OFFHAND, bag.getItem(slot));
        bag.setItem(slot, off);
        bag.setChanged();
    }

    public void pauseWork(int ticks) {
        workPauseTicks = Math.max(workPauseTicks, ticks);
    }

    // Đủ đồ đá: báo chủ một lần (hỏng đồ thì CompanionWorkGoal tự làm lại, xong lại báo).
    public void announceWorkDone() {
        if (!workDoneAnnounced) {
            workDoneAnnounced = true;
            tellOwner(Component.translatable("soulfellow.work.done"));
        }
    }

    // Đồ để chế công cụ (lúc đang làm việc) thì nhặt dù bình thường không nhặt: Khúc gỗ, Ván, Que, Đá cuội...
    public boolean wantsForWork(ItemStack stack) {
        if (com.tranquoc.soulfellow.ai.DeepFreeze.isIceBall(stack)) {
            return true; // 26.4: Quả cầu băng để ném
        }
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            if (addon.wantsItem(this, stack)) {
                return true; // đồ mod cài thêm cần (vd. nước uống của Soulfellow Extras)
            }
        }
        if (com.tranquoc.soulfellow.ai.CompanionBuildGoal.wantsForBuild(this, stack)) {
            return true; // Beta 2: đồ đang cần cho công trình (không cất vào rương, nhặt khi rơi)
        }
        if (com.tranquoc.soulfellow.ai.RolePlay.isBadge(stack) && com.tranquoc.soulfellow.ai.RolePlay.badgeSlot(this) < 0) {
            return true; // Beta 2: Huy hiệu nhân vật rơi ra thì nhặt lại (chỉ giữ một cái)
        }
        if (com.tranquoc.soulfellow.compat.RuneWork.wantsReagent(this, stack)
                || com.tranquoc.soulfellow.compat.RuneWork.runeOf(stack) != null
                && com.tranquoc.soulfellow.compat.RuneWork.wanted(this).contains(stack.getItem())) {
            return true; // Beta 2 (RPG Series): Rune và nguyên liệu làm Rune
        }
        if (stack.is(CompanionPickup.PICKY_STONES)) {
            return CompanionPickup.wantsPickyStone(this, stack); // Beta 2: đá khác Đá cuội chỉ giữ khi đang xây cần
        }
        if (CompanionProgression.wantsForKit(this, stack)) {
            return true; // Beta 2: Sợi chỉ làm Cung, Đá lửa + Lông vũ làm Mũi tên, đồ nâng Netherite
        }
        if ((profession == CompanionProfession.FARMER || farmSafeMode) && CompanionPickup.isFarmItem(stack)) {
            return true; // Nông dân / đang làm ruộng: nhặt hạt giống và nông sản vừa thu hoạch
        }
        if (profession == CompanionProfession.BEEKEEPER && (stack.is(Items.STRING) || stack.is(Items.HONEYCOMB)
                || stack.is(Items.GLASS_BOTTLE) || stack.is(Items.GLASS) || stack.is(Items.SHEARS)
                || stack.is(Items.CAMPFIRE) || stack.getItem() instanceof net.minecraft.world.item.DyeItem)) {
            return true; // Thợ nuôi ong giữ đồ làm nghề (Chỉ, Sáp ong, Chai thủy tinh, Kéo, Lửa trại, Thuốc nhuộm)
        }
        return workMode == WorkMode.WORK && isWorkMaterial(stack);
    }

    // Nguyên liệu làm việc chung (gỗ, đá, than, quặng, thỏi...): nhặt hết, nhưng về nhà chỉ giữ một ít, dư thì cất.
    private static boolean isWorkMaterial(ItemStack stack) {
        return (stack.is(ItemTags.LOGS) || stack.is(ItemTags.PLANKS)
                || stack.is(Items.STICK) || stack.is(ItemTags.STONE_TOOL_MATERIALS)
                || stack.is(ItemTags.STONE_CRAFTING_MATERIALS) || stack.is(Items.CRAFTING_TABLE)
                || stack.is(Items.FURNACE) || stack.is(Items.BLAST_FURNACE) || stack.is(Items.SMOOTH_STONE)
                || stack.is(Items.STONE) || stack.is(ItemTags.COALS) || stack.is(Items.RAW_COPPER)
                || stack.is(Items.RAW_IRON) || stack.is(Items.COPPER_INGOT) || stack.is(Items.IRON_INGOT)
                // quặng, thỏi ép thành khối cho đỡ chật túi
                || com.tranquoc.soulfellow.entity.CompanionProgression.COPPER_BLOCK.test(stack) || stack.is(Items.IRON_BLOCK) || stack.is(Items.RAW_COPPER_BLOCK)
                || stack.is(Items.RAW_IRON_BLOCK) || stack.is(Items.RAW_GOLD_BLOCK) || stack.is(Items.GOLD_BLOCK)
                || stack.is(Items.GOLD_INGOT) || stack.is(Items.COAL_BLOCK) || stack.is(Items.REDSTONE_BLOCK)
                || stack.is(Items.LAPIS_BLOCK) || stack.is(Items.DIAMOND_BLOCK) || stack.is(Items.EMERALD_BLOCK)
                || stack.is(ItemTags.SAPLINGS) // Chồi cây: làm nhiên liệu (không trồng lại)
                || stack.is(Items.TORCH) || stack.is(Items.CAMPFIRE)
                // quặng quý gặp lúc đào bậc thang: giữ cho chủ (lấy trong túi)
                || stack.is(Items.RAW_GOLD) || stack.is(Items.DIAMOND) || stack.is(Items.EMERALD)
                || stack.is(Items.LAPIS_LAZULI) || stack.is(Items.REDSTONE));
    }

    // Về nhà cất đồ: món này giữ lại bao nhiêu (phần dư cất vào rương). -1: giữ hết (đồ đang cần thật: đồ mod khác cần,
    // đồ cho công trình, đồ làm Cung / Mũi tên / Netherite, đồ của nghề) hoặc không phải nguyên liệu.
    public int storeKeep(ItemStack stack) {
        if (com.tranquoc.soulfellow.ai.DeepFreeze.isIceBall(stack)
                || com.tranquoc.soulfellow.ai.CompanionBuildGoal.wantsForBuild(this, stack)
                || CompanionProgression.wantsForKit(this, stack)
                || ((profession == CompanionProfession.FARMER || farmSafeMode) && CompanionPickup.isFarmItem(stack))) {
            return -1;
        }
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            if (addon.wantsItem(this, stack)) {
                return -1;
            }
        }
        int runeKeep = com.tranquoc.soulfellow.compat.RuneWork.storeKeep(this, stack);
        if (runeKeep != -2) {
            return runeKeep; // Beta 2 (RPG Series): giữ 32 Rune mình dùng, dư cất cho chủ; giữ nguyên liệu làm Rune
        }
        if (profession == CompanionProfession.BEEKEEPER && wantsForWork(stack) && !isWorkMaterial(stack)) {
            return -1;
        }
        if (stack.is(Items.WHEAT_SEEDS)) {
            return 0; // Hạt giống lúa mì: cất hết vào rương ở nhà, không mang theo
        }
        if (stack.is(Items.WHEAT)) {
            return 16; // để dành làm Bánh mì
        }
        if (stack.is(Items.HAY_BLOCK)) {
            return 2;
        }
        if (!isWorkMaterial(stack)) {
            return -1;
        }
        if (stack.is(Items.CRAFTING_TABLE) || stack.is(Items.FURNACE) || stack.is(Items.BLAST_FURNACE)
                || stack.is(Items.CAMPFIRE)) {
            return 1;
        }
        if (stack.is(Items.TORCH)) {
            return 64;
        }
        if (stack.is(ItemTags.LOGS) || stack.is(Items.STICK) || stack.is(ItemTags.SAPLINGS) || stack.is(Items.SMOOTH_STONE)
                || stack.is(Items.STONE) || stack.is(Items.RAW_COPPER) || stack.is(Items.RAW_IRON)
                || stack.is(Items.COPPER_INGOT) || stack.is(Items.IRON_INGOT)) {
            return 16; // đủ làm, sửa đồ dọc đường
        }
        if (stack.is(ItemTags.PLANKS) || stack.is(ItemTags.COALS)) {
            return 32;
        }
        if (stack.is(ItemTags.STONE_TOOL_MATERIALS) || stack.is(ItemTags.STONE_CRAFTING_MATERIALS)) {
            return 64; // Đá cuội: làm đồ, lót chân
        }
        return 0; // khối quặng, thỏi vàng, kim cương, ngọc lục bảo...: đem về cất cho chủ
    }

    private int toolCount() {
        int n = 0;
        java.util.List<ItemStack> items = new java.util.ArrayList<>();
        items.add(this.getMainHandItem());
        items.add(this.getOffhandItem());
        for (int i = 0; i < bag.getContainerSize(); i++) {
            items.add(bag.getItem(i));
        }
        for (ItemStack stack : items) {
            if (stack.is(ItemTags.AXES) || stack.is(ItemTags.PICKAXES)) {
                n++;
            }
        }
        return n;
    }

    // Mỗi giây: hỏi chủ sau khi gọi ra, chờ chủ đưa đồ hoặc hết giờ thì tự làm.
    private void tickWorkAsk() {
        if (workPauseTicks > 0) {
            workPauseTicks = Math.max(0, workPauseTicks - 20);
        }
        SoulfellowConfig.Work cfg = SoulfellowConfig.get().work;
        Player owner = getOwnerPlayer();
        if (!cfg.enabled || owner == null || owner.level() != this.level() || isImmobilized() || isQuarantined()) {
            return;
        }
        if (workMode == WorkMode.UNASKED) {
            if (this.distanceToSqr(owner) <= 16.0 * 16.0) {
                workMode = WorkMode.ASKED;
                askSecondsLeft = cfg.askSeconds;
                toolsAtAsk = toolCount();
                tellOwner(Component.translatable("soulfellow.work.ask", this.getDisplayName()));
            }
        } else if (workMode == WorkMode.ASKED) {
            if (toolCount() > toolsAtAsk) {
                setWorkMode(WorkMode.WORK);
                tellOwner(Component.translatable("soulfellow.work.start_tools"));
            } else if (--askSecondsLeft <= 0) {
                setWorkMode(WorkMode.WORK);
                tellOwner(Component.translatable(toolsAtAsk > 0 ? "soulfellow.work.start_tools" : "soulfellow.work.start_bare"));
            }
        }
    }

    // Đồ để làm Đệm (lúc đang cần) thì nhặt dù bình thường không nhặt.
    public boolean wantsForCamp(ItemStack stack) {
        return (wantsWool && (stack.is(ItemTags.WOOL) || stack.is(ItemTags.WOOL_SLABS) || stack.is(ItemTags.CUSHIONS)))
                || stack.is(Items.HAY_BLOCK) || stack.is(Items.WHEAT) // Bánh mì khi hết đồ ăn, Giường rơm
                || stack.is(Items.STRAW_BED)
                || (stack.is(Items.WHEAT_SEEDS) && CompanionCrafting.count(bag, s -> s.is(Items.WHEAT_SEEDS)) < 9) // tối đa 9, về nhà cất
                // Hoa, cây cỏ đập ra: giữ để trang trí / làm thuốc nhuộm sau này, chỉ khi túi còn nhiều chỗ.
                || (isPlantItem(stack) && BagKeeper.freeSlots(bag) >= PLANT_FREE_SLOTS);
    }

    private static final int PLANT_FREE_SLOTS = 9;

    // Vật phẩm là cây cỏ đặt xuống được (Hoa, Cỏ, Dương xỉ, Nấm...): khối tiếng cỏ, không che khuất, không phải lá, chồi cây.
    private static boolean isPlantItem(ItemStack stack) {
        if (!(stack.getItem() instanceof net.minecraft.world.item.BlockItem blockItem)) {
            return false;
        }
        net.minecraft.world.level.block.state.BlockState state = blockItem.getBlock().defaultBlockState();
        return com.tranquoc.soulfellow.mc.McSounds.isGrass(state) && !state.canOcclude()
                && !state.is(net.minecraft.tags.BlockTags.LEAVES) && !stack.is(ItemTags.SAPLINGS);
    }

    public CompanionMemories getMemories() { return memories; }

    public com.tranquoc.soulfellow.talk.CompanionTalk getTalk() { return talk; }

    // Ngày trong game (đồng hồ Thế giới chính), dùng cho kỷ niệm và trần hảo cảm.
    public long currentDay() {
        return this.level() instanceof ServerLevel serverLevel ? serverLevel.getOverworldClockTime() / 24000L : 0L;
    }

    public void remember(CompanionMemories.Kind kind, String arg) {
        if (ownerUuid != null && !this.level().isClientSide()) {
            memories.record(kind, currentDay(), arg);
        }
    }

    // Chủ bảo "cắm trại": có lửa sẵn thì ra ngồi; không thì tự dựng Lửa trại (lấy trong túi, hoặc tự làm
    // từ 3 Khúc gỗ, 3 Que, 1 Than / Than củi khi có Bàn chế tạo trong túi hoặc ở gần, như người chơi).
    public void startCamp() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        com.tranquoc.soulfellow.item.Handbook.unlock(this, com.tranquoc.soulfellow.item.Handbook.Book.TRAVEL);
        Player owner = getOwnerPlayer();
        if (owner == null) {
            return;
        }
        if (!isNightTime()) {
            tellOwner(Component.translatable("soulfellow.camp.reply.day"));
            return;
        }
        if (CompanionCampGoal.findLitCampfire(level, owner.blockPosition(), 8) != null) {
            this.command = Command.FOLLOW;
            tellOwner(Component.translatable("soulfellow.camp.reply.join"));
            return;
        }
        BlockPos spot = findCampSpot(level, owner);
        if (spot == null) {
            tellOwner(Component.translatable("soulfellow.camp.reply.no_spot"));
            return;
        }
        if (!takeCampfire(level)) {
            tellOwner(Component.translatable("soulfellow.camp.reply.no_materials"));
            return;
        }
        level.setBlock(spot, Blocks.CAMPFIRE.defaultBlockState()
                .setValue(CampfireBlock.FACING, Direction.fromYRot(owner.getYRot()).getOpposite()), 3);
        com.tranquoc.soulfellow.mc.McSounds.woodPlace(level, spot, SoundSource.BLOCKS, 1.0F, 0.9F);
        this.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
        this.getLookControl().setLookAt(spot.getX() + 0.5, spot.getY(), spot.getZ() + 0.5);
        this.campPos = spot;
        this.command = Command.FOLLOW;
        tellOwner(Component.translatable("soulfellow.camp.reply.placed"));
    }

    // Chỗ đặt lửa: trong 4 block quanh com, cách chủ 2–4 block, nền chắc, không có ai đứng.
    private BlockPos findCampSpot(ServerLevel level, Player owner) {
        BlockPos best = null;
        double bestDist = Double.MAX_VALUE;
        BlockPos center = this.blockPosition();
        for (BlockPos pos : BlockPos.betweenClosed(center.offset(-4, -1, -4), center.offset(4, 1, 4))) {
            double toOwner = pos.distSqr(owner.blockPosition());
            if (toOwner < 4.0 || toOwner > 16.0 || !CompanionCampGoal.standable(level, pos)
                    || !level.getBlockState(pos).canBeReplaced()
                    || !level.getEntities((Entity) null, new AABB(pos)).isEmpty()) {
                continue;
            }
            double d = pos.distSqr(center);
            if (d < bestDist) {
                bestDist = d;
                best = pos.immutable();
            }
        }
        return best;
    }

    // Lấy Lửa trại trong túi, hoặc tự làm nếu đủ nguyên liệu và có Bàn chế tạo.
    private boolean takeCampfire(ServerLevel level) {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (bag.getItem(i).is(Items.CAMPFIRE)) {
                bag.getItem(i).shrink(1);
                bag.setChanged();
                return true;
            }
        }
        boolean table = countInBag(s -> s.is(Items.CRAFTING_TABLE)) > 0;
        if (!table) {
            for (BlockPos pos : BlockPos.betweenClosed(this.blockPosition().offset(-5, -2, -5), this.blockPosition().offset(5, 2, 5))) {
                if (level.getBlockState(pos).is(Blocks.CRAFTING_TABLE)) {
                    table = true;
                    break;
                }
            }
        }
        java.util.function.Predicate<ItemStack> log = s -> s.is(ItemTags.LOGS_THAT_BURN);
        java.util.function.Predicate<ItemStack> stick = s -> s.is(Items.STICK);
        java.util.function.Predicate<ItemStack> coal = s -> s.is(Items.COAL) || s.is(Items.CHARCOAL);
        if (!table || countInBag(log) < 3 || countInBag(stick) < 3 || countInBag(coal) < 1) {
            return false;
        }
        takeFromBag(log, 3);
        takeFromBag(stick, 3);
        takeFromBag(coal, 1);
        return true;
    }

    private int countInBag(java.util.function.Predicate<ItemStack> match) {
        int count = 0;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (match.test(bag.getItem(i))) {
                count += bag.getItem(i).getCount();
            }
        }
        return count;
    }

    private void takeFromBag(java.util.function.Predicate<ItemStack> match, int amount) {
        for (int i = 0; i < bag.getContainerSize() && amount > 0; i++) {
            ItemStack stack = bag.getItem(i);
            if (match.test(stack)) {
                int take = Math.min(amount, stack.getCount());
                stack.shrink(take);
                amount -= take;
            }
        }
        bag.setChanged();
    }

    // Mỗi giây: Lửa trại com tự dựng thì dập (phá lấy lại Than củi như người chơi) khi trời sáng hoặc chủ đi khỏi.
    // Mỗi giây: các Đệm com tự đặt (của nó và Đệm đặt thêm cho chủ) thì thu lại vào túi (như người chơi đánh vỡ Đệm)
    // khi trời sáng hoặc chủ đi khỏi. Đang có người ngồi thì chờ; ở xa thì thôi.
    private void tickCampCushion(ServerLevel level) {
        if (campCushions.isEmpty()) {
            return;
        }
        Player owner = getOwnerPlayer();
        java.util.Iterator<UUID> it = campCushions.iterator();
        while (it.hasNext()) {
            if (!(level.getEntity(it.next()) instanceof net.minecraft.world.entity.decoration.Cushion cushion) || !cushion.isAlive()) {
                it.remove(); // bị phá / ở chỗ chưa tải
                continue;
            }
            boolean ownerLeft = owner == null || owner.level() != level || owner.distanceToSqr(cushion) > 12.0 * 12.0;
            if ((isNightTime() && !ownerLeft) || cushion.isVehicle()) {
                continue; // còn cắm trại, hoặc đang có người ngồi: lát nữa thu
            }
            if (this.distanceToSqr(cushion) <= 5.0 * 5.0) {
                this.getLookControl().setLookAt(cushion);
                this.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
                ItemStack item = cushion.getPickResult();
                com.tranquoc.soulfellow.mc.McSounds.woolBreak(level, cushion.getX(), cushion.getY(), cushion.getZ(), SoundSource.NEUTRAL, 1.0F, 1.0F);
                cushion.discard();
                CompanionCrafting.give(this, item);
            }
            it.remove();
        }
    }

    private void tickCamp(ServerLevel level) {
        // Đang ngồi Đệm mà không còn cắm trại (vừa vào lại thế giới, bị gọi đi...) thì đứng dậy.
        if (!campSeated && this.getVehicle() instanceof net.minecraft.world.entity.decoration.Cushion) {
            this.stopRiding();
        }
        tickCampCushion(level);
        if (campPos == null) {
            return;
        }
        if (!level.getBlockState(campPos).is(BlockTags.CAMPFIRES)) {
            campPos = null; // chủ đã phá / dập
            return;
        }
        Player owner = getOwnerPlayer();
        boolean ownerLeft = owner == null || owner.level() != level
                || owner.distanceToSqr(Vec3.atCenterOf(campPos)) > 12.0 * 12.0;
        if (isNightTime() && !ownerLeft) {
            return;
        }
        if (this.distanceToSqr(Vec3.atCenterOf(campPos)) <= 5.0 * 5.0) {
            this.getLookControl().setLookAt(campPos.getX() + 0.5, campPos.getY(), campPos.getZ() + 0.5);
            this.swing(InteractionHand.MAIN_HAND, SwingAnimation.DEFAULT, false);
            level.destroyBlock(campPos, true, this);
            tellOwner(Component.translatable("soulfellow.camp.packed"));
        }
        campPos = null; // ở xa thì thôi (không quay lại tìm)
    }

    // Chủ ném thuốc Hồi máu tức thì (thuốc ném / thuốc lưu lại) trúng lúc đang gục: dậy ngay.
    // Không tính: hồi máu do hiệu ứng Hồi phục, thuốc cho uống, thuốc người khác ném.
    @Override
    protected void tickEffects() {
        inEffectTick = true;
        try {
            super.tickEffects();
        } finally {
            inEffectTick = false;
        }
    }

    @Override
    public void heal(float amount) {
        if (downedState.isDowned() && !inEffectTick && !suppressSplashRevive && !this.level().isClientSide()
                && amount > 0.0F && ownerPotionNearby()) {
            downedState.onBeneficialSplash();
        }
        super.heal(amount);
    }

    // Có bình thuốc / đám mây thuốc của chủ ngay quanh mình (lúc thuốc vỡ, nó còn tồn tại trong tick đó).
    private boolean ownerPotionNearby() {
        Player owner = getOwnerPlayer();
        if (owner == null) {
            return false;
        }
        return !this.level().getEntities(this, this.getBoundingBox().inflate(4.5),
                e -> e instanceof TraceableEntity traceable && traceable.getOwner() == owner).isEmpty();
    }

    // Vật / người gây hiệu ứng có phải do chủ ném không.
    private boolean isFromOwner(Entity source) {
        Player owner = getOwnerPlayer();
        return owner != null && (source == owner
                || (source instanceof TraceableEntity traceable && traceable.getOwner() == owner));
    }

    // Áp hiệu ứng món ăn / thuốc uống mà không tính là "được chủ ném thuốc".
    void withoutSplashRevive(Runnable action) {
        suppressSplashRevive = true;
        try {
            action.run();
        } finally {
            suppressSplashRevive = false;
        }
    }

    // Máu về 0 mà không có Vật tổ bất tử: Companion có chủ thì gục ngã thay vì chết.
    @Override
    public void die(DamageSource source) {
        if (!this.level().isClientSide() && !allowRealDeath && !quarantined && ownerUuid != null
                && !downedState.isDowned() && !source.is(DamageTypeTags.BYPASSES_INVULNERABILITY)) {
            downedState.enter(source);
            return;
        }
        super.die(source);
    }

    // A4b: hết giờ chờ cứu — đồ rơi tại chỗ như chết, linh hồn (tên, tính cách, hảo cảm, đói...) về vòng tay.
    // Thực thể biến mất (không phải chết), sổ đăng ký giữ dữ liệu để hồi sinh ở Bàn tế.
    public void returnSoulToBracelet() {
        if (!(this.level() instanceof ServerLevel level)) {
            return;
        }
        this.setPose(Pose.STANDING);
        riseTicks = 0;
        this.stopUsingItem();
        this.dropEquipment(level); // đồ trên người + túi + đinh ba đang bay; Lời nguyền biến mất thì mất
        this.removeAllEffects();

        double x = this.getX();
        double y = this.getY();
        double z = this.getZ();
        level.sendParticles(ParticleTypes.SOUL, x, y + 0.8, z, 40, 0.3, 0.6, 0.3, 0.06);
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, x, y + 0.5, z, 15, 0.3, 0.3, 0.3, 0.02);
        this.playSound(SoundEvents.BEACON_DEACTIVATE, 1.0F, 1.2F);

        TagValueOutput output = TagValueOutput.createWithContext(ProblemReporter.DISCARDING, level.registryAccess());
        this.saveWithoutId(output);
        CompanionRegistry.get(level.getServer()).storeSoul(this, output.buildResult());

        Player owner = getOwnerPlayer();
        if (owner != null) {
            owner.sendSystemMessage(Component.translatable("soulfellow.soul.returned", this.getDisplayName(),
                    this.getBlockX(), this.getBlockY(), this.getBlockZ()));
            BondBraceletItem.updateSoulAppearance(owner, companionId, this.getDisplayName().getString(), true);
        }
        this.discard();
    }

    // A4c3: gọi về từ vòng sau khi linh hồn nghỉ xong (thực thể mới nạp từ dữ liệu linh hồn, chưa thêm vào thế giới).
    // Tay không, đầy máu, no 20, đời +1, hiện ra quỳ rồi đứng dậy như lần đầu gọi.
    public void reviveFromSoul() {
        downedState.clear();
        allowRealDeath = false;
        generation++;
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            this.setItemSlot(slot, ItemStack.EMPTY);
        }
        bag.clearContent();
        thrownTrident = ItemStack.EMPTY;
        thrownTridentEntity = null;
        this.removeAllEffects();
        this.clearFire();
        this.resetFallDistance();
        this.setPose(Pose.STANDING);
        this.setHealth(this.getMaxHealth());
        hunger.setFoodLevel(FoodConstants.MAX_FOOD);
        hunger.setSaturation(FoodConstants.START_SATURATION);
        eating = false;
        sheltered = false;
        command = Command.FOLLOW;
        playSummonAnimation();
    }

    // Hết giờ chờ cứu: chết thật như thường (đồ rơi tại chỗ).
    void dieForReal(DamageSource source) {
        allowRealDeath = true;
        this.setPose(Pose.STANDING);
        this.setHealth(0.0F);
        this.die(source);
    }

    // Đang gục: bị đánh chỉ mất thời gian chờ, không mất máu (trừ /kill, rơi khỏi thế giới).
    @Override
    public boolean hurtServer(ServerLevel level, DamageSource source, float damage) {
        if (downedState.isDowned()) {
            if (downedState.absorbHit(level, source)) {
                return false;
            }
            allowRealDeath = true;
        }
        return super.hurtServer(level, source, damage);
    }

    // Quái không nhắm vào Companion đang gục; con đang đánh cũng bỏ (Mob.getTarget kiểm tra điều này).
    @Override
    public boolean canBeSeenAsEnemy() {
        return !downedState.isDowned() && super.canBeSeenAsEnemy();
    }

    // Chủ ném thuốc có lợi trúng Companion đang gục: dậy ngay.
    @Override
    public boolean addEffect(MobEffectInstance effect, Entity source) {
        boolean added = super.addEffect(effect, source);
        if (source != null && !suppressSplashRevive && downedState.isDowned()
                && effect.getEffect().value().isBeneficial() && isFromOwner(source)) {
            downedState.onBeneficialSplash();
        }
        return added;
    }

    // Gục ngã (tư thế SITTING, vẽ là quỳ một chân): thấp hơn khi đứng.
    @Override
    protected EntityDimensions getDefaultDimensions(Pose pose) {
        if (pose == Pose.SITTING) {
            return EntityDimensions.scalable(0.6F, 1.5F).withEyeHeight(1.2F);
        }
        if (pose == Pose.SWIMMING) {
            return EntityDimensions.scalable(0.6F, 0.6F).withEyeHeight(0.4F); // bò, như người chơi
        }
        return super.getDefaultDimensions(pose);
    }

    // Trừ món người cứu dùng (kèm vỏ chai / bát trả lại) như khi cho mob ăn.
    void useItemOf(Player player, InteractionHand hand, ItemStack stack) {
        this.usePlayerItem(player, hand, stack);
    }

    // Goal giữ chỗ lúc gục: chặn mọi goal di chuyển / nhìn / nhảy khác.
    private static class DownedGoal extends Goal {
        private final SoulfellowEntity companion;

        DownedGoal(SoulfellowEntity companion) {
            this.companion = companion;
            this.setFlags(EnumSet.of(Goal.Flag.MOVE, Goal.Flag.LOOK, Goal.Flag.JUMP));
        }

        @Override
        public boolean canUse() {
            return companion.isImmobilized();
        }

        @Override
        public boolean requiresUpdateEveryTick() {
            return true;
        }

        @Override
        public void tick() {
            companion.getNavigation().stop();
        }
    }

    // ---------- A5d: dữ liệu HUD ----------

    // Gửi xuống client những gì HUD cần; game chỉ gửi gói khi giá trị thực sự đổi.
    private void syncHudData() {
        this.entityData.set(DATA_OWNER_HASH, ownerUuid == null ? 0 : ownerUuid.hashCode());
        this.entityData.set(DATA_FOOD, hunger.getFoodLevel());
        int[] slots = new int[HUD_SLOTS];
        java.util.Arrays.fill(slots, Integer.MIN_VALUE);
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            addon.syncHud(this, slots);
        }
        for (int i = 0; i < HUD_SLOTS; i++) {
            this.entityData.set(DATA_ADDON_HUD[i], slots[i]);
        }
        this.entityData.set(DATA_ABSORPTION, this.getAbsorptionAmount());
        int status = (eating ? STATUS_EATING : 0) | (sheltered ? STATUS_SHELTERED : 0)
                | (command == Command.STAY ? STATUS_STAYING : 0) | (downedState.isDowned() ? STATUS_DOWNED : 0)
                | (riseTicks > 0 && riseKind != RiseKind.REVIVE ? STATUS_SUMMONING : 0)
                | (riseTicks > 0 && riseKind == RiseKind.SUMMON ? STATUS_SLOW_RISE : 0)
                | (resting ? STATUS_RESTING : 0);
        this.entityData.set(DATA_STATUS, (byte) status);
        this.entityData.set(DATA_DOWNED_SECONDS, downedState.isDowned() ? downedState.secondsLeft() : 0);
    }

    // Dùng ở client: Companion này có phải của người chơi đó không.
    public boolean isOwnedByClient(UUID playerUuid) {
        int hash = this.entityData.get(DATA_OWNER_HASH);
        return hash != 0 && hash == playerUuid.hashCode();
    }

    public int getSyncedFood() { return this.entityData.get(DATA_FOOD); }
    // Ô HUD của mod cài thêm (Integer.MIN_VALUE = không có).
    public int getAddonHud(int slot) { return this.entityData.get(DATA_ADDON_HUD[slot]); }
    public int getSyncedDownedSeconds() { return this.entityData.get(DATA_DOWNED_SECONDS); }
    public float getSyncedAbsorption() { return this.entityData.get(DATA_ABSORPTION); }
    public boolean hasStatus(int flag) { return (this.entityData.get(DATA_STATUS) & flag) != 0; }

    // ---------- A5c: nhặt đồ, kinh nghiệm, tự mặc giáp ----------

    // Như người chơi chạm vào vật phẩm (vùng 1 block ngang, 0.5 dọc), chờ hết thời gian chờ nhặt.
    // Chỉ nhặt đồ cần thiết (CompanionPickup); túi đầy phần nào thì để lại phần đó.
    public void rememberDropped(UUID itemId) {
        droppedByMe.addLast(itemId);
        while (droppedByMe.size() > 64) { // đủ nhớ cả túi đồ thừa vừa đưa chủ (27 ô)
            droppedByMe.removeFirst();
        }
    }

    public boolean didDrop(UUID itemId) {
        return droppedByMe.contains(itemId);
    }

    private void pickUpNearbyItems(ServerLevel level) {
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, this.getBoundingBox().inflate(1.0, 0.5, 1.0))) {
            ItemStack stack = entity.getItem();
            boolean gift = isGiftFromOwner(entity);
            if (entity.isRemoved() || stack.isEmpty() || entity.hasPickUpDelay() || didDrop(entity.getUUID())
                    || !(gift || CompanionPickup.wantsToPickUp(stack) || wantsForCamp(stack) || wantsForWork(stack))
                    || CompanionPickup.isInHazard(entity, true)) { // đã trong tầm tay: đồ trên Lửa trại vẫn lấy được
                continue;
            }
            ItemStack received = stack.copy();
            int before = stack.getCount();
            ItemStack left = bag.addItem(stack.copy());
            int taken = before - left.getCount();
            if (taken <= 0) {
                continue;
            }
            this.take(entity, taken);
            this.onItemPickup(entity);
            if (gift) {
                receiveGift(received);
            }
            stack.shrink(taken);
            if (stack.isEmpty()) {
                entity.discard();
            } else {
                entity.setItem(stack.copy()); // bản sao để client cập nhật số lượng còn lại
            }
        }
    }

    // Như mod Clumps: chạm vào là hút hết ngay mọi cục kinh nghiệm quanh mình (kể cả cục gộp nhiều cục),
    // không phải chờ từng cục. Tổng kinh nghiệm sửa đồ Hàn gắn của Companion trước, phần dư chuyển cho chủ.
    // Chủ không ở cùng thế giới thì không nhặt (để lại cho người chơi).
    private void collectExperience(ServerLevel level) {
        Player owner = getOwnerPlayer();
        if (owner == null) {
            return;
        }
        // Kinh nghiệm của rồng (đảo chính End) để chủ nhặt hết.
        if (com.tranquoc.soulfellow.ai.DragonFight.nearDragonPodium(level, this.position())) {
            return;
        }
        int total = 0;
        for (ExperienceOrb orb : level.getEntitiesOfClass(ExperienceOrb.class, this.getBoundingBox().inflate(1.0, 0.5, 1.0))) {
            if (orb.isRemoved()) {
                continue;
            }
            int count = Math.max(1, ((ExperienceOrbAccessor) orb).soulfellow$getCount());
            total += orb.getValue() * count;
            this.take(orb, count);
            orb.discard();
        }
        if (total <= 0) {
            return;
        }
        int remaining = repairWithExperience(level, total);
        if (remaining > 0) {
            owner.giveExperiencePoints(remaining);
        }
    }

    // Chép ExperienceOrb.repairPlayerItems (26.3), áp cho đồ Companion đang mặc / cầm.
    private int repairWithExperience(ServerLevel level, int amount) {
        java.util.Optional<net.minecraft.world.item.enchantment.EnchantedItemInUse> selected =
                EnchantmentHelper.getRandomItemWith(EnchantmentEffectComponents.REPAIR_WITH_XP, this, ItemStack::isDamaged);
        if (selected.isEmpty()) {
            return amount;
        }
        ItemStack stack = selected.get().itemStack();
        int toRepairFromXp = EnchantmentHelper.modifyDurabilityToRepairFromXp(level, stack, amount);
        int repair = Math.min(toRepairFromXp, stack.getDamageValue());
        stack.setDamageValue(stack.getDamageValue() - repair);
        if (repair > 0) {
            int remaining = amount - repair * amount / toRepairFromXp;
            if (remaining > 0) {
                return repairWithExperience(level, remaining);
            }
        }
        return 0;
    }

    // A6c: ở Nether luôn mặc ít nhất một món "an toàn với Piglin": giáp vàng, hoặc giáp bất kỳ có trim vàng.
    private static final List<Item> GOLD_ARMOR = List.of(
            Items.GOLDEN_HELMET, Items.GOLDEN_CHESTPLATE, Items.GOLDEN_LEGGINGS, Items.GOLDEN_BOOTS);
    private static final EquipmentSlot[] ARMOR_SLOTS = {
            EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET};

    // Tự mặc giáp tốt hơn trong túi (so như mob: điểm giáp, độ cứng, rồi phù phép / độ bền), giáp cũ cất vào túi.
    // Không cởi đồ dính Lời nguyền trói buộc, không tự mặc đồ có lời nguyền đó. Tay phụ trống thì cầm khiên.
    public void autoEquip() {
        autoEquip(this.level().dimension() == Level.NETHER);
    }

    public void autoEquip(boolean inNether) {
        boolean cold = !inNether && com.tranquoc.soulfellow.ai.DeepFreeze.coldPlace(this);
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            ItemStack current = this.getItemBySlot(slot);
            if (EnchantmentHelper.has(current, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
                continue;
            }
            // Ở Nether: món an toàn với Piglin duy nhất đang mặc thì giữ nguyên.
            if (inNether && isPiglinSafe(current) && wornGoldCount() == 1) {
                continue;
            }
            // Chỗ lạnh (26.4: Đóng băng, Frostbite): món đồ da duy nhất đang mặc thì giữ nguyên.
            if (cold && isFreezeSafe(current) && wornFreezeSafeCount() == 1) {
                continue;
            }
            int bestSlot = -1;
            ItemStack best = current;
            for (int i = 0; i < bag.getContainerSize(); i++) {
                ItemStack candidate = bag.getItem(i);
                if (candidate.isEmpty() || !CompanionPickup.isArmor(candidate) || !this.isEquippableInSlot(candidate, slot)
                        || EnchantmentHelper.has(candidate, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
                    continue;
                }
                if (betterArmor(candidate, best, slot)) {
                    bestSlot = i;
                    best = candidate;
                }
            }
            if (bestSlot >= 0) {
                bag.setItem(bestSlot, current);
                this.setItemSlot(slot, best);
            }
        }
        if (inNether && wornGoldCount() == 0) {
            equipCheapestGold();
        }
        if (cold && wornFreezeSafeCount() == 0) {
            craftLeatherBootsIfNeeded();
            equipCheapest(SoulfellowEntity::isFreezeSafe);
        }
        if (this.getOffhandItem().isEmpty()) {
            for (int i = 0; i < bag.getContainerSize(); i++) {
                ItemStack candidate = bag.getItem(i);
                if (candidate.has(DataComponents.BLOCKS_ATTACKS)) {
                    this.setItemSlot(EquipmentSlot.OFFHAND, candidate);
                    bag.setItem(i, ItemStack.EMPTY);
                    break;
                }
            }
        }
    }

    // Beta 1: ủng có Rơi nhẹ được ưu tiên: mỗi cấp tính như 0,5 điểm giáp. Ô khác so như mob thường.
    // Beta 1 (dưới nước): đang lặn thì Mũ rùa, mũ Hô hấp / Thủy chiến, ủng Lướt nước sâu được cộng điểm (UnderwaterGear).
    private boolean betterArmor(ItemStack candidate, ItemStack current, EquipmentSlot slot) {
        // Beta 2: nghề chiến đấu: Pháp sư / Thầy tu ưu tiên giáp tăng sức mạnh phép, Cung thủ giáp tăng sát thương
        // tầm xa (mỗi thuộc tính như 3 điểm giáp).
        double cb = classBonus(candidate);
        double kb = current.isEmpty() ? 0.0 : classBonus(current);
        if (Math.abs(cb - kb) > 1.0E-3) {
            double c = armorValue(candidate, slot) + gearBonus(candidate, slot) + cb;
            double b = current.isEmpty() ? -1.0 : armorValue(current, slot) + gearBonus(current, slot) + kb;
            if (Math.abs(c - b) > 1.0E-3) {
                return c > b;
            }
        }
        // Trimlight: giáp ngang nhau, phù phép ngang nhau thì chọn món có trang trí, nhất là món hợp bộ đang mặc.
        double ct = com.tranquoc.soulfellow.compat.TrimlightCompat.setBonus(this, candidate, slot);
        double bt = com.tranquoc.soulfellow.compat.TrimlightCompat.setBonus(this, current, slot);
        if (ct != bt && enchantLevels(candidate) == enchantLevels(current)) {
            double c = armorValue(candidate, slot) + gearBonus(candidate, slot) + ct;
            double b = current.isEmpty() ? -1.0 : armorValue(current, slot) + gearBonus(current, slot) + bt;
            if (Math.abs(c - b) > 1.0E-3) {
                return c > b;
            }
        }
        if (slot == EquipmentSlot.FEET || slot == EquipmentSlot.HEAD) {
            double c = armorValue(candidate, slot) + gearBonus(candidate, slot);
            double b = current.isEmpty() ? -1.0 : armorValue(current, slot) + gearBonus(current, slot);
            if (Math.abs(c - b) > 1.0E-3) {
                return c > b;
            }
        }
        return this.canReplaceCurrentItem(candidate, current, slot);
    }

    private static int enchantLevels(ItemStack stack) {
        int total = 0;
        for (var entry : stack.getEnchantments().entrySet()) {
            total += entry.getIntValue();
        }
        return total;
    }

    private double classBonus(ItemStack stack) {
        return switch (combatClass) {
            case MAGE, PRIEST -> 3.0 * com.tranquoc.soulfellow.compat.SpellCompat.spellPowerBonuses(stack);
            case ARCHER -> 3.0 * com.tranquoc.soulfellow.compat.SpellCompat.rangedBonuses(stack);
            case ROGUE -> 3.0 * com.tranquoc.soulfellow.compat.SpellCompat.critBonuses(stack);
            case PALADIN -> 1.5 * com.tranquoc.soulfellow.compat.SpellCompat.spellPowerBonuses(stack);
            default -> 0.0;
        };
    }

    private double gearBonus(ItemStack stack, EquipmentSlot slot) {
        double bonus = getUnderwaterGear().waterBonus(stack, slot);
        return slot == EquipmentSlot.FEET ? bonus + 0.5 * featherFalling(stack) : bonus;
    }

    private com.tranquoc.soulfellow.ai.UnderwaterGear underwaterGear;

    public com.tranquoc.soulfellow.ai.UnderwaterGear getUnderwaterGear() {
        if (underwaterGear == null) {
            underwaterGear = new com.tranquoc.soulfellow.ai.UnderwaterGear(this);
        }
        return underwaterGear;
    }

    private int featherFalling(ItemStack stack) {
        return stack.isEmpty() ? 0 : com.tranquoc.soulfellow.ai.RangedCombat.enchantLevel(this.level(), stack,
                net.minecraft.world.item.enchantment.Enchantments.FEATHER_FALLING);
    }

    private static boolean isPiglinSafe(ItemStack stack) {
        if (GOLD_ARMOR.contains(stack.getItem())) {
            return true;
        }
        ArmorTrim trim = stack.get(DataComponents.TRIM);
        return trim != null && trim.material().is(TrimMaterials.GOLD);
    }

    private int wornGoldCount() {
        int count = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (isPiglinSafe(this.getItemBySlot(slot))) {
                count++;
            }
        }
        return count;
    }

    // Mặc món an toàn với Piglin trong túi vào ô mất ít điểm giáp nhất; món cũ cất vào túi.
    // Đồ da (thẻ freeze_immune_wearables của game): mặc một món là không bị đóng băng (Tuyết bột, hiệu ứng Đóng băng).
    private static boolean isFreezeSafe(ItemStack stack) {
        return !stack.isEmpty() && stack.is(net.minecraft.tags.ItemTags.FREEZE_IMMUNE_WEARABLES);
    }

    private int wornFreezeSafeCount() {
        int count = 0;
        for (EquipmentSlot slot : ARMOR_SLOTS) {
            if (isFreezeSafe(this.getItemBySlot(slot))) {
                count++;
            }
        }
        return count;
    }

    // Chưa có món đồ da nào mà túi có 4 Da: làm Ủng da (như người chơi, 4 Da).
    private void craftLeatherBootsIfNeeded() {
        for (int i = 0; i < bag.getContainerSize(); i++) {
            if (isFreezeSafe(bag.getItem(i)) && CompanionPickup.isArmor(bag.getItem(i))) {
                return;
            }
        }
        if (CompanionCrafting.take(bag, s -> s.is(Items.LEATHER), 4)) {
            CompanionCrafting.give(this, new ItemStack(Items.LEATHER_BOOTS));
            tellOwner(Component.translatable("soulfellow.freeze.leather_crafted"));
        }
    }

    // Đổi sang món khớp `match` mất ít giáp nhất.
    private void equipCheapest(java.util.function.Predicate<ItemStack> match) {
        int bestBagSlot = -1;
        EquipmentSlot bestSlot = null;
        double bestLoss = Double.MAX_VALUE;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack candidate = bag.getItem(i);
            if (!match.test(candidate) || !CompanionPickup.isArmor(candidate)) {
                continue;
            }
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack current = this.getItemBySlot(slot);
                if (!this.isEquippableInSlot(candidate, slot)
                        || EnchantmentHelper.has(current, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)
                        || (this.level().dimension() == Level.NETHER && isPiglinSafe(current))) {
                    continue;
                }
                double loss = armorValue(current, slot) - armorValue(candidate, slot);
                if (loss < bestLoss) {
                    bestLoss = loss;
                    bestBagSlot = i;
                    bestSlot = slot;
                }
            }
        }
        if (bestBagSlot >= 0) {
            ItemStack picked = bag.getItem(bestBagSlot);
            bag.setItem(bestBagSlot, this.getItemBySlot(bestSlot));
            this.setItemSlot(bestSlot, picked);
        }
    }

    private void equipCheapestGold() {
        int bestBagSlot = -1;
        EquipmentSlot bestSlot = null;
        double bestLoss = Double.MAX_VALUE;
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack candidate = bag.getItem(i);
            if (!isPiglinSafe(candidate) || !CompanionPickup.isArmor(candidate)) {
                continue;
            }
            for (EquipmentSlot slot : ARMOR_SLOTS) {
                ItemStack current = this.getItemBySlot(slot);
                if (!this.isEquippableInSlot(candidate, slot)
                        || EnchantmentHelper.has(current, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
                    continue;
                }
                double loss = armorValue(current, slot) - armorValue(candidate, slot);
                if (loss < bestLoss) {
                    bestLoss = loss;
                    bestBagSlot = i;
                    bestSlot = slot;
                }
            }
        }
        if (bestBagSlot >= 0) {
            ItemStack gold = bag.getItem(bestBagSlot);
            bag.setItem(bestBagSlot, this.getItemBySlot(bestSlot));
            this.setItemSlot(bestSlot, gold);
        }
    }

    private static double armorValue(ItemStack stack, EquipmentSlot slot) {
        ItemAttributeModifiers modifiers = stack.getOrDefault(DataComponents.ATTRIBUTE_MODIFIERS, ItemAttributeModifiers.EMPTY);
        return modifiers.compute(Attributes.ARMOR, 0.0, slot) + modifiers.compute(Attributes.ARMOR_TOUGHNESS, 0.0, slot);
    }

    // Mob thường không mòn giáp; Companion thì có, giống Player.
    @Override
    public void hurtArmor(DamageSource damageSource, float damage) {
        this.doHurtEquipment(damageSource, damage,
                EquipmentSlot.FEET, EquipmentSlot.LEGS, EquipmentSlot.CHEST, EquipmentSlot.HEAD);
    }

    @Override
    public void hurtHelmet(DamageSource damageSource, float damage) {
        this.doHurtEquipment(damageSource, damage, EquipmentSlot.HEAD);
    }

    // A1f: bị rìu đánh trúng khi đang đỡ thì khiên bị vô hiệu, như người chơi.
    @Override
    protected void blockUsingItem(ServerLevel level, LivingEntity attacker, DamageSource source, float damage, boolean fullyBlocked) {
        super.blockUsingItem(level, attacker, source, damage, fullyBlocked);
        float seconds = attacker.getSecondsToDisableBlocking();
        if (seconds > 0.0F) {
            shieldControl.disable((int) (seconds * 20.0F));
            this.playSound(SoundEvents.SHIELD_BREAK.value(), 0.8F, 0.8F + this.random.nextFloat() * 0.4F);
        }
    }

    // A1f: game chỉ trừ độ bền khiên cho người chơi; Companion tự trừ theo cùng công thức.
    // (Gọi từ McPathfinderMob.applyItemBlocking, chữ ký hàm đó khác nhau giữa các bản Minecraft.)
    @Override
    protected void afterItemBlocking(ItemStack shield, int damageBefore, float blocked) {
        if (shield != null && !shield.isEmpty() && blocked >= 3.0F && shield.getDamageValue() == damageBefore) {
            shield.hurtAndBreak(1 + Mth.floor(blocked), this, this.getUsedItemHand());
        }
        if (blocked > 0.0F) {
            shieldControl.onBlocked();
            if (coverGoal != null && coverGoal.threat() != null) {
                gainTeamwork(1.0F); // Beta 1: đỡ đòn thay chủ
            }
        }
    }

    // Chết thật thì rơi toàn bộ đồ trên người và trong túi, như người chơi.
    // Đồ có Curse of Vanishing thì biến mất.
    @Override
    protected void dropEquipment(ServerLevel level) {
        super.dropEquipment(level);
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack stack = this.getItemBySlot(slot);
            if (!stack.isEmpty()) {
                if (!EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
                    this.spawnAtLocation(level, stack);
                }
                this.setItemSlot(slot, ItemStack.EMPTY);
            }
        }
        if (!thrownTrident.isEmpty()) {
            this.spawnAtLocation(level, thrownTrident);
            thrownTrident = ItemStack.EMPTY;
        }
        for (int i = 0; i < bag.getContainerSize(); i++) {
            ItemStack stack = bag.removeItemNoUpdate(i);
            if (!stack.isEmpty() && !EnchantmentHelper.has(stack, EnchantmentEffectComponents.PREVENT_EQUIPMENT_DROP)) {
                this.spawnAtLocation(level, stack);
            }
        }
    }

    private void updateUseItemSlowdown() {
        AttributeInstance speed = this.getAttribute(Attributes.MOVEMENT_SPEED);
        if (speed == null) {
            return;
        }
        // Lao giáo thì không bị chậm (cần tốc độ để gây sát thương).
        boolean slow = this.isUsingItem() && !this.isPassenger()
                && !this.getUseItem().has(DataComponents.KINETIC_WEAPON);
        boolean applied = speed.getModifier(USING_ITEM_SLOW_ID) != null;
        if (slow && !applied) {
            speed.addTransientModifier(USING_ITEM_SLOW);
        } else if (!slow && applied) {
            speed.removeModifier(USING_ITEM_SLOW_ID);
        }
    }

    // A2: nỏ của game hỏi "người bắn" lấy đạn ở đâu khi nạp; Companion lấy từ tay phụ rồi túi.
    @Override
    public ItemStack getProjectile(ItemStack heldWeapon) {
        return RangedCombat.findAmmo(this, heldWeapon);
    }

    // ---------- A2c: đinh ba ----------

    public boolean hasThrownTrident() {
        return !thrownTrident.isEmpty();
    }

    public ThrownTrident getThrownTridentEntity() {
        return thrownTridentEntity;
    }

    public void onTridentThrown(ThrownTrident entity, ItemStack copy) {
        this.thrownTridentEntity = entity;
        this.thrownTrident = copy;
        this.thrownTridentTicks = 0;
    }

    private void tickThrownTrident() {
        if (thrownTrident.isEmpty()) {
            return;
        }
        thrownTridentTicks++;
        if (thrownTridentEntity != null && !thrownTridentEntity.isRemoved() && thrownTridentTicks < THROWN_TRIDENT_TIMEOUT) {
            return;
        }
        if (thrownTridentEntity != null && !thrownTridentEntity.isRemoved()) {
            thrownTridentEntity.discard(); // kẹt quá lâu: thu về luôn
        }
        // Về tay chính nếu trống, không thì vào túi, đầy túi thì rơi dưới chân.
        ItemStack back = thrownTrident;
        thrownTrident = ItemStack.EMPTY;
        thrownTridentEntity = null;
        if (this.getMainHandItem().isEmpty()) {
            this.setItemSlot(EquipmentSlot.MAINHAND, back);
        } else {
            ItemStack left = bag.addItem(back);
            if (!left.isEmpty() && this.level() instanceof ServerLevel level) {
                this.spawnAtLocation(level, left);
            }
        }
    }

    // Riptide: bật trạng thái xoáy như người chơi (LivingEntity tự kiểm tra va chạm mỗi tick).
    public void startRiptide(int ticks, float damage, ItemStack weapon) {
        this.autoSpinAttackTicks = ticks;
        this.autoSpinAttackDmg = damage;
        this.autoSpinAttackItemStack = weapon;
        this.setLivingEntityFlag(4, true);
    }

    // Xoáy trúng ai: chỉ gây sát thương cho kẻ địch hợp lệ, không bao giờ cho phe mình.
    @Override
    protected void doAutoAttackOnTouch(LivingEntity target) {
        if (!(this.level() instanceof ServerLevel level) || !CompanionTargetRules.isValidTarget(this, target)) {
            return;
        }
        ItemStack weapon = this.autoSpinAttackItemStack != null ? this.autoSpinAttackItemStack : this.getMainHandItem();
        DamageSource source = weapon.getDamageSource(this);
        float damage = EnchantmentHelper.modifyDamage(level, weapon, target, source, this.autoSpinAttackDmg);
        if (target.hurtServer(level, source, damage)) {
            EnchantmentHelper.doPostAttackEffects(level, target, source);
            target.knockback(0.5, this.getX() - target.getX(), this.getZ() - target.getZ(), source, damage);
        }
    }

    public ShieldControl getShieldControl() { return shieldControl; }
    public com.tranquoc.soulfellow.ai.CompanionClutch getClutch() { return clutch; }
    public com.tranquoc.soulfellow.ai.TotemControl getTotemControl() { return totemControl; }
    public net.minecraft.core.GlobalPos getHome() { return home; }
    public void setHome(net.minecraft.core.GlobalPos home) { this.home = home; }
    public net.minecraft.core.GlobalPos getHomeRejected() { return homeRejected; }
    public void setHomeRejected(net.minecraft.core.GlobalPos rejected) { this.homeRejected = rejected; }
    public BlockPos getHomeBed() { return homeBed; }
    public void setHomeBed(BlockPos bed) { this.homeBed = bed; }
    public boolean isAtHome() { return com.tranquoc.soulfellow.ai.CompanionHome.isAtHome(this); }
    public CompanionProfession getProfession() { return profession; }
    public boolean isProfessionManual() { return professionManual; }
    public void setProfession(CompanionProfession profession, boolean manual) {
        this.profession = profession;
        this.professionManual = manual;
        if (profession != CompanionProfession.NONE && this.tickCount > 20) {
            com.tranquoc.soulfellow.item.Handbook.unlock(this, profession == CompanionProfession.FARMER
                    ? com.tranquoc.soulfellow.item.Handbook.Book.FARM : com.tranquoc.soulfellow.item.Handbook.Book.WORK);
            if (profession == CompanionProfession.FARMER) {
                com.tranquoc.soulfellow.item.CropAlmanac.unlock(this);
            }
        }
    }
    public BlockPos getJobSite() { return jobSite; }
    // Nghề ghi cạnh tên khi ở nhà (thay vai trò đi xa); null nếu không có.
    public String getShownTitleKey() {
        // Beta 2: có Huy hiệu nhân vật thì ghi nghề theo Huy hiệu (Pháp sư, Thầy tu...) thay cho vai trò.
        int c = this.entityData.get(DATA_CLASS);
        if (c > 0 && c < CombatClass.values().length) {
            return CombatClass.values()[c].key();
        }
        int p = this.entityData.get(DATA_PROFESSION);
        if (p > 0 && p < CompanionProfession.values().length) {
            return "soulfellow.profession." + CompanionProfession.values()[p].key();
        }
        CompanionRole shown = getShownRole();
        return shown == CompanionRole.NONE ? null : shown.key();
    }
    public net.minecraft.core.GlobalPos getOwnerDeathPos() { return ownerDeathPos; }
    public void setOwnerDeathPos(net.minecraft.core.GlobalPos pos) { this.ownerDeathPos = pos; }
    public long getOwnerDeathTime() { return ownerDeathTime; }
    public long getPartyDay() { return partyDay; }
    public void setPartyDay(long day) { this.partyDay = day; }
    public int getPartyPending() { return partyPending; }
    public void setPartyPending(int pending) { this.partyPending = pending; }
    public void setOwnerDeathTime(long time) { this.ownerDeathTime = time; }
    public java.util.List<ItemStack> getOwnerStash() { return ownerStash; }
    public void stashOwnerItem(ItemStack stack) {
        for (ItemStack in : ownerStash) {
            if (ItemStack.isSameItemSameComponents(in, stack) && in.getCount() < in.getMaxStackSize()) {
                int move = Math.min(stack.getCount(), in.getMaxStackSize() - in.getCount());
                in.grow(move);
                stack.shrink(move);
            }
        }
        if (!stack.isEmpty()) {
            ownerStash.add(stack);
        }
    }
    public void setJobSite(BlockPos site) { this.jobSite = site; }
    public WeaponSwitcher getWeaponSwitcher() { return weaponSwitcher; }

    @Override
    public void onEquippedItemBroken(ItemStack brokenItem, EquipmentSlot inSlot) {
        super.onEquippedItemBroken(brokenItem, inSlot);
        lowDurabilityWarned.remove(inSlot);
        tellOwner(Component.translatable("soulfellow.chat.item_broke", brokenItem.getHoverName()));
    }

    // Còn dưới 10% độ bền thì báo chủ một lần cho mỗi món.
    private void checkLowDurability() {
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack stack = this.getItemBySlot(slot);
            boolean low = stack.isDamageableItem()
                    && stack.getMaxDamage() - stack.getDamageValue() <= Math.max(1, stack.getMaxDamage() / 10);
            if (low && lowDurabilityWarned.add(slot)) {
                tellOwner(Component.translatable("soulfellow.chat.low_durability", stack.getHoverName()));
            } else if (!low) {
                lowDurabilityWarned.remove(slot);
            }
        }
    }

    // Com nói với chủ trong khung chat, dạng <Tên> câu nói.
    public void tellOwner(Component text) {
        if (muteTell) {
            return;
        }
        Player owner = getOwnerPlayer();
        if (owner != null) {
            // Câu nói tiếng Việt điền đại từ theo cách xưng hô hiện tại (tôi/mình/tớ/em... – bạn/cậu/anh...).
            owner.sendSystemMessage(Component.translatable("soulfellow.chat.say", this.getDisplayName(),
                    com.tranquoc.soulfellow.talk.CompanionAddress.personalize(this, text)));
        }
    }

    public void runMuted(Runnable action) {
        muteTell = true;
        try {
            action.run();
        } finally {
            muteTell = false;
        }
    }

    // A3i: nhảy xuống được bao cao. Như người chơi biết lượng sức:
    // - bình thường: chỉ nhảy độ cao không mất máu;
    // - đang đánh nhau hoặc chủ đang ở dưới: chấp nhận mất máu, nhưng tiếp đất còn ít nhất 3 tim.
    // Khoảng trống ra ngoài thế giới không có nền nên tìm đường tự chặn.
    // A8d: có thang dây / dây leo / giàn giáo gần đó (và không đang đánh nhau) thì không nhảy xuống:
    // chỉ bước xuống 1 khối, chỗ cao hơn thì để CompanionClimbGoal leo xuống.
    private static final int LADDER_SCAN_RADIUS = 10;
    private int ladderScanTick = -100;
    private boolean ladderNearby;

    public boolean hasClimbableNearby() {
        if (this.tickCount - ladderScanTick >= 20) {
            ladderScanTick = this.tickCount;
            ladderNearby = false;
            BlockPos base = this.blockPosition();
            scan:
            for (int dx = -LADDER_SCAN_RADIUS; dx <= LADDER_SCAN_RADIUS; dx++) {
                for (int dz = -LADDER_SCAN_RADIUS; dz <= LADDER_SCAN_RADIUS; dz++) {
                    for (int dy = -2; dy <= 2; dy++) {
                        if (this.level().getBlockState(base.offset(dx, dy, dz)).is(BlockTags.CLIMBABLE)) {
                            ladderNearby = true;
                            break scan;
                        }
                    }
                }
            }
        }
        return ladderNearby;
    }

    @Override
    public int getMaxFallDistance() {
        if (this.getTarget() == null && hasClimbableNearby()) {
            return 1;
        }
        return this.getComfortableFallDistance(fallDamageAllowance());
    }

    // Beta 1: lượng máu chấp nhận mất khi nhảy xuống (dùng chung cho tìm đường qua chỗ đáp mềm, FallSafety).
    public float fallDamageAllowance() {
        Player owner = getOwnerPlayer();
        boolean needsToDrop = this.getTarget() != null || (owner != null && owner.getY() < this.getY() - 3.0);
        return needsToDrop ? Math.max(0.0F, this.getHealth() - 6.0F) : 0.0F;
    }

    // Beta 1: bị Cầu gió hất lên thì như người chơi (ServerPlayer.onExplosionHit): chỉ tính sát thương rơi
    // phần thấp hơn chỗ bị hất, nên ném Cầu gió xuống chân lúc rơi là cách chống rơi.
    @Override
    public void onExplosionHit(final Entity explosionCausedBy) {
        super.onExplosionHit(explosionCausedBy);
        this.setIgnoreFallDamageFromCurrentImpulse(explosionCausedBy != null
                && explosionCausedBy.is(net.minecraft.world.entity.EntityTypes.WIND_CHARGE), this.position());
    }

    // Com không tự dùng cổng như mob thường: chỉ qua cổng cùng chủ (PortalFollow đưa sang, xuất hiện cạnh chủ).
    // Tránh trường hợp lỡ bước vào Cổng Nether một mình, hoặc qua cổng thoát End rồi bị đưa về điểm sinh thế giới.
    @Override
    public boolean canUsePortal(final boolean ignorePassenger) {
        return false;
    }

    @Override
    public boolean removeWhenFarAway(double distanceToClosestPlayer) {
        return false;
    }

    // ---------- Danh tính ----------

    // Đặt danh tính theo lựa chọn của người chơi; tính cách và hảo cảm luôn do server bốc.
    public void setupIdentity(Gender gender, PronounPair pronouns, String name, DefaultSkin skin) {
        this.gender = gender;
        this.pronouns = pronouns;
        this.setSkin(skin);
        if (name != null && !name.isBlank()) {
            this.setCustomName(Component.literal(name.strip()));
            this.setCustomNameVisible(true);
        }
        this.traits.clear();
        this.traitLevels.clear();
        this.traits.addAll(TraitRoller.roll(this.random));
        this.coreTrait = CoreTrait.roll(this.random);
        this.affinity = this.random.nextInt(11); // 0–10
        this.identityRolled = true;
        if (this.pronouns == PronounPair.AUTO) {
            this.pronouns = PronounPair.byTraits(com.tranquoc.soulfellow.talk.Voice.of(this)); // theo tính cách vừa bốc
        }
    }

    // Prototype: chưa có màn hình chọn thì bốc ngẫu nhiên hết.
    public void rollRandomIdentity() {
        Gender g = this.random.nextBoolean() ? Gender.MALE : Gender.FEMALE;
        setupIdentity(g, PronounPair.AUTO, null, DefaultSkin.random(this.random));
    }

    public DefaultSkin getSkin() {
        return DefaultSkin.byId(this.entityData.get(DATA_SKIN));
    }

    public void setSkin(DefaultSkin skin) {
        this.entityData.set(DATA_SKIN, skin.ordinal());
    }

    public int getBondTier() {
        return this.entityData.get(DATA_BOND_TIER);
    }

    public void setBondTier(int tier) {
        this.entityData.set(DATA_BOND_TIER, Math.max(0, Math.min(7, tier)));
    }

    public String getBraceletStyle() {
        return this.entityData.get(DATA_BRACELET_STYLE);
    }

    public void setBraceletStyle(String style) {
        this.entityData.set(DATA_BRACELET_STYLE, com.tranquoc.soulfellow.item.BraceletStyle.valid(style));
    }

    // Áo choàng: "" (không), "owner" (áo tài khoản của chủ, ai cũng thấy), "file:<tên>" (áo trong
    // config/soulfellow/capes/<tên>.png trên máy người xem; máy không có file đó thì không thấy áo).
    // Mod không kèm file áo nào. Client nhận "owner:<uuid chủ>" để tra áo của chủ.
    private String capeMode = "";

    public String getCapeMode() {
        return capeMode;
    }

    public void setCapeMode(String mode) {
        this.capeMode = mode == null ? "" : mode;
        syncCape();
    }

    private void syncCape() {
        String synced = "owner".equals(capeMode)
                ? (ownerUuid == null ? "" : "owner:" + ownerUuid)
                : capeMode;
        this.entityData.set(DATA_CAPE, synced);
    }

    // Client: chuỗi áo đã đồng bộ ("", "owner:<uuid>", "file:<tên>").
    public String getSyncedCape() {
        return this.entityData.get(DATA_CAPE);
    }

    public boolean isShowCape() {
        return !capeMode.isEmpty();
    }

    public void setShowCape(boolean show) {
        setCapeMode(show ? "owner" : "");
    }

    public boolean isShowBracelet() {
        return this.entityData.get(DATA_SHOW_BRACELET);
    }

    public void setShowBracelet(boolean show) {
        this.entityData.set(DATA_SHOW_BRACELET, show);
    }

    public CoreTrait getCoreTrait() {
        return coreTrait;
    }

    // Mức của một nét; null nếu Companion không có nét đó.
    public TraitLevel getTraitLevel(Trait trait) {
        return traits.contains(trait) ? traitLevels.getOrDefault(trait, TraitLevel.NORMAL) : null;
    }

    // Độ mạnh của nét (0 nếu không có; Less 0,5, bình thường 1, More 1,5). CombatStyle dùng ở A7b.
    public float traitStrength(Trait trait) {
        TraitLevel level = getTraitLevel(trait);
        return level == null ? 0.0F : level.strength();
    }

    // A7b: TraitView — CombatStyle, SurvivalStyle đọc tính cách qua đây.
    @Override
    public float strength(Trait trait) {
        return traitStrength(trait);
    }

    // Cú đêm / Dậy sớm: tính theo giờ của Thế giới chính (như người chơi nhìn trời).
    @Override
    public boolean isNightTime() {
        return this.level().isDarkOutside();
    }

    public void setTraitLevel(Trait trait, TraitLevel level) {
        if (traits.contains(trait)) {
            traitLevels.put(trait, level);
        }
    }

    public String describeIdentity() {
        String traitText = traits.stream().map(t -> getTraitLevel(t).label(t)).collect(Collectors.joining(", "));
        return String.format("%s (%s, skin %s) | Affinity %d | Traits: %s | Core: %s",
                this.getDisplayName().getString(), gender.displayName(), getSkin().displayName(),
                affinity, traitText, getCoreTrait().displayName());
    }

    // ---------- Tương tác ----------

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Cầm gì cũng mở túi / ra lệnh được; riêng vòng tay để vòng tay tự xử lý (kết bạn, liên kết, ẩn/hiện).
        if (hand != InteractionHand.MAIN_HAND || player.getItemInHand(hand).getItem() instanceof BondBraceletItem
                || player.getItemInHand(hand).getItem() instanceof com.tranquoc.soulfellow.item.BlueprintItem) {
            return super.mobInteract(player, hand);
        }
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (downedState.isDowned()) {
            return downedState.interact(player, hand); // cho ăn, cứu ngay, giữ chuột đỡ dậy
        }
        if (quarantined) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.frozen"));
            return InteractionResult.SUCCESS;
        }

        if (ownerUuid == null) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.no_owner"));
            return InteractionResult.SUCCESS;
        }

        if (!isOwnedBy(player)) {
            player.sendOverlayMessage(Component.translatable("soulfellow.entity.has_owner"));
            return InteractionResult.SUCCESS;
        }

        if (player.isShiftKeyDown()) {
            command = (command == Command.FOLLOW) ? Command.STAY : Command.FOLLOW;
            this.getNavigation().stop();
            player.sendOverlayMessage(Component.translatable(command == Command.FOLLOW
                    ? "soulfellow.entity.following" : "soulfellow.entity.staying"));
        } else {
            player.openMenu(new SimpleMenuProvider(
                    (containerId, inventory, p) -> new SoulfellowMenu(containerId, inventory, this),
                    this.getDisplayName()));
        }
        return InteractionResult.SUCCESS;
    }

    private void touchRegistry() {
        if (this.level() instanceof ServerLevel serverLevel) {
            CompanionRegistry.get(serverLevel.getServer()).touch(this);
        }
    }

    // Gắn Companion với chủ mới. Vòng tay gọi hàm này khi triệu hồi hoặc kết bạn.
    // Đã có chủ thì luôn đeo vòng, ít nhất bậc 1.
    public void bindTo(Player player) {
        boolean firstBond = this.ownerUuid == null;
        this.ownerUuid = player.getUUID();
        if (firstBond) {
            playSummonAnimation(); // lần đầu gọi ra / kết bạn bằng vòng tay
            ModAdvancements.award(player, ModAdvancements.FIRST_COMPANION);
            memories.record(CompanionMemories.Kind.MET, currentDay(), "");
            talk.greetSoon(); // câu chào đầu tiên, nói sau hiệu ứng triệu hồi
        }
        this.command = Command.FOLLOW;
        this.getNavigation().stop();
        if (getBondTier() < 1) {
            setBondTier(1);
        }
    }

    // ---------- Lưu / đọc dữ liệu ----------

    // ---------- Beta 2: việc xây theo bản vẽ ----------
    private String buildId;
    private BlockPos buildAnchor;
    private int buildRotation;
    private int buildProgress;
    // Nhật ký công trình gần nhất, để hoàn tác.
    private final com.tranquoc.soulfellow.blueprint.BuildJournal buildJournal = new com.tranquoc.soulfellow.blueprint.BuildJournal();

    public com.tranquoc.soulfellow.blueprint.BuildJournal getBuildJournal() { return buildJournal; }

    // Beta 2: vừa buộc phải đào Đá hoa cương, Điorit, Andesit, Tuff, Đá phiến sâu thì nhặt về (lót chân, lấp hố), không bỏ lại.
    private long pickyKeepUntil;

    public void keepPickyStones() {
        this.pickyKeepUntil = this.level().getGameTime() + 400L;
    }

    public boolean keepingPickyStones() {
        return this.level().getGameTime() < this.pickyKeepUntil;
    }

    // Gỗ (quy ra Ván) / Đá cuội việc xây đang chờ đi kiếm (CompanionWorkGoal chặt cây, đào đá thêm cho đủ).
    private int buildPlanksNeed;
    private int buildStoneNeed;

    // Beta 2: chủ nhờ chơi nhạc (Khối nhạc / Máy hát đĩa); CompanionMusicGoal nhận rồi xóa.
    private com.tranquoc.soulfellow.ai.CompanionMusicGoal.Request musicRequest;
    private boolean musicStop;

    public com.tranquoc.soulfellow.ai.CompanionMusicGoal.Request getMusicRequest() { return musicRequest; }

    public void setMusicRequest(com.tranquoc.soulfellow.ai.CompanionMusicGoal.Request request) {
        musicRequest = request;
        musicStop = false;
    }

    public boolean isMusicStopped() { return musicStop; }

    public void stopMusic() {
        musicRequest = null;
        musicStop = true;
    }

    public void clearMusicStop() { musicStop = false; }

    // Cát việc xây còn thiếu (đi đào, CompanionGatherSandGoal).
    private int buildSandNeed;

    public int getBuildSandNeed() { return buildId == null ? 0 : buildSandNeed; }

    public void setBuildSandNeed(int n) { buildSandNeed = n; }

    // Món đem nung cho công trình (Cát → Thủy tinh...), CompanionWorkGoal nung giúp.
    private java.util.Set<net.minecraft.world.item.Item> buildSmelt = java.util.Set.of();

    public java.util.Set<net.minecraft.world.item.Item> getBuildSmelt() { return buildId == null ? java.util.Set.of() : buildSmelt; }

    public void setBuildSmelt(java.util.Set<net.minecraft.world.item.Item> items) { buildSmelt = items; }

    public int getBuildPlanksNeed() { return buildId == null ? 0 : buildPlanksNeed; }

    public int getBuildStoneNeed() { return buildId == null ? 0 : buildStoneNeed; }

    public void setBuildGatherNeed(int planks, int stone) {
        buildPlanksNeed = planks;
        buildStoneNeed = stone;
    }

    public String getBuildId() {
        return buildId;
    }

    public BlockPos getBuildAnchor() {
        return buildAnchor;
    }

    public net.minecraft.world.level.block.Rotation getBuildRotation() {
        return net.minecraft.world.level.block.Rotation.values()[Math.floorMod(buildRotation, 4)];
    }

    public int getBuildProgress() {
        return buildProgress;
    }

    public void setBuildProgress(int progress) {
        buildProgress = progress;
    }

    // Lần cuối chủ bảo "thôi xây" một việc xây tự nhận (mái kính mùa Đông...): một thời gian không tự nhận lại.
    private long autoBuildDeclinedAt = Long.MIN_VALUE / 2;

    public long getAutoBuildDeclinedAt() { return autoBuildDeclinedAt; }

    public void declineAutoBuild() { autoBuildDeclinedAt = this.level().getGameTime(); }

    public void assignBuild(String id, BlockPos anchor, int rotation) {
        buildId = id;
        buildAnchor = anchor.immutable();
        buildRotation = rotation;
        buildProgress = 0;
    }

    public void clearBuild() {
        buildSandNeed = 0;
        buildSmelt = java.util.Set.of();
        buildPlanksNeed = 0;
        buildStoneNeed = 0;
        buildId = null;
        buildAnchor = null;
        buildProgress = 0;
    }

    @Override
    protected void addAdditionalSaveData(final ValueOutput output) {
        trail.save(output);
        super.addAdditionalSaveData(output);
        // Bản bị đóng băng giữ nguyên số phiên bản cũ để không "hạ cấp" dữ liệu.
        output.putInt("DataVersion", Math.max(loadedDataVersion, DATA_VERSION));
        output.store("CompanionId", UUIDUtil.CODEC, companionId);
        if (ownerUuid != null) {
            output.store("Owner", UUIDUtil.CODEC, ownerUuid);
        }
        output.putInt("Generation", generation);
        output.putString("Command", command.name());
        if (buildId != null && buildAnchor != null) {
            output.putString("BuildId", buildId);
            output.store("BuildAnchor", BlockPos.CODEC, buildAnchor);
            output.putInt("BuildRotation", buildRotation);
            output.putInt("BuildProgress", buildProgress);
        }
        buildJournal.save(output);
        output.putString("CompostField", compostField.stream().map(p -> Long.toString(p.asLong()))
                .collect(java.util.stream.Collectors.joining(",")));
        output.putString("FarmPlots", farmPlots.stream().map(p -> Long.toString(p.asLong()))
                .collect(java.util.stream.Collectors.joining(",")));
        output.putString("Stance", stance.name());
        output.putString("WorkMode", workMode == WorkMode.ASKED ? WorkMode.UNASKED.name() : workMode.name());
        output.putBoolean("WorkDoneAnnounced", workDoneAnnounced);
        // Lò nung, Đuốc, chòi: lưu trong Task (tasks.save); ShelterDay là "đêm nay đã dựng chưa", lưu riêng.
        output.putLong("ShelterDay", shelterDay);
        tasks.save(output);
        output.putString("Role", role.name());
        output.putBoolean("RolePlay", rolePlaying);
        output.putBoolean("RoleManual", roleManual);
        ContainerHelper.saveAllItems(output, bag.getItems());

        output.putBoolean("IdentityRolled", identityRolled);
        output.putString("Gender", gender.name());
        output.putString("Pronouns", pronouns.name());
        output.putString("OwnerTitle", ownerTitle);
        output.putString("Skin", getSkin().name());
        // A7a: "BRAVE:NORMAL,LAZY:LESS"; bản cũ chỉ có tên nét (đọc vào thành mức bình thường).
        output.putString("Traits", traits.stream().map(t -> t.name() + ":" + getTraitLevel(t).name())
                .collect(Collectors.joining(",")));
        output.putString("CoreTrait", coreTrait.name());
        output.putInt("Affinity", affinity);
        output.storeNullable("Home", net.minecraft.core.GlobalPos.CODEC, home);
        output.storeNullable("HomeRejected", net.minecraft.core.GlobalPos.CODEC, homeRejected);
        output.storeNullable("HomeBed", BlockPos.CODEC, homeBed);
        output.putString("Profession", profession.name());
        output.putBoolean("ProfessionManual", professionManual);
        output.storeNullable("JobSite", BlockPos.CODEC, jobSite);
        output.storeNullable("OwnerDeath", net.minecraft.core.GlobalPos.CODEC, ownerDeathPos);
        output.putLong("OwnerDeathTime", ownerDeathTime);
        output.putLong("PartyDay", partyDay);
        output.putInt("PartyPending", partyPending);
        output.store("OwnerStash", ItemStack.CODEC.listOf(), ownerStash);
        output.putInt("AnnouncedUnlock", announcedUnlock);
        bond.save(output);
        memories.save(output);
        talk.save(output);
        if (campPos != null) {
            output.putLong("CampPos", campPos.asLong());
        }
        if (!campCushions.isEmpty()) {
            output.putString("CampCushion", String.join(",", campCushions.stream().map(UUID::toString).toList()));
        }
        output.putInt("BondTier", getBondTier());
        output.putString("BraceletStyle", getBraceletStyle());
        output.putBoolean("ShowBracelet", isShowBracelet());
        output.putString("Cape", capeMode);
        hunger.addAdditionalSaveData(output);
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            addon.save(this, output);
        }
        downedState.save(output);
        if (!thrownTrident.isEmpty()) {
            output.store("ThrownTrident", ItemStack.CODEC, thrownTrident);
        }
    }

    @Override
    protected void readAdditionalSaveData(final ValueInput input) {
        trail.load(input);
        super.readAdditionalSaveData(input);
        loadedDataVersion = input.getIntOr("DataVersion", DATA_VERSION);
        compostField.clear();
        for (String part : input.getStringOr("CompostField", "").split(",")) {
            if (!part.isBlank()) {
                try {
                    compostField.add(BlockPos.of(Long.parseLong(part.trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        farmPlots.clear();
        for (String part : input.getStringOr("FarmPlots", "").split(",")) {
            if (!part.isBlank()) {
                try {
                    farmPlots.add(BlockPos.of(Long.parseLong(part.trim())));
                } catch (NumberFormatException ignored) {
                }
            }
        }
        if (loadedDataVersion > DATA_VERSION) {
            quarantined = true;
            this.setNoAi(true);
            Soulfellow.LOGGER.warn("Soulfellow data version {} is newer than mod version {}; frozen",
                    loadedDataVersion, DATA_VERSION);
        }
        companionId = input.read("CompanionId", UUIDUtil.CODEC).orElse(companionId);
        ownerUuid = input.read("Owner", UUIDUtil.CODEC).orElse(null);
        generation = input.getIntOr("Generation", 1);
        command = Command.fromName(input.getStringOr("Command", "STAY"));
        buildJournal.load(input);
        String savedBuild = input.getStringOr("BuildId", "");
        if (!savedBuild.isEmpty()) {
            buildId = savedBuild;
            buildAnchor = input.read("BuildAnchor", BlockPos.CODEC).orElse(null);
            buildRotation = input.getIntOr("BuildRotation", 0);
            buildProgress = input.getIntOr("BuildProgress", 0);
            if (buildAnchor == null) {
                buildId = null;
            }
        }
        stance = Stance.fromName(input.getStringOr("Stance", "AGGRESSIVE"));
        try {
            workMode = WorkMode.valueOf(input.getStringOr("WorkMode", WorkMode.UNASKED.name()));
        } catch (IllegalArgumentException e) {
            workMode = WorkMode.UNASKED;
        }
        workDoneAnnounced = input.getBooleanOr("WorkDoneAnnounced", false);
        shelterDay = input.getLongOr("ShelterDay", -1L);
        tasks.load(input);
        loadLegacyTasks(input);
        role = CompanionRole.byName(input.getStringOr("Role", CompanionRole.NONE.name()));
        rolePlaying = input.getBooleanOr("RolePlay", false);
        roleManual = input.getBooleanOr("RoleManual", false);
        if (role == CompanionRole.NONE && roleManual) {
            role = CompanionRole.GUARD; // bản cũ chủ giao "không vai trò": nay là Hộ vệ
        }
        bag.clearContent();
        ContainerHelper.loadAllItems(input, bag.getItems());

        identityRolled = input.getBooleanOr("IdentityRolled", false);
        // Đinh ba đang bay lúc lưu: vào lại thì Companion cầm lại luôn (đinh ba ngoài thế giới không ai nhặt được).
        thrownTrident = input.read("ThrownTrident", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        thrownTridentEntity = null;
        gender = Gender.fromName(input.getStringOr("Gender", "MALE"));
        pronouns = PronounPair.fromName(input.getStringOr("Pronouns", "MINH_BAN"));
        if (pronouns == PronounPair.AUTO) {
            pronouns = PronounPair.byTraits(com.tranquoc.soulfellow.talk.Voice.of(this));
        }
        ownerTitle = input.getStringOr("OwnerTitle", "");
        setSkin(DefaultSkin.fromName(input.getStringOr("Skin", "STEVE")));
        traits.clear();
        traitLevels.clear();
        for (String entry : input.getStringOr("Traits", "").split(",")) {
            String[] parts = entry.split(":");
            Trait t = Trait.fromName(parts[0]);
            if (t != null && !traits.contains(t) && traits.stream().noneMatch(t::conflictsWith)) {
                traits.add(t);
                if (parts.length > 1) {
                    traitLevels.put(t, TraitLevel.fromName(parts[1]));
                }
            }
        }
        String core = input.getStringOr("CoreTrait", "");
        coreTrait = core.isEmpty() ? CoreTrait.fromLegacy(traits) : CoreTrait.fromName(core);
        affinity = Math.max(0, Math.min(MAX_AFFINITY, input.getIntOr("Affinity", 0)));
        home = input.read("Home", net.minecraft.core.GlobalPos.CODEC).orElse(null);
        homeRejected = input.read("HomeRejected", net.minecraft.core.GlobalPos.CODEC).orElse(null);
        homeBed = input.read("HomeBed", BlockPos.CODEC).orElse(null);
        profession = CompanionProfession.byName(input.getStringOr("Profession", "NONE"));
        professionManual = input.getBooleanOr("ProfessionManual", false);
        jobSite = input.read("JobSite", BlockPos.CODEC).orElse(null);
        ownerDeathPos = input.read("OwnerDeath", net.minecraft.core.GlobalPos.CODEC).orElse(null);
        ownerDeathTime = input.getLongOr("OwnerDeathTime", 0L);
        partyDay = input.getLongOr("PartyDay", -1L);
        partyPending = input.getIntOr("PartyPending", 0);
        ownerStash.clear();
        input.read("OwnerStash", ItemStack.CODEC.listOf()).ifPresent(ownerStash::addAll);
        announcedUnlock = input.getIntOr("AnnouncedUnlock", 0);
        bond.load(input);
        memories.load(input);
        talk.load(input);
        long camp = input.getLongOr("CampPos", Long.MIN_VALUE);
        campPos = camp == Long.MIN_VALUE ? null : BlockPos.of(camp);
        campCushions.clear();
        for (String cushionId : input.getStringOr("CampCushion", "").split(",")) {
            try {
                if (!cushionId.isEmpty()) {
                    campCushions.add(UUID.fromString(cushionId));
                }
            } catch (IllegalArgumentException ignored) {
                // mã hỏng thì bỏ
            }
        }
        int savedTier = input.getIntOr("BondTier", 0);
        // Có chủ thì ít nhất bậc 1 (sửa cả Companion cũ hoặc đã lỡ lưu bậc 0).
        setBondTier(ownerUuid != null ? Math.max(1, savedTier) : 0);
        setShowBracelet(input.getBooleanOr("ShowBracelet", true));
        setBraceletStyle(input.getStringOr("BraceletStyle", com.tranquoc.soulfellow.item.BraceletStyle.DEFAULT));
        // Bản cũ lưu ShowCape (true/false): đổi sang áo của chủ.
        setCapeMode(input.getStringOr("Cape", input.getBooleanOr("ShowCape", false) ? "owner" : ""));
        hunger.readAdditionalSaveData(input);
        for (com.tranquoc.soulfellow.api.CompanionAddon addon : com.tranquoc.soulfellow.api.SoulfellowAddons.all()) {
            addon.load(this, input);
        }
        downedState.load(input);

        this.setPersistenceRequired();
    }

    // ---------- Truy cập ----------

    public Command getCommand() { return command; }
    public Stance getStance() { return stance; }

    // Đổi lệnh Đi theo / Ở yên (lệnh chat dùng); dừng đường đang đi như khi Shift + chuột phải.
    public void setCommand(Command command) {
        this.command = command;
        this.getNavigation().stop();
    }

    public void setStance(Stance stance) {
        this.stance = stance;
        // Chuyển sang Phòng thủ giữa trận: bỏ con đang tự đi săn.
        if (stance == Stance.DEFENSIVE) {
            this.setTarget(null);
        }
    }

    public UUID getOwnerUuid() { return ownerUuid; }
    public UUID getCompanionId() { return companionId; }
    public int getGeneration() { return generation; }
    public int getLoadedDataVersion() { return loadedDataVersion; }
    public boolean isQuarantined() { return quarantined; }
    public SimpleContainer getBag() { return bag; }
    public Gender getGender() { return gender; }
    public PronounPair getPronouns() { return pronouns; }

    public String getOwnerTitle() { return ownerTitle; }

    public void setAddress(PronounPair pair, String ownerTitle) {
        this.pronouns = pair == PronounPair.AUTO ? PronounPair.byTraits(com.tranquoc.soulfellow.talk.Voice.of(this)) : pair;
        this.ownerTitle = ownerTitle == null ? "" : ownerTitle;
    }
    public List<Trait> getTraits() { return List.copyOf(traits); }
    public int getAffinity() { return affinity; }

    // ---------- Hảo cảm và bậc vòng ----------

    // Cộng hảo cảm với chủ (đã nhân tính cách, chặn trần ngày). Đủ ngưỡng thì lên bậc.
    public void gainAffinity(CompanionBond.Source source, float base) {
        if (ownerUuid == null || quarantined || !(this.level() instanceof ServerLevel serverLevel)) {
            return;
        }
        int amount = bond.apply(source, base, this, serverLevel.getOverworldClockTime() / 24000L);
        if (amount <= 0) {
            return;
        }
        affinity = Math.min(MAX_AFFINITY, affinity + amount);
        checkTierUp(serverLevel);
    }

    // Lệnh quản trị /companion admin bond: đặt thẳng hảo cảm (mở bậc để nâng ở Bàn rèn; không hạ bậc).
    // Beta 1: hảo cảm vì làm cùng chủ (trần mỗi ngày bond.dailyCapTeamwork).
    // Beta 1: việc khu vực đang làm (cắm biển / dẫn đường). Không lưu xuống file.
    private com.tranquoc.soulfellow.ai.CompanionAreaGoal.Job areaJob;

    public com.tranquoc.soulfellow.ai.CompanionAreaGoal.Job getAreaJob() {
        return areaJob;
    }

    public void setAreaJob(com.tranquoc.soulfellow.ai.CompanionAreaGoal.Job job) {
        this.areaJob = job;
    }

    // Beta 1: làm ruộng theo lời chủ (không lưu), và các ô đã đặt Phân ủ hữu cơ chờ thành Đất màu mỡ để cuốc (có lưu).
    private com.tranquoc.soulfellow.ai.CompanionTillGoal.Job tillJob;
    // Khi làm ruộng: cấm nhảy/chạy nước rút để tránh giẫm nát Farmland.
    private boolean farmSafeMode;

    public boolean isFarmSafeMode() {
        return farmSafeMode;
    }

    public void setFarmSafeMode(boolean enabled) {
        this.farmSafeMode = enabled;
        if (enabled) {
            this.setSprinting(false);
            this.getGapJump().cancel(this);
        }
    }

    private final java.util.Set<BlockPos> compostField = new java.util.LinkedHashSet<>();

    public com.tranquoc.soulfellow.ai.CompanionTillGoal.Job getTillJob() {
        return tillJob;
    }

    public void setTillJob(com.tranquoc.soulfellow.ai.CompanionTillGoal.Job job) {
        this.tillJob = job;
    }

    public java.util.Set<BlockPos> getCompostField() {
        return compostField;
    }

    // Sổ ruộng (có lưu): tâm các ruộng Companion đã làm, cũ nhất đứng đầu.
    private final java.util.Set<BlockPos> farmPlots = new java.util.LinkedHashSet<>();

    public java.util.Set<BlockPos> getFarmPlots() {
        return java.util.Collections.unmodifiableSet(farmPlots);
    }

    // Ghi nhận (hoặc làm mới) một ruộng; vượt giới hạn thì quên ruộng cũ nhất.
    public void registerFarmPlot(BlockPos center) {
        BlockPos key = center.immutable();
        farmPlots.remove(key);
        farmPlots.add(key);
        while (farmPlots.size() > com.tranquoc.soulfellow.ai.FarmPlots.MAX_PER_COMPANION) {
            java.util.Iterator<BlockPos> oldest = farmPlots.iterator();
            oldest.next();
            oldest.remove();
        }
    }

    public void gainTeamwork(float times) {
        gainAffinity(CompanionBond.Source.TEAMWORK, SoulfellowConfig.get().bond.teamwork * times);
    }

    public void setAffinity(int value) {
        affinity = Math.max(0, Math.min(MAX_AFFINITY, value));
        if (this.level() instanceof ServerLevel serverLevel) {
            checkTierUp(serverLevel);
        }
    }

    // Bậc mà hảo cảm hiện tại cho phép nâng tới (nâng thật ở Bàn rèn: Khuôn gắn kết + vòng + kim loại).
    public int getUnlockedTier() {
        return ownerUuid == null ? 0 : CompanionBond.tierFor(affinity);
    }

    // Hảo cảm vừa đủ cho bậc mới: báo chủ (mỗi bậc một lần) và ghi lên vòng của chủ để Bàn rèn cho nâng.
    private void checkTierUp(ServerLevel level) {
        int unlocked = getUnlockedTier();
        Player owner = getOwnerPlayer();
        if (owner != null) {
            BondBraceletItem.updateUnlocked(owner, companionId, unlocked);
        }
        if (ownerUuid == null || unlocked <= getBondTier() || unlocked <= announcedUnlock) {
            return;
        }
        announcedUnlock = unlocked;
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(),
                15, 0.3, 0.6, 0.3, 0.02);
        level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.NEUTRAL, 1.0F, 1.3F);
        tellOwner(Component.translatable("soulfellow.bond.ready", BondBraceletItem.tierName(getBondTier() + 1),
                BondBraceletItem.upgradeMaterial(getBondTier() + 1)));
    }

    // Lên bậc (sau khi chủ nâng vòng ở Bàn rèn): đổi vòng trên tay Companion, hiệu ứng, câu thoại, thành tựu.
    public void applyBondTier(int target) {
        if (ownerUuid == null || target <= getBondTier() || !(this.level() instanceof ServerLevel level)) {
            return;
        }
        setBondTier(Math.min(ModComponents.MAX_TIER, target));
        touchRegistry();
        remember(CompanionMemories.Kind.TIER, Integer.toString(target));
        level.sendParticles(ParticleTypes.SOUL_FIRE_FLAME, this.getX(), this.getY() + 1.0, this.getZ(),
                30 + target * 5, 0.4, 0.8, 0.4, 0.03);
        level.sendParticles(ParticleTypes.HAPPY_VILLAGER, this.getX(), this.getY() + 1.2, this.getZ(),
                10, 0.5, 0.5, 0.5, 0.0);
        level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.AMETHYST_BLOCK_CHIME,
                SoundSource.NEUTRAL, 1.5F, 1.0F);
        level.playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_LEVELUP,
                SoundSource.NEUTRAL, 0.7F, 1.2F);
        Player owner = getOwnerPlayer();
        if (owner == null) {
            return;
        }
        BondBraceletItem.updateTier(owner, companionId, target);
        tellOwner(Component.translatable("soulfellow.bond.tier_up",
                Component.translatable("soulfellow.tier." + target)));
        if (target >= 3) {
            ModAdvancements.award(owner, ModAdvancements.BOND_IRON);
        }
        if (target >= CompanionBond.DIAMOND_TIER) {
            ModAdvancements.award(owner, ModAdvancements.BOND_DIAMOND);
            if (target == CompanionBond.DIAMOND_TIER) {
                owner.sendSystemMessage(Component.translatable("soulfellow.bond.new_slot"));
            }
        }
        if (target >= CompanionBond.MAX_TIER) {
            ModAdvancements.award(owner, ModAdvancements.BOND_NETHERITE);
        }
    }

    // Đồ chủ ném ra (người ném là chủ, đang đứng gần) và là quà / đồ ăn.
    // Đứng gần để không tính đồ chủ rơi lúc chết (chủ đã hồi sinh ở xa).
    public boolean isGiftFromOwner(ItemEntity entity) {
        return ownerUuid != null && entity.getOwner() instanceof Player thrower
                && ownerUuid.equals(thrower.getUUID()) && thrower.isAlive()
                && thrower.distanceToSqr(entity) <= 8.0 * 8.0 && CompanionBond.isGift(entity.getItem());
    }

    // Nhận quà: món đầu tiên trong chồng mới tính (ném cả chồng không được gấp 64 lần).
    private void receiveGift(ItemStack stack) {
        float value = CompanionBond.giftValue(stack, this);
        if (value <= 0.0F) {
            return;
        }
        boolean food = CompanionPickup.isFood(stack) && !stack.is(CompanionBond.GIFTS_LARGE)
                && !stack.is(CompanionBond.GIFTS_MEDIUM) && !stack.is(CompanionBond.GIFTS_SMALL);
        int before = affinity;
        gainAffinity(food ? CompanionBond.Source.FOOD : CompanionBond.Source.GIFT, value);
        if (affinity > before && this.level() instanceof ServerLevel serverLevel) {
            serverLevel.sendParticles(ParticleTypes.HEART, this.getX(), this.getY() + 2.0, this.getZ(),
                    1, 0.2, 0.1, 0.2, 0.0);
        }
    }

    public Player getOwnerPlayer() {
        return ownerUuid == null ? null : this.level().getPlayerByUUID(ownerUuid);
    }

    public boolean isOwnedBy(Player player) {
        return ownerUuid != null && ownerUuid.equals(player.getUUID());
    }
}
