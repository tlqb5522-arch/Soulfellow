package com.tranquoc.soulfellow.entity;

import com.tranquoc.soulfellow.Soulfellow;
import com.tranquoc.soulfellow.ai.CompanionCreeperPriorityGoal;
import com.tranquoc.soulfellow.ai.CompanionEatGoal;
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
import com.tranquoc.soulfellow.ai.RangedCombat;
import com.tranquoc.soulfellow.ai.CompanionTargetRules;
import com.tranquoc.soulfellow.ai.WeaponSwitcher;
import com.tranquoc.soulfellow.ai.StayGoal;
import com.tranquoc.soulfellow.command.CompanionCommands;
import com.tranquoc.soulfellow.item.BondBraceletItem;
import com.tranquoc.soulfellow.control.Command;
import com.tranquoc.soulfellow.control.CompanionController;
import com.tranquoc.soulfellow.control.Stance;
import com.tranquoc.soulfellow.menu.SoulfellowMenu;
import com.tranquoc.soulfellow.mixin.ExperienceOrbAccessor;
import com.tranquoc.soulfellow.personality.CoreTrait;
import com.tranquoc.soulfellow.personality.Trait;
import com.tranquoc.soulfellow.personality.TraitRoller;
import com.tranquoc.soulfellow.registry.CompanionRegistry;
import java.util.ArrayList;
import java.util.EnumSet;
import java.util.List;
import java.util.UUID;
import java.util.stream.Collectors;
import net.minecraft.core.UUIDUtil;
import net.minecraft.core.component.DataComponents;
import net.minecraft.network.chat.Component;
import net.minecraft.network.syncher.EntityDataAccessor;
import net.minecraft.network.syncher.EntityDataSerializers;
import net.minecraft.network.syncher.SynchedEntityData;
import net.minecraft.server.level.ServerLevel;
import net.minecraft.world.ContainerHelper;
import net.minecraft.world.InteractionHand;
import net.minecraft.world.InteractionResult;
import net.minecraft.world.SimpleContainer;
import net.minecraft.util.Mth;
import net.minecraft.world.SimpleMenuProvider;
import net.minecraft.world.damagesource.DamageSource;
import net.minecraft.world.entity.Entity;
import net.minecraft.world.entity.EntityType;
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
import net.minecraft.world.entity.ai.goal.FloatGoal;
import net.minecraft.world.entity.ai.goal.LookAtPlayerGoal;
import net.minecraft.world.entity.ai.goal.RandomLookAroundGoal;
import net.minecraft.world.entity.player.Player;
import net.minecraft.sounds.SoundEvents;
import net.minecraft.world.food.FoodProperties;
import net.minecraft.world.item.ItemStack;
import net.minecraft.world.entity.projectile.arrow.ThrownTrident;
import net.minecraft.world.item.enchantment.EnchantmentEffectComponents;
import net.minecraft.world.item.enchantment.EnchantmentHelper;
import net.minecraft.tags.FluidTags;
import net.minecraft.world.food.FoodConstants;
import net.minecraft.world.level.Level;
import net.minecraft.world.level.pathfinder.PathType;
import net.minecraft.world.level.storage.ValueInput;
import net.minecraft.world.level.storage.ValueOutput;

public class SoulfellowEntity extends PathfinderMob {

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
    private static final EntityDataAccessor<Boolean> DATA_SHOW_BRACELET =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BOOLEAN);
    // A5d: dữ liệu cho HUD của chủ (thanh đói, hấp thụ, trạng thái, chủ là ai).
    private static final EntityDataAccessor<Integer> DATA_OWNER_HASH =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Integer> DATA_FOOD =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.INT);
    private static final EntityDataAccessor<Float> DATA_ABSORPTION =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.FLOAT);
    private static final EntityDataAccessor<Byte> DATA_STATUS =
            SynchedEntityData.defineId(SoulfellowEntity.class, EntityDataSerializers.BYTE);
    public static final int STATUS_EATING = 1;
    public static final int STATUS_SHELTERED = 2;
    public static final int STATUS_STAYING = 4;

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
    private CompanionMoveControl companionMoveControl;
    // A5b: đang ăn (CompanionEatGoal bật/tắt) thì không tự đổi vũ khí.
    private boolean eating;
    // A5b3: đang trốn trong hộp tự xây để hồi máu.
    private boolean sheltered;

    // Danh tính
    private boolean identityRolled = false;
    private Gender gender = Gender.MALE;
    private PronounPair pronouns = PronounPair.MINH_BAN;
    private final List<Trait> traits = new ArrayList<>();
    private int affinity = 0;

    private int loadedDataVersion = DATA_VERSION;
    private boolean quarantined = false;
    private boolean registryChecked = false;

    private final CompanionController controller;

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

    @Override
    protected void defineSynchedData(final SynchedEntityData.Builder entityData) {
        super.defineSynchedData(entityData);
        entityData.define(DATA_SKIN, DefaultSkin.STEVE.ordinal());
        entityData.define(DATA_BOND_TIER, 0);
        entityData.define(DATA_SHOW_BRACELET, true);
        entityData.define(DATA_OWNER_HASH, 0);
        entityData.define(DATA_FOOD, 20);
        entityData.define(DATA_ABSORPTION, 0.0F);
        entityData.define(DATA_STATUS, (byte) 0);
    }

    @Override
    protected void registerGoals() {
        this.goalSelector.addGoal(0, new FloatGoal(this));
        // A3i: đang cháy thì tìm nước, rơi vào lava thì leo lên bờ.
        this.goalSelector.addGoal(0, new CompanionExtinguishGoal(this));
        // A3a: tránh creeper đang rít — ưu tiên trên mọi goal di chuyển khác.
        this.goalSelector.addGoal(-1, new CompanionAvoidCreeperGoal(this));
        // A2d: lao giáo ưu tiên hơn cận chiến (được chen ngang khi đủ đà).
        this.goalSelector.addGoal(0, new CompanionSpearChargeGoal(this, 1.4));
        // A5b: tự ăn — chen ngang cận chiến / bắn / đi theo như người chơi dừng tay để ăn.
        CompanionEatGoal eatGoal = new CompanionEatGoal(this);
        this.goalSelector.addGoal(0, eatGoal);
        // A5b3: máu thấp thì rút lui, xây hộp, ăn hồi máu, phá hộp rồi đánh tiếp hoặc về với chủ.
        this.goalSelector.addGoal(0, new CompanionRecoverGoal(this, eatGoal));
        this.goalSelector.addGoal(1, new CompanionMeleeGoal(this, 1.2));
        this.goalSelector.addGoal(1, new CompanionRangedGoal(this, 1.0));
        this.goalSelector.addGoal(2, new StayGoal(this));
        this.goalSelector.addGoal(3, new CompanionFollowGoal(this, 1.0, 6.0F, 3.0F));
        this.goalSelector.addGoal(4, new LookAtPlayerGoal(this, Player.class, 8.0F));
        this.goalSelector.addGoal(5, new RandomLookAroundGoal(this));

        // Chọn mục tiêu theo thứ tự ưu tiên trong thiết kế (mục 6).
        // A3f: ưu tiên hạ creeper trước quái khác.
        this.targetSelector.addGoal(0, new CompanionCreeperPriorityGoal(this));
        this.targetSelector.addGoal(1, new CompanionOwnerHurtByTargetGoal(this));
        this.targetSelector.addGoal(2, new CompanionHurtByTargetGoal(this));
        this.targetSelector.addGoal(3, new CompanionOwnerHurtTargetGoal(this));
        this.targetSelector.addGoal(4, new CompanionHuntGoal(this));
    }

    @Override
    public void tick() {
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
            if (!eating) {
                weaponSwitcher.tick();
            }
            updateUseItemSlowdown();
        }

        double lastX = this.getX();
        double lastY = this.getY();
        double lastZ = this.getZ();

        super.tick();

        if (!this.level().isClientSide() && !quarantined) {
            // A5a: thanh đói như người chơi (kiệt sức vì di chuyển, rồi tính đói / hồi máu).
            if (this.isAlive() && this.level() instanceof ServerLevel serverLevel) {
                addMovementExhaustion(this.getX() - lastX, this.getY() - lastY, this.getZ() - lastZ);
                hunger.tickPeaceful(this, serverLevel);
                hunger.tick(this, serverLevel);
            }
            // A5c: nhặt đồ cần thiết, cục kinh nghiệm, tự mặc giáp tốt hơn.
            if (this.isAlive() && ownerUuid != null && this.level() instanceof ServerLevel serverLevel) {
                pickUpNearbyItems(serverLevel);
                collectExperience(serverLevel);
                if (this.tickCount % 20 == 0 && !eating && !this.isUsingItem()) {
                    autoEquip();
                }
            }
            syncHudData();
            controller.tick();
            shieldControl.tick();
            tickThrownTrident();
            throwableControl.tick();
            // /companion debug: mỗi giây gửi trạng thái lên thanh action bar của chủ.
            if (this.tickCount % 20 == 0 && ownerUuid != null && CompanionCommands.isDebugging(ownerUuid)) {
                Player owner = getOwnerPlayer();
                if (owner != null) {
                    owner.sendOverlayMessage(Component.literal(debugLine(owner)));
                }
            }
            if (this.tickCount % 20 == 0) {
                checkLowDurability();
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
        }
        if (hit && !weapon.isEmpty() && target instanceof LivingEntity living) {
            // Mob.doHurtTarget đã gọi hurtEnemy; chỉ còn thiếu bước trừ độ bền như Player.
            if (weapon.has(DataComponents.WEAPON)) {
                weapon.postHurtEnemy(living, this); // kiếm -1, rìu/công cụ -2, có tính Unbreaking
            }
        }
        return hit;
    }

    // ---------- A5a: kiệt sức như người chơi ----------

    public CompanionHunger getHunger() { return hunger; }

    // Như ServerPlayer.checkMovementStatistics: bơi/lội 0.01 mỗi block, chạy nhanh trên đất 0.1 mỗi block, đi thường 0.
    private void addMovementExhaustion(double dx, double dy, double dz) {
        if (this.isPassenger() || (dx == 0.0 && dy == 0.0 && dz == 0.0)) {
            return;
        }
        if (this.isSwimming() || this.isEyeInFluid(FluidTags.WATER)) {
            int distance = Math.round((float) Math.sqrt(dx * dx + dy * dy + dz * dz) * 100.0F);
            if (distance > 0) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SWIM * distance * 0.01F);
            }
        } else if (this.isInWater()) {
            int horizontal = Math.round((float) Math.sqrt(dx * dx + dz * dz) * 100.0F);
            if (horizontal > 0) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SWIM * horizontal * 0.01F);
            }
        } else if (this.onGround() && !this.onClimbable()) {
            int horizontal = Math.round((float) Math.sqrt(dx * dx + dz * dz) * 100.0F);
            if (horizontal > 0 && companionMoveControl.isRunningFast()) {
                hunger.addExhaustion(FoodConstants.EXHAUSTION_SPRINT * horizontal * 0.01F);
            }
        }
    }

    public boolean isEating() { return eating; }
    public void setEating(boolean eating) { this.eating = eating; }
    public boolean isSheltered() { return sheltered; }
    public void setSheltered(boolean sheltered) { this.sheltered = sheltered; }

    // A5b: game chỉ cộng độ no cho người chơi (FoodProperties.onConsume); Companion tự cộng, kèm tiếng ợ như người chơi.
    // Hiệu ứng của món (Táo vàng, Quả chorus...) game đã áp cho mọi sinh vật nên không phải làm thêm.
    @Override
    protected void completeUsingItem() {
        ItemStack using = this.useItem;
        FoodProperties food = using.get(DataComponents.FOOD);
        int countBefore = using.getCount();
        super.completeUsingItem();
        if (food != null && !this.level().isClientSide() && using.getCount() < countBefore) {
            hunger.eat(food);
            this.level().playSound(null, this.getX(), this.getY(), this.getZ(), SoundEvents.PLAYER_BURP,
                    this.getSoundSource(), 0.5F, Mth.randomBetween(this.random, 0.9F, 1.0F));
        }
    }

    // Như ServerPlayer.jumpFromGround: nhảy 0.05, vừa chạy vừa nhảy 0.2.
    @Override
    public void jumpFromGround() {
        super.jumpFromGround();
        if (!this.level().isClientSide()) {
            hunger.addExhaustion(companionMoveControl.isRunningFast()
                    ? FoodConstants.EXHAUSTION_SPRINT_JUMP : FoodConstants.EXHAUSTION_JUMP);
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

    // ---------- A5d: dữ liệu HUD ----------

    // Gửi xuống client những gì HUD cần; game chỉ gửi gói khi giá trị thực sự đổi.
    private void syncHudData() {
        this.entityData.set(DATA_OWNER_HASH, ownerUuid == null ? 0 : ownerUuid.hashCode());
        this.entityData.set(DATA_FOOD, hunger.getFoodLevel());
        this.entityData.set(DATA_ABSORPTION, this.getAbsorptionAmount());
        int status = (eating ? STATUS_EATING : 0) | (sheltered ? STATUS_SHELTERED : 0)
                | (command == Command.STAY ? STATUS_STAYING : 0);
        this.entityData.set(DATA_STATUS, (byte) status);
    }

    // Dùng ở client: Companion này có phải của người chơi đó không.
    public boolean isOwnedByClient(UUID playerUuid) {
        int hash = this.entityData.get(DATA_OWNER_HASH);
        return hash != 0 && hash == playerUuid.hashCode();
    }

    public int getSyncedFood() { return this.entityData.get(DATA_FOOD); }
    public float getSyncedAbsorption() { return this.entityData.get(DATA_ABSORPTION); }
    public boolean hasStatus(int flag) { return (this.entityData.get(DATA_STATUS) & flag) != 0; }

    // ---------- A5c: nhặt đồ, kinh nghiệm, tự mặc giáp ----------

    // Như người chơi chạm vào vật phẩm (vùng 1 block ngang, 0.5 dọc), chờ hết thời gian chờ nhặt.
    // Chỉ nhặt đồ cần thiết (CompanionPickup); túi đầy phần nào thì để lại phần đó.
    private void pickUpNearbyItems(ServerLevel level) {
        for (ItemEntity entity : level.getEntitiesOfClass(ItemEntity.class, this.getBoundingBox().inflate(1.0, 0.5, 1.0))) {
            ItemStack stack = entity.getItem();
            if (entity.isRemoved() || stack.isEmpty() || entity.hasPickUpDelay() || !CompanionPickup.wantsToPickUp(stack)) {
                continue;
            }
            int before = stack.getCount();
            ItemStack left = bag.addItem(stack.copy());
            int taken = before - left.getCount();
            if (taken <= 0) {
                continue;
            }
            this.take(entity, taken);
            this.onItemPickup(entity);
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

    // Tự mặc giáp tốt hơn trong túi (so như mob: điểm giáp, độ cứng, rồi phù phép / độ bền), giáp cũ cất vào túi.
    // Không cởi đồ dính Lời nguyền trói buộc, không tự mặc đồ có lời nguyền đó. Tay phụ trống thì cầm khiên.
    public void autoEquip() {
        for (EquipmentSlot slot : new EquipmentSlot[] {EquipmentSlot.HEAD, EquipmentSlot.CHEST, EquipmentSlot.LEGS, EquipmentSlot.FEET}) {
            ItemStack current = this.getItemBySlot(slot);
            if (EnchantmentHelper.has(current, EnchantmentEffectComponents.PREVENT_ARMOR_CHANGE)) {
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
                if (this.canReplaceCurrentItem(candidate, best, slot)) {
                    bestSlot = i;
                    best = candidate;
                }
            }
            if (bestSlot >= 0) {
                bag.setItem(bestSlot, current);
                this.setItemSlot(slot, best);
            }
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
    @Override
    public float applyItemBlocking(ServerLevel level, DamageSource source, float damage) {
        ItemStack shield = this.getItemBlockingWith();
        int damageBefore = shield != null ? shield.getDamageValue() : 0;
        float blocked = super.applyItemBlocking(level, source, damage);
        if (shield != null && !shield.isEmpty() && blocked >= 3.0F && shield.getDamageValue() == damageBefore) {
            shield.hurtAndBreak(1 + Mth.floor(blocked), this, this.getUsedItemHand());
        }
        if (blocked > 0.0F) {
            shieldControl.onBlocked();
        }
        return blocked;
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
    public WeaponSwitcher getWeaponSwitcher() { return weaponSwitcher; }

    @Override
    public void onEquippedItemBroken(ItemStack brokenItem, EquipmentSlot inSlot) {
        super.onEquippedItemBroken(brokenItem, inSlot);
        lowDurabilityWarned.remove(inSlot);
        tellOwner("My " + brokenItem.getHoverName().getString() + " broke!");
    }

    // Còn dưới 10% độ bền thì báo chủ một lần cho mỗi món.
    private void checkLowDurability() {
        for (EquipmentSlot slot : EquipmentSlot.VALUES) {
            ItemStack stack = this.getItemBySlot(slot);
            boolean low = stack.isDamageableItem()
                    && stack.getMaxDamage() - stack.getDamageValue() <= Math.max(1, stack.getMaxDamage() / 10);
            if (low && lowDurabilityWarned.add(slot)) {
                tellOwner("My " + stack.getHoverName().getString() + " is about to break!");
            } else if (!low) {
                lowDurabilityWarned.remove(slot);
            }
        }
    }

    private void tellOwner(String text) {
        Player owner = getOwnerPlayer();
        if (owner != null) {
            owner.sendSystemMessage(Component.literal("<" + this.getDisplayName().getString() + "> " + text));
        }
    }

    // A3i: nhảy xuống được bao cao. Như người chơi biết lượng sức:
    // - bình thường: chỉ nhảy độ cao không mất máu;
    // - đang đánh nhau hoặc chủ đang ở dưới: chấp nhận mất máu, nhưng tiếp đất còn ít nhất 3 tim.
    // Khoảng trống ra ngoài thế giới không có nền nên tìm đường tự chặn.
    @Override
    public int getMaxFallDistance() {
        Player owner = getOwnerPlayer();
        boolean needsToDrop = this.getTarget() != null || (owner != null && owner.getY() < this.getY() - 3.0);
        if (!needsToDrop) {
            return this.getComfortableFallDistance(0.0F);
        }
        float sacrifice = Math.max(0.0F, this.getHealth() - 6.0F);
        return this.getComfortableFallDistance(sacrifice);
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
        this.traits.addAll(TraitRoller.roll(this.random));
        this.affinity = this.random.nextInt(11); // 0–10
        this.identityRolled = true;
    }

    // Prototype: chưa có màn hình chọn thì bốc ngẫu nhiên hết.
    public void rollRandomIdentity() {
        Gender g = this.random.nextBoolean() ? Gender.MALE : Gender.FEMALE;
        setupIdentity(g, PronounPair.MINH_BAN, null, DefaultSkin.random(this.random));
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

    public boolean isShowBracelet() {
        return this.entityData.get(DATA_SHOW_BRACELET);
    }

    public void setShowBracelet(boolean show) {
        this.entityData.set(DATA_SHOW_BRACELET, show);
    }

    public CoreTrait getCoreTrait() {
        return CoreTrait.of(traits);
    }

    public String describeIdentity() {
        String traitText = traits.stream().map(Trait::displayName).collect(Collectors.joining(", "));
        return String.format("%s (%s, skin %s) | Affinity %d | Traits: %s | Core: %s",
                this.getDisplayName().getString(), gender.displayName(), getSkin().displayName(),
                affinity, traitText, getCoreTrait().displayName());
    }

    // ---------- Tương tác ----------

    @Override
    protected InteractionResult mobInteract(Player player, InteractionHand hand) {
        // Cầm gì cũng mở túi / ra lệnh được; riêng vòng tay để vòng tay tự xử lý (kết bạn, liên kết, ẩn/hiện).
        if (hand != InteractionHand.MAIN_HAND || player.getItemInHand(hand).getItem() instanceof BondBraceletItem) {
            return super.mobInteract(player, hand);
        }
        if (this.level().isClientSide()) {
            return InteractionResult.SUCCESS;
        }

        if (quarantined) {
            player.sendOverlayMessage(Component.literal("This Soulfellow was saved by a newer mod version and is frozen."));
            return InteractionResult.SUCCESS;
        }

        if (ownerUuid == null) {
            player.sendOverlayMessage(Component.literal("This Soulfellow has no owner. Use a Bond Bracelet to befriend it."));
            return InteractionResult.SUCCESS;
        }

        if (!isOwnedBy(player)) {
            player.sendOverlayMessage(Component.literal("This Soulfellow already has an owner."));
            return InteractionResult.SUCCESS;
        }

        if (player.isShiftKeyDown()) {
            command = (command == Command.FOLLOW) ? Command.STAY : Command.FOLLOW;
            this.getNavigation().stop();
            String text = (command == Command.FOLLOW) ? "Following you." : "Staying here.";
            player.sendOverlayMessage(Component.literal(text));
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
        this.ownerUuid = player.getUUID();
        this.command = Command.FOLLOW;
        this.getNavigation().stop();
        if (getBondTier() < 1) {
            setBondTier(1);
        }
    }

    // ---------- Lưu / đọc dữ liệu ----------

    @Override
    protected void addAdditionalSaveData(final ValueOutput output) {
        super.addAdditionalSaveData(output);
        // Bản bị đóng băng giữ nguyên số phiên bản cũ để không "hạ cấp" dữ liệu.
        output.putInt("DataVersion", Math.max(loadedDataVersion, DATA_VERSION));
        output.store("CompanionId", UUIDUtil.CODEC, companionId);
        if (ownerUuid != null) {
            output.store("Owner", UUIDUtil.CODEC, ownerUuid);
        }
        output.putInt("Generation", generation);
        output.putString("Command", command.name());
        output.putString("Stance", stance.name());
        ContainerHelper.saveAllItems(output, bag.getItems());

        output.putBoolean("IdentityRolled", identityRolled);
        output.putString("Gender", gender.name());
        output.putString("Pronouns", pronouns.name());
        output.putString("Skin", getSkin().name());
        output.putString("Traits", traits.stream().map(Trait::name).collect(Collectors.joining(",")));
        output.putInt("Affinity", affinity);
        output.putInt("BondTier", getBondTier());
        output.putBoolean("ShowBracelet", isShowBracelet());
        hunger.addAdditionalSaveData(output);
        if (!thrownTrident.isEmpty()) {
            output.store("ThrownTrident", ItemStack.CODEC, thrownTrident);
        }
    }

    @Override
    protected void readAdditionalSaveData(final ValueInput input) {
        super.readAdditionalSaveData(input);
        loadedDataVersion = input.getIntOr("DataVersion", DATA_VERSION);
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
        stance = Stance.fromName(input.getStringOr("Stance", "AGGRESSIVE"));
        bag.clearContent();
        ContainerHelper.loadAllItems(input, bag.getItems());

        identityRolled = input.getBooleanOr("IdentityRolled", false);
        // Đinh ba đang bay lúc lưu: vào lại thì Companion cầm lại luôn (đinh ba ngoài thế giới không ai nhặt được).
        thrownTrident = input.read("ThrownTrident", ItemStack.CODEC).orElse(ItemStack.EMPTY);
        thrownTridentEntity = null;
        gender = Gender.fromName(input.getStringOr("Gender", "MALE"));
        pronouns = PronounPair.fromName(input.getStringOr("Pronouns", "MINH_BAN"));
        setSkin(DefaultSkin.fromName(input.getStringOr("Skin", "STEVE")));
        traits.clear();
        for (String name : input.getStringOr("Traits", "").split(",")) {
            Trait t = Trait.fromName(name);
            if (t != null) {
                traits.add(t);
            }
        }
        affinity = Math.max(0, Math.min(MAX_AFFINITY, input.getIntOr("Affinity", 0)));
        int savedTier = input.getIntOr("BondTier", 0);
        // Có chủ thì ít nhất bậc 1 (sửa cả Companion cũ hoặc đã lỡ lưu bậc 0).
        setBondTier(ownerUuid != null ? Math.max(1, savedTier) : 0);
        setShowBracelet(input.getBooleanOr("ShowBracelet", true));
        hunger.readAdditionalSaveData(input);

        this.setPersistenceRequired();
    }

    // ---------- Truy cập ----------

    public Command getCommand() { return command; }
    public Stance getStance() { return stance; }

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
    public List<Trait> getTraits() { return List.copyOf(traits); }
    public int getAffinity() { return affinity; }

    public Player getOwnerPlayer() {
        return ownerUuid == null ? null : this.level().getPlayerByUUID(ownerUuid);
    }

    public boolean isOwnedBy(Player player) {
        return ownerUuid != null && ownerUuid.equals(player.getUUID());
    }
}
